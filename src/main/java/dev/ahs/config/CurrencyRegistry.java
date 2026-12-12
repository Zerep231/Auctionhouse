package dev.ahs.config;

import dev.ahs.AuctionHousePlugin;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;

import java.io.File;
import java.util.*;

public final class CurrencyRegistry {
    private final AuctionHousePlugin plugin;
    private final Map<String, CurrencyDefinition> currencies = new LinkedHashMap<>();

    public CurrencyRegistry(AuctionHousePlugin plugin) {
        this.plugin = plugin;
    }

    public void reload() {
        Map<String, CurrencyDefinition> next = new LinkedHashMap<>();
        File file = new File(plugin.getDataFolder(), "currencies.yml");
        var cfg = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(file);
        for (var o : cfg.getMapList("currencies")) {
            String id = String.valueOf(o.get("id"));
            String mat = String.valueOf(o.get("material"));
            String name = o.containsKey("name") ? String.valueOf(o.get("name")) : id;
            Material material = Material.matchMaterial(mat);
            if (o.get("id") != null && !id.isBlank() && material != null && material.isItem() && !material.isAir()) {
                String key = id.toLowerCase(Locale.ROOT);
                if (key.length() > 64 || next.putIfAbsent(key, new CurrencyDefinition(key, material, name)) != null)
                    throw new IllegalArgumentException("Duplicate or oversized currency ID: " + key);
            }
        }
        if (next.isEmpty()) throw new IllegalArgumentException("No valid currencies in currencies.yml");
        for (var entry : currencies.entrySet()) {
            CurrencyDefinition replacement = next.get(entry.getKey());
            if (replacement == null || replacement.material() != entry.getValue().material())
                throw new IllegalArgumentException("Cannot remove or remap a currency on reload: " + entry.getKey());
        }
        currencies.clear();
        currencies.putAll(next);
    }

    public Collection<CurrencyDefinition> all() { return Collections.unmodifiableCollection(currencies.values()); }
    public CurrencyDefinition get(String id) { return id == null ? null : currencies.get(id.toLowerCase(Locale.ROOT)); }
    public boolean isCurrency(Material material) { return currencies.values().stream().anyMatch(c -> c.material() == material); }
}
