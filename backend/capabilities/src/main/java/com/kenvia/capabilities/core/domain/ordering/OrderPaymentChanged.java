package com.kenvia.capabilities.core.domain.ordering;

import com.kenvia.api.event.DomainEvent;

import java.time.Instant;
import java.util.UUID;

/** The order's payment moved to {@code order.paymentStatus()} (e.g. PAID). Published after the change committed. */
public record OrderPaymentChanged(UUID eventId, UUID tenantId, Instant occurredAt, Order order,
                                  PaymentStatus previous, String actor) implements DomainEvent {
}
