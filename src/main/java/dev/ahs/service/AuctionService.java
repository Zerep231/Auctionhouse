package dev.ahs.service;

import dev.ahs.AuctionHousePlugin;
import dev.ahs.config.BlacklistManager;
import dev.ahs.config.CurrencyDefinition;
import dev.ahs.config.CurrencyRegistry;
import dev.ahs.config.LanguageManager;
import dev.ahs.database.AuctionDatabaseException;
import dev.ahs.model.*;
import dev.ahs.event.*;
import dev.ahs.event.AuctionCommittedEvent.Action;
import dev.ahs.database.DatabaseManager.UncertainCommit;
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
        int unresolved = repository.unresolvedClaims();
        if (unresolved > 0) plugin.getLogger().severe("Review " + unresolved
                + " unfinished claims in auction_receipts before manual resolution. Do not auto-replay.");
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
                        cache.invalidateAll();
                        if (plugin.isEnabled()) Bukkit.getScheduler().runTask(plugin, () ->
                                committed(Action.EXPIRE, listing.id(), 0, listing.ownerUuid(), null));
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

    private void committed(Action action, long listingId, long deliveryId, UUID owner, UUID buyer) {
        if (!closing && plugin.isEnabled())
            new AuctionCommittedEvent(action, listingId, deliveryId, owner, buyer).callEvent();
    }

    // Complete inventory operations on the server thread, including normal plugin shutdown.
    private final java.util.concurrent.ExecutorService writes =
            java.util.concurrent.Executors.newSingleThreadExecutor(Thread.ofPlatform().name("auction-writes").factory());
    private final Queue<Runnable> completions = new java.util.concurrent.ConcurrentLinkedQueue<>();
    private volatile boolean closing;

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
        write(action, failure, failure, done);
    }

    private <T> void write(Supplier<T> action, T failure, T uncertain, Consumer<T> done) {
        if (closing) { done.accept(failure); return; }
        writes.execute(() -> {
            T result;
            try { result = action.get(); }
            catch (RuntimeException e) {
                plugin.getLogger().log(java.util.logging.Level.SEVERE, "Auction write failed", e);
                result = e instanceof UncertainCommit ? uncertain : failure;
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
        int capacity = plugin.configManager().gui().getIntegerList(
                owner == null ? "slots.browse.listing" : "slots.mine.listing").size();
        final int pageLimit = Math.clamp(size, 1, Math.max(1, capacity));
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            PageResult<AuctionRepository.ListingRow> rows;
            try {
                rows = owner == null
                        ? cache.browse(currency, sort, index, pageLimit, () -> repository.page(null, false, currency, sort, index, pageLimit))
                        : repository.page(owner, history, currency, sort, index, pageLimit);
            } catch (AuctionDatabaseException ex) {
                plugin.getLogger().warning("Page unavailable: " + ex);
                Bukkit.getScheduler().runTask(plugin, () -> callback.accept(new PageResult<>(List.of(), 0, 1, 0)));
                return;
            }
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
            List<AuctionRepository.DeliveryRow> rows;
            try { rows = repository.getPlayerDeliveries(id); }
            catch (AuctionDatabaseException ex) {
                plugin.getLogger().warning("Mailbox unavailable: " + ex);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) player.sendMessage(lang.compMsg("transaction-error", null));
                });
                return;
            }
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
        if (item == null || item.getType().isAir() || item.getAmount() <= 0 || item.getAmount() > item.getMaxStackSize()) return false;
        boolean bypass = player.hasPermission("auctionhouse.bypass.blacklist");
        return (bypass || !blacklist.isBlacklisted(item.getType()))
                && dev.ahs.util.ShulkerContents.allowed(item, type -> !bypass && blacklist.isBlacklisted(type));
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

    private void refund(UUID owner, ItemStack stack) {
        Player online = Bukkit.getPlayer(owner);
        if (online != null && online.isOnline() && !online.isDead()) dev.ahs.gui.GuiManager.giveOrDrop(online, stack);
        else refundOffline(owner, stack);
    }

    private void uncertain(Player player, String operation) {
        plugin.getLogger().severe("Unconfirmed " + operation + " for " + player.getUniqueId()
                + ". Check auction_receipts before compensating.");
        if (player.isOnline()) player.sendMessage("Giao dịch chưa xác định. Liên hệ quản trị viên để đối soát.");
    }

    public void createListingAsync(Player player, ItemStack item, String currencyId, int price, Consumer<Long> callback) {
        UUID seller = player.getUniqueId();
        if (item == null || item.getType().isAir() || item.getAmount() <= 0) { callback.accept(-1L); return; }
        if (closing || !player.isOnline() || !isSellAllowed(player, item) || currency(currencyId) == null || price <= 0
                || price > plugin.getConfig().getInt("gui.sell-max-price", Integer.MAX_VALUE)
                || !player.hasPermission("auctionhouse.sell") || sellCooldownRemaining(player) > 0
                || !new AuctionListEvent(player, item.clone(), currencyId, price).callEvent()) {
            refund(seller, item);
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
        catch (RuntimeException ex) { plugin.getLogger().warning(ex.toString()); refund(seller, item); callback.accept(-1L); return; }
        write(() -> repository.createListing(listing, blob, limit), -1L, null, id -> {
            if (id == null) { uncertain(player, "LIST"); callback.accept(-1L); return; }
            if (id <= 0) refund(owner, item);
            if (id > 0) {
                committed(Action.LIST, id, 0, owner, null);
                markSoldCooldown(player);
                cache.invalidateAll();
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
        if (closing || !buyer.isOnline() || !buyer.hasPermission("auctionhouse.buy")
                || id.equals(listing.ownerUuid()) || listing.price() <= 0
                || listing.expiresAt() <= System.currentTimeMillis()
                || !new AuctionBuyEvent(buyer, listing).callEvent()) {
            callback.accept(false);
            return;
        }
        CurrencyDefinition def = currency(listing.currencyId());
        if (!buyer.isOnline() || buyer.isDead() || def == null || !InventoryUtil.debit(buyer.getInventory(), def.material(), listing.price())) {
            callback.accept(false);
            if (buyer.isOnline()) buyer.sendMessage(lang.compMsg("insufficient-funds", Map.of("price", priceText(listing))));
            return;
        }
        write(() -> repository.purchase(listing, id, System.currentTimeMillis()), false, null, ok -> {
            if (ok == null) { uncertain(buyer, "BUY #" + listing.id()); callback.accept(false); return; }
            if (!ok) refund(id, new ItemStack(def.material(), listing.price()));
            else {
                cache.invalidateAll();

                committed(Action.BUY, listing.id(), 0, listing.ownerUuid(), id);
                audit.log("BUY", buyer.getName(), "listingId=" + listing.id() + " price=" + listing.price());
            }
            callback.accept(ok);
        });
    }

    public void cancelListingAsync(Player owner, Listing listing, Consumer<Boolean> callback) {
        UUID id = owner.getUniqueId();
        if (!owner.hasPermission("auctionhouse.mine") || !id.equals(listing.ownerUuid()) || !new AuctionCancelEvent(owner, listing).callEvent()) {
            callback.accept(false);
            return;
        }
        write(() -> repository.returnListing(listing.id(), id, false, System.currentTimeMillis()), false, ok -> {
            if (ok) {
                cache.invalidateAll();
                committed(Action.CANCEL, listing.id(), 0, id, null);
                audit.log("CANCEL", owner.getName(), "listingId=" + listing.id());
            }
            callback.accept(ok);
        });
    }

    private void refundOffline(UUID owner, ItemStack item) {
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
            try { repository.createDelivery(refund, blob); }
            catch (RuntimeException ex) {
                plugin.getLogger().severe("Offline refund failed. Manual recovery needed for " + owner + ": " + blob);
            }
        };
        if (closing) persist.run(); else writes.execute(persist);
    }

    private final Set<UUID> claiming = new HashSet<>();

    public void claim(Player player, List<Delivery> deliveries, boolean all, Runnable finished) {
        if (!player.hasPermission("auctionhouse.claim") || ((!all && deliveries.size() > 1)
                || (all && !player.hasPermission("auctionhouse.claimall")))) {
            player.sendMessage(lang.compMsg("no-permission", null));
            return;
        }
        if (closing || !claiming.add(player.getUniqueId())) return;
        new ClaimBatch(player, deliveries, all, finished).next();
    }

    private final class ClaimBatch {
        final Player player;
        final UUID owner;
        final Iterator<Delivery> rows;
        final Runnable finished;
        final boolean all;
        int count;
        boolean full;
        boolean failed;

        ClaimBatch(Player player, List<Delivery> deliveries, boolean all, Runnable finished) {
            this.player = player;
            this.owner = player.getUniqueId();
            this.rows = List.copyOf(deliveries).iterator();
            this.finished = finished;
            this.all = all;
        }

        void next() {
            while (!closing && player.isOnline() && !player.isDead() && rows.hasNext()) {
                if (!player.hasPermission("auctionhouse.claim") || (all && !player.hasPermission("auctionhouse.claimall"))) {
                    failed = true;
                    break;
                }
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
                write(() -> repository.reserveClaim(d.id(), owner), null, ticket -> {
                    if (ticket == null) { failed = true; finish(); return; }
                    boolean granted = false;
                    try {
                        Delivery stored = ticket.row().decode();
                        boolean same = stored.ownerUuid().equals(owner) && stored.type() == d.type()
                                && stored.amount() == d.amount() && Objects.equals(stored.currencyId(), d.currencyId())
                                && Objects.equals(stored.item(), d.item());
                        if (!same || !player.isOnline() || player.isDead() || closing
                                || (all && !player.hasPermission("auctionhouse.claimall"))
                                || !player.hasPermission("auctionhouse.claim")) {
                            failed = true;
                        } else if (!InventoryUtil.canFit(player, stack)) {
                            full = true;
                        } else {
                            // Once the inventory call begins, a partial side effect cannot safely be replayed.
                            granted = true;
                            dev.ahs.gui.GuiManager.giveOrDrop(player, stack);
                            count++;
                            audit.log("CLAIM", player.getName(), "deliveryId=" + d.id());
                            committed(Action.CLAIM, stored.sourceListingId(), stored.id(), owner, null);
                        }
                    } catch (RuntimeException e) {
                        plugin.getLogger().severe("Claim #" + d.id() + " requires review: " + e);
                        if (granted) { failed = true; finish(); return; }
                        failed = true;
                    }
                    boolean delivered = granted;
                   
                    if (closing) {
                        repository.settleClaim(ticket, delivered);
                        finish();
                        return;
                    }
                    write(() -> repository.settleClaim(ticket, delivered), false, settled -> {
                        if (!settled) failed = true;
                        if (failed) finish(); else next();
                    });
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
