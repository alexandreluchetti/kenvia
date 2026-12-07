package com.kenvia.platform.core.usecase.messaging;

import com.kenvia.api.tenant.TenantContextHolder;
import com.kenvia.platform.core.domain.messaging.Conversation;
import com.kenvia.platform.core.domain.messaging.Message;
import com.kenvia.platform.core.domain.messaging.MessageStatus;
import com.kenvia.platform.core.domain.messaging.MessagingChannel;
import com.kenvia.platform.core.domain.messaging.OutboundMessageRequested;
import com.kenvia.platform.core.domain.realtime.PanelEvent;
import com.kenvia.platform.core.exception.MessagingProviderException;
import com.kenvia.platform.core.exception.NotFoundException;
import com.kenvia.platform.core.gateway.ConversationGateway;
import com.kenvia.platform.core.gateway.MessageGateway;
import com.kenvia.platform.core.gateway.MessagingChannelGateway;
import com.kenvia.platform.core.gateway.MessagingGateway;
import com.kenvia.platform.core.gateway.PanelNotificationGateway;
import com.kenvia.platform.core.domain.realtime.PanelEvent;
import com.kenvia.platform.core.gateway.PanelNotificationGateway;
import com.kenvia.platform.core.gateway.TransactionGateway;

import java.time.Clock;

/**
 * Consumer side of {@code messages.outbound}: delivers a stored message through the provider.
 * Idempotent for already SENT messages. On provider failure the message is marked FAILED and the exception
 * is rethrown so the consumer retries (and finally dead-letters) the event.
 */
public class SendOutboundMessageUseCase {

    public enum Result { SENT, ALREADY_SENT }

    private final MessageGateway messages;
    private final ConversationGateway conversations;
    private final MessagingChannelGateway channels;
    private final MessagingGateway messaging;
    private final TransactionGateway transactions;
    private final PanelNotificationGateway panel;
    private final Clock clock;

    public SendOutboundMessageUseCase(MessageGateway messages, ConversationGateway conversations,
                                      MessagingChannelGateway channels, MessagingGateway messaging,
                                      TransactionGateway transactions, PanelNotificationGateway panel, Clock clock) {
        this.panel = panel;
        this.messages = messages;
        this.conversations = conversations;
        this.channels = channels;
        this.messaging = messaging;
        this.transactions = transactions;
        this.clock = clock;
    }

    public Result execute(OutboundMessageRequested event) {
        return TenantContextHolder.callInTenant(event.tenantId(), () -> {
            Message message = messages.findById(event.messageId())
                    .orElseThrow(() -> new NotFoundException("Mensagem não encontrada: " + event.messageId()));
            if (message.status() == MessageStatus.SENT) {
                return Result.ALREADY_SENT;
            }
            Conversation conversation = conversations.findById(message.conversationId())
                    .orElseThrow(() -> new NotFoundException("Conversa não encontrada: " + message.conversationId()));
            MessagingChannel channel = channels.findById(conversation.channelId())
                    .orElseThrow(() -> new NotFoundException("Canal não encontrado: " + conversation.channelId()));
            try {
                String externalId = messaging.sendText(channel.instanceName(), conversation.customerPhone(),
                        message.content());
                transactions.inTransaction(() -> {
                    messages.markSent(message.id(), externalId, clock.instant());
                    return null;
                });
                panel.publish(event.tenantId(), PanelEvent.message(conversation.id(), message.id()));
                return Result.SENT;
            } catch (MessagingProviderException e) {
                transactions.inTransaction(() -> {
                    messages.markFailed(message.id(), e.getMessage());
                    return null;
                });
                panel.publish(event.tenantId(), PanelEvent.message(conversation.id(), message.id()));
                throw e;
            }
        });
    }
}
