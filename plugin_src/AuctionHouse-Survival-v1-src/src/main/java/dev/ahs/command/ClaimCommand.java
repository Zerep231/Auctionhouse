package dev.ahs.command;

import dev.ahs.AuctionHousePlugin;
import dev.ahs.config.LanguageManager;
import dev.ahs.gui.GuiManager;
import dev.ahs.model.Delivery;
import dev.ahs.model.DeliveryType;
import dev.ahs.service.AuctionService;
import dev.ahs.util.InventoryUtil;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class ClaimCommand implements CommandExecutor, TabCompleter {
    private final GuiManager gui;
    private final AuctionService service;
    private final LanguageManager lang;

    public ClaimCommand(GuiManager gui, AuctionService service, LanguageManager lang) {
        this.gui     = gui;
        this.service = service;
        this.lang    = lang;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(lang.color(lang.raw("player-only")));
            return true;
        }
        if (!player.hasPermission("auctionhouse.claim")) {
            player.sendMessage(lang.compMsg("no-permission", null));
            return true;
        }
        if (args.length > 0 && args[0].equalsIgnoreCase("all")) {
            claimAll(player);
            return true;
        }
        gui.openClaim(player);
        return true;
    }

    private void claimAll(Player player) {
        if (!player.hasPermission("auctionhouse.claimall")) {
            player.sendMessage(lang.compMsg("no-permission", null));
            return;
        }
        service.loadClaimPageAsync(player, rows -> service.claim(player, rows, true, () -> {}));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1 && "all".startsWith(args[0].toLowerCase())) return List.of("all");
        return List.of();
    }
}
