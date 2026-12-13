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
        switch (args[0].toLowerCase(java.util.Locale.ROOT)) {
            case "sell" -> {
                if (!player.hasPermission("auctionhouse.sell")) { player.sendMessage(lang.compMsg("no-permission", null)); return true; }
                if (args.length == 2 && "hand".equalsIgnoreCase(args[1])) gui.sellHand(player);
                else if (args.length == 1) gui.openSellPlace(player);
                else player.sendMessage("/ah sell [hand]");
            }
            case "price" -> gui.setPrice(player, args.length == 2 ? args[1] : "");
            case "mine" -> {
                if (!player.hasPermission("auctionhouse.mine")) { player.sendMessage(lang.compMsg("no-permission", null)); return true; }
                gui.openMine(player, 0);
            }
            case "history" -> gui.openHistory(player, 0);
            case "filter" -> gui.openFilter(player);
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
                admin.backupAsync(player);
            }
            case "cleanup" -> gui.cleanup(player);
            case "me" -> gui.personalStats(player);
            case "stats" -> gui.showStats(player);
            case "inspect" -> {
                if (!player.hasPermission("auctionhouse.inspect")) { player.sendMessage(lang.compMsg("no-permission", null)); return true; }
                if (args.length != 2) {
                    player.sendMessage("/ah inspect <player>");
                    return true;
                }
                var target = org.bukkit.Bukkit.getOfflinePlayerIfCached(args[1]);
                if (target == null) {
                    player.sendMessage("Không tìm thấy người chơi trong bộ nhớ đệm của máy chủ.");
                    return true;
                }
                gui.inspect(player, target.getUniqueId(), args[1]);
            }
            default -> gui.openBrowse(player, 0);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 2 && args[0].equalsIgnoreCase("sell") && sender.hasPermission("auctionhouse.sell")
                && "hand".startsWith(args[1].toLowerCase(java.util.Locale.ROOT))) return List.of("hand");
        if (args.length == 1) {
            for (String s : List.of("sell", "price", "mine", "history", "filter", "claim", "admin", "reload", "backup", "cleanup", "me", "stats", "inspect")) {
                String node = switch (s) {
                    case "price" -> "sell";
                    case "history" -> "mine";
                    case "stats" -> "admin";
                    case "filter", "me" -> "use";
                    default -> s;
                };
                if (sender.hasPermission("auctionhouse." + node) && s.startsWith(args[0].toLowerCase(java.util.Locale.ROOT))) out.add(s);
            }
        }
        return out;
    }
}
