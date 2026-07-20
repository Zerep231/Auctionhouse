package dev.ahs.listener;

import dev.ahs.gui.GuiManager;
import dev.ahs.gui.GuiSession;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

public final class PlayerListener implements Listener {
    private final GuiManager gui;

    public PlayerListener(GuiManager gui) {
        this.gui = gui;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        GuiSession session = gui.session(event.getPlayer());
        if (session.sellItem != null) {
            event.getPlayer().getWorld().dropItemNaturally(event.getPlayer().getLocation(), session.sellItem.clone());
            session.sellItem = null;
        }
        gui.clearSession(event.getPlayer());
    }
}
