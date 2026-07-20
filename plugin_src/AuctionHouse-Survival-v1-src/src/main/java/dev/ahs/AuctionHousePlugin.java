package dev.ahs;

import dev.ahs.command.AHCommand;
import dev.ahs.command.ClaimCommand;
import dev.ahs.config.BlacklistManager;
import dev.ahs.config.ConfigManager;
import dev.ahs.config.CurrencyRegistry;
import dev.ahs.config.LanguageManager;
import dev.ahs.database.DatabaseManager;
import dev.ahs.gui.GuiListener;
import dev.ahs.gui.GuiManager;
import dev.ahs.listener.PlayerListener;
import dev.ahs.repository.AuctionRepository;
import dev.ahs.service.AdminService;
import dev.ahs.service.AuctionService;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Objects;

public final class AuctionHousePlugin extends JavaPlugin {
    private static AuctionHousePlugin instance;

    private ConfigManager configManager;
    private LanguageManager languageManager;
    private CurrencyRegistry currencyRegistry;
    private BlacklistManager blacklistManager;
    private DatabaseManager databaseManager;
    private AuctionRepository auctionRepository;
    private AuctionService auctionService;
    private AdminService adminService;
    private GuiManager guiManager;

    public static AuctionHousePlugin get() {
        return instance;
    }

    @Override
    public void onEnable() {
        instance = this;

        saveDefaultConfig();
        saveDefaultResource("gui.yml");
        saveDefaultResource("currencies.yml");
        saveDefaultResource("blacklist.yml");
        saveDefaultResource("lang/vi_VN.yml");
        saveDefaultResource("lang/en_US.yml");

        configManager = new ConfigManager(this);
        configManager.reload();

        languageManager = new LanguageManager(this);
        languageManager.reload();

        currencyRegistry = new CurrencyRegistry(this);
        currencyRegistry.reload();

        blacklistManager = new BlacklistManager(this);
        blacklistManager.reload();

        databaseManager = new DatabaseManager(this);
        databaseManager.connect();
        databaseManager.createSchema();

        auctionRepository = new AuctionRepository(this, databaseManager);
        auctionService = new AuctionService(this, auctionRepository, currencyRegistry, blacklistManager, languageManager);
        adminService = new AdminService(this, databaseManager, auctionRepository, languageManager);
        guiManager = new GuiManager(this, auctionService, adminService, currencyRegistry, languageManager, configManager);

        registerCommands();
        getServer().getPluginManager().registerEvents(new GuiListener(guiManager), this);
        getServer().getPluginManager().registerEvents(new PlayerListener(guiManager), this);

        auctionService.startExpiryTask();
        getLogger().info("AuctionHouse Survival enabled.");
    }

    @Override
    public void onDisable() {
        if (guiManager != null) {
            guiManager.closeAll();
        }
        if (databaseManager != null) {
            databaseManager.close();
        }
        getLogger().info("AuctionHouse Survival disabled.");
    }

    private void registerCommands() {
        Objects.requireNonNull(getCommand("ah")).setExecutor(new AHCommand(guiManager, auctionService, adminService, configManager, languageManager));
        Objects.requireNonNull(getCommand("ah")).setTabCompleter(new AHCommand(guiManager, auctionService, adminService, configManager, languageManager));
        Objects.requireNonNull(getCommand("claim")).setExecutor(new ClaimCommand(guiManager, auctionService, languageManager));
        Objects.requireNonNull(getCommand("claim")).setTabCompleter(new ClaimCommand(guiManager, auctionService, languageManager));
    }

    private void saveDefaultResource(String path) {
        if (!getDataFolder().exists()) {
            getDataFolder().mkdirs();
        }
        if (!new java.io.File(getDataFolder(), path).exists()) {
            saveResource(path, false);
        }
    }

    public ConfigManager configManager() { return configManager; }
    public LanguageManager languageManager() { return languageManager; }
    public CurrencyRegistry currencyRegistry() { return currencyRegistry; }
    public BlacklistManager blacklistManager() { return blacklistManager; }
    public DatabaseManager databaseManager() { return databaseManager; }
    public AuctionRepository auctionRepository() { return auctionRepository; }
    public AuctionService auctionService() { return auctionService; }
    public AdminService adminService() { return adminService; }
    public GuiManager guiManager() { return guiManager; }
}
