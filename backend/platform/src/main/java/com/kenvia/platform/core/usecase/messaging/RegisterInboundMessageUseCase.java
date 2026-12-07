package com.kenvia.platform.core.usecase.messaging;

import com.kenvia.api.tenant.TenantContextHolder;
import com.kenvia.platform.core.domain.messaging.Conversation;
import com.kenvia.platform.core.domain.messaging.DebouncePolicy;
import com.kenvia.platform.core.domain.messaging.InboundMessageReceived;
import com.kenvia.platform.core.domain.messaging.Message;
import com.kenvia.platform.core.domain.realtime.PanelEvent;
import com.kenvia.platform.core.gateway.ConversationGateway;
import com.kenvia.platform.core.gateway.MessageGateway;
import com.kenvia.platform.core.gateway.PanelNotificationGateway;
import com.kenvia.platform.core.gateway.TransactionGateway;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/**
 * Consumer side of {@code messages.inbound}: stores the message in its conversation and (re)schedules the
 * debounced processing. Idempotent: a redelivered event is ignored thanks to the unique external id.
 * Routing (admin number, paused bot, attendant agent) happens when the debounced block is processed.
 * The tenant's panels see the message right away, whatever happens to it next.
 */
public class RegisterInboundMessageUseCase {

    public enum Result { STORED, DUPLICATE }

    private record Stored(UUID conversationId, UUID messageId) {
    }

    private final ConversationGateway conversations;
    private final MessageGateway messages;
    private final TransactionGateway transactions;
    private final DebouncePolicy debounce;
    private final PanelNotificationGateway panel;
    private final Clock clock;

    public RegisterInboundMessageUseCase(ConversationGateway conversations, MessageGateway messages,
                                         TransactionGateway transactions, DebouncePolicy debounce,
                                         PanelNotificationGateway panel, Clock clock) {
        this.conversations = conversations;
        this.messages = messages;
        this.transactions = transactions;
        this.debounce = debounce;
        this.panel = panel;
        this.clock = clock;
    }

    public Result execute(InboundMessageReceived event) {
        return TenantContextHolder.callInTenant(event.tenantId(), () -> {
            Stored stored = transactions.inTransaction(() -> {
                Instant now = clock.instant();
                Conversation conversation = conversations.findOrCreate(Conversation.start(event.tenantId(),
                        event.channelId(), event.customerPhone(), event.customerName(), now));

                // Ordered by arrival (Kafka keeps per-conversation order). The provider timestamp has 1 s precision,
                // so messages typed in the same second would tie and could be answered out of order.
                Message message = Message.inbound(event.tenantId(), conversation.id(), event.externalId(),
                        event.text(), now);
                if (!messages.createIfAbsent(message)) {
                    return null;
                }

                Instant pendingSince = conversation.pendingSince() != null ? conversation.pendingSince() : now;
                String name = event.customerName() != null ? event.customerName() : conversation.customerName();
                conversations.scheduleProcessing(conversation.id(), pendingSince,
                        debounce.dueAt(pendingSince, now), now, name);
                return new Stored(conversation.id(), message.id());
            });
            if (stored == null) {
                return Result.DUPLICATE;
            }
            panel.publish(event.tenantId(), PanelEvent.message(stored.conversationId(), stored.messageId()));
            return Result.STORED;
        });
    }
}
