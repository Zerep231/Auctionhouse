package dev.ahs.config;

import dev.ahs.AuctionHousePlugin;
import dev.ahs.util.Txt;
import net.kyori.adventure.text.Component;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.Map;

public final class LanguageManager {
    private final AuctionHousePlugin plugin;
    private FileConfiguration lang;
    private String prefix;          // §-coded string, used by logger / legacy paths
    private Component prefixComp;   // Adventure Component for sendMessage

    public LanguageManager(AuctionHousePlugin plugin) {
        this.plugin = plugin;
    }

    public void reload() {
        String langCode = plugin.getConfig().getString("language", "vi_VN");
        File file = new File(plugin.getDataFolder(), "lang/" + langCode + ".yml");
        lang = YamlConfiguration.loadConfiguration(file);
        try (var defaults = plugin.getResource("lang/" + langCode + ".yml")) {
            if (defaults != null) lang.setDefaults(YamlConfiguration.loadConfiguration(
                    new java.io.InputStreamReader(defaults, java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.io.IOException e) { plugin.getLogger().warning(e.toString()); }
        String rawPrefix = lang.getString("prefix", "&8[&azAH&8] &7");
        prefix     = Txt.color(rawPrefix);
        prefixComp = Txt.comp(rawPrefix);
    }

    /** Returns the raw §-coded prefix string (for logger / legacy uses). */
    public String prefix() { return prefix; }

    // ── String API (legacy, kept for backward compat in a few places) ──────

    /** Returns the raw §-coded translated string for {@code path}. */
    public String raw(String path) {
        return Txt.color(lang.getString(path, lang.getString("messages." + path, path)));
    }

    /**
     * Returns a §-coded, prefix-prepended message with placeholders replaced.
     * @deprecated prefer {@link #compMsg(String, Map)} for player messages.
     */
    @Deprecated
    public String msg(String path, Map<String, String> placeholders) {
        String s = lang.getString(path, lang.getString("messages." + path, path));
        if (placeholders != null) {
            for (var e : placeholders.entrySet()) {
                s = s.replace("%" + e.getKey() + "%", e.getValue());
            }
        }
        return prefix + Txt.color(s);
    }

    /** Converts an arbitrary {@code &}-coded string to a §-coded string. */
    public String color(String s) {
        return Txt.color(s);
    }

    // ── Adventure Component API ─────────────────────────────────────────────

    /** Returns a {@link Component} for a raw language-file path (no prefix). */
    public Component comp(String path) {
        return Txt.comp(lang.getString(path, lang.getString("messages." + path, path)));
    }

    /**
     * Returns a prefix-prepended {@link Component} message with placeholders.
     * Use this for {@code player.sendMessage(Component)}.
     */
    public Component compMsg(String path, Map<String, String> placeholders) {
        String s = lang.getString(path, lang.getString("messages." + path, path));
        if (placeholders != null) {
            for (var e : placeholders.entrySet()) {
                s = s.replace("%" + e.getKey() + "%", e.getValue());
            }
        }
        return prefixComp.append(Txt.comp(s));
    }
}
