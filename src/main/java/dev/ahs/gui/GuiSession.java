package dev.ahs.gui;

import dev.ahs.model.BrowseSort;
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
    public int claimPage;
    public int claimPages = 1;
    public int page = 0;
    public Listing selectedListing;
    public Delivery selectedDelivery;
    public ItemStack sellItem;
    public String sellCurrencyId;
    public int sellPrice = 1;
    public BrowseSort browseSort = BrowseSort.NEWEST;
    public String browseFilterCurrency;
    public final Map<Integer, String> filterSlots = new LinkedHashMap<>();
    public final Map<Integer, List<Listing>> browseSlots = new LinkedHashMap<>();
    public long revision;
    boolean awaitingPrice;
    boolean clickQueued;
    org.bukkit.inventory.Inventory previewParent;
    long nextStatsTick;
    public int totalPages = 1;
    public boolean suppressCloseHandling = false;
    public final Map<Integer, Listing> mineSlots = new LinkedHashMap<>();
    public final Map<Integer, Delivery> claimSlots = new LinkedHashMap<>();
    public List<Listing> currentListings = new ArrayList<>();
    public List<Delivery> currentDeliveries = new ArrayList<>();

    public GuiSession(UUID playerId) {
        this.playerId = playerId;
    }
}
