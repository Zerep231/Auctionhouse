package dev.ahs.config;

import dev.ahs.AuctionHousePlugin;
import org.bukkit.configuration.file.FileConfiguration;

import java.io.File;
import java.util.Map;

public final class LanguageManager {
    private final AuctionHousePlugin plugin;
    private FileConfiguration lang;
    private String active;
    private String prefix;

    public LanguageManager(AuctionHousePlugin plugin) {
        this.plugin = plugin;
    }

    public void reload() {
        String langCode = plugin.getConfig().getString("language", "vi_VN");
        active = langCode;
        File file = new File(plugin.getDataFolder(), "lang/" + langCode + ".yml");
        lang = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(file);
        prefix = color(lang.getString("prefix", "&8[&aAHS&8] &7"));
    }

    public String langCode() { return active; }

    public String prefix() { return prefix; }

    public String raw(String path) {
        return color(lang.getString(path, path));
    }

    public String msg(String path, Map<String, String> placeholders) {
        String s = raw(path);
        if (placeholders != null) {
            for (var entry : placeholders.entrySet()) {
                s = s.replace("%" + entry.getKey() + "%", entry.getValue());
            }
        }
        return prefix + s;
    }

    public String color(String s) {
        return org.bukkit.ChatColor.translateAlternateColorCodes('&', s == null ? "" : s);
    }
}
