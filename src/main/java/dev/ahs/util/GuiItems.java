package dev.ahs.util;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.List;

/**
 * Factory helpers for GUI items.
 * Uses the modern Adventure Component API — no deprecated ChatColor or
 * setDisplayName(String) / setLore(List&lt;String&gt;) calls.
 */
public final class GuiItems {
    private GuiItems() {}

    /**
     * Creates an {@link ItemStack} with a Component display name and lore.
     * Lore entries are passed as raw {@code &}-colour-coded strings and
     * converted via {@link Txt#comp(String)}.
     */
    public static ItemStack item(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;                          // air / non-meta material guard
        meta.displayName(Txt.comp(name));
        if (lore != null && !lore.isEmpty()) {
            meta.lore(Txt.comps(lore));
        }
        item.setItemMeta(meta);
        return item;
    }

    /** Convenience overload accepting varargs lore lines. */
    public static ItemStack button(Material material, String name, String... lore) {
        return item(material, name, lore == null ? null : List.of(lore));
    }

    /**
     * Creates an item with a pre-built Component name and Component lore.
     * Useful when callers already hold Adventure components.
     */
    public static ItemStack itemComp(Material material, Component name, List<Component> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;
        meta.displayName(name);
        if (lore != null && !lore.isEmpty()) {
            meta.lore(lore);
        }
        item.setItemMeta(meta);
        return item;
    }
}
