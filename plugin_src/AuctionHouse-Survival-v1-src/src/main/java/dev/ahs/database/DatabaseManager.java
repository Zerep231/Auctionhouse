package dev.ahs.database;

import dev.ahs.AuctionHousePlugin;
import org.bukkit.configuration.ConfigurationSection;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.Callable;

public final class DatabaseManager {
    private final AuctionHousePlugin plugin;
    private DatabaseProvider provider;
    private final Object txLock = new Object();

    public DatabaseManager(AuctionHousePlugin plugin) {
        this.plugin = plugin;
    }

    public void connect() {
        ConfigurationSection db = plugin.getConfig().getConfigurationSection("database");
        if (db == null) throw new IllegalStateException("Missing database section");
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

    public <T> T withConnection(SqlFunction<Connection, T> fn) {
        try (Connection c = provider.getConnection()) {
            return fn.apply(c);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    public <T> T transaction(SqlFunction<Connection, T> fn) {
        synchronized (txLock) {
            try (Connection c = provider.getConnection()) {
                boolean old = c.getAutoCommit();
                c.setAutoCommit(false);
                try {
                    T result = fn.apply(c);
                    c.commit();
                    return result;
                } catch (Exception e) {
                    try { c.rollback(); } catch (SQLException ignored) {}
                    throw new RuntimeException(e);
                } finally {
                    c.setAutoCommit(old);
                }
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }
    }

    public String type() {
        return provider == null ? "unknown" : provider.type();
    }

    public void close() {
        if (provider != null) provider.close();
    }

    @FunctionalInterface
    public interface SqlFunction<T, R> {
        R apply(T t) throws Exception;
    }
}
