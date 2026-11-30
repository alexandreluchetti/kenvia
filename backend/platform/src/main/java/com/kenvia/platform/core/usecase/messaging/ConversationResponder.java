package com.kenvia.platform.core.usecase.messaging;

import com.kenvia.platform.core.domain.messaging.Conversation;
import com.kenvia.platform.core.domain.messaging.Message;

import java.util.List;
import java.util.Optional;

/**
 * The "brain" that answers a debounced block of customer messages. Phase 1 uses {@link EchoConversationResponder};
 * Phase 3 plugs in the AI attendant (vertical prompt + tools) behind this same interface.
 */
public interface ConversationResponder {

    /**
     * @param conversation the conversation (tenant scope is already set)
     * @param block        inbound messages received during the debounce window, oldest first (never empty)
     * @return the reply text, or empty to stay silent
     */
    Optional<String> respond(Conversation conversation, List<Message> block);
}
