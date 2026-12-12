package dev.ahs.util;

import org.bukkit.Bukkit;
import org.bukkit.inventory.ItemStack;

import java.io.*;
import java.util.Base64;

public final class ItemSerializer {
    private ItemSerializer() {}

    public static String serialize(ItemStack item) {
        return "nbt:" + Base64.getEncoder().encodeToString(item.serializeAsBytes());
    }

    public static ItemStack deserialize(String data) {
        if (data == null || data.isBlank()) return null;
        if (data.startsWith("nbt:")) return ItemStack.deserializeBytes(Base64.getDecoder().decode(data.substring(4)));
        // Legacy 1.x rows are decoded without rewriting the original database.
        try (ByteArrayInputStream bis = new ByteArrayInputStream(Base64.getDecoder().decode(data));
             BukkitObjectInputStream in = new BukkitObjectInputStream(bis)) {
            return (ItemStack) in.readObject();
        } catch (IOException | ClassNotFoundException e) {
            throw new IllegalStateException("Cannot deserialize item", e);
        }
    }

    private static final class BukkitObjectInputStream extends org.bukkit.util.io.BukkitObjectInputStream {
        BukkitObjectInputStream(InputStream in) throws IOException { super(in); }
    }
}
