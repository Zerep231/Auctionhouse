package dev.ahs.util;

import dev.ahs.AuctionHousePlugin;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Append-only audit log.
 * Each line: [YYYY-MM-DD HH:mm:ss] [ACTION] player — details
 *
 * Supported actions: SELL, BUY, CLAIM, CANCEL, EXPIRE, ADMIN
 *
 * Log file: plugins/zauctionhouse/logs/auction-audit.log
 * A new file is never truncated; records accumulate forever (or until an admin
 * manually archives/deletes the file).
 *
 * Write errors are swallowed so audit failure never interrupts gameplay.
 */
public final class AuditLogger {

    private static final DateTimeFormatter FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final File logFile;
    private final AuctionHousePlugin plugin;

    public AuditLogger(AuctionHousePlugin plugin) {
        this.plugin = plugin;
        File logsDir = new File(plugin.getDataFolder(), "logs");
        logsDir.mkdirs();
        logFile = new File(logsDir, "auction-audit.log");
    }

    /**
     * @param action     One of SELL / BUY / CLAIM / CANCEL / EXPIRE / ADMIN
     * @param playerName Player name (or "SYSTEM" for server-side events)
     * @param details    Human-readable description of the event
     */
    public void log(String action, String playerName, String details) {
        String line = String.format("[%s] [%-6s] %-16s — %s%n",
                LocalDateTime.now().format(FMT), action, playerName, details);
        try (PrintWriter pw = new PrintWriter(new FileWriter(logFile, true))) {
            pw.print(line);
        } catch (IOException e) {
            // Audit failure must never crash the server.
            plugin.getLogger().warning("[AuditLogger] Could not write audit record: " + e.getMessage());
        }
    }
}
