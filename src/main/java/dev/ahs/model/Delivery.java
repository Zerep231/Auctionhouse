package dev.ahs.model;

import org.bukkit.inventory.ItemStack;

import java.util.UUID;

public record Delivery(
        long id,
        UUID ownerUuid,
        DeliveryType type,
        ItemStack item,
        String currencyId,
        int amount,
        long sourceListingId,
        String reason,
        long createdAt,
        boolean claimed
) {}
