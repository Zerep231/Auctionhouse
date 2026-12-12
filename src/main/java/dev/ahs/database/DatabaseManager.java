package dev.ahs.database;

import dev.ahs.AuctionHousePlugin;
import org.bukkit.configuration.ConfigurationSection;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * Thin wrapper that selects the right DatabaseProvider and exposes
 * withConnection / transaction helpers.
 *
 * Fix #2 — exceptions are now logged with the root cause before being
 *           re-thrown as AuctionDatabaseException so callers can catch them
 *           specifically and the console shows a useful message.
 *
 * Fix #4 — global synchronized(txLock) removed.
 *           • SQLite: WAL mode (set in SQLiteDatabaseProvider) allows
 *             concurrent readers; writers are serialised by SQLite itself via
 *             busy_timeout, so a JVM-level lock is redundant and harmful.
 *           • MySQL: each JDBC connection has its own transaction scope;
 *             a JVM lock would serialise all concurrent players unnecessarily.
 */
public final class DatabaseManager {
    private final AuctionHousePlugin plugin;
    private DatabaseProvider provider;

    public DatabaseManager(AuctionHousePlugin plugin) {
        this.plugin = plugin;
    }

    DatabaseManager(DatabaseProvider provider) {
        this.plugin = null;
        this.provider = provider;
    }

    private java.util.logging.Logger logger() {
        return plugin == null ? java.util.logging.Logger.getLogger("AuctionTest") : plugin.getLogger();
    }

    public void connect() {
        ConfigurationSection db = plugin.getConfig().getConfigurationSection("database");
        if (db == null) throw new IllegalStateException("Missing [database] section in config.yml");
        String type = db.getString("type", "sqlite");
        if ("mysql".equalsIgnoreCase(type)) {
            ConfigurationSection mysql = db.getConfigurationSection("mysql");
            provider = new MySQLDatabaseProvider(
                    plugin,
                    mysql.getString("host", "localhost"),
                    mysql.getInt("port", 3306),
                    mysql.getString("database", "auctionhouse"),
                    mysql.getString("username", "root"),
                    mysql.getString("password", ""),
                    mysql.getBoolean("use-ssl", false)
            );
        } else {
            provider = new SQLiteDatabaseProvider(plugin, db.getString("sqlite-file", "data.db"));
        }
    }

    public void createSchema() {
        withConnection(c -> {
            provider.initSchema(c);
            try (var st = c.createStatement()) {
                st.executeUpdate("""
                        CREATE TABLE IF NOT EXISTS auction_receipts(
                          token VARCHAR(36) PRIMARY KEY, operation VARCHAR(16) NOT NULL,
                          actor VARCHAR(36) NOT NULL, entity_id BIGINT NOT NULL, created_at BIGINT NOT NULL)
                        """);
            }
            return null;
        });
    }

    /**
     * Acquire a connection, run {@code fn}, close the connection.
     * Throws {@link AuctionDatabaseException} on failure (logged first).
     */
    public <T> T withConnection(SqlFunction<Connection, T> fn) {
        try (Connection c = provider.getConnection()) {
            return fn.apply(c);
        } catch (AuctionDatabaseException e) {
            throw e; // already logged by inner call
        } catch (Exception e) {
            logger().severe("[zauctionhouse] Database error: " + e.getMessage());
            if (plugin != null && plugin.getConfig().getBoolean("debug", false)) e.printStackTrace();
            throw new AuctionDatabaseException("Database operation failed: " + e.getMessage(), e);
        }
    }

    /**
     * Acquire a connection, disable autoCommit, run {@code fn}, commit.
     * Rolls back and throws {@link AuctionDatabaseException} on failure.
     * No global JVM lock — see class-level Javadoc.
     */
    public static final class UncertainCommit extends RuntimeException {
        public UncertainCommit(Throwable cause) { super("Commit acknowledgement lost", cause); }
    }

    public <T> T transaction(SqlFunction<Connection, T> fn) {
        Connection c;
        try { c = provider.getConnection(); }
        catch (SQLException e) { throw new AuctionDatabaseException("Unable to connect", e); }
        try {
            c.setAutoCommit(false);
            T result = fn.apply(c);
            try { c.commit(); }
            catch (Exception ex) {
                // A disconnected driver may have sent COMMIT before losing the reply.
                throw new UncertainCommit(ex);
            }
            return result;
        } catch (UncertainCommit e) {
            throw e;
        } catch (Exception e) {
            try { c.rollback(); } catch (SQLException rollback) { e.addSuppressed(rollback); }
            throw new AuctionDatabaseException("Transaction aborted: " + e.getMessage(), e);
        } finally {
            // A close error must never turn a committed sale into a refund.
            try { c.close(); }
            catch (Exception e) { logger().warning("JDBC close failed: " + e); }
        }
    }

    public long recorded(String operation, java.util.UUID actor, SqlFunction<Connection, Long> fn) {
        String token = java.util.UUID.randomUUID().toString();
        try {
            return transaction(c -> {
                long id = fn.apply(c);
                if (id > 0) {
                    try (var ps = c.prepareStatement(
                            "INSERT INTO auction_receipts(token,operation,actor,entity_id,created_at) VALUES(?,?,?,?,?)")) {
                        ps.setString(1, token);
                        ps.setString(2, operation);
                        ps.setString(3, actor.toString());
                        ps.setLong(4, id);
                        ps.setLong(5, System.currentTimeMillis());
                        if (ps.executeUpdate() != 1) throw new SQLException("Receipt missing");
                    }
                }
                return id;
            });
        } catch (UncertainCommit uncertain) {
            try {
                Long id = withConnection(c -> {
                    try (var ps = c.prepareStatement("SELECT entity_id FROM auction_receipts WHERE token=?")) {
                        ps.setString(1, token);
                        try (var rs = ps.executeQuery()) { return rs.next() ? rs.getLong(1) : null; }
                    }
                });
                if (id != null) return id;
            } catch (RuntimeException read) { uncertain.addSuppressed(read); }
            logger().severe("Manual review required: " + operation + " actor=" + actor + " token=" + token);
            throw uncertain;
        }
    }

    public String type() { return provider == null ? "unknown" : provider.type(); }

    public void close() { if (provider != null) provider.close(); }

    @FunctionalInterface
    public interface SqlFunction<T, R> {
        R apply(T t) throws Exception;
    }
}
