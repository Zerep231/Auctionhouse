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

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        gui.clearSession(event.getPlayer());
    }
}
