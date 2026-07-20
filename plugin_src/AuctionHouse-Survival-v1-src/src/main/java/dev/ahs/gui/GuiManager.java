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
import dev.ahs.util.Txt;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class GuiManager {
    private final AuctionHousePlugin plugin;
    private final AuctionService service;
    private final AdminService adminService;
    private final CurrencyRegistry currencies;
    private final LanguageManager lang;
    private final ConfigManager config;
    // ConcurrentHashMap: async callbacks (loadBrowsePageAsync etc.) schedule
    // runTask on the main thread but clearSession is also called from onQuit —
    // using CHM avoids any cross-thread visibility issues.
    private final Map<UUID, GuiSession> sessions = new ConcurrentHashMap<>();

    public GuiManager(AuctionHousePlugin plugin, AuctionService service, AdminService adminService,
                      CurrencyRegistry currencies, LanguageManager lang, ConfigManager config) {
        this.plugin = plugin;
        this.service = service;
        this.adminService = adminService;
        this.currencies = currencies;
        this.lang = lang;
        this.config = config;
    }

    public AuctionService getService()        { return service; }
    public AdminService getAdminService()     { return adminService; }
    public CurrencyRegistry getCurrencies()   { return currencies; }
    public LanguageManager getLang()          { return lang; }
    public ConfigManager getConfig()          { return config; }

    public GuiSession session(Player player) {
        return sessions.computeIfAbsent(player.getUniqueId(), GuiSession::new);
    }

    /**
     * Close all open GUIs and wipe the session map (called on plugin disable).
     * Fix #7 — return any staged sell item before clearing the session so
     * players never lose an item when the server shuts down mid-sell flow.
     */
    public void closeAll() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            GuiSession session = sessions.get(player.getUniqueId());
            if (session != null && session.sellItem != null) {
                if (!player.getInventory().addItem(session.sellItem.clone()).isEmpty()) {
                    player.getWorld().dropItemNaturally(player.getLocation(), session.sellItem.clone());
                }
                session.sellItem = null;
            }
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
        } catch (IllegalArgumentException e) {
            plugin.getLogger().warning("[zauctionhouse] Unknown sound '" + key + "' for key '" + soundKey + "' — check config.yml sounds section.");
        }
    }

    // ── Browse ───────────────────────────────────────────────────────────────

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

        String titleRaw = plugin.getConfig().getString("gui.titles.browse", "&8Auction House")
                + " &7- " + (result.page() + 1) + "/" + Math.max(1, result.totalPages());
        Component title = Txt.comp(titleRaw);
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
        inv.setItem(config.gui().getInt("slots.browse.sell",     47), GuiItems.button(Material.EMERALD, "&aSell"));
        inv.setItem(config.gui().getInt("slots.browse.mine",     48), GuiItems.button(Material.CHEST, "&bMine"));
        inv.setItem(config.gui().getInt("slots.browse.claim",    49), GuiItems.button(Material.HOPPER, "&dClaim"));
        inv.setItem(config.gui().getInt("slots.browse.refresh",  50), GuiItems.button(Material.LIME_DYE, "&aRefresh"));
        inv.setItem(config.gui().getInt("slots.browse.next",     53), GuiItems.button(Material.ARROW, "&eNext"));
        if (player.hasPermission("auctionhouse.admin")) {
            inv.setItem(config.gui().getInt("slots.browse.admin", 52), GuiItems.button(Material.BLAZE_ROD, "&cAdmin"));
        }
        openInventory(player, session(player), inv);
    }

    private ItemStack listingIcon(Listing listing) {
        ItemStack item = listing.item().clone();
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;     // guard: should not happen for valid items
        meta.lore(Txt.comps(List.of(
                "&7Người bán: &f" + listing.ownerName(),
                "&7Giá: &f"       + service.priceText(listing),
                "&7Hết hạn: &f"   + TimeUtil.formatRemaining(listing.expiresAt() - System.currentTimeMillis()),
                "&eNhấn để xem"
        )));
        item.setItemMeta(meta);
        return item;
    }

    // ── Preview ──────────────────────────────────────────────────────────────

    public void openPreview(Player player, Listing listing) {
        GuiSession session = session(player);
        session.selectedListing = listing;
        session.screen = MenuType.PREVIEW;
        Component title = Txt.comp(plugin.getConfig().getString("gui.titles.preview", "&8Preview"));
        MenuHolder holder = new MenuHolder(MenuType.PREVIEW);
        Inventory inv = Bukkit.createInventory(holder, 27, title);
        holder.setInventory(inv);

        inv.setItem(config.gui().getInt("slots.preview.item", 13), listing.item().clone());
        inv.setItem(config.gui().getInt("slots.preview.buy",  11), GuiItems.button(Material.LIME_WOOL,
                lang.raw("preview.buy-name"), "&7" + service.priceText(listing)));
        inv.setItem(config.gui().getInt("slots.preview.back", 15), GuiItems.button(Material.RED_WOOL,
                lang.raw("preview.back-name")));
        inv.setItem(4, GuiItems.button(Material.PAPER, lang.color(lang.raw("preview.title")), "&7" + listing.ownerName()));
        openInventory(player, session(player), inv);
    }

    // ── Sell ─────────────────────────────────────────────────────────────────

    public void openSellPlace(Player player) {
        GuiSession session = session(player);
        session.screen = MenuType.SELL_PLACE;
        session.sellCurrencyId = null;
        session.sellPrice = 1;

        Component title = Txt.comp(plugin.getConfig().getString("gui.titles.sell-place", "&8Sell - Place Item"));
        MenuHolder holder = new MenuHolder(MenuType.SELL_PLACE);
        Inventory inv = Bukkit.createInventory(holder, 54, title);
        holder.setInventory(inv);

        inv.setItem(13, session.sellItem == null
                ? GuiItems.button(Material.HOPPER, "&ePlace Item", lang.raw("sell.place-instruction"))
                : session.sellItem.clone());
        inv.setItem(config.gui().getInt("slots.sell.back",  48), GuiItems.button(Material.BARRIER, lang.raw("sell.back")));
        inv.setItem(config.gui().getInt("slots.sell.next",  50), GuiItems.button(Material.LIME_WOOL, lang.raw("sell.next")));
        inv.setItem(config.gui().getInt("slots.sell.clear", 49), GuiItems.button(Material.YELLOW_WOOL, lang.raw("sell.clear")));
        openInventory(player, session(player), inv);
    }

    public void openSellCurrency(Player player) {
        GuiSession session = session(player);
        session.screen = MenuType.SELL_CURRENCY;
        Component title = Txt.comp(plugin.getConfig().getString("gui.titles.sell-currency", "&8Sell - Currency"));
        MenuHolder holder = new MenuHolder(MenuType.SELL_CURRENCY);
        Inventory inv = Bukkit.createInventory(holder, 54, title);
        holder.setInventory(inv);

        int[] slots = config.gui().getIntegerList("slots.currency.currencies").stream().mapToInt(Integer::intValue).toArray();
        int i = 0;
        for (CurrencyDefinition currency : currencies.all()) {
            if (i >= slots.length) break;
            inv.setItem(slots[i++], currencyButton(currency));
        }
        inv.setItem(config.gui().getInt("slots.currency.back", 45), GuiItems.button(Material.BARRIER, lang.raw("sell.back")));
        openInventory(player, session(player), inv);
    }

    private ItemStack currencyButton(CurrencyDefinition currency) {
        ItemStack item = new ItemStack(currency.material());
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.displayName(Txt.comp(currency.name()));
        meta.lore(Txt.comps(List.of("&7Chọn khoáng sản này")));
        item.setItemMeta(meta);
        return item;
    }

    public void openSellPrice(Player player) {
        GuiSession session = session(player);
        session.screen = MenuType.SELL_PRICE;
        Component title = Txt.comp(plugin.getConfig().getString("gui.titles.sell-price", "&8Sell - Price"));
        MenuHolder holder = new MenuHolder(MenuType.SELL_PRICE);
        Inventory inv = Bukkit.createInventory(holder, 54, title);
        holder.setInventory(inv);

        inv.setItem(13, session.sellItem == null
                ? GuiItems.button(Material.BARRIER, "&cNo Item")
                : session.sellItem.clone());
        inv.setItem(config.gui().getInt("slots.price.down-64", 18), GuiItems.button(Material.RED_CONCRETE, "&c-64"));
        inv.setItem(config.gui().getInt("slots.price.down-10", 19), GuiItems.button(Material.RED_WOOL,  "&c-10"));
        inv.setItem(config.gui().getInt("slots.price.down-1",  21), GuiItems.button(Material.RED_DYE,   "&c-1"));
        inv.setItem(config.gui().getInt("slots.price.display", 22), GuiItems.button(Material.PAPER,
                lang.raw("sell.current-price"), "&7" + session.sellPrice));
        inv.setItem(config.gui().getInt("slots.price.up-1",   23), GuiItems.button(Material.LIME_DYE,  "&a+1"));
        inv.setItem(config.gui().getInt("slots.price.up-10",  25), GuiItems.button(Material.LIME_WOOL, "&a+10"));
        inv.setItem(config.gui().getInt("slots.price.up-64",  26), GuiItems.button(Material.GREEN_WOOL, "&a+64"));
        inv.setItem(config.gui().getInt("slots.price.back",   45), GuiItems.button(Material.BARRIER, lang.raw("sell.back")));
        inv.setItem(config.gui().getInt("slots.price.confirm",53), GuiItems.button(Material.EMERALD_BLOCK, lang.raw("sell.confirm")));
        openInventory(player, session(player), inv);
    }

    /**
     * Fix #5 — update only the price-display slot instead of reopening the
     * entire inventory, eliminating the flicker caused by a full GUI rebuild.
     * Called from GuiListener after each +/- button click.
     */
    public void updatePriceDisplay(Player player) {
        org.bukkit.inventory.InventoryView view = player.getOpenInventory();
        org.bukkit.inventory.Inventory top = view.getTopInventory();
        if (!(top.getHolder() instanceof MenuHolder holder) || holder.type() != MenuType.SELL_PRICE) return;
        GuiSession session = session(player);
        top.setItem(config.gui().getInt("slots.price.display", 22),
                GuiItems.button(Material.PAPER, lang.raw("sell.current-price"), "&7" + session.sellPrice));
    }

    public void openSellConfirm(Player player) {
        GuiSession session = session(player);
        session.screen = MenuType.SELL_CONFIRM;
        Component title = Txt.comp(plugin.getConfig().getString("gui.titles.sell-confirm", "&8Sell - Confirm"));
        MenuHolder holder = new MenuHolder(MenuType.SELL_CONFIRM);
        Inventory inv = Bukkit.createInventory(holder, 27, title);
        holder.setInventory(inv);

        inv.setItem(11, GuiItems.button(Material.LIME_WOOL, lang.raw("sell.confirm")));
        inv.setItem(15, GuiItems.button(Material.RED_WOOL,  lang.raw("sell.cancel")));

        ItemStack center = session.sellItem == null
                ? GuiItems.button(Material.BARRIER, "&cNo Item")
                : session.sellItem.clone();
        if (session.sellItem != null && session.sellCurrencyId != null) {
            ItemMeta meta = center.getItemMeta();
            if (meta != null) {
                meta.lore(Txt.comps(List.of(
                        "&7Giá: &f" + session.sellPrice + " " + service.currencyName(session.sellCurrencyId),
                        "&7Currency: &f" + session.sellCurrencyId
                )));
                center.setItemMeta(meta);
            }
        }
        inv.setItem(13, center);
        openInventory(player, session(player), inv);
    }

    // ── Mine ─────────────────────────────────────────────────────────────────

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

        Component title = Txt.comp(plugin.getConfig().getString("gui.titles.mine", "&8My Listings"));
        MenuHolder holder = new MenuHolder(MenuType.MINE);
        Inventory inv = Bukkit.createInventory(holder, 54, title);
        holder.setInventory(inv);

        int[] slots = config.gui().getIntegerList("slots.mine.listing").stream().mapToInt(Integer::intValue).toArray();
        for (int i = 0; i < slots.length && i < result.items().size(); i++) {
            Listing listing = result.items().get(i);
            int slot = slots[i];
            session.mineSlots.put(slot, listing);
            inv.setItem(slot, mineIcon(listing));
        }
        inv.setItem(config.gui().getInt("slots.mine.previous", 45), GuiItems.button(Material.ARROW,     "&ePrevious"));
        inv.setItem(config.gui().getInt("slots.mine.back",     48), GuiItems.button(Material.BARRIER,   lang.raw("mine.back")));
        inv.setItem(config.gui().getInt("slots.mine.refresh",  50), GuiItems.button(Material.LIME_DYE,  lang.raw("mine.refresh")));
        inv.setItem(config.gui().getInt("slots.mine.next",     53), GuiItems.button(Material.ARROW,     "&eNext"));
        openInventory(player, session(player), inv);
    }

    private ItemStack mineIcon(Listing listing) {
        ItemStack item = listing.item().clone();
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.lore(Txt.comps(List.of(
                "&7Giá: &f"      + service.priceText(listing),
                "&7Còn lại: &f"  + TimeUtil.formatRemaining(listing.expiresAt() - System.currentTimeMillis()),
                "&eNhấn để quản lý"
        )));
        item.setItemMeta(meta);
        return item;
    }

    public void openMineDetail(Player player, Listing listing) {
        GuiSession session = session(player);
        session.selectedListing = listing;
        session.screen = MenuType.MINE_DETAIL;
        Component title = Txt.comp(plugin.getConfig().getString("gui.titles.mine-detail", "&8Listing Detail"));
        MenuHolder holder = new MenuHolder(MenuType.MINE_DETAIL);
        Inventory inv = Bukkit.createInventory(holder, 27, title);
        holder.setInventory(inv);

        inv.setItem(11, GuiItems.button(Material.BARRIER, lang.raw("mine.remove")));
        inv.setItem(13, listing.item().clone());
        inv.setItem(15, GuiItems.button(Material.ARROW,   lang.raw("mine.back")));
        openInventory(player, session(player), inv);
    }

    // ── Claim ────────────────────────────────────────────────────────────────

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

        Component title = Txt.comp(plugin.getConfig().getString("gui.titles.claim", "&8Claim Box"));
        MenuHolder holder = new MenuHolder(MenuType.CLAIM);
        Inventory inv = Bukkit.createInventory(holder, 54, title);
        holder.setInventory(inv);

        int[] itemSlots  = config.gui().getIntegerList("slots.claim.item").stream().mapToInt(Integer::intValue).toArray();
        int[] moneySlots = config.gui().getIntegerList("slots.claim.money").stream().mapToInt(Integer::intValue).toArray();

        int itemIndex = 0, moneyIndex = 0;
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
        inv.setItem(config.gui().getInt("slots.claim.back",       45), GuiItems.button(Material.BARRIER,        lang.raw("claim.back")));
        openInventory(player, session(player), inv);
    }

    private ItemStack deliveryIcon(Delivery delivery) {
        if (delivery.type() == DeliveryType.ITEM && delivery.item() != null) {
            ItemStack item = delivery.item().clone();
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                meta.lore(Txt.comps(List.of("&7Nhấn để nhận")));
                item.setItemMeta(meta);
            }
            return item;
        }
        CurrencyDefinition def = currencies.get(delivery.currencyId());
        Material mat = def == null ? Material.PAPER : def.material();
        String name  = def == null ? delivery.currencyId() : def.name();
        return GuiItems.item(mat, "&e" + name, List.of(
                "&7Số lượng: &f" + delivery.amount(),
                "&7Nhấn để nhận"
        ));
    }

    // ── Admin ────────────────────────────────────────────────────────────────

    public void openAdmin(Player player) {
        GuiSession session = session(player);
        session.screen = MenuType.ADMIN;
        Component title = Txt.comp(plugin.getConfig().getString("gui.titles.admin", "&8Admin"));
        MenuHolder holder = new MenuHolder(MenuType.ADMIN);
        Inventory inv = Bukkit.createInventory(holder, 54, title);
        holder.setInventory(inv);

        inv.setItem(config.gui().getInt("slots.admin.reload",    10), GuiItems.button(Material.LIME_WOOL,      lang.raw("admin.reload")));
        inv.setItem(config.gui().getInt("slots.admin.stats",     11), GuiItems.button(Material.BOOK,           lang.raw("admin.stats")));
        inv.setItem(config.gui().getInt("slots.admin.backup",    12), GuiItems.button(Material.BLUE_WOOL,      lang.raw("admin.backup")));
        inv.setItem(config.gui().getInt("slots.admin.cleanup",   13), GuiItems.button(Material.ORANGE_WOOL,    lang.raw("admin.cleanup")));
        inv.setItem(config.gui().getInt("slots.admin.cache",     14), GuiItems.button(Material.PURPLE_WOOL,    lang.raw("admin.cache")));
        inv.setItem(config.gui().getInt("slots.admin.debug",     15), GuiItems.button(Material.REDSTONE_TORCH, lang.raw("admin.debug")));
        inv.setItem(config.gui().getInt("slots.admin.inspect",   16), GuiItems.button(Material.PLAYER_HEAD,    lang.raw("admin.inspect")));
        inv.setItem(config.gui().getInt("slots.admin.reload-db", 19), GuiItems.button(Material.OBSIDIAN,       "&7Reload DB"));
        inv.setItem(config.gui().getInt("slots.admin.migrate",   20), GuiItems.button(Material.COMPARATOR,     "&7Migrate"));
        inv.setItem(config.gui().getInt("slots.admin.back",      49), GuiItems.button(Material.BARRIER,        "&cBack"));
        openInventory(player, session(player), inv);
    }
}
