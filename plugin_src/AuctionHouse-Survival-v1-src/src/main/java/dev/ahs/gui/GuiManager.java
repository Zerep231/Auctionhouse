package dev.ahs.gui;

import dev.ahs.AuctionHousePlugin;
import dev.ahs.config.BlacklistManager;
import dev.ahs.config.ConfigManager;
import dev.ahs.config.CurrencyDefinition;
import dev.ahs.config.CurrencyRegistry;
import dev.ahs.config.LanguageManager;
import dev.ahs.model.Delivery;
import dev.ahs.model.DeliveryType;
import dev.ahs.model.Listing;
import dev.ahs.model.PageResult;
import dev.ahs.service.AdminService;
import dev.ahs.service.AuctionService;
import dev.ahs.util.GuiItems;
import dev.ahs.util.TimeUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

public final class GuiManager {
    private final AuctionHousePlugin plugin;
    private final AuctionService service;
    private final AdminService adminService;
    private final CurrencyRegistry currencies;
    private final LanguageManager lang;
    private final ConfigManager config;
    private final Map<UUID, GuiSession> sessions = new HashMap<>();

    public GuiManager(AuctionHousePlugin plugin, AuctionService service, AdminService adminService, CurrencyRegistry currencies, LanguageManager lang, ConfigManager config) {
        this.plugin = plugin;
        this.service = service;
        this.adminService = adminService;
        this.currencies = currencies;
        this.lang = lang;
        this.config = config;
    }

    public AuctionService getService() { return service; }
    public AdminService getAdminService() { return adminService; }
    public CurrencyRegistry getCurrencies() { return currencies; }
    public LanguageManager getLang() { return lang; }
    public ConfigManager getConfig() { return config; }

    public GuiSession session(Player player) {
        return sessions.computeIfAbsent(player.getUniqueId(), GuiSession::new);
    }

