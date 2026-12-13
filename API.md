# zauctionhouse 1.7.0 developer API

Target Paper 26.1.2 and Java 25. Compile against the plugin JAR with Gradle
`compileOnly(files("libs/zauctionhouse-1.7.0.jar"))` or Maven provided scope.
Declare `depend: [zauctionhouse]` in the consumer plugin.yml. Never shade the
API or event classes into the consumer. Use the registered service and the
events documented below. Service, repository and GUI implementation classes
are internal.

## Service lookup

```java
import dev.ahs.api.AuctionHouseApi;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

// Method in your plugin or integration class, called on the main thread.
void showPending(JavaPlugin consumer, Player player) {
    var api = Bukkit.getServicesManager().load(AuctionHouseApi.class);
    if (api == null) return;
    var id = player.getUniqueId();
    api.countPending(id).whenComplete((count, failure) -> {
        if (failure != null) {
            consumer.getLogger().warning("Auction count unavailable: " + failure);
            return;
        }
        if (!consumer.isEnabled()) return;
        Bukkit.getScheduler().runTask(consumer, () -> {
            var online = Bukkit.getPlayer(id);
            if (online != null) online.sendMessage("Pending deliveries: " + count);
        });
    });
}
```

Resolve the service again after a plugin restart. Avoid blocking the server
thread on a result. Completion handlers can run on worker threads. Marshal
Bukkit operations to the server thread. All arguments must be non-null.

| Method | Result |
| --- | --- |
| `countActive()` | All unexpired active listings |
| `countActive(UUID seller)` | Unexpired active listings for the seller |
| `countPending(UUID recipient)` | Unclaimed delivery rows including sale proceeds |

Each read returns a separate `CompletionStage<Integer>` and accepts calls on
any thread. A failed query, disabled provider or full queue completes
exceptionally. Outstanding requests may be cancelled during disable. Cache
frequent scoreboard reads in your plugin. Counts for arbitrary UUIDs are
server-side data. Check viewer permissions before displaying another player's
data.

## Menu requests

Call these methods on the main thread with a live Player. From an inventory
click or drag event defer until the next tick. All methods require
`auctionhouse.use`. Additional permissions are listed below.

| Method | Extra permission |
| --- | --- |
| `openBrowse(player)` | None |
| `openMine(player)`, `openHistory(player)` | `auctionhouse.mine` |
| `openClaim(player)` | `auctionhouse.claim` |
| `openSell(player)` | `auctionhouse.sell` |

False indicates an offline player, missing permission or disabled provider.
True means accepted. Loading or opening can still fail. Calling from a
worker throws IllegalStateException. Menu requests never perform a purchase,
listing, cancellation or claim on the player's behalf.

## Events in dev.ahs.event

`AuctionListEvent`, `AuctionBuyEvent`, `AuctionCancelEvent` and
`AuctionClaimEvent` are cancellable preflight events. Each item, listing and
delivery getter returns a defensive copy. Player references are live. Use
`setCancelled(true)` to veto. Preflight does not imply success.

`AuctionCommittedEvent` is a synchronous, non-cancellable notification.
Use `getAction()`, `getListingId()`, `getDeliveryId()`, `getOwnerId()` and
`getBuyerId()`. Payloads contain only IDs and an enum.

| Action | Owner | Buyer | Delivery ID |
| --- | --- | --- | --- |
| LIST, CANCEL, EXPIRE | Seller | null | 0 |
| BUY | Seller | Buyer | 0 |
| CLAIM | Recipient | null | Claimed delivery |

For a delivery without a source listing the listing ID is zero. Treat
notifications as best effort. They are not replayed after a crash. Keep
handlers short and defer additional GUI requests to the next tick.
