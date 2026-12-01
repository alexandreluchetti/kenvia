package com.kenvia.capabilities.core.domain.ordering;

/** Payment state, independent from the order state. */
public enum PaymentStatus {
    PENDING, PAID, PAY_ON_DELIVERY, REFUNDED, FAILED
}
