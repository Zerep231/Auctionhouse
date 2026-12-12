package dev.ahs.event;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import java.util.Objects;
import java.util.UUID;

/** Main-thread, non-cancellable notification after the specified mutation succeeds. */
public final class AuctionCommittedEvent extends Event {
    public enum Action { LIST, BUY, CANCEL, EXPIRE, CLAIM }

    private static final HandlerList HANDLERS = new HandlerList();
    private final Action action;
    private final long listingId;
    private final long deliveryId;
    private final UUID ownerId;
    private final UUID buyerId;

    public AuctionCommittedEvent(Action action, long listingId, long deliveryId, UUID ownerId, UUID buyerId) {
        this.action = Objects.requireNonNull(action);
        this.listingId = listingId;
        this.deliveryId = deliveryId;
        this.ownerId = Objects.requireNonNull(ownerId);
        this.buyerId = buyerId;
    }

    public Action getAction() { return action; }
    public long getListingId() { return listingId; }
    public long getDeliveryId() { return deliveryId; }
    /** Delivery recipient for CLAIM, seller for all other actions. */
    public UUID getOwnerId() { return ownerId; }
    /** Only set for BUY. */
    public UUID getBuyerId() { return buyerId; }
    @Override public HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}
