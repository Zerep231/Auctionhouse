package dev.ahs.model;

import org.bukkit.inventory.ItemStack;

import java.util.UUID;

public record Listing(
        long id,
        UUID ownerUuid,
        String ownerName,
        ItemStack item,
        String currencyId,
        int price,
        long createdAt,
        long expiresAt,
        ListingStatus status,
        UUID buyerUuid
) {}
