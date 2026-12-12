package dev.ahs.config;

import dev.ahs.AuctionHousePlugin;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;

public final class YamlFiles {
    private YamlFiles() {}

    public static FileConfiguration load(AuctionHousePlugin plugin, String path) {
        File file = new File(plugin.getDataFolder(), path);
        return YamlConfiguration.loadConfiguration(file);
    }

    public static void saveDefault(AuctionHousePlugin plugin, String path) {
        File file = new File(plugin.getDataFolder(), path);
        if (!file.exists()) {
            plugin.saveResource(path, false);
        }
    }
}
