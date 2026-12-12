package dev.ahs.event;

import dev.ahs.model.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.inventory.ItemStack;

public class AuctionBuyEvent extends Event implements Cancellable {
    private static final HandlerList HANDLERS = new HandlerList();
    private boolean cancelled;
    private final Player buyer;
    private final Listing listing;

    public AuctionBuyEvent(Player buyer, Listing listing) {
        this.buyer = buyer;
        this.listing = EventSnapshot.copy(listing);
    }

    public Player getBuyer() { return buyer; }
    public Listing getListing() { return EventSnapshot.copy(listing); }
    public boolean isCancelled() { return cancelled; }
    public void setCancelled(boolean value) { cancelled = value; }
    public HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}
