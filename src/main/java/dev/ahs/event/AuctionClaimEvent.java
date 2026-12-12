package dev.ahs.event;

import dev.ahs.model.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.inventory.ItemStack;

public class AuctionClaimEvent extends Event implements Cancellable {
    private static final HandlerList HANDLERS = new HandlerList();
    private boolean cancelled;
    private final Player player;
    private final Delivery delivery;

    public AuctionClaimEvent(Player player, Delivery delivery) {
        this.player = player;
        this.delivery = EventSnapshot.copy(delivery);
    }

    public Player getPlayer() { return player; }
    public Delivery getDelivery() { return EventSnapshot.copy(delivery); }
    public boolean isCancelled() { return cancelled; }
    public void setCancelled(boolean value) { cancelled = value; }
    public HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}
