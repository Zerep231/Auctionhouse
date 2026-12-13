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
import dev.ahs.util.ShulkerContents;
import dev.ahs.util.TimeUtil;
import dev.ahs.util.Txt;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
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

    public void closeAll() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            clearSession(player);
            var top = player.getOpenInventory().getTopInventory();
            if (top != null && top.getHolder() instanceof MenuHolder) {
                player.closeInventory();
            }
        }
        sessions.clear();
    }

    public boolean isCurrent(Player player, GuiSession session, long revision) {
        return player.isOnline() && !player.isDead() && sessions.get(player.getUniqueId()) == session
                && revision == session.revision;
    }

    public static void giveOrDrop(Player player, ItemStack item) {
        for (ItemStack left : player.getInventory().addItem(item.clone()).values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), left).setOwner(player.getUniqueId());
        }
    }

    static void returnSellItem(Player player, GuiSession session) {
        ItemStack item = session.sellItem;
        session.sellItem = null;
        session.awaitingPrice = false;
        if (item != null) giveOrDrop(player, item);
    }

    public void clearSession(Player player) {
        GuiSession session = sessions.remove(player.getUniqueId());
        if (session != null) returnSellItem(player, session);
    }

    void handleClose(Player player) {
        GuiSession session = sessions.get(player.getUniqueId());
        if (session != null && !session.suppressCloseHandling) clearSession(player);
    }

    void openShulker(Player player, GuiSession session, Inventory parent, ItemStack box) {
        if (!allowed(player, "preview.shulker") || session.screen == MenuType.SHULKER) return;
        ItemStack[] contents;
        try { contents = ShulkerContents.snapshot(box); }
        catch (RuntimeException ex) {
            player.sendMessage(lang.compMsg("shulker-unavailable", null));
            return;
        }
        MenuHolder holder = new MenuHolder(MenuType.SHULKER);
        Inventory view = Bukkit.createInventory(holder, 36, lang.comp("shulker.title"));
        holder.setInventory(view);
        int occupied = 0;
        int count = 0;
        for (int i = 0; i < contents.length; i++) {
            ItemStack child = contents[i];
            if (child == null || child.getType().isAir()) continue;
            view.setItem(i, child);
            occupied++;
            count += child.getAmount();
        }
        view.setItem(27, GuiItems.button(Material.ARROW, lang.raw("shulker.back")));
        view.setItem(31, GuiItems.button(Material.BOOK, lang.raw("shulker.summary")
                .replace("%slots%", String.valueOf(occupied)).replace("%count%", String.valueOf(count)),
                lang.raw(occupied == 0 ? "shulker.empty" : "shulker.locked")));
        session.previewParent = parent;
        session.screen = MenuType.SHULKER;
        openInventory(player, session, view);
    }

    void backFromShulker(Player player, GuiSession session) {
        Inventory parent = session.previewParent;
        if (parent == null || !(parent.getHolder() instanceof MenuHolder previous)
                || previous.type() == MenuType.SHULKER) { player.closeInventory(); return; }
        session.screen = previous.type();
        openInventory(player, session, parent);
    }

    private void openInventory(Player player, GuiSession session, Inventory inv) {
        if (session.screen != MenuType.SHULKER) session.previewParent = null;
        session.revision++;
        session.awaitingPrice = false;
        session.suppressCloseHandling = true;
        try {
            if (player.openInventory(inv) == null) clearSession(player);
        } catch (RuntimeException ex) {
            clearSession(player);
            throw ex;
        } finally {
            session.suppressCloseHandling = false;
        }
    }

    private boolean allowed(Player player, String node) {
        if (player.hasPermission("auctionhouse." + node)) return true;
        player.sendMessage(lang.compMsg("no-permission", null));
        return false;
    }

    // Resolve both legacy enum names and namespaced registry keys without Sound.valueOf.
    private final Map<String, Optional<Sound>> soundCache = new HashMap<>();

    private Optional<Sound> resolveSound(String name) {
        NamespacedKey id = NamespacedKey.fromString(name.toLowerCase(Locale.ROOT));
        Sound sound = id == null ? null : Registry.SOUND_EVENT.get(id);
        if (sound != null) return Optional.of(sound);
        Optional<Sound> legacy = Registry.SOUND_EVENT.keyStream()
                .filter(key -> key.getNamespace().equals("minecraft"))
                .filter(key -> key.getKey().replace('.', '_').equalsIgnoreCase(name))
                .findFirst().map(Registry.SOUND_EVENT::get);
        if (legacy.isEmpty()) plugin.getLogger().warning("Unknown sound in config.yml: " + name);
        return legacy;
    }

    public void play(Player player, String soundKey) {
        String key = plugin.getConfig().getString("sounds." + soundKey, "UI_BUTTON_CLICK");
        soundCache.computeIfAbsent(key, this::resolveSound)
                .ifPresent(sound -> player.playSound(player.getLocation(), sound, 1f, 1f));
    }

    // ── Browse ───────────────────────────────────────────────────────────────

    public void openBrowse(Player player, int page) {
        GuiSession previous = sessions.get(player.getUniqueId());
        if (previous != null && previous.awaitingPrice) clearSession(player);
        if (!allowed(player, "use")) return;
        GuiSession session = session(player);
        returnSellItem(player, session);
        session.screen = MenuType.BROWSE;
        session.page = Math.max(0, page);
        long revision = ++session.revision;
        service.loadBrowsePageAsync(session.page, session.browseFilterCurrency, session.browseSort, result -> {
            if (isCurrent(player, session, revision)) renderBrowse(player, result);
        });
    }

    private void renderBrowse(Player player, PageResult<Listing> result) {
        if (!player.isOnline()) return;
        GuiSession session = session(player);
        session.screen = MenuType.BROWSE;
        session.page = result.page();
        session.totalPages = Math.max(1, result.totalPages());
        session.currentListings = new ArrayList<>(result.items());
        session.browseSlots.clear();

        String titleRaw = config.gui().getString("titles.browse", "&8Auction House")
                + " &7- " + (result.page() + 1) + "/" + Math.max(1, result.totalPages());
        Component title = Txt.comp(titleRaw);
        MenuHolder holder = new MenuHolder(MenuType.BROWSE);
        Inventory inv = Bukkit.createInventory(holder, 54, title);
        holder.setInventory(inv);

        inv.setItem(4, GuiItems.button(Material.OAK_SIGN, lang.raw("browse.header"),
                result.totalCount() == 0 ? "&7Chưa có tin phù hợp. Thử đổi bộ lọc." : "&f" + result.totalCount() + " tin • Nhấn để xem từng tin.",
                "&7Bán đồ đang cầm: &e/ah sell hand", "&bNhấn để xem thống kê cá nhân",
                lang.raw("shulker.hint")));

        int[] slots = config.gui().getIntegerList("slots.browse.listing").stream().mapToInt(Integer::intValue).toArray();
        List<List<Listing>> groups = groupListings(result.items(),
                plugin.getConfig().getBoolean("gui.group-identical-listings", true));
        for (int i = 0; i < slots.length && i < groups.size(); i++) {
            List<Listing> group = groups.get(i);
            session.browseSlots.put(slots[i], group);
            inv.setItem(slots[i], listingIcon(selectListing(player, group), group.size()));
        }

        String filter = session.browseFilterCurrency == null ? "Tất cả" : service.currencyName(session.browseFilterCurrency);
        inv.setItem(config.gui().getInt("slots.browse.filter", 46), GuiItems.button(Material.HOPPER, "&eLọc: " + filter, "&7Chuột phải để bỏ lọc"));
        inv.setItem(config.gui().getInt("slots.browse.sort", 51), GuiItems.button(Material.COMPARATOR, "&eSắp xếp: " + session.browseSort.label(), "&7Chuột phải để về mới nhất"));
        inv.setItem(config.gui().getInt("slots.browse.previous", 45), pageArrow(session, false));
        inv.setItem(config.gui().getInt("slots.browse.sell",     47), GuiItems.button(Material.EMERALD, "&aĐăng bán"));
        inv.setItem(config.gui().getInt("slots.browse.mine",     48), GuiItems.button(Material.CHEST, "&bTin của tôi"));
        inv.setItem(config.gui().getInt("slots.browse.claim",    49), GuiItems.button(Material.HOPPER, "&dNhận đồ", "&7Mở hộp vật phẩm và tiền bán hàng."));
        inv.setItem(config.gui().getInt("slots.browse.refresh",  50), GuiItems.button(Material.LIME_DYE, "&aLàm mới"));
        inv.setItem(config.gui().getInt("slots.browse.next",     53), pageArrow(session, true));
        if (player.hasPermission("auctionhouse.admin")) {
            inv.setItem(config.gui().getInt("slots.browse.admin", 52), GuiItems.button(Material.BLAZE_ROD, "&cQuản trị"));
        }
        openInventory(player, session(player), inv);
    }

    static List<List<Listing>> groupListings(List<Listing> items, boolean enabled) {
        if (!enabled) return items.stream().map(List::of).toList();
        // ItemStack equality includes amount and components. Keep page order and the original stacks.
        record Offer(ItemStack item, String currency, int price) {}
        Map<Offer, List<Listing>> grouped = new LinkedHashMap<>();
        for (Listing listing : items) {
            Offer key = new Offer(listing.item(), listing.currencyId(), listing.price());
            grouped.computeIfAbsent(key, ignored -> new ArrayList<>()).add(listing);
        }
        return new ArrayList<>(grouped.values());
    }

    static Listing selectListing(Player player, List<Listing> group) {
        return group.stream().filter(l -> !l.ownerUuid().equals(player.getUniqueId()))
                .findFirst().orElse(group.getFirst());
    }

    public void openFilter(Player player) {
        if (!allowed(player, "use")) return;
        GuiSession session = session(player);
        returnSellItem(player, session);
        session.screen = MenuType.FILTER;
        session.filterSlots.clear();
        MenuHolder holder = new MenuHolder(MenuType.FILTER);
        Inventory inv = Bukkit.createInventory(holder, 54, Txt.comp(config.gui().getString("titles.filter", "&8Lọc khoáng sản")));
        holder.setInventory(inv);
        Iterator<CurrencyDefinition> options = currencies.all().iterator();
        for (int slot : config.gui().getIntegerList("slots.currency.currencies")) {
            if (!options.hasNext()) break;
            CurrencyDefinition currency = options.next();
            session.filterSlots.put(slot, currency.id());
            inv.setItem(slot, currencyButton(currency));
        }
        inv.setItem(config.gui().getInt("slots.filter.all", 22), GuiItems.button(Material.CHEST, "&aTất cả"));
        inv.setItem(config.gui().getInt("slots.filter.back", 45), GuiItems.button(Material.BARRIER, lang.raw("mine.back")));
        openInventory(player, session, inv);
    }

    private static ItemStack pageArrow(GuiSession session, boolean next) {
        boolean claims = session.screen == MenuType.CLAIM;
        int pages = claims ? session.claimPages : session.totalPages;
        int target = (claims ? session.claimPage : session.page) + (next ? 1 : -1);
        if (target < 0 || target >= pages)
            return GuiItems.button(Material.PAPER, next ? "&7Đã ở trang cuối" : "&7Đã ở trang đầu");
        return GuiItems.button(Material.ARROW, next ? "&eTrang sau" : "&eTrang trước",
                "&7Trang " + (target + 1) + "/" + pages);
    }

    private static void addDetails(ItemMeta meta, List<String> details) {
        List<Component> lore = new ArrayList<>(Txt.comps(details));
        List<Component> original = meta.lore();
        if (original != null && !original.isEmpty()) {
            // Preserve original components, including styles, within the client lore limit.
            int room = 256 - lore.size();
            if (room > 0) lore.addAll(original.subList(0, Math.min(room, original.size())));
        }
        meta.lore(lore);
    }

    private ItemStack listingIcon(Listing listing, int count) {
        ItemStack item = listing.item().clone();
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;     // guard: should not happen for valid items
        addDetails(meta, List.of(
                "&7Người bán: &f" + listing.ownerName(),
                "&6Tổng giá: &e"       + service.priceText(listing),
                "&7Hết hạn: &f"   + TimeUtil.formatRemaining(listing.expiresAt() - System.currentTimeMillis()),
                ShulkerContents.isBox(item) ? lang.raw("shulker.hint")
                        : count > 1 ? "&e" + count + " tin giống nhau • Nhấn để xem một tin" : "&eNhấn để xem"
        ));
        item.setItemMeta(meta);
        return item;
    }

    // ── Preview ──────────────────────────────────────────────────────────────

    public void openPreview(Player player, Listing listing) {
        GuiSession session = session(player);
        session.selectedListing = listing;
        session.screen = MenuType.PREVIEW;
        Component title = Txt.comp(config.gui().getString("titles.preview", "&8Preview"));
        MenuHolder holder = new MenuHolder(MenuType.PREVIEW);
        Inventory inv = Bukkit.createInventory(holder, 27, title);
        holder.setInventory(inv);

        inv.setItem(config.gui().getInt("slots.preview.item", 13), listing.item().clone());
        if (ShulkerContents.isBox(listing.item()) && player.hasPermission("auctionhouse.preview.shulker")) {
            ItemStack center = listing.item().clone();
            center.editMeta(meta -> addDetails(meta, List.of(lang.raw("shulker.hint"))));
            inv.setItem(config.gui().getInt("slots.preview.item", 13), center);
        }
        String blocked = listing.ownerUuid().equals(player.getUniqueId()) ? "Đây là tin của bạn"
                : !player.hasPermission("auctionhouse.buy") ? "Bạn không có quyền mua"
                : listing.expiresAt() <= System.currentTimeMillis() ? "Tin đã hết hạn"
                : service.currency(listing.currencyId()) == null ? "Khoáng sản không khả dụng" : null;
        inv.setItem(config.gui().getInt("slots.preview.buy", 11), blocked != null
                ? GuiItems.button(Material.BARRIER, "&c" + blocked)
                : GuiItems.button(Material.LIME_WOOL, "&aMua cả chồng ×" + listing.item().getAmount(),
                        "&6Tổng giá: &e" + service.priceText(listing), "&7Nhận vật phẩm bằng /ah claim"));
        inv.setItem(config.gui().getInt("slots.preview.back", 15), GuiItems.button(Material.RED_WOOL,
                lang.raw("preview.back-name")));
        inv.setItem(4, GuiItems.button(Material.PAPER, "&fNgười bán: &e" + listing.ownerName(),
                "&6Tổng giá: &e" + service.priceText(listing),
                "&7Còn lại: &f" + TimeUtil.formatRemaining(listing.expiresAt() - System.currentTimeMillis())));
        openInventory(player, session(player), inv);
    }

    // ── Sell ─────────────────────────────────────────────────────────────────

    public void sellHand(Player player) {
        if (!allowed(player, "sell")) return;
        GuiSession session = session(player);
        if (session.sellItem != null) {
            openSellPlace(player);
            return;
        }
        ItemStack held = player.getInventory().getItemInMainHand();
        if (held.getType().isAir() || held.getAmount() < 1) {
            player.sendMessage(lang.compMsg("no-item", null));
            return;
        }
        if (!service.isSellAllowed(player, held)) {
            player.sendMessage(lang.compMsg("blacklist", null));
            return;
        }
        session.sellItem = held.clone();
        session.sellCurrencyId = null;
        session.sellPrice = 1;
        player.getInventory().setItemInMainHand(null);
        try {
            openSellCurrency(player);
        } catch (RuntimeException ex) {
            clearSession(player);
            throw ex;
        }
    }

    void promptPrice(Player player, GuiSession session) {
        if (session.sellItem == null || session.sellCurrencyId == null) return;
        long revision = ++session.revision;
        session.awaitingPrice = true;
        session.suppressCloseHandling = true;
        try { player.closeInventory(); }
        finally { session.suppressCloseHandling = false; }
        player.sendMessage(Txt.comp("&e/ah price <số> &7• Nhập tổng giá trong 60 giây. &f/ah &7để hủy."));
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (isCurrent(player, session, revision) && session.awaitingPrice) {
                clearSession(player);
                player.sendMessage(Txt.comp("&7Hết thời gian nhập giá. Vật phẩm đã được trả lại."));
            }
        }, 1200L);
    }

    static int parsePrice(String text, int maximum) {
        if (text == null || !text.matches("[0-9]{1,10}")) return -1;
        long amount = Long.parseLong(text);
        return amount > 0 && amount <= maximum ? (int) amount : -1;
    }

    public void setPrice(Player player, String text) {
        if (!allowed(player, "sell")) return;
        GuiSession session = sessions.get(player.getUniqueId());
        if (session == null || session.screen != MenuType.SELL_PRICE || session.sellItem == null
                || session.sellCurrencyId == null || (!session.awaitingPrice
                && !(player.getOpenInventory().getTopInventory().getHolder() instanceof MenuHolder))) {
            player.sendMessage(Txt.comp("&7Chọn khoáng sản rồi nhấn ô giấy ở màn hình đặt giá."));
            return;
        }
        int maximum = plugin.getConfig().getInt("gui.sell-max-price", Integer.MAX_VALUE);
        int price = parsePrice(text, maximum);
        if (price < 1) {
            player.sendMessage(Txt.comp("&c/ah price <số> &7• Giá từ 1 đến " + maximum));
            return;
        }
        session.sellPrice = price;
        openSellPrice(player);
    }

    private ItemStack priceDisplay(GuiSession session) {
        return GuiItems.button(Material.PAPER, "&6Tổng giá: &e" + session.sellPrice + " "
                + service.currencyName(session.sellCurrencyId),
                "&7Áp dụng cho cả chồng vật phẩm.", "&fNhấn để nhập giá bằng &e/ah price <số>");
    }

    public void openSellPlace(Player player) {
        if (!allowed(player, "sell")) return;
        GuiSession session = session(player);
        session.screen = MenuType.SELL_PLACE;
        session.sellCurrencyId = null;
        session.sellPrice = 1;

        Component title = Txt.comp(config.gui().getString("titles.sell-place", "&8Sell - Place Item"));
        MenuHolder holder = new MenuHolder(MenuType.SELL_PLACE);
        Inventory inv = Bukkit.createInventory(holder, 54, title);
        holder.setInventory(inv);

        inv.setItem(config.gui().getInt("slots.sell.item", 13), session.sellItem == null
                ? GuiItems.button(Material.HOPPER, "&eChọn vật phẩm", lang.raw("sell.place-instruction"))
                : session.sellItem.clone());
        inv.setItem(config.gui().getInt("slots.sell.back",  48), GuiItems.button(Material.BARRIER, lang.raw("sell.back")));
        inv.setItem(config.gui().getInt("slots.sell.next",  50), GuiItems.button(Material.LIME_WOOL, lang.raw("sell.next")));
        inv.setItem(config.gui().getInt("slots.sell.clear", 49), GuiItems.button(Material.YELLOW_WOOL, lang.raw("sell.clear")));
        openInventory(player, session(player), inv);
    }

    public void openSellCurrency(Player player) {
        GuiSession session = session(player);
        session.screen = MenuType.SELL_CURRENCY;
        Component title = Txt.comp(config.gui().getString("titles.sell-currency", "&8Sell - Currency"));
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
        addDetails(meta, List.of("&7Chọn khoáng sản này"));
        item.setItemMeta(meta);
        return item;
    }

    public void openSellPrice(Player player) {
        GuiSession session = session(player);
        session.screen = MenuType.SELL_PRICE;
        Component title = Txt.comp(config.gui().getString("titles.sell-price", "&8Sell - Price"));
        MenuHolder holder = new MenuHolder(MenuType.SELL_PRICE);
        Inventory inv = Bukkit.createInventory(holder, 54, title);
        holder.setInventory(inv);

        inv.setItem(13, session.sellItem == null
                ? GuiItems.button(Material.BARRIER, "&cChưa chọn vật phẩm")
                : session.sellItem.clone());
        inv.setItem(config.gui().getInt("slots.price.down-64", 18), GuiItems.button(Material.RED_CONCRETE, "&c-64"));
        inv.setItem(config.gui().getInt("slots.price.down-10", 19), GuiItems.button(Material.RED_WOOL,  "&c-10"));
        inv.setItem(config.gui().getInt("slots.price.down-1",  21), GuiItems.button(Material.RED_DYE,   "&c-1"));
        inv.setItem(config.gui().getInt("slots.price.display", 22), priceDisplay(session));
        inv.setItem(config.gui().getInt("slots.price.up-1",   23), GuiItems.button(Material.LIME_DYE,  "&a+1"));
        inv.setItem(config.gui().getInt("slots.price.up-10",  25), GuiItems.button(Material.LIME_WOOL, "&a+10"));
        inv.setItem(config.gui().getInt("slots.price.up-64",  26), GuiItems.button(Material.GREEN_WOOL, "&a+64"));
        inv.setItem(config.gui().getInt("slots.price.back",   45), GuiItems.button(Material.BARRIER, lang.raw("sell.back")));
        inv.setItem(config.gui().getInt("slots.price.confirm",53), GuiItems.button(Material.EMERALD_BLOCK, "&aXem lại trước khi đăng"));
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
        top.setItem(config.gui().getInt("slots.price.display", 22), priceDisplay(session));
    }

    public void openSellConfirm(Player player) {
        GuiSession session = session(player);
        session.screen = MenuType.SELL_CONFIRM;
        Component title = Txt.comp(config.gui().getString("titles.sell-confirm", "&8Sell - Confirm"));
        MenuHolder holder = new MenuHolder(MenuType.SELL_CONFIRM);
        Inventory inv = Bukkit.createInventory(holder, 27, title);
        holder.setInventory(inv);

        inv.setItem(11, GuiItems.button(Material.LIME_WOOL, lang.raw("sell.confirm")));
        inv.setItem(15, GuiItems.button(Material.RED_WOOL,  lang.raw("sell.cancel")));

        ItemStack center = session.sellItem == null
                ? GuiItems.button(Material.BARRIER, "&cChưa chọn vật phẩm")
                : session.sellItem.clone();
        if (session.sellItem != null && session.sellCurrencyId != null) {
            ItemMeta meta = center.getItemMeta();
            if (meta != null) {
                addDetails(meta, List.of(
                        "&6Tổng giá: &e" + session.sellPrice + " " + service.currencyName(session.sellCurrencyId),
                        "&7Số lượng: &f" + session.sellItem.getAmount()
                ));
                center.setItemMeta(meta);
            }
        }
        inv.setItem(13, center);
        openInventory(player, session(player), inv);
    }

    // ── Mine ─────────────────────────────────────────────────────────────────

    public void openMine(Player player, int page) {
        if (!allowed(player, "mine")) return;
        GuiSession session = session(player);
        returnSellItem(player, session);
        session.screen = MenuType.MINE;
        session.page = Math.max(0, page);
        long revision = ++session.revision;
        service.loadMinePageAsync(player, session.page, result -> {
            if (isCurrent(player, session, revision)) renderMine(player, result);
        });
    }

    private void renderMine(Player player, PageResult<Listing> result) {
        if (!player.isOnline()) return;
        GuiSession session = session(player);
        session.screen = MenuType.MINE;
        session.page = result.page();
        session.totalPages = Math.max(1, result.totalPages());
        session.currentListings = new ArrayList<>(result.items());
        session.mineSlots.clear();

        Component title = Txt.comp(config.gui().getString("titles.mine", "&8My Listings"));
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
        inv.setItem(config.gui().getInt("slots.mine.previous", 45), pageArrow(session, false));
        inv.setItem(config.gui().getInt("slots.mine.back",     48), GuiItems.button(Material.BARRIER,   lang.raw("mine.back")));
        inv.setItem(config.gui().getInt("slots.mine.refresh",  50), GuiItems.button(Material.LIME_DYE,  lang.raw("mine.refresh")));
        inv.setItem(config.gui().getInt("slots.mine.next",     53), pageArrow(session, true));
        openInventory(player, session(player), inv);
    }

    private ItemStack mineIcon(Listing listing) {
        ItemStack item = listing.item().clone();
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        addDetails(meta, List.of(
                "&6Tổng giá: &e"      + service.priceText(listing),
                "&7Còn lại: &f"  + TimeUtil.formatRemaining(listing.expiresAt() - System.currentTimeMillis()),
                "&eNhấn để quản lý"
        ));
        item.setItemMeta(meta);
        return item;
    }

    public void openMineDetail(Player player, Listing listing) {
        GuiSession session = session(player);
        session.selectedListing = listing;
        session.screen = MenuType.MINE_DETAIL;
        Component title = Txt.comp(config.gui().getString("titles.mine-detail", "&8Listing Detail"));
        MenuHolder holder = new MenuHolder(MenuType.MINE_DETAIL);
        Inventory inv = Bukkit.createInventory(holder, 27, title);
        holder.setInventory(inv);

        inv.setItem(config.gui().getInt("slots.mine-detail.remove", 11), GuiItems.button(Material.BARRIER, lang.raw("mine.remove")));
        inv.setItem(13, listing.item().clone());
        inv.setItem(config.gui().getInt("slots.mine-detail.back", 15), GuiItems.button(Material.ARROW, lang.raw("mine.back")));
        openInventory(player, session(player), inv);
    }

    // ── Claim ────────────────────────────────────────────────────────────────

    public void openClaim(Player player) {
        if (!allowed(player, "claim")) return;
        GuiSession session = session(player);
        returnSellItem(player, session);
        session.screen = MenuType.CLAIM;
        long revision = ++session.revision;
        service.loadClaimPageAsync(player, deliveries -> {
            if (isCurrent(player, session, revision)) renderClaim(player, deliveries);
        });
    }

    void renderClaim(Player player, List<Delivery> deliveries) {
        if (!player.isOnline()) return;
        GuiSession session = session(player);
        session.screen = MenuType.CLAIM;
        session.currentDeliveries = new ArrayList<>(deliveries);
        session.claimSlots.clear();

        Component title = Txt.comp(config.gui().getString("titles.claim", "&8Claim Box"));
        MenuHolder holder = new MenuHolder(MenuType.CLAIM);
        Inventory inv = Bukkit.createInventory(holder, 54, title);
        holder.setInventory(inv);

        int[] itemSlots  = config.gui().getIntegerList("slots.claim.item").stream().mapToInt(Integer::intValue).toArray();
        int[] moneySlots = config.gui().getIntegerList("slots.claim.money").stream().mapToInt(Integer::intValue).toArray();

        int items = (int) deliveries.stream().filter(d -> d.type() == DeliveryType.ITEM).count();
        session.claimPages = Math.max(1, Math.max(Math.ceilDiv(items, Math.max(1, itemSlots.length)),
                Math.ceilDiv(deliveries.size() - items, Math.max(1, moneySlots.length))));
        session.claimPage = Math.clamp(session.claimPage, 0, session.claimPages - 1);
        int itemIndex = -session.claimPage * itemSlots.length;
        int moneyIndex = -session.claimPage * moneySlots.length;
        for (Delivery delivery : deliveries) {
            if (itemIndex >= itemSlots.length && moneyIndex >= moneySlots.length) break;
            if (delivery.type() == DeliveryType.ITEM && itemIndex < itemSlots.length) {
                if (itemIndex < 0) { itemIndex++; continue; }
                int slot = itemSlots[itemIndex++];
                session.claimSlots.put(slot, delivery);
                inv.setItem(slot, deliveryIcon(delivery));
            } else if (delivery.type() == DeliveryType.MONEY && moneyIndex < moneySlots.length) {
                if (moneyIndex < 0) { moneyIndex++; continue; }
                int slot = moneySlots[moneyIndex++];
                session.claimSlots.put(slot, delivery);
                inv.setItem(slot, deliveryIcon(delivery));
            }
        }

        if (player.hasPermission("auctionhouse.mine")) {
            inv.setItem(config.gui().getInt("slots.claim.history", 46), GuiItems.button(Material.BOOK, "&eLịch sử đăng bán"));
        }
        if (session.claimPage > 0) inv.setItem(config.gui().getInt("slots.claim.previous", 48),
                pageArrow(session, false));
        if (session.claimPage + 1 < session.claimPages) inv.setItem(config.gui().getInt("slots.claim.next", 50),
                pageArrow(session, true));
        if (player.hasPermission("auctionhouse.claimall")) inv.setItem(config.gui().getInt("slots.claim.claim-all", 49), GuiItems.button(Material.CHEST_MINECART, lang.raw("claim.claim-all")));
        inv.setItem(config.gui().getInt("slots.claim.back",       45), GuiItems.button(Material.BARRIER,        lang.raw("claim.back")));
        openInventory(player, session(player), inv);
    }

    void openClaimDetail(Player player, Delivery delivery) {
        GuiSession session = session(player);
        session.screen = MenuType.CLAIM_DETAIL;
        session.selectedDelivery = delivery;
        MenuHolder holder = new MenuHolder(MenuType.CLAIM_DETAIL);
        Inventory inv = Bukkit.createInventory(holder, 27, Txt.comp("&8Nhận #" + delivery.id()));
        holder.setInventory(inv);
        inv.setItem(11, GuiItems.button(Material.LIME_WOOL, "&aNhận", "&7" + delivery.reason()));
        inv.setItem(13, delivery.item() != null ? delivery.item().clone()
                : GuiItems.button(Material.EMERALD, "&e" + delivery.amount() + " " + service.currencyName(delivery.currencyId())));
        inv.setItem(15, GuiItems.button(Material.BARRIER, lang.raw("claim.back")));
        openInventory(player, session, inv);
    }

    private ItemStack deliveryIcon(Delivery delivery) {
        if (delivery.type() == DeliveryType.ITEM && delivery.item() != null) {
            ItemStack item = delivery.item().clone();
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                addDetails(meta, List.of("&7Nhấn để xem chi tiết"));
                item.setItemMeta(meta);
            }
            return item;
        }
        CurrencyDefinition def = delivery.currencyId() == null ? null : currencies.get(delivery.currencyId());
        Material mat = def == null ? Material.PAPER : def.material();
        String name  = def == null ? delivery.currencyId() : def.name();
        return GuiItems.item(mat, "&e" + name, List.of(
                "&7Số lượng: &f" + delivery.amount(),
                "&7Nhấn để xem chi tiết"
        ));
    }

    // ── Admin ────────────────────────────────────────────────────────────────

    public void openHistory(Player player, int page) {
        if (!allowed(player, "mine")) return;
        GuiSession session = session(player);
        returnSellItem(player, session);
        session.screen = MenuType.HISTORY;
        long revision = ++session.revision;
        service.loadHistoryAsync(player, Math.max(0, page), result -> {
            if (!isCurrent(player, session, revision)) return;
            session.page = result.page();
            session.totalPages = Math.max(1, result.totalPages());
            MenuHolder holder = new MenuHolder(MenuType.HISTORY);
            String title = config.gui().getString("titles.history", "&8Lịch sử đăng bán");
            Inventory inv = Bukkit.createInventory(holder, 54, Txt.comp(title + " " + (session.page + 1) + "/" + session.totalPages));
            holder.setInventory(inv);
            Iterator<Listing> listings = result.items().iterator();
            for (int slot : config.gui().getIntegerList("slots.mine.listing")) {
                if (!listings.hasNext()) break;
                Listing listing = listings.next();
                ItemStack icon = listing.item().clone();
                String state = switch (listing.status()) {
                    case ACTIVE -> "&aĐang bán";
                    case SOLD -> "&bĐã bán";
                    case CANCELLED -> "&cĐã hủy";
                    case EXPIRED -> "&7Hết hạn";
                };
                icon.editMeta(meta -> addDetails(meta, List.of(state, "&7#" + listing.id(), "&7Giá: " + service.priceText(listing))));
                inv.setItem(slot, icon);
            }
            inv.setItem(config.gui().getInt("slots.history.previous", 45), pageArrow(session, false));
            inv.setItem(config.gui().getInt("slots.history.back", 48), GuiItems.button(Material.BARRIER, lang.raw("mine.back")));
            inv.setItem(config.gui().getInt("slots.history.next", 53), pageArrow(session, true));
            openInventory(player, session, inv);
        });
    }

    private <T> void runPlayerQuery(Player player, String permission, java.util.function.Supplier<T> query,
                                   java.util.function.Consumer<T> display) {
        if (!allowed(player, permission)) return;
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            T result;
            try {
                result = query.get();
            } catch (RuntimeException ex) {
                plugin.getLogger().warning("Auction " + permission + " failed: " + ex);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (player.isOnline()) player.sendMessage(lang.compMsg("transaction-error", null));
                });
                return;
            }
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline() && allowed(player, permission)) display.accept(result);
            });
        });
    }

    public void personalStats(Player player) {
        if (!allowed(player, "use")) return;
        var session = session(player);
        long tick = Bukkit.getCurrentTick();
        if (tick < session.nextStatsTick) return;
        session.nextStatsTick = tick + 60;
        UUID id = player.getUniqueId();
        var repo = plugin.auctionRepository();
        record Summary(int active, int pending, List<dev.ahs.repository.AuctionRepository.TradeTotal> totals) {}
        runPlayerQuery(player, "use", () -> new Summary(repo.countActiveForOwner(id),
                repo.countDeliveries(id), repo.tradeTotals(id)), stats -> {
            player.sendMessage(lang.compMsg("personal-summary", Map.of(
                    "active", String.valueOf(stats.active()), "pending", String.valueOf(stats.pending()))));
            for (var t : stats.totals()) {
                player.sendMessage(lang.compMsg("personal-trades", Map.of(
                        "currency", service.currencyName(t.currency()), "sold", Long.toString(t.sold()),
                        "earned", Long.toString(t.earned()), "bought", Long.toString(t.bought()),
                        "spent", Long.toString(t.spent()))));
            }
        });
    }

    public void showStats(Player player) {
        runPlayerQuery(player, "admin", adminService::stats, stats -> {
            player.sendMessage(lang.comp("stats.header"));
            player.sendMessage(lang.compMsg("stats.active-listings", Map.of("count", String.valueOf(stats.activeListings()))));
            player.sendMessage(lang.compMsg("stats.deliveries", Map.of("count", String.valueOf(stats.deliveries()))));
            player.sendMessage(lang.compMsg("stats.database", Map.of("type", stats.dbType())));
        });
    }

    public void cleanup(Player player) {
        runPlayerQuery(player, "cleanup", adminService::cleanup,
                count -> player.sendMessage(lang.compMsg("cleanup-complete", null)));
    }

    public void inspect(Player player, UUID target, String name) {
        record Counts(int listings, int deliveries) {}
        var repository = plugin.auctionRepository();
        runPlayerQuery(player, "inspect", () -> new Counts(repository.countActiveForOwner(target),
                repository.countDeliveries(target)), counts -> {
            player.sendMessage(Component.text(name + " • " + counts.listings() + " tin đang bán • "
                    + counts.deliveries() + " mục chưa nhận"));
        });
    }

    public void openAdmin(Player player) {
        if (!allowed(player, "admin")) return;
        GuiSession session = session(player);
        returnSellItem(player, session);
        session.screen = MenuType.ADMIN;
        Component title = Txt.comp(config.gui().getString("titles.admin", "&8Admin"));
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
        inv.setItem(config.gui().getInt("slots.admin.back",      49), GuiItems.button(Material.BARRIER,        "&cQuay lại"));
        openInventory(player, session(player), inv);
    }
}
