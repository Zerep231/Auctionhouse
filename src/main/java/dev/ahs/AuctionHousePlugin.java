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
import dev.ahs.util.AuctionCache;
import dev.ahs.util.AuditLogger;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

import dev.ahs.api.AuctionHouseApi;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.ServicePriority;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.function.IntSupplier;

public class AuctionHousePlugin extends JavaPlugin {
    private static AuctionHousePlugin instance;
    private Runnable unregisterPlaceholders;
    private ApiProvider api;

    private ConfigManager    configManager;
    private LanguageManager  languageManager;
    private CurrencyRegistry currencyRegistry;
    private BlacklistManager blacklistManager;
    private DatabaseManager  databaseManager;
    private AuctionRepository auctionRepository;
    private AuctionService   auctionService;
    private AdminService     adminService;
    private GuiManager       guiManager;
    private AuctionCache     cache;
    private AuditLogger      auditLogger;

    public static AuctionHousePlugin get() { return instance; }

    @Override
    public void onEnable() {
        instance = this;

        saveDefaultConfig();
        saveDefaultResource("gui.yml");
        saveDefaultResource("currencies.yml");
        saveDefaultResource("blacklist.yml");
        saveDefaultResource("lang/vi_VN.yml");
        saveDefaultResource("lang/en_US.yml");

        configManager    = new ConfigManager(this);    configManager.reload();
        languageManager  = new LanguageManager(this);  languageManager.reload();
        currencyRegistry = new CurrencyRegistry(this); currencyRegistry.reload();
        blacklistManager = new BlacklistManager(this); blacklistManager.reload();

        cache       = new AuctionCache();
        auditLogger = new AuditLogger(this);

        databaseManager = new DatabaseManager(this);
        databaseManager.connect();
        databaseManager.createSchema();

        auctionRepository = new AuctionRepository(this, databaseManager);
        auctionService    = new AuctionService(this, auctionRepository, currencyRegistry,
                                               blacklistManager, languageManager, cache, auditLogger);
        adminService      = new AdminService(this, databaseManager, auctionRepository, languageManager);
        guiManager        = new GuiManager(this, auctionService, adminService,
                                           currencyRegistry, languageManager, configManager);

        registerCommands();
        getServer().getPluginManager().registerEvents(new GuiListener(guiManager), this);
        getServer().getPluginManager().registerEvents(new PlayerListener(guiManager), this);

        // Fix #1 — task handle stored for cancellation.
        auctionService.startExpiryTask();
        if (getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            try {
                unregisterPlaceholders = dev.ahs.placeholder.AuctionPlaceholders.install(this);
            } catch (RuntimeException | LinkageError ex) {
                getLogger().warning("PlaceholderAPI integration unavailable: " + ex);
            }
        }
        api = new ApiProvider();
        getServer().getServicesManager().register(AuctionHouseApi.class, api, this, ServicePriority.Normal);
        getLogger().info("zauctionhouse enabled.");
    }

    @Override
    public void onDisable() {
        if (api != null) {
            api.stop();
            getServer().getServicesManager().unregister(AuctionHouseApi.class, api);
            api = null;
        }
        if (unregisterPlaceholders != null) {
            try {
                unregisterPlaceholders.run();
            } catch (RuntimeException | LinkageError ex) {
                getLogger().warning("PlaceholderAPI unregister failed: " + ex);
            }
            unregisterPlaceholders = null;
        }
        // Fix #1 — cancel the expiry scheduler before shutting down.
        if (auctionService != null) auctionService.stopExpiryTask();
        if (guiManager    != null) guiManager.closeAll();
        if (auctionService != null) auctionService.shutdown();
        if (databaseManager != null) databaseManager.close();
        instance = null;
        getLogger().info("zauctionhouse disabled.");
    }

