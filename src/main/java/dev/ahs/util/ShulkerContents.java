package dev.ahs.util;

import io.papermc.paper.datacomponent.DataComponentTypes;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/** Reads only the data already carried by the stack. Never opens a block or resolves loot. */
public final class ShulkerContents {
    public static final int SIZE = 27;
    private ShulkerContents() {}

    public static boolean isBox(ItemStack item) {
        return item != null && isBoxName(item.getType().name());
    }

    static boolean isBoxName(String name) {
        return "SHULKER_BOX".equals(name) || name.endsWith("_SHULKER_BOX");
    }

    public static ItemStack[] snapshot(ItemStack box) {
        if (!isBox(box) || box.hasData(DataComponentTypes.CONTAINER_LOOT))
            throw new IllegalArgumentException("Unavailable container");
        var data = box.getData(DataComponentTypes.CONTAINER);
        ItemStack[] copy = new ItemStack[SIZE];
        if (data != null && !data.contents().isEmpty()) {
            copySlots(data.contents(), copy, ItemStack::clone);
        } else if (box.getItemMeta() instanceof org.bukkit.inventory.meta.BlockStateMeta meta
                && meta.hasBlockState() && meta.getBlockState() instanceof org.bukkit.block.ShulkerBox state) {
            // Older and plugin-created boxes can store a BlockState instead of a container component.
            // CONTAINER_LOOT was checked above. Read a detached snapshot only.
            var slots = state.getSnapshotInventory().getContents();
            copySlots(java.util.Arrays.asList(slots), copy, ItemStack::clone);
        }
        return copy;
    }

    static <T> void copySlots(List<T> source, T[] target, UnaryOperator<T> clone) {
        if (source.size() > SIZE || target.length != SIZE) throw new IllegalArgumentException("Invalid container size");
        for (int i = 0; i < source.size(); i++) {
            T value = source.get(i);
            if (value != null) target[i] = clone.apply(value);
        }
    }

    public static boolean allowed(ItemStack box, Predicate<Material> forbidden) {
        if (!isBox(box)) return true;
        try {
            for (ItemStack child : snapshot(box)) {
                if (child == null || child.getType().isAir()) continue;
                if (isBox(child) || forbidden.test(child.getType()) || child.getAmount() < 1
                        || child.getAmount() > child.getMaxStackSize()) return false;
            }
            return true;
        } catch (RuntimeException malformed) {
            return false;
        }
    }
}
