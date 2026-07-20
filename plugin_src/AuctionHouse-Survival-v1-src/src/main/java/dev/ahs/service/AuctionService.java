package dev.ahs.service;

import dev.ahs.AuctionHousePlugin;
import dev.ahs.config.BlacklistManager;
import dev.ahs.config.CurrencyDefinition;
import dev.ahs.config.CurrencyRegistry;
import dev.ahs.config.LanguageManager;
import dev.ahs.database.AuctionDatabaseException;
import dev.ahs.model.*;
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

    public int pageSize() { return plugin.getConfig().getInt("page-size", 21); }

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
                    boolean updated = repository.markExpired(listing.id());
                    if (updated) {
                        repository.createDelivery(new Delivery(
                                0L,
                                listing.ownerUuid(),
                                DeliveryType.ITEM,
                                listing.item(),
                                null,
                                0,
                                listing.id(),
                                "EXPIRED",
                                System.currentTimeMillis(),
                                false
                        ));
                        // Fix #6 — invalidate caches so next page load reflects the change.
                        cache.invalidateBrowse();
                        cache.invalidateMine(listing.ownerUuid());
                        cache.invalidateDeliveries(listing.ownerUuid());
                        // Fix #8 — audit log.
                        audit.log("EXPIRE", listing.ownerName(),
                                "listingId=" + listing.id()
                                + " item=" + listing.item().getType().name()
                                + " price=" + listing.price() + " " + listing.currencyId());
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

    // ── Async loaders ─────────────────────────────────────────────────────────

    /** Fix #6 — serve from cache when available; hit DB only on miss. */
    public void loadBrowsePageAsync(int page, Consumer<PageResult<Listing>> callback) {
        Optional<PageResult<Listing>> hit = cache.getBrowsePage(page);
        if (hit.isPresent()) {
            callback.accept(hit.get());
            return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            int size  = pageSize();
            List<Listing> items = repository.getActivePage(page, size);
            int total = repository.countActive();
            int pages = Math.max(1, (int) Math.ceil(total / (double) size));
            PageResult<Listing> result = new PageResult<>(items, page, pages, total);
            cache.putBrowsePage(page, result);
            Bukkit.getScheduler().runTask(plugin, () -> callback.accept(result));
        });
    }

    public void loadMinePageAsync(Player player, int page, Consumer<PageResult<Listing>> callback) {
        Optional<PageResult<Listing>> hit = cache.getMinePage(player.getUniqueId(), page);
        if (hit.isPresent()) {
            callback.accept(hit.get());
            return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            int size  = pageSize();
            List<Listing> items = repository.getPlayerListings(player.getUniqueId(), page, size);
            int total = repository.countPlayerListings(player.getUniqueId());
            int pages = Math.max(1, (int) Math.ceil(total / (double) size));
            PageResult<Listing> result = new PageResult<>(items, page, pages, total);
            cache.putMinePage(player.getUniqueId(), page, result);
            Bukkit.getScheduler().runTask(plugin, () -> callback.accept(result));
        });
    }

    public void loadClaimPageAsync(Player player, Consumer<java.util.List<Delivery>> callback) {
        Optional<java.util.List<Delivery>> hit = cache.getDeliveries(player.getUniqueId());
        if (hit.isPresent()) {
            callback.accept(hit.get());
            return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            List<Delivery> items = repository.getPlayerDeliveries(player.getUniqueId());
            cache.putDeliveries(player.getUniqueId(), items);
            Bukkit.getScheduler().runTask(plugin, () -> callback.accept(items));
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
        lastSell.put(player.getUniqueId(), System.currentTimeMillis());
    }

    // ── Async mutations ───────────────────────────────────────────────────────

    public void createListingAsync(Player player, ItemStack item,
                                   String currencyId, int price, Consumer<Long> callback) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            long now      = System.currentTimeMillis();
            long expireAt = now + plugin.getConfig().getLong("listing-expire-hours", 48L) * 3_600_000L;
            Listing listing = new Listing(
                    0L, player.getUniqueId(), player.getName(),
                    item.clone(), currencyId, price,
                    now, expireAt, ListingStatus.ACTIVE, null);
            long id = repository.createListing(listing);
            markSoldCooldown(player);
            // Fix #6 — invalidate browse & mine caches on new listing.
            cache.invalidateBrowse();
            cache.invalidateMine(player.getUniqueId());
            // Fix #8 — audit.
            audit.log("SELL", player.getName(),
                    "listingId=" + id
                    + " item=" + item.getType().name() + "x" + item.getAmount()
                    + " price=" + price + " " + currencyId);
            Bukkit.getScheduler().runTask(plugin, () -> callback.accept(id));
        });
    }

    public void purchaseAsync(Player buyer, Listing listing, Consumer<Boolean> callback) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            boolean ok = repository.markSold(listing.id(), buyer.getUniqueId(), System.currentTimeMillis());
            if (!ok) {
                Bukkit.getScheduler().runTask(plugin, () -> callback.accept(false));
                return;
            }
            repository.createDelivery(new Delivery(
                    0L, buyer.getUniqueId(), DeliveryType.ITEM,
                    listing.item(), null, 0, listing.id(),
                    "BUY", System.currentTimeMillis(), false));
            repository.createDelivery(new Delivery(
                    0L, listing.ownerUuid(), DeliveryType.MONEY,
                    null, listing.currencyId(), listing.price(), listing.id(),
                    "SALE", System.currentTimeMillis(), false));
            // Fix #6 — invalidate all relevant caches.
            cache.invalidateBrowse();
            cache.invalidateMine(listing.ownerUuid());
            cache.invalidateDeliveries(buyer.getUniqueId());
            cache.invalidateDeliveries(listing.ownerUuid());
            // Fix #8 — audit.
            audit.log("BUY", buyer.getName(),
                    "listingId=" + listing.id()
                    + " seller=" + listing.ownerName()
                    + " item=" + listing.item().getType().name() + "x" + listing.item().getAmount()
                    + " price=" + listing.price() + " " + listing.currencyId());
            Bukkit.getScheduler().runTask(plugin, () -> callback.accept(true));
        });
    }

    public boolean takeCurrency(Player buyer, String currencyId, int price) {
        CurrencyDefinition def = currencies.get(currencyId);
        if (def == null) return false;
        if (InventoryUtil.countMaterial(buyer.getInventory(), def.material()) < price) return false;
        InventoryUtil.removeMaterial(buyer.getInventory(), def.material(), price);
        return true;
    }

    public void cancelListingAsync(Player owner, Listing listing, Consumer<Boolean> callback) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            boolean ok = repository.markCancelled(listing.id());
            if (ok) {
                repository.createDelivery(new Delivery(
                        0L, owner.getUniqueId(), DeliveryType.ITEM,
                        listing.item(), null, 0, listing.id(),
                        "CANCEL", System.currentTimeMillis(), false));
                // Fix #6.
                cache.invalidateBrowse();
                cache.invalidateMine(owner.getUniqueId());
                cache.invalidateDeliveries(owner.getUniqueId());
                // Fix #8.
                audit.log("CANCEL", owner.getName(),
                        "listingId=" + listing.id()
                        + " item=" + listing.item().getType().name());
            }
            Bukkit.getScheduler().runTask(plugin, () -> callback.accept(ok));
        });
    }

    public void claimDeliveryAsync(Player player, Delivery delivery, Consumer<Boolean> callback) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            boolean ok = repository.claimDelivery(delivery.id(), player.getUniqueId());
            if (ok) {
                // Fix #6.
                cache.invalidateDeliveries(player.getUniqueId());
                // Fix #8.
                String detail = delivery.type() == DeliveryType.ITEM
                        ? "deliveryId=" + delivery.id()
                          + " item=" + (delivery.item() == null ? "null" : delivery.item().getType().name())
                        : "deliveryId=" + delivery.id()
                          + " money=" + delivery.amount() + " " + delivery.currencyId();
                audit.log("CLAIM", player.getName(), detail);
            }
            Bukkit.getScheduler().runTask(plugin, () -> callback.accept(ok));
        });
    }

    public String priceText(Listing listing) {
        return listing.price() + " " + currencyName(listing.currencyId());
    }

    /** Expose cache so admin reload can flush it. */
    public AuctionCache cache() { return cache; }
}
