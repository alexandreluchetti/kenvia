package com.kenvia.capabilities.core.domain.ordering;

/**
 * Lifecycle of an order: CREATED -> CONFIRMED -> PREPARING -> OUT_FOR_DELIVERY -> DELIVERED, or CANCELLED.
 * Orders placed by the attendant are born CONFIRMED (they go to the kitchen even before payment).
 * Transitions are implemented in Phase 4.
 */
public enum OrderStatus {
    CREATED, CONFIRMED, PREPARING, OUT_FOR_DELIVERY, DELIVERED, CANCELLED
}
