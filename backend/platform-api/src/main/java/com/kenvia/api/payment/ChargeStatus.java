package com.kenvia.api.payment;

/** State of a charge at the payment provider, normalized. */
public enum ChargeStatus {
    PENDING, PAID, FAILED, REFUNDED;

    public boolean isFinal() {
        return this != PENDING;
    }
}
