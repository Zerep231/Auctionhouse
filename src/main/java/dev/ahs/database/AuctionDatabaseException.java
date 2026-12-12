package dev.ahs.database;

/**
 * Thrown when a database operation fails.
 * Always wraps the original SQL/IO cause so callers can inspect it.
 */
public final class AuctionDatabaseException extends RuntimeException {
    public AuctionDatabaseException(String message, Throwable cause) {
        super(message, cause);
    }
}
