package dev.ahs.util;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

public final class GuiItems {
    private GuiItems() {}

    public static ItemStack item(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(color(name));
        if (lore != null) {
            List<String> list = new ArrayList<>();
            for (String s : lore) list.add(color(s));
            meta.setLore(list);
        }
        item.setItemMeta(meta);
        return item;
    }

    public static ItemStack button(Material material, String name, String... lore) {
        return item(material, name, lore == null ? null : List.of(lore));
    }

    public static String color(String s) {
        return org.bukkit.ChatColor.translateAlternateColorCodes('&', s == null ? "" : s);
    }
}
