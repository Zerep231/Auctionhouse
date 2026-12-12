package dev.ahs.event;

import dev.ahs.model.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.inventory.ItemStack;

public class AuctionListEvent extends Event implements Cancellable {
    private static final HandlerList HANDLERS = new HandlerList();
    private boolean cancelled;
    private final Player seller;
    private final ItemStack item;
    private final String currencyId;
    private final int price;

    public AuctionListEvent(Player seller, ItemStack item, String currencyId, int price) {
        this.seller = seller;
        this.item = EventSnapshot.copy(item);
        this.currencyId = currencyId;
        this.price = price;
    }

    public Player getSeller() { return seller; }
    public ItemStack getItem() { return EventSnapshot.copy(item); }
    public String getCurrencyId() { return currencyId; }
    public int getPrice() { return price; }
    public boolean isCancelled() { return cancelled; }
    public void setCancelled(boolean value) { cancelled = value; }
    public HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}
