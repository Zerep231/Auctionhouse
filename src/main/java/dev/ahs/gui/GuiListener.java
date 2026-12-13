package dev.ahs.gui;

import dev.ahs.AuctionHousePlugin;
import dev.ahs.config.CurrencyDefinition;
import dev.ahs.model.Delivery;
import dev.ahs.model.Listing;
import dev.ahs.util.GuiItems;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.Map;

public final class GuiListener implements Listener {
    private final GuiManager gui;
    // Main thread only. Closing and reopening a menu cannot bypass an in-flight payment.
    private final java.util.Set<java.util.UUID> pending = new java.util.HashSet<>();

    public GuiListener(GuiManager gui) {
        this.gui = gui;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof MenuHolder holder)) return;

        boolean blocked = event.isCancelled();
        event.setCancelled(true);
        if (blocked || player.isDead() || event instanceof InventoryCreativeEvent || event.getClick().isCreativeAction()) return;
        int raw = event.getRawSlot();
        if (raw < 0 || (event.getClick() != ClickType.LEFT && event.getClick() != ClickType.RIGHT)) return;
        boolean topClick = raw < top.getSize();
        if (!topClick && holder.type() != MenuType.SELL_PLACE) return;
        GuiSession session = gui.session(player);
        if (session.clickQueued || session.awaitingPrice || pending.contains(player.getUniqueId())) return;
        boolean right = event.getClick() == ClickType.RIGHT;
        int slot = event.getSlot();
        ItemStack snapshot = event.getCurrentItem() == null ? null : event.getCurrentItem().clone();
        long revision = session.revision;
        session.clickQueued = true;
        // InventoryClickEvent cannot safely open a replacement inventory.
        org.bukkit.Bukkit.getScheduler().runTask(AuctionHousePlugin.get(), () -> {
            session.clickQueued = false;
            if (!gui.isCurrent(player, session, revision) || session.screen != holder.type()
                    || player.getOpenInventory().getTopInventory().getHolder() != holder
                    || pending.contains(player.getUniqueId())) return;
            if (!topClick && !java.util.Objects.equals(snapshot, player.getInventory().getItem(slot))) return;
            if (holder.type() == MenuType.SHULKER) {
                if (raw == 27) gui.backFromShulker(player, session);
                return;
            }
            if (right && topClick && dev.ahs.util.ShulkerContents.isBox(snapshot)) {
                if (java.util.Objects.equals(snapshot, top.getItem(raw)))
                    gui.openShulker(player, session, top, snapshot);
                return;
            }
            if (right && holder.type() == MenuType.BROWSE && player.hasPermission("auctionhouse.use")) {
                if (raw == guiCfg().getInt("slots.browse.sort", 51)) {
                    session.browseSort = dev.ahs.model.BrowseSort.NEWEST;
                    gui.openBrowse(player, 0);
                    return;
                }
                if (raw == guiCfg().getInt("slots.browse.filter", 46)) {
                    session.browseFilterCurrency = null;
                    gui.openBrowse(player, 0);
                    return;
                }
            }
            dispatch(player, session, holder, top, topClick, raw, slot, snapshot);
        });
    }

    private void dispatch(Player player, GuiSession session, MenuHolder holder, Inventory top,
                          boolean topClick, int raw, int slot, ItemStack clicked) {
        String permission = switch (holder.type()) {
            case SELL_PLACE, SELL_PRICE, SELL_CONFIRM, SELL_CURRENCY -> "sell";
            case MINE, MINE_DETAIL, HISTORY -> "mine";
            case ADMIN -> "admin";
            case BROWSE, FILTER -> "use";
            case CLAIM, CLAIM_DETAIL -> "claim";
            case PREVIEW, SHULKER -> null;
        };
        if (permission != null && !allowed(player, permission)) return;
        switch (holder.type()) {
            case BROWSE        -> handleBrowse(player, session, raw);
            case PREVIEW       -> handlePreview(player, session, raw);
            case SELL_PLACE    -> handleSellPlace(player, session, top, topClick, raw, slot, clicked);
            case SELL_CURRENCY -> handleSellCurrency(player, session, raw);
            case SELL_PRICE    -> handleSellPrice(player, session, raw);
            case SELL_CONFIRM  -> handleSellConfirm(player, session, raw);
            case MINE          -> handleMine(player, session, raw);
            case MINE_DETAIL   -> handleMineDetail(player, session, raw);
            case FILTER        -> handleFilter(player, session, raw);
            case HISTORY       -> handleHistory(player, session, raw);
            case CLAIM_DETAIL -> {
                if (raw == 15) gui.openClaim(player);
                else if (raw == 11 && session.selectedDelivery != null) {
                    long revision = session.revision;
                    gui.getService().claim(player, List.of(session.selectedDelivery), false, () -> {
                        if (gui.isCurrent(player, session, revision)) gui.openClaim(player);
                    });
                }
            }
            case CLAIM         -> {
                if (raw == guiCfg().getInt("slots.claim.history", 46)) gui.openHistory(player, 0);
                else handleClaim(player, session, raw);
            }
            case ADMIN         -> handleAdmin(player, raw);
        }
    }

    @EventHandler
    public void onCreative(InventoryCreativeEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof MenuHolder) event.setCancelled(true);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Inventory top = event.getView().getTopInventory();
        if (top.getHolder() instanceof MenuHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        gui.handleClose(player);
    }

    private boolean allowed(Player player, String node) {
        if (player.hasPermission("auctionhouse." + node)) return true;
        player.sendMessage(lang().compMsg("no-permission", null));
        return false;
    }

    // ── Browse ───────────────────────────────────────────────────────────────

    private void handleBrowse(Player player, GuiSession session, int raw) {
        if (session.browseSlots.containsKey(raw)) {
            gui.play(player, "click");
            gui.openPreview(player, GuiManager.selectListing(player, session.browseSlots.get(raw)));
            return;
        }
        if (raw == 4) { gui.personalStats(player); return; }
        if      (raw == guiCfg().getInt("slots.browse.previous", 45)) gui.openBrowse(player, Math.max(0, session.page - 1));
        else if (raw == guiCfg().getInt("slots.browse.next",     53)) { if (session.page + 1 < session.totalPages) gui.openBrowse(player, session.page + 1); }
        else if (raw == guiCfg().getInt("slots.browse.filter", 46)) gui.openFilter(player);
        else if (raw == guiCfg().getInt("slots.browse.sort", 51)) {
            session.browseSort = session.browseSort.next();
            gui.openBrowse(player, 0);
        }
        else if (raw == guiCfg().getInt("slots.browse.sell",     47)) gui.openSellPlace(player);
        else if (raw == guiCfg().getInt("slots.browse.mine",     48)) gui.openMine(player, 0);
        else if (raw == guiCfg().getInt("slots.browse.claim",    49)) gui.openClaim(player);
        else if (raw == guiCfg().getInt("slots.browse.refresh",  50)) { gui.getService().cache().invalidateAll(); gui.openBrowse(player, session.page); }
        else if (raw == guiCfg().getInt("slots.browse.admin",    52) && player.hasPermission("auctionhouse.admin"))
            gui.openAdmin(player);
    }

    // ── Preview ──────────────────────────────────────────────────────────────

    private void handleFilter(Player player, GuiSession session, int raw) {
        if (raw == guiCfg().getInt("slots.filter.back", 45)) {
            gui.openBrowse(player, session.page);
            return;
        }
        if (raw == guiCfg().getInt("slots.filter.all", 22)) session.browseFilterCurrency = null;
        else if (session.filterSlots.containsKey(raw)) session.browseFilterCurrency = session.filterSlots.get(raw);
        else return;
        gui.openBrowse(player, 0);
    }

    private void handleHistory(Player player, GuiSession session, int raw) {
        if (raw == guiCfg().getInt("slots.history.previous", 45) && session.page > 0) {
            gui.openHistory(player, session.page - 1);
        } else if (raw == guiCfg().getInt("slots.history.next", 53) && session.page + 1 < session.totalPages) {
            gui.openHistory(player, session.page + 1);
        } else if (raw == guiCfg().getInt("slots.history.back", 48)) {
            if (player.hasPermission("auctionhouse.claim")) gui.openClaim(player);
            else gui.openMine(player, 0);
        }
    }

    private void handlePreview(Player player, GuiSession session, int raw) {
        if (raw == guiCfg().getInt("slots.preview.buy", 11) && session.selectedListing != null) {
            Listing listing = session.selectedListing;
            if (!allowed(player, "buy")) return;
            CurrencyDefinition currency = gui.getCurrencies().get(listing.currencyId());
            if (listing.ownerUuid().equals(player.getUniqueId()) || listing.expiresAt() <= System.currentTimeMillis()
                    || listing.price() <= 0 || currency == null) {
                player.sendMessage(lang().compMsg("purchase-failed", null));
                return;
            }
            pending.add(player.getUniqueId());
            long revision = session.revision;
            gui.getService().purchaseAsync(player, listing, ok -> {
                pending.remove(player.getUniqueId());
                if (!gui.isCurrent(player, session, revision)) return;
                player.sendMessage(lang().compMsg(ok ? "purchase-success" : "purchase-failed", null));
                gui.play(player, ok ? "success" : "error");
                gui.openBrowse(player, session.page);
            });
            return;
        }
        if (raw == guiCfg().getInt("slots.preview.back", 15)) gui.openBrowse(player, session.page);
    }

    // ── Sell – Place ─────────────────────────────────────────────────────────

    private void handleSellPlace(Player player, GuiSession session,
                                  Inventory topInv, boolean topClick, int raw, int slot, ItemStack clicked) {
        int itemSlot = guiCfg().getInt("slots.sell.item", 13);
        if (topClick && raw == itemSlot) {
            // The icon is a copy. Only the escrow owns a returnable stack (including a real hopper).
            if (session.sellItem != null) {
                GuiManager.returnSellItem(player, session);
                topInv.setItem(itemSlot, GuiItems.button(Material.HOPPER, "&eChọn vật phẩm",
                        gui.getLang().raw("sell.place-instruction")));
            }
            return;
        }
        if (!topClick) {
            if (session.sellItem != null || clicked == null || clicked.getType().isAir()
                    || slot < 0 || slot >= player.getInventory().getStorageContents().length) return;
            player.getInventory().setItem(slot, null);
            session.sellItem = clicked;
            topInv.setItem(itemSlot, clicked.clone());
            gui.play(player, "click");
            return;
        }

        if (raw == guiCfg().getInt("slots.sell.clear", 49)) {
            GuiManager.returnSellItem(player, session);
            gui.openSellPlace(player);
            return;
        }
        if (raw == guiCfg().getInt("slots.sell.next", 50)) {
            if (session.sellItem == null) {
                player.sendMessage(lang().compMsg("no-item", null));
                gui.play(player, "error");
                return;
            }
            if (!gui.getService().isSellAllowed(player, session.sellItem)) {
                player.sendMessage(lang().compMsg("blacklist", null));
                gui.play(player, "error");
                return;
            }
            gui.openSellCurrency(player);
            return;
        }
        if (raw == guiCfg().getInt("slots.sell.back", 48)) {
            GuiManager.returnSellItem(player, session);
            gui.openBrowse(player, session.page);
        }
    }

    // ── Sell – Currency ──────────────────────────────────────────────────────

    private void handleSellCurrency(Player player, GuiSession session, int raw) {
        int[] slots = guiCfg().getIntegerList("slots.currency.currencies").stream().mapToInt(Integer::intValue).toArray();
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
        if (raw == guiCfg().getInt("slots.currency.back", 45)) gui.openSellPlace(player);
    }

    // ── Sell – Price ─────────────────────────────────────────────────────────

    private void handleSellPrice(Player player, GuiSession session, int raw) {
        int maxPrice = Math.max(1, AuctionHousePlugin.get().getConfig().getInt("gui.sell-max-price", Integer.MAX_VALUE));
        if (raw == guiCfg().getInt("slots.price.display", 22)) {
            gui.promptPrice(player, session);
            return;
        }
        if      (raw == guiCfg().getInt("slots.price.down-64", 18)) session.sellPrice = Math.max(1, session.sellPrice - 64);
        else if (raw == guiCfg().getInt("slots.price.down-10", 19)) session.sellPrice = Math.max(1, session.sellPrice - 10);
        else if (raw == guiCfg().getInt("slots.price.down-1",  21)) session.sellPrice = Math.max(1, session.sellPrice - 1);
        else if (raw == guiCfg().getInt("slots.price.up-1",   23))  session.sellPrice = (int) Math.min(maxPrice, (long) session.sellPrice + 1);
        else if (raw == guiCfg().getInt("slots.price.up-10",  25))  session.sellPrice = (int) Math.min(maxPrice, (long) session.sellPrice + 10);
        else if (raw == guiCfg().getInt("slots.price.up-64",  26))  session.sellPrice = (int) Math.min(maxPrice, (long) session.sellPrice + 64);
        else if (raw == guiCfg().getInt("slots.price.back",   45)) { gui.openSellCurrency(player); return; }
        else if (raw == guiCfg().getInt("slots.price.confirm",53)) {
            if (session.sellItem == null) { player.sendMessage(lang().compMsg("no-item",       null)); return; }
            if (session.sellCurrencyId == null) { player.sendMessage(lang().compMsg("no-currency",  null)); return; }
            if (session.sellPrice <= 0)  { player.sendMessage(lang().compMsg("invalid-price", null)); return; }
            long remain = gui.getService().sellCooldownRemaining(player);
            if (remain > 0 && !player.hasPermission("auctionhouse.bypass.cooldown")) {
                player.sendMessage(lang().compMsg("cooldown", Map.of("time", String.valueOf((remain + 999) / 1000L))));
                gui.play(player, "error");
                return;
            }
            gui.openSellConfirm(player);
            return;
        } else {
            return;
        }
        // Fix #5 — update only the display slot; avoids full-inventory reopen flicker.
        gui.updatePriceDisplay(player);
    }

    // ── Sell – Confirm ───────────────────────────────────────────────────────

    private void handleSellConfirm(Player player, GuiSession session, int raw) {
        if (raw == 11) { // Confirm
            ItemStack item = session.sellItem == null ? null : session.sellItem.clone();
            if (item == null || item.getType().isAir()) {
                player.sendMessage(lang().compMsg("no-item", null));
                return;
            }
            if (!gui.getService().isSellAllowed(player, item)) {
                player.sendMessage(lang().compMsg("blacklist", null));
                return;
            }
            if (session.sellCurrencyId == null || gui.getCurrencies().get(session.sellCurrencyId) == null) {
                player.sendMessage(lang().compMsg("no-currency", null));
                return;
            }
            if (session.sellPrice <= 0 || session.sellPrice > AuctionHousePlugin.get().getConfig()
                    .getInt("gui.sell-max-price", Integer.MAX_VALUE)) {
                player.sendMessage(lang().compMsg("invalid-price", null));
                return;
            }
            long remaining = gui.getService().sellCooldownRemaining(player);
            if (remaining > 0) {
                player.sendMessage(lang().compMsg("cooldown", Map.of("time", String.valueOf((remaining + 999) / 1000))));
                return;
            }
            session.sellItem = null; // Transfer ownership before dispatch, even if the GUI is closed immediately.
            pending.add(player.getUniqueId());
            long revision = session.revision;
            gui.getService().createListingAsync(player, item, session.sellCurrencyId, session.sellPrice, id -> {
                pending.remove(player.getUniqueId());
                if (!gui.isCurrent(player, session, revision)) return;
                if (id == 0) {
                    int limit = AuctionHousePlugin.get().getConfig().getInt("max-listings-per-player", 10);
                    player.sendMessage(lang().compMsg("listing-limit-reached", Map.of("limit", String.valueOf(limit))));
                } else {
                    player.sendMessage(lang().compMsg(id > 0 ? "listing-created" : "transaction-error", null));
                }
                gui.play(player, id > 0 ? "success" : "error");
                if (id > 0) gui.openBrowse(player, 0);
                else gui.openSellPlace(player);
            });
            return;
        }
        if (raw == 15) { // Cancel
            GuiManager.returnSellItem(player, session);
            gui.openBrowse(player, session.page);
        }
    }

    // ── Mine ─────────────────────────────────────────────────────────────────

    private void handleMine(Player player, GuiSession session, int raw) {
        Listing selected = session.mineSlots.get(raw);
        if (selected != null) { gui.openMineDetail(player, selected); return; }
        if      (raw == guiCfg().getInt("slots.mine.previous", 45)) gui.openMine(player, Math.max(0, session.page - 1));
        else if (raw == guiCfg().getInt("slots.mine.next",     53)) { if (session.page + 1 < session.totalPages) gui.openMine(player, session.page + 1); }
        else if (raw == guiCfg().getInt("slots.mine.refresh",  50)) gui.openMine(player, session.page);
        else if (raw == guiCfg().getInt("slots.mine.back",     48)) gui.openBrowse(player, 0);
    }

    // ── Mine Detail ──────────────────────────────────────────────────────────

    private void handleMineDetail(Player player, GuiSession session, int raw) {
        if (raw == guiCfg().getInt("slots.mine-detail.remove", 11) && session.selectedListing != null) {
            long revision = session.revision;
            pending.add(player.getUniqueId());
            gui.getService().cancelListingAsync(player, session.selectedListing, ok -> {
                pending.remove(player.getUniqueId());
                if (!gui.isCurrent(player, session, revision)) return;
                if (ok) {
                    player.sendMessage(lang().compMsg("listing-cancelled", null));
                    gui.play(player, "success");
                    gui.openMine(player, session.page);
                } else {
                    player.sendMessage(lang().compMsg("purchase-failed", null));
                }
            });
            return;
        }
        if (raw == guiCfg().getInt("slots.mine-detail.back", 15)) gui.openMine(player, session.page);
    }

    // ── Claim ────────────────────────────────────────────────────────────────

    private void handleClaim(Player player, GuiSession session, int raw) {
        Delivery delivery = session.claimSlots.get(raw);
        boolean all = raw == guiCfg().getInt("slots.claim.claim-all", 49);
        if (delivery != null) gui.openClaimDetail(player, delivery);
        else if (raw == guiCfg().getInt("slots.claim.previous", 48) && session.claimPage > 0) {
            session.claimPage--;
            gui.renderClaim(player, session.currentDeliveries);
        } else if (raw == guiCfg().getInt("slots.claim.next", 50) && session.claimPage+1 < session.claimPages) {
            session.claimPage++;
            gui.renderClaim(player, session.currentDeliveries);
        } else if (all) {
            long revision = session.revision;
            gui.getService().claim(player, session.currentDeliveries, true, () -> {
                if (gui.isCurrent(player, session, revision)) gui.openClaim(player);
            });
        } else if (raw == guiCfg().getInt("slots.claim.back", 45)) gui.openBrowse(player, 0);
    }

    // ── Admin ────────────────────────────────────────────────────────────────

    private void handleAdmin(Player player, int raw) {
        if (raw == guiCfg().getInt("slots.admin.reload", 10)) {
            if (!allowed(player, "reload")) return;
            gui.getAdminService().reloadAll().thenRun(() ->
                    org.bukkit.Bukkit.getScheduler().runTask(AuctionHousePlugin.get(), () ->
                            player.sendMessage(lang().compMsg("reload-complete", null))));
        } else if (raw == guiCfg().getInt("slots.admin.stats", 11)) {
            gui.showStats(player);
        } else if (raw == guiCfg().getInt("slots.admin.backup", 12)) {
            if (!allowed(player, "backup")) return;
            gui.getAdminService().backupAsync(player);
        } else if (raw == guiCfg().getInt("slots.admin.cleanup", 13)) {
            gui.cleanup(player);
        } else if (raw == guiCfg().getInt("slots.admin.cache", 14)) {
            gui.getService().cache().invalidateAll();
            player.sendMessage("Đã xóa bộ nhớ đệm đấu giá.");
        } else if (raw == guiCfg().getInt("slots.admin.inspect", 16) && allowed(player, "inspect")) {
            player.sendMessage("/ah inspect <player>");
        } else if (raw == guiCfg().getInt("slots.admin.debug", 15)) {
            if (!allowed(player, "debug")) return;
            gui.getAdminService().toggleDebug();
            player.sendMessage(lang().compMsg(gui.getAdminService().debug() ? "debug-on" : "debug-off", null));
        } else if (raw == guiCfg().getInt("slots.admin.back", 49)) {
            gui.openBrowse(player, 0);
        }
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private org.bukkit.configuration.file.FileConfiguration guiCfg() {
        return AuctionHousePlugin.get().configManager().gui();
    }

    private dev.ahs.config.LanguageManager lang() {
        return AuctionHousePlugin.get().languageManager();
    }

    private int indexOf(int[] slots, int raw) {
        for (int i = 0; i < slots.length; i++) if (slots[i] == raw) return i;
        return -1;
    }
}
