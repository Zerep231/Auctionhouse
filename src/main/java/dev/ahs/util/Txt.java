package dev.ahs.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Utility for converting legacy & colour-code strings to Adventure Components.
 * Replaces deprecated org.bukkit.ChatColor usage throughout the plugin.
 *
 * <p>All components produced here have ITALIC forced to FALSE so that item
 * display-names and lore lines are not shown in italic by default.</p>
 */
public final class Txt {

    private static final LegacyComponentSerializer AMPERSAND =
            LegacyComponentSerializer.legacyAmpersand();
    private static final LegacyComponentSerializer SECTION =
            LegacyComponentSerializer.legacySection();

    private Txt() {}

    /**
     * Converts an {@code &}-colour-code string to a {@link Component}.
     * Italic is forced off so item names / lore do not render in italic.
     */
    public static Component comp(String s) {
        if (s == null || s.isEmpty()) return Component.empty();
        return Component.empty()
                .decoration(TextDecoration.ITALIC, false)
                .append(AMPERSAND.deserialize(s.replace('§', '&')));
    }

    /**
     * Converts a list of {@code &}-colour-code strings to Components.
     */
    public static List<Component> comps(List<String> list) {
        return list.stream().map(Txt::comp).collect(Collectors.toList());
    }

    /**
     * Converts an {@code &}-coded string to a legacy {@code §}-coded string.
     * Still needed for places that send raw strings (e.g. PluginLogger, some
     * Bukkit APIs that haven't been migrated yet).
     */
    public static String color(String s) {
        if (s == null) return "";
        return SECTION.serialize(AMPERSAND.deserialize(s.replace('§', '&')));
    }
}
