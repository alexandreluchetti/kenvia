package com.kenvia.platform.core.usecase.messaging;

import com.kenvia.platform.core.domain.messaging.BotStatus;
import com.kenvia.platform.core.domain.messaging.Conversation;
import com.kenvia.platform.core.domain.messaging.ConversationView;
import com.kenvia.platform.core.domain.messaging.Message;
import com.kenvia.platform.core.domain.messaging.MessageView;
import com.kenvia.platform.core.domain.messaging.PhoneNumbers;
import com.kenvia.platform.core.domain.realtime.PanelEvent;
import com.kenvia.platform.core.exception.ConflictException;
import com.kenvia.platform.core.exception.NotFoundException;
import com.kenvia.platform.core.exception.ValidationException;
import com.kenvia.platform.core.gateway.AdminPhoneGateway;
import com.kenvia.platform.core.gateway.ConversationGateway;
import com.kenvia.platform.core.gateway.MessageGateway;
import com.kenvia.platform.core.gateway.PanelNotificationGateway;
import com.kenvia.platform.core.gateway.TransactionGateway;
import com.kenvia.platform.core.usecase.CurrentTenant;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Conversations in the panel (owners and attendants of the tenant): list them, read the history, take one over
 * (the bot pauses and the attendant answers from the panel) and hand it back to the bot.
 * Every change is pushed to the tenant's open panels.
 */
public class ConversationPanelUseCases {

    public static final int MAX_TEXT_LENGTH = 4_096;
    private static final int MAX_PAGE = 200;

    /** A conversation plus whether it is one of the tenant's administrator numbers (staff, not a customer). */
    public record Item(ConversationView view, boolean admin) {
    }

    private final ConversationGateway conversations;
    private final MessageGateway messages;
    private final AdminPhoneGateway adminPhones;
    private final OutboundMessageSender sender;
    private final PanelNotificationGateway panel;
    private final TransactionGateway transactions;
    private final Clock clock;

    public ConversationPanelUseCases(ConversationGateway conversations, MessageGateway messages,
                                     AdminPhoneGateway adminPhones, OutboundMessageSender sender,
                                     PanelNotificationGateway panel, TransactionGateway transactions, Clock clock) {
        this.conversations = conversations;
        this.messages = messages;
        this.adminPhones = adminPhones;
        this.sender = sender;
        this.panel = panel;
        this.transactions = transactions;
        this.clock = clock;
    }

    public List<Item> list(int limit) {
        UUID tenantId = CurrentTenant.require();
        return transactions.inTransaction(() -> {
            Set<String> admins = adminPhones.list(tenantId).stream()
                    .map(p -> PhoneNumbers.canonical(p.phone())).collect(Collectors.toSet());
            return conversations.listViews(Math.clamp(limit, 1, MAX_PAGE)).stream()
                    .map(v -> new Item(v, admins.contains(PhoneNumbers.canonical(v.conversation().customerPhone()))))
                    .toList();
        });
    }

    public Item get(UUID conversationId) {
        UUID tenantId = CurrentTenant.require();
        return transactions.inTransaction(() -> {
            ConversationView view = conversations.findView(conversationId)
                    .orElseThrow(() -> new NotFoundException("Conversa não encontrada."));
            return new Item(view, adminPhones.isAdmin(tenantId,
                    PhoneNumbers.canonical(view.conversation().customerPhone())));
        });
    }

    /** History page: the {@code limit} messages before {@code before} (null: the latest), oldest first. */
    public List<MessageView> messages(UUID conversationId, Instant before, int limit) {
        CurrentTenant.require();
        return transactions.inTransaction(() -> {
            require(conversationId);
            return messages.listViews(conversationId, before, Math.clamp(limit, 1, MAX_PAGE));
        });
    }

    /**
     * The attendant takes the conversation: the bot stops answering it (the customer's messages are only stored and
     * shown in the panel) and the attendant answers from the panel. Taking a conversation someone else holds moves
     * it to the caller. Idempotent.
     */
    public Item takeOver(UUID conversationId, UUID userId) {
        return changeBotStatus(conversationId, BotStatus.PAUSED, userId);
    }

    /** Hands the conversation back to the bot, which answers the customer's next messages. Idempotent. */
    public Item handBack(UUID conversationId) {
        return changeBotStatus(conversationId, BotStatus.ACTIVE, null);
    }

    /** Sends a message written by the attendant. Only while the conversation is taken over (bot paused). */
    public Message reply(UUID conversationId, UUID userId, String text) {
        CurrentTenant.require();
        String content = text == null ? "" : text.strip();
        if (content.isEmpty()) {
            throw new ValidationException("Escreva a mensagem.");
        }
        if (content.length() > MAX_TEXT_LENGTH) {
            throw new ValidationException("A mensagem passa de " + MAX_TEXT_LENGTH + " caracteres.");
        }
        Conversation conversation = transactions.inTransaction(() -> require(conversationId));
        if (conversation.isBotActive()) {
            throw new ConflictException("Assuma a conversa antes de responder: o robô ainda está atendendo.");
        }
        return sender.sendHumanMessage(conversation, content, userId);
    }

    private Item changeBotStatus(UUID conversationId, BotStatus status, UUID assignedUserId) {
        CurrentTenant.require();
        transactions.inTransaction(() -> {
            Conversation conversation = require(conversationId);
            conversations.updateBotStatus(conversation.id(), status, assignedUserId, clock.instant());
            return null;
        });
        panel.publish(CurrentTenant.require(), PanelEvent.conversation(conversationId));
        return get(conversationId);
    }

    private Conversation require(UUID conversationId) {
        return conversations.findById(conversationId)
                .orElseThrow(() -> new NotFoundException("Conversa não encontrada."));
    }
}
