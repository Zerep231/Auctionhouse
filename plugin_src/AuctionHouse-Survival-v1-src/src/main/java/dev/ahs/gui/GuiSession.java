package dev.ahs.gui;

import dev.ahs.model.Delivery;
import dev.ahs.model.Listing;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class GuiSession {
    public final UUID playerId;
    public MenuType screen = MenuType.BROWSE;
    public int page = 0;
    public Listing selectedListing;
    public Delivery selectedDelivery;
    public ItemStack sellItem;
    public String sellCurrencyId;
    public int sellPrice = 1;
    public final Map<Integer, Listing> browseSlots = new LinkedHashMap<>();
    public boolean suppressCloseHandling = false;
    public final Map<Integer, Listing> mineSlots = new LinkedHashMap<>();
    public final Map<Integer, Delivery> claimSlots = new LinkedHashMap<>();
    public List<Listing> currentListings = new ArrayList<>();
    public List<Delivery> currentDeliveries = new ArrayList<>();

    public GuiSession(UUID playerId) {
        this.playerId = playerId;
    }

    public void clearMaps() {
        browseSlots.clear();
        mineSlots.clear();
        claimSlots.clear();
    }
}
