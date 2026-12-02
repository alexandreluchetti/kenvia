package com.kenvia.capabilities.core.domain.ordering;

/** Whether the delivery fee of a cart/order is known. */
public enum DeliveryFeeStatus {
    /** No address yet. */
    NOT_SET,
    /** Found in the establishment's fee table. */
    KNOWN,
    /** Neighborhood missing from the table: the establishment confirms the fee with the customer. */
    TO_CONFIRM
}
