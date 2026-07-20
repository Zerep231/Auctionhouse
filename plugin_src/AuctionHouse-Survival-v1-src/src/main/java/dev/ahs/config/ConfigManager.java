package dev.ahs.config;

import dev.ahs.AuctionHousePlugin;
import org.bukkit.configuration.file.FileConfiguration;

public final class ConfigManager {
    private final AuctionHousePlugin plugin;
    private FileConfiguration config;
    private FileConfiguration gui;

    public ConfigManager(AuctionHousePlugin plugin) {
        this.plugin = plugin;
    }

    public void reload() {
        plugin.reloadConfig();
        config = plugin.getConfig();
        gui = YamlFiles.load(plugin, "gui.yml");
    }

    public FileConfiguration config() { return config; }
    public FileConfiguration gui() { return gui; }
}
