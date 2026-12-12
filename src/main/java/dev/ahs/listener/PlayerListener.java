package dev.ahs.listener;

import dev.ahs.gui.GuiManager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

public final class PlayerListener implements Listener {
    private final GuiManager gui;

    public PlayerListener(GuiManager gui) {
        this.gui = gui;
    }

    @EventHandler(priority = org.bukkit.event.EventPriority.HIGH, ignoreCancelled = true)
    public void onDeath(org.bukkit.event.entity.PlayerDeathEvent event) {
        // The escrow may still be held while the price prompt has no visible inventory.
        var player = event.getEntity();
        var session = gui.session(player);
        if (!event.getKeepInventory() && session.sellItem != null) {
            event.getDrops().add(session.sellItem.clone());
            session.sellItem = null;
        }
        gui.clearSession(player);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        gui.clearSession(event.getPlayer());
    }
}
