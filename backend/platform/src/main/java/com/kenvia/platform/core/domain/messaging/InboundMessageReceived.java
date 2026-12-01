package com.kenvia.platform.core.domain.messaging;

import com.kenvia.api.event.DomainEvent;

import java.time.Instant;
import java.util.UUID;

/**
 * A new (deduplicated) customer message accepted by the webhook. Published to {@code messages.inbound}
 * with key {@code tenantId:customerPhone}, which keeps the order per conversation.
 */
public record InboundMessageReceived(UUID eventId, UUID tenantId, UUID channelId, MessagingProvider provider,
                                     String externalId, String customerPhone, String customerName, String text,
                                     Instant sentAt, Instant occurredAt) implements DomainEvent {

    public String partitionKey() {
        return tenantId + ":" + customerPhone;
    }
}
