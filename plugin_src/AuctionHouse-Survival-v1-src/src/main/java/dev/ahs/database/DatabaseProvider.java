package dev.ahs.database;

import java.sql.Connection;
import java.sql.SQLException;

public interface DatabaseProvider {
    Connection getConnection() throws SQLException;
    void initSchema(Connection connection) throws SQLException;
    String type();
    void close();
}
