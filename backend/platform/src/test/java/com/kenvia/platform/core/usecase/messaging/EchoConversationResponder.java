package com.kenvia.platform.core.usecase.messaging;

import com.kenvia.platform.core.domain.messaging.Conversation;
import com.kenvia.platform.core.domain.messaging.Message;

import java.util.List;
import java.util.stream.Collectors;

/** Phase 1 validation bot: answers the whole block back, proving debounce and the round trip. */
public class EchoConversationResponder implements ConversationResponder {

    static final String PREFIX = "Eco: ";

    @Override
    public List<String> respond(Conversation conversation, List<Message> block) {
        String text = block.stream().map(Message::content).collect(Collectors.joining("\n"));
        return text.isBlank() ? List.of() : List.of(PREFIX + text);
    }
}
