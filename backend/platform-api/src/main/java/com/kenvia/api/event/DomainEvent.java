package com.kenvia.api.event;

import java.time.Instant;
import java.util.UUID;

/**
 * Marker for domain events exchanged between modules (e.g. OrderConfirmed, HumanRequested).
 * Every event belongs to exactly one tenant.
 */
public interface DomainEvent {

    UUID eventId();

    UUID tenantId();

    Instant occurredAt();
}