    public void closeAll() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.closeInventory();
        }
        sessions.clear();
    }

    public void clearSession(Player player) {
        sessions.remove(player.getUniqueId());
    }

    private void openInventory(Player player, GuiSession session, Inventory inv) {
        session.suppressCloseHandling = true;
        player.openInventory(inv);
    }

    public void play(Player player, String soundKey) {
        String key = plugin.getConfig().getString("sounds." + soundKey, "UI_BUTTON_CLICK");
        try {
            player.playSound(player.getLocation(), Sound.valueOf(key), 1f, 1f);
        } catch (IllegalArgumentException ignored) {
        }
    }

    public void openBrowse(Player player, int page) {
        GuiSession session = session(player);
        session.screen = MenuType.BROWSE;
        session.page = Math.max(0, page);
        service.loadBrowsePageAsync(session.page, result -> renderBrowse(player, result));
    }

    private void renderBrowse(Player player, PageResult<Listing> result) {
        if (!player.isOnline()) return;
        GuiSession session = session(player);
        session.screen = MenuType.BROWSE;
        session.page = result.page();
        session.currentListings = new ArrayList<>(result.items());
        session.browseSlots.clear();

        String title = lang.color(plugin.getConfig().getString("gui.titles.browse", "&8Auction House")
                + " &7- " + (result.page() + 1) + "/" + Math.max(1, result.totalPages()));
        MenuHolder holder = new MenuHolder(MenuType.BROWSE);
        Inventory inv = Bukkit.createInventory(holder, 54, title);
        holder.setInventory(inv);

        inv.setItem(4, GuiItems.button(Material.OAK_SIGN, lang.raw("browse.header"), lang.raw("browse.footer")));

        int[] slots = config.gui().getIntegerList("slots.browse.listing").stream().mapToInt(Integer::intValue).toArray();
        for (int i = 0; i < slots.length && i < result.items().size(); i++) {
            Listing listing = result.items().get(i);
            int slot = slots[i];
            session.browseSlots.put(slot, listing);
            inv.setItem(slot, listingIcon(listing));
        }

        inv.setItem(config.gui().getInt("slots.browse.previous", 45), GuiItems.button(Material.ARROW, "&ePrevious"));
        inv.setItem(config.gui().getInt("slots.browse.sell", 47), GuiItems.button(Material.EMERALD, "&aSell"));
        inv.setItem(config.gui().getInt("slots.browse.mine", 48), GuiItems.button(Material.CHEST, "&bMine"));
        inv.setItem(config.gui().getInt("slots.browse.claim", 49), GuiItems.button(Material.HOPPER, "&dClaim"));
        inv.setItem(config.gui().getInt("slots.browse.refresh", 50), GuiItems.button(Material.LIME_DYE, "&aRefresh"));
        inv.setItem(config.gui().getInt("slots.browse.next", 53), GuiItems.button(Material.ARROW, "&eNext"));
        if (player.hasPermission("auctionhouse.admin")) {
            inv.setItem(config.gui().getInt("slots.browse.admin", 52), GuiItems.button(Material.BLAZE_ROD, "&cAdmin"));
        }
        openInventory(player, session(player), inv);
    }

    private ItemStack listingIcon(Listing listing) {
        ItemStack item = listing.item().clone();
        ItemMeta meta = item.getItemMeta();
        List<String> lore = new ArrayList<>();
        lore.add(lang.color("&7Người bán: &f" + listing.ownerName()));
        lore.add(lang.color("&7Giá: &f" + service.priceText(listing)));
        lore.add(lang.color("&7Hết hạn: &f" + TimeUtil.formatRemaining(listing.expiresAt() - System.currentTimeMillis())));
        lore.add(lang.color("&eNhấn để xem"));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    public void openPreview(Player player, Listing listing) {
        GuiSession session = session(player);
        session.selectedListing = listing;
        session.screen = MenuType.PREVIEW;
        MenuHolder holder = new MenuHolder(MenuType.PREVIEW);
        Inventory inv = Bukkit.createInventory(holder, 27, lang.color(plugin.getConfig().getString("gui.titles.preview", "&8Preview")));
        holder.setInventory(inv);

        inv.setItem(config.gui().getInt("slots.preview.item", 13), listing.item().clone());
        inv.setItem(config.gui().getInt("slots.preview.buy", 11), GuiItems.button(Material.LIME_WOOL, lang.raw("preview.buy-name"), "&7" + service.priceText(listing)));
        inv.setItem(config.gui().getInt("slots.preview.back", 15), GuiItems.button(Material.RED_WOOL, lang.raw("preview.back-name")));
        inv.setItem(4, GuiItems.button(Material.PAPER, lang.color(lang.raw("preview.title")), "&7" + listing.ownerName()));
        openInventory(player, session(player), inv);
    }

    public void openSellPlace(Player player) {
        GuiSession session = session(player);
        session.screen = MenuType.SELL_PLACE;
        session.sellCurrencyId = null;
        session.sellPrice = 1;

        MenuHolder holder = new MenuHolder(MenuType.SELL_PLACE);
        Inventory inv = Bukkit.createInventory(holder, 54, lang.color(plugin.getConfig().getString("gui.titles.sell-place", "&8Sell - Place Item")));
        holder.setInventory(inv);

        inv.setItem(13, session.sellItem == null ? GuiItems.button(Material.HOPPER, "&ePlace Item", lang.raw("sell.place-instruction")) : session.sellItem.clone());
        inv.setItem(config.gui().getInt("slots.sell.back", 48), GuiItems.button(Material.BARRIER, lang.raw("sell.back")));
        inv.setItem(config.gui().getInt("slots.sell.next", 50), GuiItems.button(Material.LIME_WOOL, lang.raw("sell.next")));
        inv.setItem(config.gui().getInt("slots.sell.clear", 49), GuiItems.button(Material.YELLOW_WOOL, lang.raw("sell.clear")));
        openInventory(player, session(player), inv);
    }

    public void openSellCurrency(Player player) {
        GuiSession session = session(player);
        session.screen = MenuType.SELL_CURRENCY;
        MenuHolder holder = new MenuHolder(MenuType.SELL_CURRENCY);
        Inventory inv = Bukkit.createInventory(holder, 54, lang.color(plugin.getConfig().getString("gui.titles.sell-currency", "&8Sell - Currency")));
        holder.setInventory(inv);

        int[] slots = config.gui().getIntegerList("slots.currency.currencies").stream().mapToInt(Integer::intValue).toArray();
        int i = 0;
        for (CurrencyDefinition currency : currencies.all()) {
            if (i >= slots.length) break;
            inv.setItem(slots[i], currencyButton(currency));
            i++;
        }
        inv.setItem(config.gui().getInt("slots.currency.back", 45), GuiItems.button(Material.BARRIER, lang.raw("sell.back")));
        openInventory(player, session(player), inv);
    }

    private ItemStack currencyButton(CurrencyDefinition currency) {
        ItemStack item = new ItemStack(currency.material());
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(lang.color(currency.name()));
        meta.setLore(List.of(lang.color("&7Chọn khoáng sản này")));
        item.setItemMeta(meta);
        return item;
    }

    public void openSellPrice(Player player) {
        GuiSession session = session(player);
        session.screen = MenuType.SELL_PRICE;
        MenuHolder holder = new MenuHolder(MenuType.SELL_PRICE);
        Inventory inv = Bukkit.createInventory(holder, 54, lang.color(plugin.getConfig().getString("gui.titles.sell-price", "&8Sell - Price")));
        holder.setInventory(inv);

        inv.setItem(13, session.sellItem == null ? GuiItems.button(Material.BARRIER, "&cNo Item") : session.sellItem.clone());
        inv.setItem(config.gui().getInt("slots.price.down-10", 19), GuiItems.button(Material.RED_WOOL, "&c-10"));
        inv.setItem(config.gui().getInt("slots.price.down-1", 21), GuiItems.button(Material.RED_DYE, "&c-1"));
        inv.setItem(config.gui().getInt("slots.price.display", 22), GuiItems.button(Material.PAPER, lang.raw("sell.current-price"), "&7" + session.sellPrice));
        inv.setItem(config.gui().getInt("slots.price.up-1", 23), GuiItems.button(Material.LIME_DYE, "&a+1"));
        inv.setItem(config.gui().getInt("slots.price.up-10", 25), GuiItems.button(Material.LIME_WOOL, "&a+10"));
        inv.setItem(config.gui().getInt("slots.price.back", 45), GuiItems.button(Material.BARRIER, lang.raw("sell.back")));
        inv.setItem(config.gui().getInt("slots.price.confirm", 53), GuiItems.button(Material.EMERALD_BLOCK, lang.raw("sell.confirm")));
        openInventory(player, session(player), inv);
    }

    public void openSellConfirm(Player player) {
        GuiSession session = session(player);
        session.screen = MenuType.SELL_CONFIRM;
        MenuHolder holder = new MenuHolder(MenuType.SELL_CONFIRM);
        Inventory inv = Bukkit.createInventory(holder, 27, lang.color(plugin.getConfig().getString("gui.titles.sell-confirm", "&8Sell - Confirm")));
        holder.setInventory(inv);

        inv.setItem(11, GuiItems.button(Material.LIME_WOOL, lang.raw("sell.confirm")));
        inv.setItem(13, session.sellItem == null ? GuiItems.button(Material.BARRIER, "&cNo Item") : session.sellItem.clone());
        inv.setItem(15, GuiItems.button(Material.RED_WOOL, lang.raw("sell.cancel")));
        if (session.sellItem != null && session.sellCurrencyId != null) {
            ItemStack center = inv.getItem(13);
            if (center != null) {
                ItemMeta meta = center.getItemMeta();
                meta.setLore(List.of(
                        lang.color("&7Giá: &f" + session.sellPrice + " " + service.currencyName(session.sellCurrencyId)),
                        lang.color("&7Currency: &f" + session.sellCurrencyId)
                ));
                center.setItemMeta(meta);
            }
        }
        openInventory(player, session(player), inv);
    }

    public void openMine(Player player, int page) {
        GuiSession session = session(player);
        session.screen = MenuType.MINE;
        session.page = Math.max(0, page);
        service.loadMinePageAsync(player, session.page, result -> renderMine(player, result));
    }

    private void renderMine(Player player, PageResult<Listing> result) {
        if (!player.isOnline()) return;
        GuiSession session = session(player);
        session.screen = MenuType.MINE;
        session.page = result.page();
        session.currentListings = new ArrayList<>(result.items());
        session.mineSlots.clear();

        MenuHolder holder = new MenuHolder(MenuType.MINE);
        Inventory inv = Bukkit.createInventory(holder, 54, lang.color(plugin.getConfig().getString("gui.titles.mine", "&8My Listings")));
        holder.setInventory(inv);

        int[] slots = config.gui().getIntegerList("slots.mine.listing").stream().mapToInt(Integer::intValue).toArray();
        for (int i = 0; i < slots.length && i < result.items().size(); i++) {
            Listing listing = result.items().get(i);
            int slot = slots[i];
            session.mineSlots.put(slot, listing);
            inv.setItem(slot, mineIcon(listing));
        }
        inv.setItem(config.gui().getInt("slots.mine.previous", 45), GuiItems.button(Material.ARROW, "&ePrevious"));
        inv.setItem(config.gui().getInt("slots.mine.back", 48), GuiItems.button(Material.BARRIER, lang.raw("mine.back")));
        inv.setItem(config.gui().getInt("slots.mine.refresh", 50), GuiItems.button(Material.LIME_DYE, lang.raw("mine.refresh")));
        inv.setItem(config.gui().getInt("slots.mine.next", 53), GuiItems.button(Material.ARROW, "&eNext"));
        openInventory(player, session(player), inv);
    }

    private ItemStack mineIcon(Listing listing) {
        ItemStack item = listing.item().clone();
        ItemMeta meta = item.getItemMeta();
        meta.setLore(List.of(
                lang.color("&7Giá: &f" + service.priceText(listing)),
                lang.color("&7Còn lại: &f" + TimeUtil.formatRemaining(listing.expiresAt() - System.currentTimeMillis())),
                lang.color("&eNhấn để quản lý")
        ));
        item.setItemMeta(meta);
        return item;
    }

    public void openMineDetail(Player player, Listing listing) {
        GuiSession session = session(player);
        session.selectedListing = listing;
        session.screen = MenuType.MINE_DETAIL;
        MenuHolder holder = new MenuHolder(MenuType.MINE_DETAIL);
        Inventory inv = Bukkit.createInventory(holder, 27, lang.color(plugin.getConfig().getString("gui.titles.mine-detail", "&8Listing Detail")));
        holder.setInventory(inv);

        inv.setItem(11, GuiItems.button(Material.BARRIER, lang.raw("mine.remove")));
        inv.setItem(13, listing.item().clone());
        inv.setItem(15, GuiItems.button(Material.ARROW, lang.raw("mine.back")));
        openInventory(player, session(player), inv);
    }

    public void openClaim(Player player) {
        GuiSession session = session(player);
        session.screen = MenuType.CLAIM;
        service.loadClaimPageAsync(player, deliveries -> renderClaim(player, deliveries));
    }

    private void renderClaim(Player player, List<Delivery> deliveries) {
        if (!player.isOnline()) return;
        GuiSession session = session(player);
        session.screen = MenuType.CLAIM;
        session.currentDeliveries = new ArrayList<>(deliveries);
        session.claimSlots.clear();

        MenuHolder holder = new MenuHolder(MenuType.CLAIM);
        Inventory inv = Bukkit.createInventory(holder, 54, lang.color(plugin.getConfig().getString("gui.titles.claim", "&8Claim Box")));
        holder.setInventory(inv);

        int[] itemSlots = config.gui().getIntegerList("slots.claim.item").stream().mapToInt(Integer::intValue).toArray();
        int[] moneySlots = config.gui().getIntegerList("slots.claim.money").stream().mapToInt(Integer::intValue).toArray();

        int itemIndex = 0;
        int moneyIndex = 0;
        for (Delivery delivery : deliveries) {
            ItemStack icon = deliveryIcon(delivery);
            if (delivery.type() == DeliveryType.ITEM && itemIndex < itemSlots.length) {
                int slot = itemSlots[itemIndex++];
                session.claimSlots.put(slot, delivery);
                inv.setItem(slot, icon);
            } else if (delivery.type() == DeliveryType.MONEY && moneyIndex < moneySlots.length) {
                int slot = moneySlots[moneyIndex++];
                session.claimSlots.put(slot, delivery);
                inv.setItem(slot, icon);
            }
        }

        inv.setItem(config.gui().getInt("slots.claim.claim-all", 49), GuiItems.button(Material.CHEST_MINECART, lang.raw("claim.claim-all")));
        inv.setItem(config.gui().getInt("slots.claim.back", 45), GuiItems.button(Material.BARRIER, lang.raw("claim.back")));
        openInventory(player, session(player), inv);
    }

    private ItemStack deliveryIcon(Delivery delivery) {
        if (delivery.type() == DeliveryType.ITEM && delivery.item() != null) {
            ItemStack item = delivery.item().clone();
            ItemMeta meta = item.getItemMeta();
            meta.setLore(List.of(lang.color("&7Nhấn để nhận")));
            item.setItemMeta(meta);
            return item;
        }
        CurrencyDefinition def = currencies.get(delivery.currencyId());
        Material mat = def == null ? Material.PAPER : def.material();
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(lang.color("&e" + (def == null ? delivery.currencyId() : def.name())));
        meta.setLore(List.of(lang.color("&7Số lượng: &f" + delivery.amount()), lang.color("&7Nhấn để nhận")));
        item.setItemMeta(meta);
        return item;
    }

    public void openAdmin(Player player) {
        GuiSession session = session(player);
        session.screen = MenuType.ADMIN;
        MenuHolder holder = new MenuHolder(MenuType.ADMIN);
        Inventory inv = Bukkit.createInventory(holder, 54, lang.color(plugin.getConfig().getString("gui.titles.admin", "&8Admin")));
        holder.setInventory(inv);

        inv.setItem(config.gui().getInt("slots.admin.reload", 10), GuiItems.button(Material.LIME_WOOL, lang.raw("admin.reload")));
        inv.setItem(config.gui().getInt("slots.admin.stats", 11), GuiItems.button(Material.BOOK, lang.raw("admin.stats")));
        inv.setItem(config.gui().getInt("slots.admin.backup", 12), GuiItems.button(Material.BLUE_WOOL, lang.raw("admin.backup")));
        inv.setItem(config.gui().getInt("slots.admin.cleanup", 13), GuiItems.button(Material.ORANGE_WOOL, lang.raw("admin.cleanup")));
        inv.setItem(config.gui().getInt("slots.admin.cache", 14), GuiItems.button(Material.PURPLE_WOOL, lang.raw("admin.cache")));
        inv.setItem(config.gui().getInt("slots.admin.debug", 15), GuiItems.button(Material.REDSTONE_TORCH, lang.raw("admin.debug")));
        inv.setItem(config.gui().getInt("slots.admin.inspect", 16), GuiItems.button(Material.PLAYER_HEAD, lang.raw("admin.inspect")));
        inv.setItem(config.gui().getInt("slots.admin.reload-db", 19), GuiItems.button(Material.OBSIDIAN, "&7Reload DB"));
        inv.setItem(config.gui().getInt("slots.admin.migrate", 20), GuiItems.button(Material.COMPARATOR, "&7Migrate"));
        inv.setItem(config.gui().getInt("slots.admin.back", 49), GuiItems.button(Material.BARRIER, lang.color("&cBack")));
        openInventory(player, session(player), inv);
    }
}
