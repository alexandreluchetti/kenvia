package com.kenvia.platform.core.gateway;

import com.kenvia.platform.core.domain.messaging.Message;
import com.kenvia.platform.core.domain.messaging.MessageView;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MessageGateway {

    /** Inserts an inbound message unless its external id was already stored. @return false for a duplicate */
    boolean createIfAbsent(Message message);

    Message create(Message message);

    Optional<Message> findById(UUID id);

    /** The last {@code limit} messages of the conversation, oldest first (context for the agents). */
    List<Message> findRecent(UUID conversationId, int limit);

    /**
     * Panel history: the last {@code limit} messages created before {@code before} (null: up to now), oldest first,
     * with the names of the attendants who wrote them.
     */
    List<MessageView> listViews(UUID conversationId, Instant before, int limit);

    /** Marks every not-yet-processed inbound message of the conversation as processed and returns them in order. */
    List<Message> claimUnprocessedInbound(UUID conversationId, Instant processedAt);

    /** Undo a claim (processing failed) so the messages are picked up again. */
    void releaseClaim(List<UUID> messageIds);

    void markSent(UUID messageId, String externalId, Instant sentAt);

    void markFailed(UUID messageId, String error);
}
