package com.kenvia.platform.core.domain.messaging;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * A message of a conversation (customer, bot or human attendant).
 *
 * @param externalId   provider message id (inbound: the WhatsApp id, used for idempotency; outbound: set once sent)
 * @param processedAt  inbound only: when the message was handed to the bot as part of a debounced block
 * @param authorUserId HUMAN messages only: the panel user who wrote it
 */
public record Message(UUID id, UUID tenantId, UUID conversationId, MessageDirection direction, SenderType senderType,
                      String content, String externalId, MessageStatus status, String error, Instant createdAt,
                      Instant processedAt, Instant sentAt, UUID authorUserId) {

    public Message {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(conversationId, "conversationId");
        Objects.requireNonNull(direction, "direction");
        Objects.requireNonNull(senderType, "senderType");
        Objects.requireNonNull(content, "content");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(createdAt, "createdAt");
    }

    public static Message inbound(UUID tenantId, UUID conversationId, String externalId, String content,
                                  Instant createdAt) {
        Objects.requireNonNull(externalId, "externalId");
        return new Message(UUID.randomUUID(), tenantId, conversationId, MessageDirection.INBOUND, SenderType.CUSTOMER,
                content, externalId, MessageStatus.RECEIVED, null, createdAt, null, null, null);
    }

    public static Message outbound(UUID tenantId, UUID conversationId, SenderType senderType, String content,
                                   Instant createdAt) {
        return outbound(tenantId, conversationId, senderType, content, createdAt, null);
    }

    /** @param authorUserId the panel user, for HUMAN messages (null for the bot) */
    public static Message outbound(UUID tenantId, UUID conversationId, SenderType senderType, String content,
                                   Instant createdAt, UUID authorUserId) {
        if (senderType == SenderType.CUSTOMER) {
            throw new IllegalArgumentException("Outbound messages are written by the bot or a human");
        }
        if (senderType == SenderType.HUMAN && authorUserId == null) {
            throw new IllegalArgumentException("A human message needs its author");
        }
        return new Message(UUID.randomUUID(), tenantId, conversationId, MessageDirection.OUTBOUND, senderType,
                content, null, MessageStatus.PENDING, null, createdAt, null, null, authorUserId);
    }
}
