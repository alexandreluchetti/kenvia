package com.kenvia.platform.core.gateway;

import com.kenvia.platform.core.domain.messaging.BotStatus;
import com.kenvia.platform.core.domain.messaging.Conversation;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ConversationGateway {

    /** Returns the conversation of {@code candidate}'s customer, creating it from {@code candidate} if absent. */
    Conversation findOrCreate(Conversation candidate);

    Optional<Conversation> findById(UUID id);

    /** Records activity and (re)schedules the debounced processing of pending inbound messages. */
    void scheduleProcessing(UUID conversationId, Instant pendingSince, Instant debounceUntil, Instant lastMessageAt,
                            String customerName);

    /**
     * Locks (FOR UPDATE SKIP LOCKED) up to {@code limit} conversations whose debounce is due, so that several
     * app instances never process the same block. Must run inside a transaction, in system scope.
     */
    List<Conversation> lockDue(Instant now, int limit);

    /** Clears pendingSince/debounceUntil once the pending block has been claimed. */
    void clearPending(UUID conversationId);

    /** Pauses or resumes the bot in the conversation (a person takes over / hands it back). */
    void updateBotStatus(UUID conversationId, BotStatus status);
}
