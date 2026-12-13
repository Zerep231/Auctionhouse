package dev.ahs.database;

import dev.ahs.model.*;
import dev.ahs.repository.AuctionRepository;
import java.nio.file.*;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;

public final class AuctionRegression {
    private static int checks;
    private static void check(boolean ok, String name) {
        if (!ok) throw new AssertionError(name);
        System.out.println("PASS " + name);
        checks++;
    }

    public static void main(String[] args) throws Exception {
        Path dir = Files.createTempDirectory("auction-test");
        var provider = new SQLiteDatabaseProvider(dir.resolve("shop.db").toFile());
        var db = new DatabaseManager(provider);
        db.createSchema();
        db.createSchema();
        var repo = new AuctionRepository(null, db);
        UUID seller = UUID.randomUUID(), buyer = UUID.randomUUID();
        long now = System.currentTimeMillis();
        var offer = new Listing(1, seller, "Seller", null, "diamond", 64, now, now+600000, ListingStatus.ACTIVE, null);
        try (Connection live = provider.getConnection(); Statement sql = live.createStatement()) {
            check(repo.createListing(offer, "original", 1) == 1, "generated listing id");
            check(repo.createListing(offer, "duplicate", 1) == 0, "owner limit");
            check(!repo.purchase(offer, seller, now), "self purchase rejected");
            check(!repo.purchase(offer, buyer, offer.expiresAt()), "expiry boundary");
            check(!repo.returnListing(1, buyer, false, now), "owner required");
            check(!repo.returnListing(1, seller, true, now), "early expiry rejected");
            sql.execute("CREATE TRIGGER fail_sale BEFORE INSERT ON deliveries WHEN NEW.reason='SALE' BEGIN SELECT RAISE(ABORT, 'injected failure'); END");
            try { repo.purchase(offer, buyer, now); throw new AssertionError("expected error"); }
            catch (AuctionDatabaseException expected) {
                check(repo.countActive()==1 && repo.countDeliveriesTotal()==0, "rollback sale and buyer delivery");
            }
            sql.execute("DROP TRIGGER fail_sale");
            try (var workers = Executors.newFixedThreadPool(8)) {
                var start = new CountDownLatch(1);
                List<Future<Boolean>> attempts = new ArrayList<>();
                for (int i=0;i<16;i++) attempts.add(workers.submit(() -> {
                    start.await();
                    return repo.purchase(offer, UUID.randomUUID(), now);
                }));
                start.countDown();
                int winners = 0;
                for (var result : attempts) if (result.get()) winners++;
                check(winners==1 && repo.countDeliveriesTotal()==2, "16 competing buyers, one sale");
            }
            check(!repo.returnListing(1, seller, false, now), "no cancel after sale");
            check(repo.tradeTotals(seller).equals(List.of(new AuctionRepository.TradeTotal("diamond",1,64,0,0))),
                    "seller reports only completed proceeds");
            try (var sale = sql.executeQuery("SELECT buyer_uuid FROM listings WHERE id=1")) {
                if (!sale.next()) throw new AssertionError("buyer missing");
                check(repo.tradeTotals(UUID.fromString(sale.getString(1))).equals(
                        List.of(new AuctionRepository.TradeTotal("diamond",0,0,1,64))),"buyer spending");
            }
            try (var rs=sql.executeQuery("SELECT * FROM deliveries ORDER BY id")) {
                check(rs.next() && "original".equals(rs.getString("item_blob")), "exact item bytes");
                check(rs.next() && seller.toString().equals(rs.getString("owner_uuid")) && rs.getInt("amount")==64,
                        "exact proceeds");
            }
            check(repo.reserveClaim(2, buyer)==null, "claim owner");
            var ticket = repo.reserveClaim(2, seller);
            check(ticket!=null && repo.reserveClaim(2, seller)==null, "no repeat claim");
            check(ticket.row().data().amount()==64 && ticket.row().data().type()==DeliveryType.MONEY,
                    "receipt uses database amount and type");
            check(repo.unresolvedClaims()==1, "pending ticket visible after restart");
            check(!repo.settleClaim(new AuctionRepository.ClaimTicket(ticket.row(), UUID.randomUUID()), false),
                    "unrelated ticket cannot release claim");
            check(repo.settleClaim(ticket,false), "rollback interrupted claim");
            check(repo.countDeliveries(seller)==1, "restore interrupted claim");
            var retry=repo.reserveClaim(2,seller);
            check(!repo.settleClaim(ticket,false) && repo.reserveClaim(2,seller)==null, "stale callback cannot release newer claim");
            check(repo.settleClaim(retry,true) && !repo.settleClaim(retry,false), "delivery sealed after success");
            check(repo.unresolvedClaims()==0, "successful settlement cleans receipt");
            check(repo.createListing(offer, "second", 1)==2 && repo.returnListing(2,seller,false,now)
                    && !repo.returnListing(2,seller,true,offer.expiresAt()), "cancel exactly once");
            check(repo.createListing(offer, "third", 1)==3 && repo.returnListing(3,seller,true,offer.expiresAt())
                    && !repo.returnListing(3,seller,false,now), "expiry exactly once");
            check(repo.page(seller,true,null,BrowseSort.PRICE_DESC,20,2).page()==1, "page clamp");
            check(repo.page(seller,false,null,BrowseSort.NEWEST,0,21).totalCount()==0, "exclude closed listings");
            check(repo.createListing(offer,"fourth",1)==4 && repo.countActiveForOwner(seller)==1, "active owner count");
            check(repo.page(null,false,"emerald",BrowseSort.PRICE_ASC,0,21).items().isEmpty(), "currency filter");
            try (var workers = Executors.newFixedThreadPool(8)) {
                var start = new CountDownLatch(1);
                List<Future<AuctionRepository.ClaimTicket>> attempts = new ArrayList<>();
                for (int i=0;i<16;i++) attempts.add(workers.submit(() -> {
                    start.await();
                    return repo.reserveClaim(3, seller);
                }));
                start.countDown();
                List<AuctionRepository.ClaimTicket> winners = new ArrayList<>();
                for (var result : attempts) {
                    var held = result.get();
                    if (held != null) winners.add(held);
                }
                check(winners.size()==1, "16 parallel claim requests produce one ticket");
                var held = winners.getFirst();
                check("second".equals(held.row().blob()), "claim returns original stored item");
                sql.execute("UPDATE deliveries SET claimed_at=1 WHERE id=3");
                check(repo.cleanupClaimedDeliveriesOlderThan(100)==0 && repo.unresolvedClaims()==1,
                        "maintenance cannot erase unresolved claim");
                check(repo.settleClaim(held, false), "recover interrupted item claim");
            }
            sql.execute("CREATE TRIGGER fail_receipt BEFORE INSERT ON auction_receipts BEGIN SELECT RAISE(ABORT, 'receipt refused'); END");
            try { repo.reserveClaim(3,seller); throw new AssertionError("expected error"); }
            catch (AuctionDatabaseException e) {
                check(repo.countDeliveries(seller)==2 && repo.unresolvedClaims()==0, "rollback on failed claim receipt");
            }
            sql.execute("DROP TRIGGER fail_receipt");
            for (String fault : List.of("commit","close")) {
                var faulty = new DatabaseManager(new DatabaseProvider() {
                    public String type(){return "sqlite";}
                    public void initSchema(Connection c){}
                    public void close(){}
                    public Connection getConnection() throws SQLException {
                        Connection delegate = provider.getConnection();
                        return (Connection) java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),
                                new Class<?>[]{Connection.class}, (proxy,method,params) -> {
                                    try {
                                        Object result = method.invoke(delegate,params);
                                        if (method.getName().equals(fault)) throw new SQLException("injected " + fault);
                                        return result;
                                    } catch (java.lang.reflect.InvocationTargetException ex) { throw ex.getCause(); }
                                });
                    }
                });
                check(faulty.recorded("TEST",seller,c -> 88L)==88L, "successful transaction survives lost " + fault + " acknowledgement");
            }
            check(repo.page(seller,true,null,BrowseSort.OLDEST,0,2).items().getFirst().data().id()==1,
                    "oldest first with stable ID tie-break");
            sql.executeUpdate("INSERT INTO listings(owner_uuid,owner_name,item_blob,currency_id,price,created_at,expires_at,status,buyer_uuid)"
                    + " SELECT owner_uuid,owner_name,item_blob,'emerald',8,created_at,expires_at,status,buyer_uuid FROM listings WHERE id=1");
            check(repo.tradeTotals(seller).equals(List.of(new AuctionRepository.TradeTotal("diamond",1,64,0,0),
                    new AuctionRepository.TradeTotal("emerald",1,8,0,0))), "no mixing mineral balances");
            Path copy=dir.resolve("backup.db");
            try (var backup=provider.getConnection(); var ps=backup.prepareStatement("VACUUM INTO ?")) {
                ps.setString(1,copy.toString());
                ps.execute();
            }
            try (var snapshot=DriverManager.getConnection("jdbc:sqlite:"+copy);
                 var st=snapshot.createStatement(); var rs=st.executeQuery("SELECT COUNT(*) FROM deliveries")) {
                check(rs.next() && rs.getInt(1)==4, "WAL snapshot contains committed rows");
            }
        }
        try (var files=Files.list(dir)) {
            for (var path : files.toList()) Files.delete(path);
        }
        Files.delete(dir);
        System.out.println("PASS " + checks + " checks");
    }
}
