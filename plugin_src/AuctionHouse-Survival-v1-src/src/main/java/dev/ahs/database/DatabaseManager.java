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
    public <T> T transaction(SqlFunction<Connection, T> fn) {
        try (Connection c = provider.getConnection()) {

            c.setAutoCommit(false);
            try {
                T result = fn.apply(c);
                c.commit();
                return result;
            } catch (Exception e) {
                try { c.rollback(); } catch (SQLException ignored) {}
                logger().severe("[zauctionhouse] Transaction rolled back: " + e.getMessage());
                if (plugin != null && plugin.getConfig().getBoolean("debug", false)) e.printStackTrace();
                throw new AuctionDatabaseException("Transaction failed: " + e.getMessage(), e);
            
            }
        } catch (AuctionDatabaseException e) {
            throw e;
        } catch (Exception e) {
            logger().severe("[zauctionhouse] Could not open connection for transaction: " + e.getMessage());
            throw new AuctionDatabaseException("Could not open connection: " + e.getMessage(), e);
        }
    }

    public String type() { return provider == null ? "unknown" : provider.type(); }

    public void close() { if (provider != null) provider.close(); }

    @FunctionalInterface
    public interface SqlFunction<T, R> {
        R apply(T t) throws Exception;
    }
}
