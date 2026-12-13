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
        var candidate = YamlFiles.load(plugin, "gui.yml");
        try (var stream = java.util.Objects.requireNonNull(plugin.getResource("gui.yml"))) {
            var defaults = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(
                    new java.io.InputStreamReader(stream, java.nio.charset.StandardCharsets.UTF_8));
            candidate.setDefaults(defaults);
            for (String group : defaults.getConfigurationSection("slots").getKeys(false)) {
                int size = group.equals("preview") || group.equals("mine-detail") ? 27 : 54;
                var used = new java.util.HashSet<Integer>();
                if (group.equals("browse") || group.equals("preview")) used.add(4);
                if (group.equals("price") || group.equals("mine-detail")) used.add(13);
                String root = "slots." + group;
                for (String field : defaults.getConfigurationSection(root).getKeys(false)) {
                    String key = root + "." + field;
                    java.util.List<Integer> slots = defaults.isList(key) ? candidate.getIntegerList(key)
                            : java.util.List.of(candidate.getInt(key, defaults.getInt(key)));
                    if (slots.isEmpty() || slots.stream().anyMatch(n -> n < 0 || n >= size || !used.add(n))) {
                        plugin.getLogger().warning("Invalid or overlapping GUI slot at " + key + ". Using bundled layout.");
                        gui = defaults;
                        return;
                    }
                }
            }
            gui = candidate;
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Failed to load bundled GUI defaults", e);
        }
    }

    public FileConfiguration config() { return config; }
    public FileConfiguration gui() { return gui; }
}
