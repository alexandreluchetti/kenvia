package com.kenvia.platform.core.usecase.messaging;

import com.kenvia.platform.core.domain.messaging.Conversation;
import com.kenvia.platform.core.domain.messaging.Message;
import com.kenvia.platform.core.domain.messaging.OutboundMessageRequested;
import com.kenvia.platform.core.domain.messaging.SenderType;
import com.kenvia.platform.core.gateway.MessageEventPublisherGateway;
import com.kenvia.platform.core.gateway.MessageGateway;
import com.kenvia.platform.core.gateway.TransactionGateway;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/**
 * Stores a bot message in a conversation and requests its delivery ({@code messages.outbound}). The actual send
 * happens in the outbound consumer, so a slow or failing provider never blocks the caller.
 */
public class OutboundMessageSender {

    private final MessageGateway messages;
    private final MessageEventPublisherGateway publisher;
    private final TransactionGateway transactions;
    private final Clock clock;

    public OutboundMessageSender(MessageGateway messages, MessageEventPublisherGateway publisher,
                                 TransactionGateway transactions, Clock clock) {
        this.messages = messages;
        this.publisher = publisher;
        this.transactions = transactions;
        this.clock = clock;
    }

    /** Must run inside the conversation's tenant scope. */
    public Message sendBotMessage(Conversation conversation, String text) {
        Instant now = clock.instant();
        Message outbound = transactions.inTransaction(() -> messages.create(
                Message.outbound(conversation.tenantId(), conversation.id(), SenderType.BOT, text, now)));
        try {
            publisher.publish(new OutboundMessageRequested(UUID.randomUUID(), conversation.tenantId(),
                    conversation.id(), outbound.id(), conversation.customerPhone(), now));
        } catch (RuntimeException e) {
            transactions.inTransaction(() -> {
                messages.markFailed(outbound.id(), "Could not publish to the outbound topic: " + e.getMessage());
                return null;
            });
            throw e;
        }
        return outbound;
    }
}
