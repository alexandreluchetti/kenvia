package com.kenvia.capabilities.core.domain.ordering;

import com.kenvia.api.event.DomainEvent;

import java.time.Instant;
import java.util.UUID;

/** A customer placed {@code order} (it goes to the kitchen right away). Published after the order committed. */
public record OrderPlaced(UUID eventId, UUID tenantId, Instant occurredAt, Order order) implements DomainEvent {
}
