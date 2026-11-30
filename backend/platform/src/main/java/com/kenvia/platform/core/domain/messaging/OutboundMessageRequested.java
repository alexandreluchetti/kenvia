package com.kenvia.platform.core.domain.messaging;

import com.kenvia.api.event.DomainEvent;

import java.time.Instant;
import java.util.UUID;

/**
 * An outbound message was stored (status PENDING) and must be delivered by the messaging provider.
 * Published to {@code messages.outbound} with key {@code tenantId:customerPhone}.
 */
public record OutboundMessageRequested(UUID eventId, UUID tenantId, UUID conversationId, UUID messageId,
                                       String customerPhone, Instant occurredAt) implements DomainEvent {

    public String partitionKey() {
        return tenantId + ":" + customerPhone;
    }
}
