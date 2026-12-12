package dev.ahs.service;

import dev.ahs.AuctionHousePlugin;
import dev.ahs.database.DatabaseManager;
import dev.ahs.model.PageResult;
import dev.ahs.repository.AuctionRepository;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

public final class AdminService {
    private final AuctionHousePlugin plugin;
    private final DatabaseManager db;
    private final AuctionRepository repository;
    private final dev.ahs.config.LanguageManager lang;
    private volatile boolean debug;

    public AdminService(AuctionHousePlugin plugin, DatabaseManager db, AuctionRepository repository, dev.ahs.config.LanguageManager lang) {
        this.plugin = plugin;
        this.db = db;
        this.repository = repository;
        this.lang = lang;
    }

    public boolean debug() { return debug; }

    public void toggleDebug() { debug = !debug; }

    public record Stats(int activeListings, int deliveries, String dbType) {}

    public Stats stats() {
        return new Stats(repository.countActiveListingsTotal(), repository.countDeliveriesTotal(), db.type());
    }

    public int cleanup() {
        long olderThan = System.currentTimeMillis() - (1000L * 60 * 60 * 24 * 7);
        return repository.cleanupClaimedDeliveriesOlderThan(olderThan);
    }

    public void backupAsync(org.bukkit.entity.Player player) {
        org.bukkit.Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            boolean ok;
            try { ok = backupSQLite() != null; }
            catch (RuntimeException ex) { plugin.getLogger().warning(ex.toString()); ok = false; }
            String key = ok ? "backup-complete" : "backup-failed";
            org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) player.sendMessage(lang.compMsg(key, null));
            });
        });
    }

    public File backupSQLite() {
        if (!"sqlite".equalsIgnoreCase(db.type())) return null;
        File dataFolder = plugin.getDataFolder();
        File backupDir = new File(dataFolder, "backups");
        backupDir.mkdirs();
        File target = new File(backupDir, "auctionhouse-" + java.util.UUID.randomUUID() + ".db");
        return db.withConnection(c -> {
            try (var ps = c.prepareStatement("VACUUM INTO ?")) {
                ps.setString(1, target.getAbsolutePath());
                ps.execute();
            }
            return target;
        });
    }

    public CompletableFuture<Void> reloadAll() {
        CompletableFuture<Void> result = new CompletableFuture<>();
        org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> {
            try {
                plugin.currencyRegistry().reload();
                plugin.configManager().reload();
                plugin.languageManager().reload();
                plugin.blacklistManager().reload();
                plugin.cache().invalidateAll();
                result.complete(null);
            } catch (RuntimeException ex) {
                plugin.getLogger().severe("Reload failed: " + ex);
                result.completeExceptionally(ex);
            }
        });
        return result;
    }
}
