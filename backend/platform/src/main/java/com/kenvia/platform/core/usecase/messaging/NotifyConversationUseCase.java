package com.kenvia.platform.core.usecase.messaging;

import com.kenvia.api.notification.ConversationNotifier;
import com.kenvia.platform.core.domain.messaging.Conversation;
import com.kenvia.platform.core.exception.NotFoundException;
import com.kenvia.platform.core.gateway.ConversationGateway;
import com.kenvia.platform.core.gateway.TransactionGateway;
import com.kenvia.platform.core.usecase.CurrentTenant;

import java.util.UUID;

/**
 * {@link ConversationNotifier} for verticals: messages outside an agent's turn (payment confirmed, order out for
 * delivery). Customer messages go out as the bot even when the bot is paused in the conversation: they are
 * notifications about an order, not answers.
 */
public class NotifyConversationUseCase implements ConversationNotifier {

    private final ConversationGateway conversations;
    private final OutboundMessageSender sender;
    private final StaffNotifier staff;
    private final TransactionGateway transactions;

    public NotifyConversationUseCase(ConversationGateway conversations, OutboundMessageSender sender,
                                     StaffNotifier staff, TransactionGateway transactions) {
        this.conversations = conversations;
        this.sender = sender;
        this.staff = staff;
        this.transactions = transactions;
    }

    @Override
    public void toCustomer(UUID conversationId, String text) {
        sender.sendBotMessage(conversation(conversationId), text);
    }

    @Override
    public void toStaff(UUID conversationId, String text) {
        staff.notify(conversation(conversationId), text);
    }

    private Conversation conversation(UUID conversationId) {
        CurrentTenant.require();
        return transactions.inTransaction(() -> conversations.findById(conversationId))
                .orElseThrow(() -> new NotFoundException("Conversa não encontrada."));
    }
}
