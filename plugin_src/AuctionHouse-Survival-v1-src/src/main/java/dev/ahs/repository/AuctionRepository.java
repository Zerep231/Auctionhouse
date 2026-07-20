package dev.ahs.repository;

import dev.ahs.AuctionHousePlugin;
import dev.ahs.database.DatabaseManager;
import dev.ahs.model.*;
import dev.ahs.util.ItemSerializer;
import org.bukkit.inventory.ItemStack;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class AuctionRepository {
    private final AuctionHousePlugin plugin;
    private final DatabaseManager db;

    public AuctionRepository(AuctionHousePlugin plugin, DatabaseManager db) {
        this.plugin = plugin;
        this.db = db;
    }

    public long createListing(Listing listing) {
        return db.transaction(c -> {
            try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO listings(owner_uuid, owner_name, item_blob, currency_id, price, created_at, expires_at, status, buyer_uuid, sold_at)
                VALUES(?,?,?,?,?,?,?,?,?,?)
            """, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, listing.ownerUuid().toString());
                ps.setString(2, listing.ownerName());
                ps.setString(3, ItemSerializer.serialize(listing.item()));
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
                return -1L;
            }
        });
    }

    public Optional<Listing> findListing(long id) {
        return db.withConnection(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT * FROM listings WHERE id=?")) {
                ps.setLong(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) return Optional.of(mapListing(rs));
                }
            }
            return Optional.empty();
        });
    }

    public List<Listing> getActivePage(int page, int pageSize) {
        int offset = Math.max(0, page) * pageSize;
        return db.withConnection(c -> {
            List<Listing> list = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("""
                SELECT * FROM listings WHERE status='ACTIVE' ORDER BY created_at DESC LIMIT ? OFFSET ?
            """)) {
                ps.setInt(1, pageSize);
                ps.setInt(2, offset);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) list.add(mapListing(rs));
                }
            }
            return list;
        });
    }

    public int countActive() {
        return db.withConnection(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM listings WHERE status='ACTIVE'")) {
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getInt(1) : 0;
                }
            }
        });
    }

    public List<Listing> getPlayerListings(UUID owner, int page, int pageSize) {
        int offset = Math.max(0, page) * pageSize;
        return db.withConnection(c -> {
            List<Listing> list = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("""
                SELECT * FROM listings WHERE owner_uuid=? ORDER BY created_at DESC LIMIT ? OFFSET ?
            """)) {
                ps.setString(1, owner.toString());
                ps.setInt(2, pageSize);
                ps.setInt(3, offset);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) list.add(mapListing(rs));
                }
            }
            return list;
        });
    }

    public int countPlayerListings(UUID owner) {
        return db.withConnection(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM listings WHERE owner_uuid=?")) {
                ps.setString(1, owner.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getInt(1) : 0;
                }
            }
        });
    }

    public List<Listing> getExpiredActive(long now) {
        return db.withConnection(c -> {
            List<Listing> list = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT * FROM listings WHERE status='ACTIVE' AND expires_at <= ?")) {
                ps.setLong(1, now);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) list.add(mapListing(rs));
                }
            }
            return list;
        });
    }

    public boolean markSold(long id, UUID buyer, long soldAt) {
        return db.transaction(c -> {
            try (PreparedStatement lock = c.prepareStatement("SELECT status FROM listings WHERE id=?")) {
                lock.setLong(1, id);
                try (ResultSet rs = lock.executeQuery()) {
                    if (!rs.next() || !"ACTIVE".equalsIgnoreCase(rs.getString(1))) return false;
                }
            }
            try (PreparedStatement ps = c.prepareStatement("UPDATE listings SET status='SOLD', buyer_uuid=?, sold_at=? WHERE id=? AND status='ACTIVE'")) {
                ps.setString(1, buyer.toString());
                ps.setLong(2, soldAt);
                ps.setLong(3, id);
                return ps.executeUpdate() > 0;
            }
        });
    }

    public boolean markCancelled(long id) {
        return db.transaction(c -> {
            try (PreparedStatement ps = c.prepareStatement("UPDATE listings SET status='CANCELLED' WHERE id=? AND status='ACTIVE'")) {
                ps.setLong(1, id);
                return ps.executeUpdate() > 0;
            }
        });
    }

    public boolean markExpired(long id) {
        return db.transaction(c -> {
            try (PreparedStatement ps = c.prepareStatement("UPDATE listings SET status='EXPIRED' WHERE id=? AND status='ACTIVE'")) {
                ps.setLong(1, id);
                return ps.executeUpdate() > 0;
            }
        });
    }

    public long createDelivery(Delivery delivery) {
        return db.transaction(c -> {
            try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO deliveries(owner_uuid, type, item_blob, currency_id, amount, source_listing_id, reason, created_at, claimed, claimed_at)
                VALUES(?,?,?,?,?,?,?,?,0,NULL)
            """, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, delivery.ownerUuid().toString());
                ps.setString(2, delivery.type().name());
                ps.setString(3, delivery.item() == null ? null : ItemSerializer.serialize(delivery.item()));
                ps.setString(4, delivery.currencyId());
                if (delivery.amount() <= 0) ps.setObject(5, null); else ps.setInt(5, delivery.amount());
                ps.setLong(6, delivery.sourceListingId());
                ps.setString(7, delivery.reason());
                ps.setLong(8, delivery.createdAt());
                ps.executeUpdate();
                try (ResultSet rs = ps.getGeneratedKeys()) {
                    if (rs.next()) return rs.getLong(1);
                }
                return -1L;
            }
        });
    }

    public List<Delivery> getPlayerDeliveries(UUID owner) {
        return db.withConnection(c -> {
            List<Delivery> list = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT * FROM deliveries WHERE owner_uuid=? AND claimed=0 ORDER BY created_at DESC")) {
                ps.setString(1, owner.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) list.add(mapDelivery(rs));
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

    public Optional<Delivery> findDelivery(long id) {
        return db.withConnection(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT * FROM deliveries WHERE id=?")) {
                ps.setLong(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) return Optional.of(mapDelivery(rs));
                }
            }
            return Optional.empty();
        });
    }

    public boolean claimDelivery(long id, UUID owner) {
        return db.transaction(c -> {
            try (PreparedStatement ps = c.prepareStatement("UPDATE deliveries SET claimed=1, claimed_at=? WHERE id=? AND owner_uuid=? AND claimed=0")) {
                ps.setLong(1, System.currentTimeMillis());
                ps.setLong(2, id);
                ps.setString(3, owner.toString());
                return ps.executeUpdate() > 0;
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
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM deliveries WHERE claimed=1 AND claimed_at IS NOT NULL AND claimed_at < ?")) {
                ps.setLong(1, olderThanMillis);
                return ps.executeUpdate();
            }
        });
    }

    private Listing mapListing(ResultSet rs) throws SQLException {
        return new Listing(
                rs.getLong("id"),
                UUID.fromString(rs.getString("owner_uuid")),
                rs.getString("owner_name"),
                ItemSerializer.deserialize(rs.getString("item_blob")),
                rs.getString("currency_id"),
                rs.getInt("price"),
                rs.getLong("created_at"),
                rs.getLong("expires_at"),
                ListingStatus.valueOf(rs.getString("status")),
                rs.getString("buyer_uuid") == null ? null : UUID.fromString(rs.getString("buyer_uuid"))
        );
    }

    private Delivery mapDelivery(ResultSet rs) throws SQLException {
        return new Delivery(
                rs.getLong("id"),
                UUID.fromString(rs.getString("owner_uuid")),
                DeliveryType.valueOf(rs.getString("type")),
                rs.getString("item_blob") == null ? null : ItemSerializer.deserialize(rs.getString("item_blob")),
                rs.getString("currency_id"),
                rs.getObject("amount") == null ? 0 : rs.getInt("amount"),
                rs.getLong("source_listing_id"),
                rs.getString("reason"),
                rs.getLong("created_at"),
                rs.getInt("claimed") == 1
        );
    }
}
