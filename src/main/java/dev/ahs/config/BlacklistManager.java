package dev.ahs.config;

import dev.ahs.AuctionHousePlugin;
import org.bukkit.Material;

import java.io.File;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class BlacklistManager {
    private final AuctionHousePlugin plugin;
    private final Set<Material> materials = new HashSet<>();

    public BlacklistManager(AuctionHousePlugin plugin) {
        this.plugin = plugin;
    }

    public void reload() {
        materials.clear();
        File file = new File(plugin.getDataFolder(), "blacklist.yml");
        var cfg = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(file);
        List<String> list = cfg.getStringList("materials");
        for (String s : list) {
            Material m = Material.matchMaterial(s);
            if (m != null) materials.add(m);
        }
    }

    public boolean isBlacklisted(Material material) {
        return materials.contains(material);
    }
}
