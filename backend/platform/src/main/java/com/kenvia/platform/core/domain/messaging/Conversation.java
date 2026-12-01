package com.kenvia.platform.core.domain.messaging;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * A conversation between a tenant and one customer phone number.
 *
 * @param pendingSince  arrival of the oldest inbound message not processed yet (null when nothing pending)
 * @param debounceUntil when the pending block of messages becomes due for processing (null when nothing pending)
 */
public record Conversation(UUID id, UUID tenantId, UUID channelId, String customerPhone, String customerName,
                           BotStatus botStatus, Instant pendingSince, Instant debounceUntil, Instant lastMessageAt,
                           Instant createdAt) {

    public Conversation {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(channelId, "channelId");
        Objects.requireNonNull(customerPhone, "customerPhone");
        Objects.requireNonNull(botStatus, "botStatus");
        Objects.requireNonNull(lastMessageAt, "lastMessageAt");
        Objects.requireNonNull(createdAt, "createdAt");
    }

    public static Conversation start(UUID tenantId, UUID channelId, String customerPhone, String customerName,
                                     Instant now) {
        return new Conversation(UUID.randomUUID(), tenantId, channelId, customerPhone, customerName, BotStatus.ACTIVE,
                null, null, now, now);
    }

    public boolean isBotActive() {
        return botStatus == BotStatus.ACTIVE;
    }
}
