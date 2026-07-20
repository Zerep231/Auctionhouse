package dev.ahs.util;

import org.bukkit.Bukkit;
import org.bukkit.inventory.ItemStack;

import java.io.*;
import java.util.Base64;

public final class ItemSerializer {
    private ItemSerializer() {}

    public static String serialize(ItemStack item) {
        try (ByteArrayOutputStream bos = new ByteArrayOutputStream();
             BukkitObjectOutputStream out = new BukkitObjectOutputStream(bos)) {
            out.writeObject(item);
            return Base64.getEncoder().encodeToString(bos.toByteArray());
        } catch (IOException e) {
            throw new IllegalStateException("Cannot serialize item", e);
        }
    }

    public static ItemStack deserialize(String data) {
        if (data == null || data.isBlank()) return null;
        try (ByteArrayInputStream bis = new ByteArrayInputStream(Base64.getDecoder().decode(data));
             BukkitObjectInputStream in = new BukkitObjectInputStream(bis)) {
            return (ItemStack) in.readObject();
        } catch (IOException | ClassNotFoundException e) {
            throw new IllegalStateException("Cannot deserialize item", e);
        }
    }

    private static final class BukkitObjectOutputStream extends org.bukkit.util.io.BukkitObjectOutputStream {
        BukkitObjectOutputStream(OutputStream out) throws IOException { super(out); }
    }

    private static final class BukkitObjectInputStream extends org.bukkit.util.io.BukkitObjectInputStream {
        BukkitObjectInputStream(InputStream in) throws IOException { super(in); }
    }
}
