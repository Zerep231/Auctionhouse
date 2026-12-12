package dev.ahs.util;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import dev.ahs.model.BrowseSort;
import dev.ahs.model.PageResult;
import dev.ahs.repository.AuctionRepository.ListingRow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/** Only public, undecorated SQL rows. A concurrent invalidation retires all in-flight keys. */
public final class AuctionCache {
    private record Key(long epoch, String currency, BrowseSort sort, int index, int size) {}
    private final AtomicLong epoch = new AtomicLong();
    private final Cache<Key, PageResult<ListingRow>> pages = CacheBuilder.newBuilder()
            .maximumSize(64).expireAfterWrite(2, TimeUnit.SECONDS).build();

    public PageResult<ListingRow> browse(String currency, BrowseSort sort, int index, int size,
                                         Supplier<PageResult<ListingRow>> loader) {
        Key key = new Key(epoch.get(), currency, sort, index, size);
        var hit = pages.getIfPresent(key);
        if (hit != null) return hit;
        var result = loader.get();
        if (key.epoch == epoch.get()) pages.put(key, result);
        return result;
    }

    public void invalidateAll() {
        epoch.incrementAndGet();
        pages.invalidateAll();
    }
}
