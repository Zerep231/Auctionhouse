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

    public File backupSQLite() {
        if (!"sqlite".equalsIgnoreCase(db.type())) return null;
        File dataFolder = plugin.getDataFolder();
        File source = new File(dataFolder, plugin.getConfig().getConfigurationSection("database").getString("sqlite-file", "data.db"));
        File backupDir = new File(dataFolder, "backups");
        backupDir.mkdirs();
        File target = new File(backupDir, "auctionhouse-" + System.currentTimeMillis() + ".db");
        try {
            Files.copy(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            return target;
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    public CompletableFuture<Void> reloadAll() {
        return CompletableFuture.runAsync(() -> {
            plugin.configManager().reload();
            plugin.languageManager().reload();
            plugin.currencyRegistry().reload();
            plugin.blacklistManager().reload();
            // Fix #6 — flush cache on reload so stale data is not served.
            plugin.cache().invalidateAll();
        });
    }
}
