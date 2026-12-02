package com.kenvia.platform.core.usecase.messaging;

import com.kenvia.platform.core.domain.messaging.Conversation;
import com.kenvia.platform.core.domain.messaging.Message;

import java.util.List;

/**
 * The "brain" that answers a debounced block of customer messages. Phase 1 used an echo bot;
 * since Phase 3 customers get the AI attendant ({@link CustomerConversationResponder}) and administrators the admin agent.
 */
public interface ConversationResponder {

    /**
     * @param conversation the conversation (tenant scope is already set)
     * @param block        inbound messages received during the debounce window, oldest first (never empty)
     * @return the messages to send, in order (usually one reply; empty to stay silent)
     */
    List<String> respond(Conversation conversation, List<Message> block);
}
