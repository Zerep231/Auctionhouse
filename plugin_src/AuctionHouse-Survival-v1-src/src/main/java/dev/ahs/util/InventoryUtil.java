package dev.ahs.util;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

public final class InventoryUtil {
    private InventoryUtil() {}

    public static int removeMaterial(PlayerInventory inv, Material material, int amount) {
        int remaining = amount;
        for (int i = 0; i < inv.getStorageContents().length && remaining > 0; i++) {
            ItemStack item = inv.getItem(i);
            if (item == null || item.getType() != material || item.hasItemMeta()) continue;
            int take = Math.min(remaining, item.getAmount());
            item.setAmount(item.getAmount() - take);
            remaining -= take;
            if (item.getAmount() <= 0) inv.setItem(i, null);
        }
        return amount - remaining;
    }

    public static int countMaterial(PlayerInventory inv, Material material) {
        int count = 0;
        for (ItemStack item : inv.getStorageContents()) {
            if (item != null && item.getType() == material && !item.hasItemMeta()) count += item.getAmount();
        }
        return count;
    }

    public static boolean canFitContents(ItemStack[] contents, ItemStack item) {
        int remaining = item.getAmount();
        for (ItemStack content : contents) {
            if (remaining <= 0) break;
            if (content == null || content.getType().isAir()) {
                remaining -= Math.min(remaining, item.getMaxStackSize());
                continue;
            }
            if (content.isSimilar(item)) {
                int space = content.getMaxStackSize() - content.getAmount();
                if (space > 0) remaining -= Math.min(space, remaining);
            }
        }
        return remaining <= 0;
    }

    public static boolean canFit(Player player, ItemStack item) {
        return canFitContents(player.getInventory().getStorageContents(), item);
    }
}
