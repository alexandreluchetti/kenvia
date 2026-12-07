package com.kenvia.platform.core.gateway;

import com.kenvia.platform.core.domain.messaging.BotStatus;
import com.kenvia.platform.core.domain.messaging.Conversation;
import com.kenvia.platform.core.domain.messaging.ConversationView;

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

    /** Records an outbound message (bot or attendant): the panel lists conversations by their last activity. */
    void touch(UUID conversationId, Instant lastMessageAt);

    /**
     * Locks (FOR UPDATE SKIP LOCKED) up to {@code limit} conversations whose debounce is due, so that several
     * app instances never process the same block. Must run inside a transaction, in system scope.
     */
    List<Conversation> lockDue(Instant now, int limit);

    /** Clears pendingSince/debounceUntil once the pending block has been claimed. */
    void clearPending(UUID conversationId);

    /**
     * Pauses or resumes the bot in the conversation.
     *
     * @param assignedUserId the attendant now handling it (null: nobody, e.g. the bot asked for a person)
     */
    void updateBotStatus(UUID conversationId, BotStatus status, UUID assignedUserId, Instant at);

    /** The tenant's conversations for the panel, most recent activity first. */
    List<ConversationView> listViews(int limit);

    Optional<ConversationView> findView(UUID conversationId);
}
