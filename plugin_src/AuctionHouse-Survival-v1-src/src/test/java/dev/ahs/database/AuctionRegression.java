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
            try (var rs=sql.executeQuery("SELECT * FROM deliveries ORDER BY id")) {
                check(rs.next() && "original".equals(rs.getString("item_blob")), "exact item bytes");
                check(rs.next() && seller.toString().equals(rs.getString("owner_uuid")) && rs.getInt("amount")==64,
                        "exact proceeds");
            }
            check(!repo.claimDelivery(2, buyer), "claim owner");
            check(repo.claimDelivery(2, seller) && !repo.claimDelivery(2, seller), "no repeat claim");
            repo.restoreClaim(2, seller);
            check(repo.countDeliveries(seller)==1, "restore interrupted claim");
            check(repo.createListing(offer, "second", 1)==2 && repo.returnListing(2,seller,false,now)
                    && !repo.returnListing(2,seller,true,offer.expiresAt()), "cancel exactly once");
            check(repo.createListing(offer, "third", 1)==3 && repo.returnListing(3,seller,true,offer.expiresAt())
                    && !repo.returnListing(3,seller,false,now), "expiry exactly once");
            check(repo.page(seller,true,null,BrowseSort.PRICE_DESC,20,2).page()==1, "page clamp");
            check(repo.page(seller,false,null,BrowseSort.NEWEST,0,21).totalCount()==0, "exclude closed listings");
            check(repo.createListing(offer,"fourth",1)==4 && repo.countActiveForOwner(seller)==1, "active owner count");
            check(repo.page(null,false,"emerald",BrowseSort.PRICE_ASC,0,21).items().isEmpty(), "currency filter");
            Path copy=dir.resolve("backup.db");
            try (var ps=live.prepareStatement("VACUUM INTO ?")) {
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
