package com.kenvia.capabilities.core.domain.ordering;

import java.util.Set;

/**
 * Payment state, independent from the order state (an order goes to the kitchen before being paid).
 * <ul>
 *   <li>PENDING: waiting for the online payment (Pix or card link) -> PAID, FAILED, or PAY_ON_DELIVERY if the
 *   customer changes their mind;</li>
 *   <li>FAILED: the charge expired or was refused -> PENDING (new charge), PAID, PAY_ON_DELIVERY;</li>
 *   <li>PAY_ON_DELIVERY: cash or card machine -> PAID when the delivery person receives it;</li>
 *   <li>PAID -> REFUNDED; REFUNDED is final.</li>
 * </ul>
 */
public enum PaymentStatus {
    PENDING, PAID, PAY_ON_DELIVERY, REFUNDED, FAILED;

    public Set<PaymentStatus> next() {
        return switch (this) {
            case PENDING -> Set.of(PAID, FAILED, PAY_ON_DELIVERY);
            case FAILED -> Set.of(PENDING, PAID, PAY_ON_DELIVERY);
            case PAY_ON_DELIVERY -> Set.of(PAID);
            case PAID -> Set.of(REFUNDED);
            case REFUNDED -> Set.of();
        };
    }

    public boolean canMoveTo(PaymentStatus target) {
        return next().contains(target);
    }
}
