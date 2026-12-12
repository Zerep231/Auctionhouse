package dev.ahs.placeholder;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import dev.ahs.AuctionHousePlugin;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.entity.Player;

import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.IntSupplier;

/** Requests may occur every tick. Return the last value while refreshing asynchronously. */
public final class AuctionPlaceholders extends PlaceholderExpansion {
    private static final class Counter {
        volatile int value;
        long refreshAt;
        boolean loading;
    }

    private record Key(String metric, UUID owner) {}
    private final Cache<Key, Counter> counts = CacheBuilder.newBuilder()
            .maximumSize(4096).expireAfterAccess(10, TimeUnit.MINUTES).build();
    private final Semaphore readers = new Semaphore(4);
    private final AuctionHousePlugin plugin;

    public AuctionPlaceholders(AuctionHousePlugin plugin) {
        this.plugin = plugin;
    }

    public static Runnable install(AuctionHousePlugin plugin) {
        var expansion = new AuctionPlaceholders(plugin);
        if (!expansion.register()) {
            plugin.getLogger().warning("Could not register the auctionhouse expansion.");
            return null;
        }
        return expansion::unregister;
    }

    @Override public String getIdentifier() { return "auctionhouse"; }
    @Override public String getAuthor() { return "zauctionhouse"; }
    @Override public String getVersion() { return plugin.getPluginMeta().getVersion(); }
    @Override public boolean persist() { return true; }

    @Override
    public String onPlaceholderRequest(Player player, String params) {
        if (params == null) return null;
        var repo = plugin.auctionRepository();
        String metric = params.toLowerCase(Locale.ROOT);
        UUID owner = player == null ? null : player.getUniqueId();
        return switch (metric) {
            case "active_listings" -> read(new Key(metric, null), repo::countActive);
            case "my_listings" -> owner == null ? "0" :
                    read(new Key(metric, owner), () -> repo.countActiveForOwner(owner));
            case "my_pending" -> owner == null ? "0" :
                    read(new Key(metric, owner), () -> repo.countDeliveries(owner));
            default -> null;
        };
    }

    private String read(Key key, IntSupplier query) {
        Counter c = counts.asMap().computeIfAbsent(key, ignored -> new Counter());
        synchronized (c) {
            if (!c.loading && System.currentTimeMillis() >= c.refreshAt
                    && plugin.isEnabled() && readers.tryAcquire()) {
                c.loading = true;
                try {
                    plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
                        try {
                            c.value = query.getAsInt();
                        } catch (RuntimeException ex) {
                            plugin.getLogger().fine("Placeholder refresh failed: " + ex);
                        } finally {
                            synchronized (c) {
                                c.refreshAt = System.currentTimeMillis() + 5000L;
                                c.loading = false;
                            }
                            readers.release();
                        }
                    });
                } catch (RuntimeException ex) {
                    c.loading = false;
                    readers.release();
                    if (plugin.isEnabled()) plugin.getLogger().warning("Placeholder scheduler: " + ex);
                }
            }
        }
        return Integer.toString(c.value);
    }
}
