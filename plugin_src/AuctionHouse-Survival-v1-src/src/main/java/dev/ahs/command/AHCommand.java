package dev.ahs.command;

import dev.ahs.AuctionHousePlugin;
import dev.ahs.config.ConfigManager;
import dev.ahs.config.LanguageManager;
import dev.ahs.gui.GuiManager;
import dev.ahs.service.AdminService;
import dev.ahs.service.AuctionService;
import org.bukkit.command.*;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class AHCommand implements CommandExecutor, TabCompleter {
    private final GuiManager gui;
    private final AuctionService service;
    private final AdminService admin;
    private final ConfigManager config;
    private final LanguageManager lang;

    public AHCommand(GuiManager gui, AuctionService service, AdminService admin,
                     ConfigManager config, LanguageManager lang) {
        this.gui    = gui;
        this.service = service;
        this.admin  = admin;
        this.config = config;
        this.lang   = lang;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(lang.color(lang.raw("player-only")));
            return true;
        }
        if (args.length == 0) {
            gui.openBrowse(player, 0);
            return true;
        }
        switch (args[0].toLowerCase()) {
            case "sell" -> {
                if (!player.hasPermission("auctionhouse.sell")) { player.sendMessage(lang.compMsg("no-permission", null)); return true; }
                gui.openSellPlace(player);
            }
            case "mine" -> {
                if (!player.hasPermission("auctionhouse.mine")) { player.sendMessage(lang.compMsg("no-permission", null)); return true; }
                gui.openMine(player, 0);
            }
            case "claim" -> {
                if (!player.hasPermission("auctionhouse.claim")) { player.sendMessage(lang.compMsg("no-permission", null)); return true; }
                gui.openClaim(player);
            }
            case "admin" -> {
                if (!player.hasPermission("auctionhouse.admin")) { player.sendMessage(lang.compMsg("no-permission", null)); return true; }
                gui.openAdmin(player);
            }
            case "reload" -> {
                if (!player.hasPermission("auctionhouse.reload")) { player.sendMessage(lang.compMsg("no-permission", null)); return true; }
                admin.reloadAll().thenRun(() -> org.bukkit.Bukkit.getScheduler().runTask(
                        AuctionHousePlugin.get(), () -> player.sendMessage(lang.compMsg("reload-complete", null))));
            }
            case "backup" -> {
                if (!player.hasPermission("auctionhouse.backup")) { player.sendMessage(lang.compMsg("no-permission", null)); return true; }
                if (admin.backupSQLite() != null) player.sendMessage(lang.compMsg("backup-complete", null));
            }
            case "cleanup" -> {
                if (!player.hasPermission("auctionhouse.cleanup")) { player.sendMessage(lang.compMsg("no-permission", null)); return true; }
                admin.cleanup();
                player.sendMessage(lang.compMsg("cleanup-complete", null));
            }
            case "stats" -> {
                var s = admin.stats();
                player.sendMessage(lang.comp("stats.header"));
                player.sendMessage(lang.compMsg("stats.active-listings", Map.of("count", String.valueOf(s.activeListings()))));
                player.sendMessage(lang.compMsg("stats.deliveries",      Map.of("count", String.valueOf(s.deliveries()))));
                player.sendMessage(lang.compMsg("stats.database",        Map.of("type",  s.dbType())));
            }
            case "inspect" -> {
                if (!player.hasPermission("auctionhouse.inspect")) { player.sendMessage(lang.compMsg("no-permission", null)); return true; }
                if (args.length < 2) {
                    player.sendMessage(lang.compMsg("player-only", null)); // reuse or add usage key
                    return true;
                }
                var target = org.bukkit.Bukkit.getOfflinePlayer(args[1]);
                if (!target.hasPlayedBefore() && !target.isOnline()) {
                    player.sendMessage(lang.comp("player-not-found"));
                    return true;
                }
                int listings   = AuctionHousePlugin.get().auctionRepository().countPlayerListings(target.getUniqueId());
                int deliveries = AuctionHousePlugin.get().auctionRepository().countDeliveries(target.getUniqueId());
                player.sendMessage(lang.compMsg("inspect.header",     Map.of("player",     String.valueOf(target.getName()))));
                player.sendMessage(lang.compMsg("inspect.listings",   Map.of("count",      String.valueOf(listings))));
                player.sendMessage(lang.compMsg("inspect.deliveries", Map.of("count",      String.valueOf(deliveries))));
            }
            default -> gui.openBrowse(player, 0);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String s : List.of("sell", "mine", "claim", "admin", "reload", "backup", "cleanup", "stats", "inspect")) {
                if (s.startsWith(args[0].toLowerCase())) out.add(s);
            }
        }
        return out;
    }
}
