package com.kenvia.capabilities.core.domain.ordering;

import java.util.Set;

/**
 * Lifecycle of an order: CREATED -> CONFIRMED -> PREPARING -> OUT_FOR_DELIVERY -> DELIVERED; any open state may go to
 * CANCELLED. Orders placed by the attendant are born CONFIRMED (they go to the kitchen even before payment).
 * DELIVERED and CANCELLED are final.
 */
public enum OrderStatus {
    CREATED, CONFIRMED, PREPARING, OUT_FOR_DELIVERY, DELIVERED, CANCELLED;

    public Set<OrderStatus> next() {
        return switch (this) {
            case CREATED -> Set.of(CONFIRMED, CANCELLED);
            case CONFIRMED -> Set.of(PREPARING, CANCELLED);
            case PREPARING -> Set.of(OUT_FOR_DELIVERY, CANCELLED);
            case OUT_FOR_DELIVERY -> Set.of(DELIVERED, CANCELLED);
            case DELIVERED, CANCELLED -> Set.of();
        };
    }

    public boolean canMoveTo(OrderStatus target) {
        return next().contains(target);
    }

    public boolean isFinal() {
        return next().isEmpty();
    }
}
