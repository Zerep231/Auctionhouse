package dev.ahs.gui;

import dev.ahs.AuctionHousePlugin;
import dev.ahs.config.CurrencyDefinition;
import dev.ahs.model.Delivery;
import dev.ahs.model.DeliveryType;
import dev.ahs.model.Listing;
import dev.ahs.util.GuiItems;
import dev.ahs.util.InventoryUtil;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class GuiListener implements Listener {
    private final GuiManager gui;

    public GuiListener(GuiManager gui) {
        this.gui = gui;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof MenuHolder holder)) return;

        event.setCancelled(true);
        GuiSession session = gui.session(player);
        int raw = event.getRawSlot();
        ItemStack clicked = event.getCurrentItem();
        boolean topClick = raw < top.getSize();

        switch (holder.type()) {
            case BROWSE -> handleBrowse(player, session, raw);
            case PREVIEW -> handlePreview(player, session, raw);
            case SELL_PLACE -> handleSellPlace(player, session, event, topClick, raw, clicked);
            case SELL_CURRENCY -> handleSellCurrency(player, session, raw);
            case SELL_PRICE -> handleSellPrice(player, session, raw);
            case SELL_CONFIRM -> handleSellConfirm(player, session, raw);
            case MINE -> handleMine(player, session, raw);
            case MINE_DETAIL -> handleMineDetail(player, session, raw);
            case CLAIM -> handleClaim(player, session, raw);
            case ADMIN -> handleAdmin(player, raw);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        Inventory top = event.getView().getTopInventory();
        if (top.getHolder() instanceof MenuHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof MenuHolder)) {
            gui.clearSession(player);
            return;
        }

        GuiSession session = gui.session(player);
        if (session.suppressCloseHandling) {
            session.suppressCloseHandling = false;
            return;
        }

        if (session.sellItem != null) {
            if (!player.getInventory().addItem(session.sellItem.clone()).isEmpty()) {
                player.getWorld().dropItemNaturally(player.getLocation(), session.sellItem.clone());
            }
            session.sellItem = null;
        }
        session.clearMaps();
        gui.clearSession(player);
    }

    private void handleBrowse(Player player, GuiSession session, int raw) {
        Integer pageSlot = null;
        for (var entry : session.browseSlots.entrySet()) {
            if (entry.getKey() == raw) {
                pageSlot = raw;
                break;
            }
        }
        if (pageSlot != null) {
            gui.play(player, "click");
            gui.openPreview(player, session.browseSlots.get(pageSlot));
            return;
        }
        if (raw == guiConfig().getInt("slots.browse.previous", 45)) gui.openBrowse(player, Math.max(0, session.page - 1));
        else if (raw == guiConfig().getInt("slots.browse.next", 53)) gui.openBrowse(player, session.page + 1);
        else if (raw == guiConfig().getInt("slots.browse.sell", 47)) gui.openSellPlace(player);
        else if (raw == guiConfig().getInt("slots.browse.mine", 48)) gui.openMine(player, 0);
        else if (raw == guiConfig().getInt("slots.browse.claim", 49)) gui.openClaim(player);
        else if (raw == guiConfig().getInt("slots.browse.refresh", 50)) gui.openBrowse(player, session.page);
        else if (raw == guiConfig().getInt("slots.browse.admin", 52) && player.hasPermission("auctionhouse.admin")) gui.openAdmin(player);
    }

    private void handlePreview(Player player, GuiSession session, int raw) {
        if (raw == guiConfig().getInt("slots.preview.buy", 11) && session.selectedListing != null) {
            Listing listing = session.selectedListing;
            if (!gui.getService().takeCurrency(player, listing.currencyId(), listing.price())) {
                player.sendMessage(AuctionHousePlugin.get().languageManager().msg("no-currency", null));
                gui.play(player, "error");
                return;
            }
            gui.getService().purchaseAsync(player, listing, ok -> {
                if (ok) {
                    player.sendMessage(AuctionHousePlugin.get().languageManager().msg("purchase-success", null));
                    gui.play(player, "success");
                    gui.openBrowse(player, session.page);
                } else {
                    // refund currency
                    CurrencyDefinition def = gui.getCurrencies().get(listing.currencyId());
                    if (def != null) {
                        player.getInventory().addItem(new ItemStack(def.material(), listing.price()));
                    }
                    player.sendMessage(AuctionHousePlugin.get().languageManager().msg("purchase-failed", null));
                    gui.play(player, "error");
                    gui.openBrowse(player, session.page);
                }
            });
            return;
        }
        if (raw == guiConfig().getInt("slots.preview.back", 15)) gui.openBrowse(player, session.page);
    }

    private void handleSellPlace(Player player, GuiSession session, InventoryClickEvent event, boolean topClick, int raw, ItemStack clicked) {
        Inventory topInv = event.getView().getTopInventory();

        if (topClick && raw == 13) {
            ItemStack current = topInv.getItem(13);
            if (event.getCursor() != null && !event.getCursor().getType().isAir()) {
                session.sellItem = event.getCursor().clone();
                event.setCursor(null);
                topInv.setItem(13, session.sellItem.clone());
                gui.play(player, "click");
                return;
            }
            if (current != null && !current.getType().isAir() && current.getType() != Material.HOPPER) {
                if (!player.getInventory().addItem(current.clone()).isEmpty()) {
                    player.getWorld().dropItemNaturally(player.getLocation(), current.clone());
                }
                session.sellItem = null;
                topInv.setItem(13, GuiItems.button(Material.HOPPER, "&ePlace Item", gui.getLang().raw("sell.place-instruction")));
                return;
            }
            return;
        }

        if (!topClick && session.sellItem == null && clicked != null && !clicked.getType().isAir()) {
            session.sellItem = clicked.clone();
            if (event.getClickedInventory() != null) {
                event.getClickedInventory().setItem(event.getSlot(), null);
            }
            topInv.setItem(13, session.sellItem.clone());
            gui.play(player, "click");
            return;
        }

        if (raw == guiConfig().getInt("slots.sell.clear", 49)) {
            if (session.sellItem != null) {
                if (!player.getInventory().addItem(session.sellItem.clone()).isEmpty()) {
                    player.getWorld().dropItemNaturally(player.getLocation(), session.sellItem.clone());
                }
                session.sellItem = null;
            }
            gui.openSellPlace(player);
            return;
        }
        if (raw == guiConfig().getInt("slots.sell.next", 50)) {
            if (session.sellItem == null) {
                player.sendMessage(AuctionHousePlugin.get().languageManager().msg("no-item", null));
                gui.play(player, "error");
                return;
            }
            if (!gui.getService().isSellAllowed(player, session.sellItem)) {
                player.sendMessage(AuctionHousePlugin.get().languageManager().msg("blacklist", null));
                gui.play(player, "error");
                return;
            }
            gui.openSellCurrency(player);
            return;
        }
        if (raw == guiConfig().getInt("slots.sell.back", 48)) {
            if (session.sellItem != null) {
                if (!player.getInventory().addItem(session.sellItem.clone()).isEmpty()) {
                    player.getWorld().dropItemNaturally(player.getLocation(), session.sellItem.clone());
                }
                session.sellItem = null;
            }
            gui.openBrowse(player, session.page);
        }
    }

    private void handleSellCurrency(Player player, GuiSession session, int raw) {
        int[] slots = guiConfig().getIntegerList("slots.currency.currencies").stream().mapToInt(Integer::intValue).toArray();
        int index = indexOf(slots, raw);
        if (index >= 0) {
            var all = gui.getCurrencies().all().stream().toList();
            if (index < all.size()) {
                session.sellCurrencyId = all.get(index).id();
                gui.play(player, "click");
                gui.openSellPrice(player);
                return;
            }
        }
        if (raw == guiConfig().getInt("slots.currency.back", 45)) gui.openSellPlace(player);
    }

    private void handleSellPrice(Player player, GuiSession session, int raw) {
        if (raw == guiConfig().getInt("slots.price.down-10", 19)) session.sellPrice = Math.max(1, session.sellPrice - 10);
        else if (raw == guiConfig().getInt("slots.price.down-1", 21)) session.sellPrice = Math.max(1, session.sellPrice - 1);
        else if (raw == guiConfig().getInt("slots.price.up-1", 23)) session.sellPrice = Math.min(AuctionHousePlugin.get().getConfig().getInt("gui.sell-max-price", Integer.MAX_VALUE), session.sellPrice + 1);
        else if (raw == guiConfig().getInt("slots.price.up-10", 25)) session.sellPrice = Math.min(AuctionHousePlugin.get().getConfig().getInt("gui.sell-max-price", Integer.MAX_VALUE), session.sellPrice + 10);
        else if (raw == guiConfig().getInt("slots.price.back", 45)) {
            gui.openSellCurrency(player);
            return;
        } else if (raw == guiConfig().getInt("slots.price.confirm", 53)) {
            if (session.sellItem == null) {
                player.sendMessage(AuctionHousePlugin.get().languageManager().msg("no-item", null));
                return;
            }
            if (session.sellCurrencyId == null) {
                player.sendMessage(AuctionHousePlugin.get().languageManager().msg("no-currency", null));
                return;
            }
            if (session.sellPrice <= 0) {
                player.sendMessage(AuctionHousePlugin.get().languageManager().msg("invalid-price", null));
                return;
            }
            long remain = gui.getService().sellCooldownRemaining(player);
            if (remain > 0 && !player.hasPermission("auctionhouse.bypass.cooldown")) {
                long sec = remain / 1000L;
                player.sendMessage(AuctionHousePlugin.get().languageManager().msg("cooldown", Map.of("time", String.valueOf(sec))));
                gui.play(player, "error");
                return;
            }
            gui.openSellConfirm(player);
            return;
        } else {
            return;
        }
        gui.openSellPrice(player);
    }

    private void handleSellConfirm(Player player, GuiSession session, int raw) {
        if (raw == 11) {
            ItemStack item = session.sellItem == null ? null : session.sellItem.clone();
            if (item == null || item.getType().isAir()) {
                player.sendMessage(AuctionHousePlugin.get().languageManager().msg("no-item", null));
                return;
            }
            gui.getService().createListingAsync(player, item, session.sellCurrencyId, session.sellPrice, id -> {
                if (id > 0) {
                    session.sellItem = null;
                    player.sendMessage(AuctionHousePlugin.get().languageManager().msg("listing-created", null));
                    gui.play(player, "success");
                    gui.openBrowse(player, 0);
                } else {
                    session.sellItem = null;
                    if (!player.getInventory().addItem(item.clone()).isEmpty()) {
                        player.getWorld().dropItemNaturally(player.getLocation(), item.clone());
                    }
                    player.sendMessage(AuctionHousePlugin.get().languageManager().msg("purchase-failed", null));
                    gui.play(player, "error");
                    gui.openSellPlace(player);
                }
            });
            return;
        }
        if (raw == 15) {
            if (session.sellItem != null) {
                if (!player.getInventory().addItem(session.sellItem.clone()).isEmpty()) {
                    player.getWorld().dropItemNaturally(player.getLocation(), session.sellItem.clone());
                }
                session.sellItem = null;
            }
            gui.openBrowse(player, session.page);
        }
    }

    private void handleMine(Player player, GuiSession session, int raw) {
        Listing selected = session.mineSlots.get(raw);
        if (selected != null) {
            gui.openMineDetail(player, selected);
            return;
        }
        if (raw == guiConfig().getInt("slots.mine.previous", 45)) gui.openMine(player, Math.max(0, session.page - 1));
        else if (raw == guiConfig().getInt("slots.mine.next", 53)) gui.openMine(player, session.page + 1);
        else if (raw == guiConfig().getInt("slots.mine.refresh", 50)) gui.openMine(player, session.page);
        else if (raw == guiConfig().getInt("slots.mine.back", 48)) gui.openBrowse(player, 0);
    }

    private void handleMineDetail(Player player, GuiSession session, int raw) {
        if (raw == guiConfig().getInt("slots.mine-detail.remove", 11) && session.selectedListing != null) {
            gui.getService().cancelListingAsync(player, session.selectedListing, ok -> {
                if (ok) {
                    player.sendMessage(AuctionHousePlugin.get().languageManager().msg("listing-cancelled", null));
                    gui.play(player, "success");
                    gui.openMine(player, session.page);
                } else {
                    player.sendMessage(AuctionHousePlugin.get().languageManager().msg("purchase-failed", null));
                }
            });
            return;
        }
        if (raw == guiConfig().getInt("slots.mine-detail.back", 15)) gui.openMine(player, session.page);
    }

    private void handleClaim(Player player, GuiSession session, int raw) {
        Delivery delivery = session.claimSlots.get(raw);
        if (delivery != null) {
            claimOne(player, session, delivery, true);
            return;
        }
        if (raw == guiConfig().getInt("slots.claim.claim-all", 49)) {
            List<Delivery> copy = new ArrayList<>(session.currentDeliveries);
            for (Delivery d : copy) {
                claimOne(player, session, d, false);
            }
            return;
        }
        if (raw == guiConfig().getInt("slots.claim.back", 45)) gui.openBrowse(player, 0);
    }

    private void claimOne(Player player, GuiSession session, Delivery delivery, boolean refreshAfter) {
        session.claimSlots.values().remove(delivery);

        ItemStack toGive;
        if (delivery.type() == DeliveryType.ITEM) {
            toGive = delivery.item().clone();
        } else {
            CurrencyDefinition def = gui.getCurrencies().get(delivery.currencyId());
            if (def == null) return;
            toGive = new ItemStack(def.material(), delivery.amount());
        }

        if (!InventoryUtil.canFit(player, toGive)) {
            player.sendMessage(AuctionHousePlugin.get().languageManager().msg("inventory-full", null));
            return;
        }

        player.getInventory().addItem(toGive.clone());
        gui.getService().claimDeliveryAsync(player, delivery, ok -> {
            if (ok) {
                player.sendMessage(AuctionHousePlugin.get().languageManager().msg("claim-success", Map.of("count", "1")));
                gui.play(player, "success");
                if (refreshAfter) {
                    gui.openClaim(player);
                }
            } else {
                player.getInventory().removeItem(toGive);
            }
        });
    }

    private void handleAdmin(Player player, int raw) {
        if (raw == guiConfig().getInt("slots.admin.reload", 10)) {
            gui.getAdminService().reloadAll().thenRun(() -> org.bukkit.Bukkit.getScheduler().runTask(AuctionHousePlugin.get(), () -> player.sendMessage(AuctionHousePlugin.get().languageManager().msg("reload-complete", null))));
        } else if (raw == guiConfig().getInt("slots.admin.stats", 11)) {
            var s = gui.getAdminService().stats();
            player.sendMessage(AuctionHousePlugin.get().languageManager().raw("stats.header"));
            player.sendMessage(AuctionHousePlugin.get().languageManager().msg("stats.active-listings", Map.of("count", String.valueOf(s.activeListings()))));
            player.sendMessage(AuctionHousePlugin.get().languageManager().msg("stats.deliveries", Map.of("count", String.valueOf(s.deliveries()))));
            player.sendMessage(AuctionHousePlugin.get().languageManager().msg("stats.database", Map.of("type", s.dbType())));
        } else if (raw == guiConfig().getInt("slots.admin.backup", 12)) {
            var file = gui.getAdminService().backupSQLite();
            if (file != null) player.sendMessage(AuctionHousePlugin.get().languageManager().msg("backup-complete", null));
        } else if (raw == guiConfig().getInt("slots.admin.cleanup", 13)) {
            gui.getAdminService().cleanup();
            player.sendMessage(AuctionHousePlugin.get().languageManager().msg("cleanup-complete", null));
        } else if (raw == guiConfig().getInt("slots.admin.debug", 15)) {
            gui.getAdminService().toggleDebug();
            player.sendMessage(AuctionHousePlugin.get().languageManager().msg(gui.getAdminService().debug() ? "debug-on" : "debug-off", null));
        } else if (raw == guiConfig().getInt("slots.admin.back", 49)) {
            gui.openBrowse(player, 0);
        }
    }

    private org.bukkit.configuration.file.FileConfiguration guiConfig() {
        return AuctionHousePlugin.get().configManager().gui();
    }

    private int indexOf(int[] slots, int raw) {
        for (int i = 0; i < slots.length; i++) if (slots[i] == raw) return i;
        return -1;
    }
}