    private final class ApiProvider implements AuctionHouseApi {
        private final ThreadPoolExecutor reads = new ThreadPoolExecutor(
                2, 2, 0L, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(128),
                Thread.ofPlatform().daemon().name("zauctionhouse-api-", 1).factory());
        private final Set<CompletableFuture<Integer>> pending = ConcurrentHashMap.newKeySet();

        private CompletionStage<Integer> query(IntSupplier select) {
            var answer = new CompletableFuture<Integer>();
            pending.add(answer);
            answer.whenComplete((value, error) -> pending.remove(answer));
            try {
                reads.execute(() -> {
                    if (answer.isDone()) return;
                    try {
                        answer.complete(select.getAsInt());
                    } catch (RuntimeException e) {
                        answer.completeExceptionally(e);
                    }
                });
            } catch (RejectedExecutionException e) {
                answer.completeExceptionally(e);
            }
            return answer.minimalCompletionStage();
        }

        void stop() {
            reads.shutdownNow();
            for (var request : pending) request.cancel(false);
        }

        @Override public CompletionStage<Integer> countActive() {
            return query(auctionRepository::countActive);
        }

        @Override public CompletionStage<Integer> countActive(UUID seller) {
            Objects.requireNonNull(seller, "seller");
            return query(() -> auctionRepository.countActiveForOwner(seller));
        }

        @Override public CompletionStage<Integer> countPending(UUID recipient) {
            Objects.requireNonNull(recipient, "recipient");
            return query(() -> auctionRepository.countDeliveries(recipient));
        }

        private boolean open(Player player, String node, Runnable request) {
            if (!Bukkit.isPrimaryThread()) throw new IllegalStateException("Open menus on the main thread");
            if (reads.isShutdown() || !isEnabled() || !player.isOnline()
                    || !player.hasPermission("auctionhouse.use")
                    || !player.hasPermission("auctionhouse." + node)) return false;
            request.run();
            return true;
        }

        @Override public boolean openBrowse(Player p) { return open(p, "use", () -> guiManager.openBrowse(p, 0)); }
        @Override public boolean openMine(Player p) { return open(p, "mine", () -> guiManager.openMine(p, 0)); }
        @Override public boolean openHistory(Player p) { return open(p, "mine", () -> guiManager.openHistory(p, 0)); }
        @Override public boolean openClaim(Player p) { return open(p, "claim", () -> guiManager.openClaim(p)); }
        @Override public boolean openSell(Player p) { return open(p, "sell", () -> guiManager.openSellPlace(p)); }
    }

    private void registerCommands() {
        AHCommand ah = new AHCommand(guiManager, auctionService, adminService, configManager, languageManager);
        Objects.requireNonNull(getCommand("ah")).setExecutor(ah);
        Objects.requireNonNull(getCommand("ah")).setTabCompleter(ah);
        ClaimCommand claim = new ClaimCommand(guiManager, auctionService, languageManager);
        Objects.requireNonNull(getCommand("claim")).setExecutor(claim);
        Objects.requireNonNull(getCommand("claim")).setTabCompleter(claim);
    }

    private void saveDefaultResource(String path) {
        if (!getDataFolder().exists()) getDataFolder().mkdirs();
        if (!new java.io.File(getDataFolder(), path).exists()) saveResource(path, false);
    }

    public ConfigManager    configManager()     { return configManager; }
    public LanguageManager  languageManager()   { return languageManager; }
    public CurrencyRegistry currencyRegistry()  { return currencyRegistry; }
    public BlacklistManager blacklistManager()  { return blacklistManager; }
    public DatabaseManager  databaseManager()   { return databaseManager; }
    public AuctionRepository auctionRepository(){ return auctionRepository; }
    public AuctionService   auctionService()    { return auctionService; }
    public AdminService     adminService()      { return adminService; }
    public GuiManager       guiManager()        { return guiManager; }
    public AuctionCache     cache()             { return cache; }
    public AuditLogger      auditLogger()       { return auditLogger; }
}
