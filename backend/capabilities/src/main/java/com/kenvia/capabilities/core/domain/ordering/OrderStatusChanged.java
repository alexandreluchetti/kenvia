package com.kenvia.capabilities.core.domain.ordering;

import com.kenvia.api.event.DomainEvent;

import java.time.Instant;
import java.util.UUID;

/** The order moved to {@code order.status()} (e.g. out for delivery). Published after the change committed. */
public record OrderStatusChanged(UUID eventId, UUID tenantId, Instant occurredAt, Order order, OrderStatus previous,
                                 String actor) implements DomainEvent {
}
