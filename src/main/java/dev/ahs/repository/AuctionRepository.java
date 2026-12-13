package dev.ahs.repository;

import dev.ahs.AuctionHousePlugin;
import dev.ahs.database.DatabaseManager;
import dev.ahs.model.*;
import dev.ahs.util.ItemSerializer;
import org.bukkit.inventory.ItemStack;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class AuctionRepository {
    private final AuctionHousePlugin plugin;
    private final DatabaseManager db;

    public AuctionRepository(AuctionHousePlugin plugin, DatabaseManager db) {
        this.plugin = plugin;
        this.db = db;
    }

    public long createListing(Listing listing, String blob, int limit) {
        if (listing.price() <= 0 || listing.status() != ListingStatus.ACTIVE || blob == null || blob.isBlank()
                || listing.expiresAt() <= listing.createdAt()) throw new IllegalArgumentException("Invalid listing");
        return db.recorded("LIST", listing.ownerUuid(), c -> {
            if (limit > 0) {
                try (PreparedStatement count = c.prepareStatement(
                        "SELECT COUNT(*) FROM listings WHERE owner_uuid=? AND status='ACTIVE' AND expires_at>?")) {
                    count.setString(1, listing.ownerUuid().toString());
                    count.setLong(2, listing.createdAt());
                    try (ResultSet rs = count.executeQuery()) {
                        if (rs.next() && rs.getInt(1) >= limit) return 0L;
                    }
                }
            }
            try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO listings(owner_uuid, owner_name, item_blob, currency_id, price, created_at, expires_at, status, buyer_uuid, sold_at)
                VALUES(?,?,?,?,?,?,?,?,?,?)
            """, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, listing.ownerUuid().toString());
                ps.setString(2, listing.ownerName());
                ps.setString(3, blob);
                ps.setString(4, listing.currencyId());
                ps.setInt(5, listing.price());
                ps.setLong(6, listing.createdAt());
                ps.setLong(7, listing.expiresAt());
                ps.setString(8, listing.status().name());
                ps.setString(9, listing.buyerUuid() == null ? null : listing.buyerUuid().toString());
                ps.setObject(10, null);
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) {
                    if (rs.next()) return rs.getLong(1);
                }
                throw new SQLException("Missing generated id");
            }
        });
    }

    public record TradeTotal(String currency, long sold, long earned, long bought, long spent) {}

    /** Never sum mineral units across unrelated currencies. */
    public List<TradeTotal> tradeTotals(UUID player) {
        return db.withConnection(c -> {
            try (var ps = c.prepareStatement("""
                    SELECT currency_id,
                        SUM(CASE WHEN owner_uuid=? THEN 1 ELSE 0 END),
                        SUM(CASE WHEN owner_uuid=? THEN price ELSE 0 END),
                        SUM(CASE WHEN buyer_uuid=? THEN 1 ELSE 0 END),
                        SUM(CASE WHEN buyer_uuid=? THEN price ELSE 0 END)
                    FROM listings WHERE status='SOLD' AND (owner_uuid=? OR buyer_uuid=?)
                    GROUP BY currency_id ORDER BY currency_id
                    """)) {
                for (int i=1;i<=6;i++) ps.setString(i, player.toString());
                List<TradeTotal> result = new ArrayList<>();
                try (var rs=ps.executeQuery()) {
                    while (rs.next()) result.add(new TradeTotal(rs.getString(1), rs.getLong(2),
                            rs.getLong(3), rs.getLong(4), rs.getLong(5)));
                }
                return List.copyOf(result);
            }
        });
    }

    public int countActiveForOwner(UUID owner) {
        return db.withConnection(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT COUNT(*) FROM listings WHERE owner_uuid=? AND status='ACTIVE' AND expires_at>?")) {
                ps.setString(1, owner.toString());
                ps.setLong(2, System.currentTimeMillis());
                try (ResultSet rs = ps.executeQuery()) { return rs.next() ? rs.getInt(1) : 0; }
            }
        });
    }

    public record ListingRow(Listing data, String blob) {
        public Listing decode() {
            return new Listing(data.id(), data.ownerUuid(), data.ownerName(), ItemSerializer.deserialize(blob),
                    data.currencyId(), data.price(), data.createdAt(), data.expiresAt(), data.status(), data.buyerUuid());
        }
    }

    public PageResult<ListingRow> page(UUID owner, boolean history, String currency, BrowseSort sort, int requested, int size) {
        return db.withConnection(c -> {
            String where = " WHERE 1=1";
            List<Object> args = new ArrayList<>();
            if (!history) {
                where += " AND status='ACTIVE' AND expires_at>?";
                args.add(System.currentTimeMillis());
            }
            if (owner != null) {
                where += " AND owner_uuid=?";
                args.add(owner.toString());
            }
            if (currency != null) {
                where += " AND currency_id=?";
                args.add(currency);
            }
            int total;
            try (PreparedStatement count = c.prepareStatement("SELECT COUNT(*) FROM listings" + where)) {
                for (int i=0; i<args.size(); i++) count.setObject(i+1, args.get(i));
                try (ResultSet rs = count.executeQuery()) { total = rs.next() ? rs.getInt(1) : 0; }
            }
            int pages = Math.max(1, (int)Math.ceil(total / (double)size));
            int index = Math.clamp(requested, 0, pages-1);
            List<ListingRow> rows = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT * FROM listings" + where
                    + " ORDER BY " + sort.sql() + " LIMIT ? OFFSET ?")) {
                args.add(size);
                args.add(index * size);
                for (int i=0; i<args.size(); i++) ps.setObject(i+1, args.get(i));
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) rows.add(new ListingRow(mapListing(rs, null), rs.getString("item_blob")));
                }
            }
            return new PageResult<>(rows, index, pages, total);
        });
    }

    public int countActive() {
        return db.withConnection(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM listings WHERE status='ACTIVE' AND expires_at>?")) {
                ps.setLong(1, System.currentTimeMillis());
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getInt(1) : 0;
                }
            }
        });
    }

    public List<Listing> getExpiredActive(long now) {
        return db.withConnection(c -> {
            List<Listing> list = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT id,owner_uuid,owner_name,currency_id,price,created_at,expires_at,status,buyer_uuid FROM listings WHERE status='ACTIVE' AND expires_at <= ? ORDER BY expires_at LIMIT 500")) {
                ps.setLong(1, now);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) list.add(mapListing(rs, null));
                }
            }
            return list;
        });
    }

    public boolean purchase(Listing offer, UUID buyer, long now) {
        return db.recorded("BUY", buyer, c -> {
            try (PreparedStatement ps = c.prepareStatement("""
                    UPDATE listings SET status='SOLD', buyer_uuid=?, sold_at=?
                    WHERE id=? AND status='ACTIVE' AND expires_at>? AND owner_uuid=?
                    AND owner_uuid<>? AND price=? AND price>0 AND currency_id=?
                    """)) {
                ps.setString(1, buyer.toString());
                ps.setLong(2, now);
                ps.setLong(3, offer.id());
                ps.setLong(4, now);
                ps.setString(5, offer.ownerUuid().toString());
                ps.setString(6, buyer.toString());
                ps.setInt(7, offer.price());
                ps.setString(8, offer.currencyId());
                if (ps.executeUpdate() != 1) return 0L;
            }
            deliver(c, offer.id(), buyer, "BUY", now);
            deliver(c, offer.id(), offer.ownerUuid(), "SALE", now);
            return offer.id();
        }) > 0;
    }

    public boolean returnListing(long id, UUID owner, boolean expired, long now) {
        return db.transaction(c -> {
            String sql = "UPDATE listings SET status=? WHERE id=? AND owner_uuid=? AND status='ACTIVE'"
                    + (expired ? " AND expires_at<=?" : "");
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setString(1, expired ? "EXPIRED" : "CANCELLED");
                ps.setLong(2, id);
                ps.setString(3, owner.toString());
                if (expired) ps.setLong(4, now);
                if (ps.executeUpdate() != 1) return false;
            }
            deliver(c, id, owner, expired ? "EXPIRED" : "CANCEL", now);
            return true;
        });
    }

    // Copy the committed listing bytes, never an item decorated for preview.
    private static void deliver(Connection c, long id, UUID recipient, String reason, long now) throws SQLException {
        String values = reason.equals("SALE") ? "'MONEY',NULL,currency_id,price" : "'ITEM',item_blob,NULL,NULL";
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO deliveries(owner_uuid,type,item_blob,currency_id,amount,source_listing_id,reason,created_at,claimed) "
                + "SELECT ?," + values + ",id,?,?,0 FROM listings WHERE id=?")) {
            ps.setString(1, recipient.toString());
            ps.setString(2, reason);
            ps.setLong(3, now);
            ps.setLong(4, id);
            if (ps.executeUpdate() != 1) throw new SQLException("Delivery insert failed for listing " + id);
        }
    }

    public record ClaimTicket(DeliveryRow row, UUID token) {}

    // Only a successful conditional update can produce a ticket. The GUI supplies an ID only.
    public ClaimTicket reserveClaim(long id, UUID owner) {
        UUID token = UUID.randomUUID();
        return db.transaction(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE deliveries SET claimed=1,claimed_at=? WHERE id=? AND owner_uuid=? AND claimed=0")) {
                ps.setLong(1, System.currentTimeMillis());
                ps.setLong(2, id);
                ps.setString(3, owner.toString());
                if (ps.executeUpdate() != 1) return null;
            }
            try (var ps = c.prepareStatement(
                    "INSERT INTO auction_receipts(token,operation,actor,entity_id,created_at) VALUES(?,'CLAIM',?,?,?)")) {
                ps.setString(1, token.toString());
                ps.setString(2, owner.toString());
                ps.setLong(3, id);
                ps.setLong(4, System.currentTimeMillis());
                if (ps.executeUpdate() != 1) throw new SQLException("Missing claim receipt");
            }
            try (var ps = c.prepareStatement("SELECT * FROM deliveries WHERE id=?")) {
                ps.setLong(1, id);
                try (var rs = ps.executeQuery()) {
                    if (!rs.next()) throw new SQLException("Missing delivery");
                    return new ClaimTicket(new DeliveryRow(mapDelivery(rs, null), rs.getString("item_blob")), token);
                }
            }
        });
    }

    public boolean settleClaim(ClaimTicket ticket, boolean delivered) {
        Delivery row = ticket.row().data();
        return db.transaction(c -> {
            try (var ps = c.prepareStatement(
                    "DELETE FROM auction_receipts WHERE token=? AND operation='CLAIM' AND actor=? AND entity_id=?")) {
                ps.setString(1, ticket.token().toString());
                ps.setString(2, row.ownerUuid().toString());
                ps.setLong(3, row.id());
                if (ps.executeUpdate() != 1) return false;
            }
            if (!delivered) {
                try (var ps = c.prepareStatement(
                        "UPDATE deliveries SET claimed=0,claimed_at=NULL WHERE id=? AND owner_uuid=? AND claimed=1")) {
                    ps.setLong(1, row.id());
                    ps.setString(2, row.ownerUuid().toString());
                    if (ps.executeUpdate() != 1) throw new SQLException("Cannot restore delivery " + row.id());
                }
            }
            return true;
        });
    }

    public int unresolvedClaims() {
        return db.withConnection(c -> {
            try (var st = c.createStatement();
                 var rs = st.executeQuery("SELECT COUNT(*) FROM auction_receipts WHERE operation='CLAIM'")) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        });
    }

    public long createDelivery(Delivery delivery, String blob) {
        return db.transaction(c -> {
            try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO deliveries(owner_uuid, type, item_blob, currency_id, amount, source_listing_id, reason, created_at, claimed, claimed_at)
                VALUES(?,?,?,?,?,?,?,?,0,NULL)
            """, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, delivery.ownerUuid().toString());
                ps.setString(2, delivery.type().name());
                ps.setString(3, blob);
                ps.setString(4, delivery.currencyId());
                if (delivery.amount() <= 0) ps.setObject(5, null); else ps.setInt(5, delivery.amount());
                ps.setLong(6, delivery.sourceListingId());
                ps.setString(7, delivery.reason());
                ps.setLong(8, delivery.createdAt());
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) {
                    if (rs.next()) return rs.getLong(1);
                }
                throw new SQLException("Missing generated id");
            }
        });
    }

    public record DeliveryRow(Delivery data, String blob) {
        public Delivery decode() {
            return new Delivery(data.id(), data.ownerUuid(), data.type(), ItemSerializer.deserialize(blob),
                    data.currencyId(), data.amount(), data.sourceListingId(), data.reason(), data.createdAt(), data.claimed());
        }
    }

    public List<DeliveryRow> getPlayerDeliveries(UUID owner) {
        return db.withConnection(c -> {
            List<DeliveryRow> list = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT * FROM deliveries WHERE owner_uuid=? AND claimed=0 ORDER BY created_at DESC,id DESC")) {
                ps.setString(1, owner.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) list.add(new DeliveryRow(mapDelivery(rs, null), rs.getString("item_blob")));
                }
            }
            return list;
        });
    }

    public int countDeliveries(UUID owner) {
        return db.withConnection(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM deliveries WHERE owner_uuid=? AND claimed=0")) {
                ps.setString(1, owner.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getInt(1) : 0;
                }
            }
        });
    }

    public int countDeliveriesTotal() {
        return db.withConnection(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM deliveries")) {
                try (ResultSet rs = ps.executeQuery()) { return rs.next() ? rs.getInt(1) : 0; }
            }
        });
    }

    public int countActiveListingsTotal() {
        return countActive();
    }

    public int cleanupClaimedDeliveriesOlderThan(long olderThanMillis) {
        return db.transaction(c -> {
            try (var prune = c.prepareStatement("DELETE FROM auction_receipts WHERE operation<>'CLAIM' AND created_at<?")) {
                prune.setLong(1, olderThanMillis);
                prune.executeUpdate();
            }
            try (PreparedStatement ps = c.prepareStatement("""
                    DELETE FROM deliveries WHERE claimed=1 AND claimed_at IS NOT NULL AND claimed_at < ?
                    AND NOT EXISTS (SELECT 1 FROM auction_receipts r WHERE r.operation='CLAIM' AND r.entity_id=deliveries.id)
                    """)) {
                ps.setLong(1, olderThanMillis);
                return ps.executeUpdate();
            }
        });
    }

    private Listing mapListing(ResultSet rs, ItemStack item) throws SQLException {
        return new Listing(
                rs.getLong("id"),
                UUID.fromString(rs.getString("owner_uuid")),
                rs.getString("owner_name"),
                item,
                rs.getString("currency_id"),
                rs.getInt("price"),
                rs.getLong("created_at"),
                rs.getLong("expires_at"),
                ListingStatus.valueOf(rs.getString("status")),
                rs.getString("buyer_uuid") == null ? null : UUID.fromString(rs.getString("buyer_uuid"))
        );
    }

    private Delivery mapDelivery(ResultSet rs, ItemStack item) throws SQLException {
        return new Delivery(
                rs.getLong("id"),
                UUID.fromString(rs.getString("owner_uuid")),
                DeliveryType.valueOf(rs.getString("type")),
                item,
                rs.getString("currency_id"),
                rs.getObject("amount") == null ? 0 : rs.getInt("amount"),
                rs.getLong("source_listing_id"),
                rs.getString("reason"),
                rs.getLong("created_at"),
                rs.getInt("claimed") == 1
        );
    }
}
