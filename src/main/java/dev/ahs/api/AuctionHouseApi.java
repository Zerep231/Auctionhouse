package dev.ahs.api;

import java.util.UUID;
import java.util.concurrent.CompletionStage;
import org.bukkit.entity.Player;

/** Bukkit service. Counts may be requested on any thread. Menu methods require the main thread. */
public interface AuctionHouseApi {
    /** Number of active, unexpired listings across all sellers. */
    CompletionStage<Integer> countActive();
    /** Number of active, unexpired listings owned by this UUID. */
    CompletionStage<Integer> countActive(UUID seller);
    /** Number of unclaimed deliveries, including sale proceeds. */
    CompletionStage<Integer> countPending(UUID recipient);

    /** True means the request was accepted, not that a menu has finished loading. */
    boolean openBrowse(Player player);
    boolean openMine(Player player);
    boolean openHistory(Player player);
    boolean openClaim(Player player);
    boolean openSell(Player player);
}
