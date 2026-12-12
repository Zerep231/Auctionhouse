package dev.ahs.event;

import dev.ahs.model.Delivery;
import dev.ahs.model.Listing;
import org.bukkit.inventory.ItemStack;

final class EventSnapshot {
    private EventSnapshot() {}

    static ItemStack copy(ItemStack item) {
        return item == null ? null : item.clone();
    }

    static Listing copy(Listing value) {
        return new Listing(value.id(), value.ownerUuid(), value.ownerName(), copy(value.item()),
                value.currencyId(), value.price(), value.createdAt(), value.expiresAt(),
                value.status(), value.buyerUuid());
    }

    static Delivery copy(Delivery value) {
        return new Delivery(value.id(), value.ownerUuid(), value.type(), copy(value.item()),
                value.currencyId(), value.amount(), value.sourceListingId(), value.reason(),
                value.createdAt(), value.claimed());
    }
}
