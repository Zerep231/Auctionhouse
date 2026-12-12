package dev.ahs.util;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

public final class InventoryUtil {
    private InventoryUtil() {}

    /** Prepare a complete debit on copies. An insufficient balance never changes the inventory. */
    public static boolean debit(PlayerInventory inv, Material material, int amount) {
        if (amount <= 0) return false;
        ItemStack[] slots = inv.getStorageContents();
        int remaining = amount;
        for (int i = 0; i < slots.length && remaining > 0; i++) {
            ItemStack item = slots[i];
            if (item == null || item.getType() != material || item.hasItemMeta() || item.getAmount() <= 0) continue;
            int taken = Math.min(remaining, item.getAmount());
            slots[i] = taken == item.getAmount() ? null : item.asQuantity(item.getAmount() - taken);
            remaining -= taken;
        }
        if (remaining != 0) return false;
        inv.setStorageContents(slots);
        return true;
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
