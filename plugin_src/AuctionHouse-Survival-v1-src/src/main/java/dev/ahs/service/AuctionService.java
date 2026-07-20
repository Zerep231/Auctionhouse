package dev.ahs.service;

import dev.ahs.AuctionHousePlugin;
import dev.ahs.config.BlacklistManager;
import dev.ahs.config.CurrencyDefinition;
import dev.ahs.config.CurrencyRegistry;
import dev.ahs.config.LanguageManager;
import dev.ahs.model.*;
import dev.ahs.repository.AuctionRepository;
import dev.ahs.util.InventoryUtil;
import dev.ahs.util.TimeUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public final class AuctionService {
    private final AuctionHousePlugin plugin;
    private final AuctionRepository repository;
    private final CurrencyRegistry currencies;
    private final BlacklistManager blacklist;
    private final LanguageManager lang;
    private final Map<UUID, Long> lastSell = new ConcurrentHashMap<>();
    public AuctionService(AuctionHousePlugin plugin, AuctionRepository repository, CurrencyRegistry currencies, BlacklistManager blacklist, LanguageManager lang) {
        this.plugin = plugin;
        this.repository = repository;
        this.currencies = currencies;
        this.blacklist = blacklist;
        this.lang = lang;
    }

    public int pageSize() { return plugin.getConfig().getInt("page-size", 21); }

    public void startExpiryTask() {
        Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, this::expireListings, 20L * 60L, 20L * 60L);
    }

    public void expireListings() {
        long now = System.currentTimeMillis();
        List<Listing> expired = repository.getExpiredActive(now);
        for (Listing listing : expired) {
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
            }
        }
    }

    public void loadBrowsePageAsync(int page, Consumer<PageResult<Listing>> callback) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            int size = pageSize();
            List<Listing> items = repository.getActivePage(page, size);
            int total = repository.countActive();
            int pages = Math.max(1, (int) Math.ceil(total / (double) size));
            Bukkit.getScheduler().runTask(plugin, () -> callback.accept(new PageResult<>(items, page, pages, total)));
        });
    }

    public void loadMinePageAsync(Player player, int page, Consumer<PageResult<Listing>> callback) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            int size = pageSize();
            List<Listing> items = repository.getPlayerListings(player.getUniqueId(), page, size);
            int total = repository.countPlayerListings(player.getUniqueId());
            int pages = Math.max(1, (int) Math.ceil(total / (double) size));
            Bukkit.getScheduler().runTask(plugin, () -> callback.accept(new PageResult<>(items, page, pages, total)));
        });
    }

    public void loadClaimPageAsync(Player player, Consumer<List<Delivery>> callback) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            List<Delivery> items = repository.getPlayerDeliveries(player.getUniqueId());
            Bukkit.getScheduler().runTask(plugin, () -> callback.accept(items));
        });
    }

    public String currencyName(String id) {
        CurrencyDefinition def = currencies.get(id);
        return def == null ? id : lang.color(def.name());
    }

    public CurrencyDefinition currency(String id) {
        return currencies.get(id);
    }

    public Collection<CurrencyDefinition> currencies() {
        return currencies.all();
    }

    public boolean isSellAllowed(Player player, ItemStack item) {
        if (item == null || item.getType().isAir()) return false;
        if (blacklist.isBlacklisted(item.getType()) && !player.hasPermission("auctionhouse.bypass.blacklist")) return false;
        return true;
    }

    public long sellCooldownRemaining(Player player) {
        if (player.hasPermission("auctionhouse.bypass.cooldown")) return 0L;
        long cd = plugin.getConfig().getLong("sell-cooldown-seconds", 15L) * 1000L;
        long last = lastSell.getOrDefault(player.getUniqueId(), 0L);
        long remain = (last + cd) - System.currentTimeMillis();
        return Math.max(0L, remain);
    }

    public void markSoldCooldown(Player player) {
        lastSell.put(player.getUniqueId(), System.currentTimeMillis());
    }

    public void createListingAsync(Player player, ItemStack item, String currencyId, int price, Consumer<Long> callback) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            long now = System.currentTimeMillis();
            long expireAt = now + (plugin.getConfig().getLong("listing-expire-hours", 48L) * 60L * 60L * 1000L);
            Listing listing = new Listing(0L, player.getUniqueId(), player.getName(), item.clone(), currencyId, price, now, expireAt, ListingStatus.ACTIVE, null);
            long id = repository.createListing(listing);
            markSoldCooldown(player);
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
                    0L,
                    buyer.getUniqueId(),
                    DeliveryType.ITEM,
                    listing.item(),
                    null,
                    0,
                    listing.id(),
                    "BUY",
                    System.currentTimeMillis(),
                    false
            ));
            repository.createDelivery(new Delivery(
                    0L,
                    listing.ownerUuid(),
                    DeliveryType.MONEY,
                    null,
                    listing.currencyId(),
                    listing.price(),
                    listing.id(),
                    "SALE",
                    System.currentTimeMillis(),
                    false
            ));
            Bukkit.getScheduler().runTask(plugin, () -> callback.accept(true));
        });
    }

    public boolean takeCurrency(Player buyer, String currencyId, int price) {
        CurrencyDefinition def = currencies.get(currencyId);
        if (def == null) return false;
        int count = InventoryUtil.countMaterial(buyer.getInventory(), def.material());
        if (count < price) return false;
        InventoryUtil.removeMaterial(buyer.getInventory(), def.material(), price);
        return true;
    }

    public void cancelListingAsync(Player owner, Listing listing, Consumer<Boolean> callback) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            boolean ok = repository.markCancelled(listing.id());
            if (ok) {
                repository.createDelivery(new Delivery(
                        0L,
                        owner.getUniqueId(),
                        DeliveryType.ITEM,
                        listing.item(),
                        null,
                        0,
                        listing.id(),
                        "CANCEL",
                        System.currentTimeMillis(),
                        false
                ));
            }
            Bukkit.getScheduler().runTask(plugin, () -> callback.accept(ok));
        });
    }

    public void claimDeliveryAsync(Player player, Delivery delivery, Consumer<Boolean> callback) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            boolean ok = repository.claimDelivery(delivery.id(), player.getUniqueId());
            Bukkit.getScheduler().runTask(plugin, () -> callback.accept(ok));
        });
    }

    public String priceText(Listing listing) {
        return listing.price() + " " + currencyName(listing.currencyId());
    }
}
