package com.kenvia.api.event;

import com.kenvia.api.payment.ChargeMethod;
import com.kenvia.api.payment.ChargeStatus;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * The payment provider confirmed (or failed, refunded) a charge. Published once per status change, after the
 * platform checked the status and the amount with the provider itself (the webhook content is never trusted).
 *
 * @param referenceId what was paid, as given in the charge request (e.g. the order id)
 */
public record PaymentStatusChanged(UUID eventId, UUID tenantId, Instant occurredAt, UUID chargeId, UUID referenceId,
                                   ChargeMethod method, ChargeStatus status, long amountCents)
        implements DomainEvent {

    public PaymentStatusChanged {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(occurredAt, "occurredAt");
        Objects.requireNonNull(chargeId, "chargeId");
        Objects.requireNonNull(referenceId, "referenceId");
        Objects.requireNonNull(status, "status");
    }
}
