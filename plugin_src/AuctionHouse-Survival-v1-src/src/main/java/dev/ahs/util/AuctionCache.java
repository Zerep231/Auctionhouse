package dev.ahs.util;

import dev.ahs.model.Delivery;
import dev.ahs.model.Listing;
import dev.ahs.model.PageResult;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Simple TTL-based in-memory cache for the three most frequent DB read paths:
 *   • Browse pages   (5 s TTL) — invalidated when any listing changes
 *   • Mine pages     (5 s TTL) — invalidated per-player when their listing changes
 *   • Deliveries     (3 s TTL) — invalidated per-player on claim/purchase/expire
 *
 * All public methods are thread-safe (ConcurrentHashMap + volatile).
 */
public final class AuctionCache {

    private static final long BROWSE_TTL   = 5_000L;
    private static final long MINE_TTL     = 5_000L;
    private static final long DELIVERY_TTL = 3_000L;

    private record Entry<T>(T value, long expiresAt) {
        boolean valid() { return System.currentTimeMillis() < expiresAt; }
    }

    // key: page index
    private final Map<Integer, Entry<PageResult<Listing>>> browsePages   = new ConcurrentHashMap<>();
    // key: playerUuid + ":" + page
    private final Map<String,  Entry<PageResult<Listing>>> minePages     = new ConcurrentHashMap<>();
    // key: playerUuid
    private final Map<UUID,    Entry<List<Delivery>>>      deliveries    = new ConcurrentHashMap<>();

    // ── Browse ────────────────────────────────────────────────────────────────

    public Optional<PageResult<Listing>> getBrowsePage(int page) {
        Entry<PageResult<Listing>> e = browsePages.get(page);
        return (e != null && e.valid()) ? Optional.of(e.value()) : Optional.empty();
    }

    public void putBrowsePage(int page, PageResult<Listing> result) {
        browsePages.put(page, new Entry<>(result, System.currentTimeMillis() + BROWSE_TTL));
    }

    /** Call whenever any listing is created, sold, cancelled, or expired. */
    public void invalidateBrowse() {
        browsePages.clear();
    }

    // ── Mine ─────────────────────────────────────────────────────────────────

    public Optional<PageResult<Listing>> getMinePage(UUID player, int page) {
        Entry<PageResult<Listing>> e = minePages.get(player + ":" + page);
        return (e != null && e.valid()) ? Optional.of(e.value()) : Optional.empty();
    }

    public void putMinePage(UUID player, int page, PageResult<Listing> result) {
        minePages.put(player + ":" + page, new Entry<>(result, System.currentTimeMillis() + MINE_TTL));
    }

    public void invalidateMine(UUID player) {
        minePages.entrySet().removeIf(k -> k.getKey().startsWith(player.toString()));
    }

    // ── Deliveries ────────────────────────────────────────────────────────────

    public Optional<List<Delivery>> getDeliveries(UUID player) {
        Entry<List<Delivery>> e = deliveries.get(player);
        return (e != null && e.valid()) ? Optional.of(e.value()) : Optional.empty();
    }

    public void putDeliveries(UUID player, List<Delivery> list) {
        deliveries.put(player, new Entry<>(list, System.currentTimeMillis() + DELIVERY_TTL));
    }

    public void invalidateDeliveries(UUID player) {
        deliveries.remove(player);
    }

    // ── Global ────────────────────────────────────────────────────────────────

    public void invalidateAll() {
        browsePages.clear();
        minePages.clear();
        deliveries.clear();
    }
}
