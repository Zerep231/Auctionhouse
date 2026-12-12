package dev.ahs.database;

import dev.ahs.AuctionHousePlugin;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * SQLite provider.
 *
 * Fix #3 — PRAGMAs applied on every new connection:
 *   • journal_mode=WAL   — concurrent readers don't block writers
 *   • synchronous=FULL — sync commits
 *   • foreign_keys=ON    — enforce FK constraints at the SQLite level
 *   • busy_timeout=5000  — wait up to 5 s before throwing SQLITE_BUSY,
 *                          replacing the need for a JVM-level global lock
 */
public final class SQLiteDatabaseProvider implements DatabaseProvider {
    private final File file;

    public SQLiteDatabaseProvider(AuctionHousePlugin plugin, String fileName) {
        this(new File(plugin.getDataFolder(), fileName));
    }

    SQLiteDatabaseProvider(File file) {
        this.file = file;
        if (file.getParentFile() != null) file.getParentFile().mkdirs();
    }

    @Override
    public Connection getConnection() throws SQLException {
        Connection c = DriverManager.getConnection("jdbc:sqlite:" + file.getAbsolutePath());
        try {
            applyPragmas(c);
            return c;
        } catch (SQLException e) {
            c.close();
            throw e;
        }
    }

    /** Apply performance & correctness PRAGMAs. Called for every new connection. */
    private void applyPragmas(Connection c) throws SQLException {
        try (Statement st = c.createStatement()) {
            st.execute("PRAGMA busy_timeout=5000");
            st.execute("PRAGMA journal_mode=WAL");
            st.execute("PRAGMA synchronous=FULL");
            st.execute("PRAGMA foreign_keys=ON");
            
        }
    }

    @Override
    public void initSchema(Connection c) throws SQLException {
        try (Statement st = c.createStatement()) {
            st.executeUpdate("""
                CREATE TABLE IF NOT EXISTS listings(
                  id INTEGER PRIMARY KEY AUTOINCREMENT,
                  owner_uuid TEXT NOT NULL,
                  owner_name TEXT NOT NULL,
                  item_blob TEXT NOT NULL,
                  currency_id TEXT NOT NULL,
                  price INTEGER NOT NULL,
                  created_at INTEGER NOT NULL,
                  expires_at INTEGER NOT NULL,
                  status TEXT NOT NULL,
                  buyer_uuid TEXT,
                  sold_at INTEGER
                )
            """);
            st.executeUpdate("CREATE INDEX IF NOT EXISTS idx_listings_status ON listings(status)");
            st.executeUpdate("CREATE INDEX IF NOT EXISTS idx_listings_owner  ON listings(owner_uuid)");
            st.executeUpdate("""
                CREATE TABLE IF NOT EXISTS deliveries(
                  id INTEGER PRIMARY KEY AUTOINCREMENT,
                  owner_uuid TEXT NOT NULL,
                  type TEXT NOT NULL,
                  item_blob TEXT,
                  currency_id TEXT,
                  amount INTEGER,
                  source_listing_id INTEGER,
                  reason TEXT,
                  created_at INTEGER NOT NULL,
                  claimed INTEGER NOT NULL DEFAULT 0,
                  claimed_at INTEGER
                )
            """);
            st.executeUpdate("CREATE INDEX IF NOT EXISTS idx_deliveries_owner   ON deliveries(owner_uuid)");
            st.executeUpdate("CREATE INDEX IF NOT EXISTS idx_active_expiry ON listings(status,expires_at)");
            st.executeUpdate("CREATE INDEX IF NOT EXISTS idx_mailbox ON deliveries(owner_uuid,claimed,created_at)");
            st.executeUpdate("CREATE INDEX IF NOT EXISTS idx_deliveries_claimed ON deliveries(claimed)");
            st.executeUpdate("""
                CREATE TABLE IF NOT EXISTS settings(
                  k TEXT PRIMARY KEY,
                  v TEXT
                )
            """);
        }
    }

    @Override public String type()  { return "sqlite"; }
    @Override public void   close() { /* SQLite file; nothing to close globally */ }
}
