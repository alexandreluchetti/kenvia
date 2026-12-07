package com.kenvia.platform.core.usecase.messaging;

import com.kenvia.platform.core.domain.messaging.Conversation;
import com.kenvia.platform.core.domain.messaging.Message;
import com.kenvia.platform.core.domain.messaging.OutboundMessageRequested;
import com.kenvia.platform.core.domain.messaging.SenderType;
import com.kenvia.platform.core.domain.realtime.PanelEvent;
import com.kenvia.platform.core.gateway.ConversationGateway;
import com.kenvia.platform.core.gateway.MessageEventPublisherGateway;
import com.kenvia.platform.core.gateway.MessageGateway;
import com.kenvia.platform.core.gateway.PanelNotificationGateway;
import com.kenvia.platform.core.gateway.TransactionGateway;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/**
 * Stores an outgoing message (bot or attendant) in a conversation and requests its delivery
 * ({@code messages.outbound}). The actual send happens in the outbound consumer, so a slow or failing provider never
 * blocks the caller. The tenant's panels are told about the new message.
 */
public class OutboundMessageSender {

    private final MessageGateway messages;
    private final ConversationGateway conversations;
    private final MessageEventPublisherGateway publisher;
    private final PanelNotificationGateway panel;
    private final TransactionGateway transactions;
    private final Clock clock;

    public OutboundMessageSender(MessageGateway messages, ConversationGateway conversations,
                                 MessageEventPublisherGateway publisher, PanelNotificationGateway panel,
                                 TransactionGateway transactions, Clock clock) {
        this.messages = messages;
        this.conversations = conversations;
        this.publisher = publisher;
        this.panel = panel;
        this.transactions = transactions;
        this.clock = clock;
    }

    /** Must run inside the conversation's tenant scope. */
    public Message sendBotMessage(Conversation conversation, String text) {
        return send(conversation, SenderType.BOT, text, null);
    }

    /** A message an attendant wrote in the panel. Must run inside the conversation's tenant scope. */
    public Message sendHumanMessage(Conversation conversation, String text, UUID authorUserId) {
        return send(conversation, SenderType.HUMAN, text, authorUserId);
    }

    private Message send(Conversation conversation, SenderType sender, String text, UUID authorUserId) {
        Instant now = clock.instant();
        Message outbound = transactions.inTransaction(() -> {
            Message created = messages.create(Message.outbound(conversation.tenantId(), conversation.id(), sender,
                    text, now, authorUserId));
            conversations.touch(conversation.id(), now);
            return created;
        });
        try {
            publisher.publish(new OutboundMessageRequested(UUID.randomUUID(), conversation.tenantId(),
                    conversation.id(), outbound.id(), conversation.customerPhone(), now));
        } catch (RuntimeException e) {
            transactions.inTransaction(() -> {
                messages.markFailed(outbound.id(), "Could not publish to the outbound topic: " + e.getMessage());
                return null;
            });
            panel.publish(conversation.tenantId(), PanelEvent.message(conversation.id(), outbound.id()));
            throw e;
        }
        panel.publish(conversation.tenantId(), PanelEvent.message(conversation.id(), outbound.id()));
        return outbound;
    }
}
