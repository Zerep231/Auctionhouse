package dev.ahs.database;

import dev.ahs.AuctionHousePlugin;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

public final class MySQLDatabaseProvider implements DatabaseProvider {
    private final String url;
    private final String user;
    private final String pass;

    public MySQLDatabaseProvider(AuctionHousePlugin plugin, String host, int port, String database, String user, String pass, boolean ssl) {
        this.url = "jdbc:mysql://" + host + ":" + port + "/" + database + "?useSSL=" + ssl + "&allowPublicKeyRetrieval=true&serverTimezone=UTC&connectTimeout=4000&socketTimeout=8000";
        this.user = user;
        this.pass = pass;
    }

    @Override
    public Connection getConnection() throws SQLException {
        return DriverManager.getConnection(url, user, pass);
    }

    @Override
    public void initSchema(Connection c) throws SQLException {
        try (Statement st = c.createStatement()) {
            st.executeUpdate("""
                CREATE TABLE IF NOT EXISTS listings(
                  id BIGINT PRIMARY KEY AUTO_INCREMENT,
                  owner_uuid VARCHAR(36) NOT NULL,
                  owner_name VARCHAR(64) NOT NULL,
                  item_blob LONGTEXT NOT NULL,
                  currency_id VARCHAR(64) NOT NULL,
                  price INT NOT NULL,
                  created_at BIGINT NOT NULL,
                  expires_at BIGINT NOT NULL,
                  status VARCHAR(16) NOT NULL,
                  buyer_uuid VARCHAR(36) NULL,
                  sold_at BIGINT NULL,
                  INDEX idx_listings_status(status),
                  INDEX idx_listings_owner(owner_uuid)
                )
            """);
            st.executeUpdate("""
                CREATE TABLE IF NOT EXISTS deliveries(
                  id BIGINT PRIMARY KEY AUTO_INCREMENT,
                  owner_uuid VARCHAR(36) NOT NULL,
                  type VARCHAR(16) NOT NULL,
                  item_blob LONGTEXT NULL,
                  currency_id VARCHAR(64) NULL,
                  amount INT NULL,
                  source_listing_id BIGINT NULL,
                  reason VARCHAR(128) NULL,
                  created_at BIGINT NOT NULL,
                  claimed TINYINT(1) NOT NULL DEFAULT 0,
                  claimed_at BIGINT NULL,
                  INDEX idx_deliveries_owner(owner_uuid),
                  INDEX idx_deliveries_claimed(claimed)
                )
            """);
            st.executeUpdate("""
                CREATE TABLE IF NOT EXISTS settings(
                  k VARCHAR(64) PRIMARY KEY,
                  v TEXT NULL
                )
            """);
        }
    }

    @Override public String type() { return "mysql"; }
    @Override public void close() {}
}
