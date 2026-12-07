package com.kenvia.platform.core.domain.messaging;

import java.time.Instant;
import java.util.UUID;

/**
 * A conversation as the panel lists it: who is handling it and a preview of the last message.
 *
 * @param assignedUserId      the attendant who took the conversation over (null: nobody, e.g. paused by the bot)
 * @param botStatusChangedAt  last time the bot was paused or resumed (null: never)
 * @param lastMessage         preview of the last message (null: none yet)
 */
public record ConversationView(Conversation conversation, UUID assignedUserId, String assignedUserName,
                               Instant botStatusChangedAt, LastMessage lastMessage) {

    public record LastMessage(SenderType senderType, String content, Instant at) {
    }
}
