package dev.ahs.service;

import dev.ahs.AuctionHousePlugin;
import dev.ahs.config.BlacklistManager;
import dev.ahs.config.CurrencyDefinition;
import dev.ahs.config.CurrencyRegistry;
import dev.ahs.config.LanguageManager;
import dev.ahs.database.AuctionDatabaseException;
import dev.ahs.model.*;
import dev.ahs.event.*;
import dev.ahs.util.ItemSerializer;
import java.util.function.Supplier;
import dev.ahs.repository.AuctionRepository;
import dev.ahs.util.AuctionCache;
import dev.ahs.util.AuditLogger;
import dev.ahs.util.InventoryUtil;
import dev.ahs.util.TimeUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public final class AuctionService {
    private final AuctionHousePlugin plugin;
    private final AuctionRepository repository;
    private final CurrencyRegistry currencies;
    private final BlacklistManager blacklist;
    private final LanguageManager lang;
    private final AuctionCache cache;
    private final AuditLogger audit;

    private final Map<UUID, Long> lastSell = new ConcurrentHashMap<>();

    // Fix #1 — saved so we can cancel() it on disable/reload.
    private BukkitTask expiryTask;

    public AuctionService(AuctionHousePlugin plugin,
                          AuctionRepository repository,
                          CurrencyRegistry currencies,
                          BlacklistManager blacklist,
                          LanguageManager lang,
                          AuctionCache cache,
                          AuditLogger audit) {
        this.plugin     = plugin;
        this.repository = repository;
        this.currencies = currencies;
        this.blacklist  = blacklist;
        this.lang       = lang;
        this.cache      = cache;
        this.audit      = audit;
    }

    public int pageSize() { return Math.clamp(plugin.getConfig().getInt("page-size", 21), 1, 21); }

    // ── Expiry task ───────────────────────────────────────────────────────────

    /** Fix #1 — start and save the task handle. */
    public void startExpiryTask() {
        if (expiryTask != null && !expiryTask.isCancelled()) return; // guard double-start
        expiryTask = Bukkit.getScheduler()
                .runTaskTimerAsynchronously(plugin, this::expireListings, 20L * 60L, 20L * 60L);
    }

    /** Fix #1 — cancel the scheduler when the plugin disables or reloads. */
    public void stopExpiryTask() {
        if (expiryTask != null) {
            expiryTask.cancel();
            expiryTask = null;
        }
    }

    /**
     * Fix #2 — exceptions are now caught inside the async task so a DB hiccup
     * doesn't kill the scheduler thread and spam the console with stack traces.
     */
    public void expireListings() {
        try {
            long now = System.currentTimeMillis();
            List<Listing> expired = repository.getExpiredActive(now);
            for (Listing listing : expired) {
                try {
                    if (repository.returnListing(listing.id(), listing.ownerUuid(), true, now)) {
                        invalidate(listing.ownerUuid());
                        audit.log("EXPIRE", listing.ownerName(), "listingId=" + listing.id());
                    }
                } catch (AuctionDatabaseException e) {
                    plugin.getLogger().warning("[zauctionhouse] Failed to expire listing #"
                            + listing.id() + ": " + e.getMessage());
                }
            }
        } catch (AuctionDatabaseException e) {
            plugin.getLogger().warning("[zauctionhouse] expireListings DB error: " + e.getMessage());
        } catch (Exception e) {
            plugin.getLogger().severe("[zauctionhouse] Unexpected error in expireListings: " + e.getMessage());
        }
    }

    private void invalidate(UUID owner) {
        cache.invalidateBrowse();
        cache.invalidateMine(owner);
        cache.invalidateDeliveries(owner);
    }

    // Complete inventory operations on the server thread, including normal plugin shutdown.
    private final java.util.concurrent.ExecutorService writes =
            java.util.concurrent.Executors.newSingleThreadExecutor(Thread.ofPlatform().name("auction-writes").factory());
    private final Queue<Runnable> completions = new java.util.concurrent.ConcurrentLinkedQueue<>();
    private boolean closing;

    private void drain() {
        for (Runnable action; (action = completions.poll()) != null;) {
            try { action.run(); }
            catch (RuntimeException e) { plugin.getLogger().log(java.util.logging.Level.SEVERE, "Auction completion failed", e); }
        }
    }

    public void shutdown() {
        closing = true;
        writes.shutdown();
        try {
            if (!writes.awaitTermination(15, java.util.concurrent.TimeUnit.SECONDS))
                plugin.getLogger().severe("Auction writes still pending after 15 s. Check transaction logs.");
        } catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
        drain();
    }

    private <T> void write(Supplier<T> action, T failure, Consumer<T> done) {
        if (closing) { done.accept(failure); return; }
        writes.execute(() -> {
            T result;
            try { result = action.get(); }
            catch (RuntimeException e) {
                plugin.getLogger().log(java.util.logging.Level.SEVERE, "Auction write failed", e);
                result = failure;
            }
            T value = result;
            completions.add(() -> done.accept(value));
            if (plugin.isEnabled()) Bukkit.getScheduler().runTask(plugin, this::drain);
        });
    }

    public void loadBrowsePageAsync(int page, Consumer<PageResult<Listing>> callback) {
        loadBrowsePageAsync(page, null, BrowseSort.NEWEST, callback);
    }

    public void loadBrowsePageAsync(int page, String currencyId, BrowseSort sort, Consumer<PageResult<Listing>> callback) {
        loadPage(null, false, page, currencyId, sort, callback);
    }

    public void loadHistoryAsync(Player player, int page, Consumer<PageResult<Listing>> callback) {
        loadPage(player.getUniqueId(), true, page, null, BrowseSort.NEWEST, callback);
    }

    public void loadMinePageAsync(Player player, int page, Consumer<PageResult<Listing>> callback) {
        loadPage(player.getUniqueId(), false, page, null, BrowseSort.NEWEST, callback);
    }

    private void loadPage(UUID owner, boolean history, int index, String currency, BrowseSort sort,
                          Consumer<PageResult<Listing>> callback) {
        int size = pageSize();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            var rows = repository.page(owner, history, currency, sort, index, size);
            Bukkit.getScheduler().runTask(plugin, () -> {
                List<Listing> result = new ArrayList<>();
                for (var row : rows.items()) {
                    try { result.add(row.decode()); }
                    catch (RuntimeException ex) { plugin.getLogger().warning("Unreadable listing #" + row.data().id() + ": " + ex); }
                }
                callback.accept(new PageResult<>(result, rows.page(), rows.totalPages(), rows.totalCount()));
            });
        });
    }

    public void loadClaimPageAsync(Player player, Consumer<List<Delivery>> callback) {
        UUID id = player.getUniqueId();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            var rows = repository.getPlayerDeliveries(id);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) return;
                List<Delivery> result = new ArrayList<>();
                for (var row : rows) {
                    try { result.add(row.decode()); }
                    catch (RuntimeException ex) { plugin.getLogger().warning("Unreadable delivery #" + row.data().id() + ": " + ex); }
                }
                callback.accept(result);
            });
        });
    }

    // ── Currency helpers ──────────────────────────────────────────────────────

    public String currencyName(String id) {
        CurrencyDefinition def = currencies.get(id);
        return def == null ? id : lang.color(def.name());
    }

    public CurrencyDefinition currency(String id) { return currencies.get(id); }

    public Collection<CurrencyDefinition> currencies() { return currencies.all(); }

    // ── Validation ────────────────────────────────────────────────────────────

    public boolean isSellAllowed(Player player, ItemStack item) {
        if (item == null || item.getType().isAir()) return false;
        return !blacklist.isBlacklisted(item.getType())
                || player.hasPermission("auctionhouse.bypass.blacklist");
    }

    public long sellCooldownRemaining(Player player) {
        if (player.hasPermission("auctionhouse.bypass.cooldown")) return 0L;
        long cd     = plugin.getConfig().getLong("sell-cooldown-seconds", 15L) * 1_000L;
        long last   = lastSell.getOrDefault(player.getUniqueId(), 0L);
        return Math.max(0L, (last + cd) - System.currentTimeMillis());
    }

    public void markSoldCooldown(Player player) {
        long now = System.currentTimeMillis();
        long duration = plugin.getConfig().getLong("sell-cooldown-seconds", 15L) * 1000L;
        if (lastSell.size() > 256) lastSell.values().removeIf(t -> now - t >= duration);
        lastSell.put(player.getUniqueId(), now);
    }

    public void createListingAsync(Player player, ItemStack item, String currencyId, int price, Consumer<Long> callback) {
        if (!isSellAllowed(player, item) || currency(currencyId) == null || price <= 0
                || !player.hasPermission("auctionhouse.sell") || sellCooldownRemaining(player) > 0
                || !new AuctionListEvent(player, item.clone(), currencyId, price).callEvent()) {
            callback.accept(-1L);
            return;
        }
        long now = System.currentTimeMillis();
        int limit = player.hasPermission("auctionhouse.bypass.limit") ? 0
                : plugin.getConfig().getInt("max-listings-per-player", 10);
        long hours = Math.clamp(plugin.getConfig().getLong("listing-expire-hours", 48), 1, 876000);
        UUID owner = player.getUniqueId();
        String name = player.getName();
        Listing listing = new Listing(0, owner, name, item.clone(), currencyId, price, now,
                now + hours * 3600000L, ListingStatus.ACTIVE, null);
        String blob;
        try { blob = ItemSerializer.serialize(item); }
        catch (RuntimeException ex) { plugin.getLogger().warning(ex.toString()); callback.accept(-1L); return; }
        write(() -> repository.createListing(listing, blob, limit), -1L, id -> {
            if (id > 0) {
                markSoldCooldown(player);
                invalidate(owner);
            }
            callback.accept(id);
            if (id <= 0 || closing) return;
            audit.log("SELL", name, "listingId=" + id + " price=" + price + " " + currencyId);
            if (plugin.getConfig().getBoolean("broadcast-new-listings", true)
                    && price >= plugin.getConfig().getInt("broadcast-min-price", 0)) {
                Bukkit.broadcast(lang.compMsg("broadcast-new-listing", Map.of("player", name,
                        "item", item.getType().name(), "amount", String.valueOf(item.getAmount()),
                        "price", String.valueOf(price), "currency", currencyName(currencyId))));
            }
        });
    }

    public void purchaseAsync(Player buyer, Listing listing, Consumer<Boolean> callback) {
        UUID id = buyer.getUniqueId();
        if (!buyer.hasPermission("auctionhouse.buy") || id.equals(listing.ownerUuid())
                || !new AuctionBuyEvent(buyer, listing).callEvent()) {
            callback.accept(false);
            return;
        }
        write(() -> repository.purchase(listing, id, System.currentTimeMillis()), false, ok -> {
            if (ok) {
                invalidate(listing.ownerUuid());
                cache.invalidateDeliveries(id);
                audit.log("BUY", buyer.getName(), "listingId=" + listing.id() + " price=" + listing.price());
            }
            callback.accept(ok);
        });
    }

    public boolean takeCurrency(Player buyer, String currencyId, int price) {
        CurrencyDefinition def = currencies.get(currencyId);
        if (def == null || price <= 0 || InventoryUtil.countMaterial(buyer.getInventory(), def.material()) < price)
            return false;
        return InventoryUtil.removeMaterial(buyer.getInventory(), def.material(), price) == price;
    }

    public void cancelListingAsync(Player owner, Listing listing, Consumer<Boolean> callback) {
        UUID id = owner.getUniqueId();
        if (!id.equals(listing.ownerUuid()) || !new AuctionCancelEvent(owner, listing).callEvent()) {
            callback.accept(false);
            return;
        }
        write(() -> repository.returnListing(listing.id(), id, false, System.currentTimeMillis()), false, ok -> {
            if (ok) {
                invalidate(id);
                audit.log("CANCEL", owner.getName(), "listingId=" + listing.id());
            }
            callback.accept(ok);
        });
    }

    public void refundOffline(UUID owner, ItemStack item) {
        if (item.getAmount() > item.getMaxStackSize()) {
            int left = item.getAmount();
            while (left > 0) {
                int n = Math.min(left, item.getMaxStackSize());
                refundOffline(owner, item.asQuantity(n));
                left -= n;
            }
            return;
        }
        String blob = ItemSerializer.serialize(item);
        Delivery refund = new Delivery(0, owner, DeliveryType.ITEM, null, null, 0, 0, "REFUND", System.currentTimeMillis(), false);
        Runnable persist = () -> {
            try { repository.createDelivery(refund, blob); cache.invalidateDeliveries(owner); }
            catch (RuntimeException ex) {
                plugin.getLogger().severe("Offline refund failed. Manual recovery needed for " + owner + ": " + blob);
            }
        };
        if (closing) persist.run(); else writes.execute(persist);
    }

    private final Set<UUID> claiming = new HashSet<>();

    public void claim(Player player, List<Delivery> deliveries, boolean all, Runnable finished) {
        if (!player.hasPermission("auctionhouse.claim") || (all && !player.hasPermission("auctionhouse.claimall"))) {
            player.sendMessage(lang.compMsg("no-permission", null));
            return;
        }
        if (closing || !claiming.add(player.getUniqueId())) return;
        new ClaimBatch(player, deliveries, finished).next();
    }

    private final class ClaimBatch {
        final Player player;
        final UUID owner;
        final Iterator<Delivery> rows;
        final Runnable finished;
        int count;
        boolean full;
        boolean failed;

        ClaimBatch(Player player, List<Delivery> deliveries, Runnable finished) {
            this.player = player;
            this.owner = player.getUniqueId();
            this.rows = List.copyOf(deliveries).iterator();
            this.finished = finished;
        }

        void next() {
            while (!closing && player.isOnline() && rows.hasNext()) {
                Delivery d = rows.next();
                if (d.claimed() || !owner.equals(d.ownerUuid())) continue;
                ItemStack stack;
                if (d.type() == DeliveryType.ITEM) {
                    if (d.item() == null) continue;
                    stack = d.item().clone();
                } else {
                    var def = currency(d.currencyId());
                    if (def == null || d.amount() <= 0) continue;
                    stack = new ItemStack(def.material(), d.amount());
                }
                if (!InventoryUtil.canFit(player, stack)) { full = true; continue; }
                if (!new AuctionClaimEvent(player, d).callEvent()) continue;
                write(() -> repository.claimDelivery(d.id(), owner), null, ok -> {
                    if (ok == null) { failed = true; finish(); return; }
                    if (ok) {
                        if (!player.isOnline() || closing || !InventoryUtil.canFit(player, stack)) {
                            full = true;
                            Runnable restore = () -> repository.restoreClaim(d.id(), owner);
                            if (closing) restore.run(); else writes.execute(restore);
                        } else {
                            dev.ahs.gui.GuiManager.giveOrDrop(player, stack);
                            count++;
                            audit.log("CLAIM", player.getName(), "deliveryId=" + d.id());
                        }
                        cache.invalidateDeliveries(owner);
                    }
                    next();
                });
                return;
            }
            finish();
        }

        void finish() {
            claiming.remove(owner);
            if (!player.isOnline() || closing) return;
            if (count > 0) player.sendMessage(lang.compMsg("claim-success", Map.of("count", String.valueOf(count))));
            if (failed || full || count == 0)
                player.sendMessage(lang.compMsg(failed ? "transaction-error" : full ? "inventory-full" : "claim-none", null));
            finished.run();
        }
    }

    public String priceText(Listing listing) { return listing.price() + " " + currencyName(listing.currencyId()); }
    public AuctionCache cache() { return cache; }
}
