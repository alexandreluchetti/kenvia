package com.kenvia.platform.core.usecase.messaging;

import com.kenvia.api.tenant.TenantContextHolder;
import com.kenvia.platform.core.domain.messaging.Conversation;
import com.kenvia.platform.core.domain.messaging.Message;
import com.kenvia.platform.core.domain.messaging.OutboundMessageRequested;
import com.kenvia.platform.core.domain.messaging.PhoneNumbers;
import com.kenvia.platform.core.domain.messaging.SenderType;
import com.kenvia.platform.core.gateway.AdminPhoneGateway;
import com.kenvia.platform.core.gateway.ConversationGateway;
import com.kenvia.platform.core.gateway.MessageEventPublisherGateway;
import com.kenvia.platform.core.gateway.MessageGateway;
import com.kenvia.platform.core.gateway.TransactionGateway;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Runs periodically (scheduler). Claims conversations whose debounce window elapsed and hands each block of
 * customer messages to the {@link ConversationResponder}. State lives only in the database and claims use
 * {@code FOR UPDATE SKIP LOCKED}, so any number of app instances can run it concurrently.
 */
public class ProcessDueConversationsUseCase {

    record Block(Conversation conversation, List<Message> messages) {
    }

    private static final System.Logger LOG = System.getLogger(ProcessDueConversationsUseCase.class.getName());

    private final ConversationGateway conversations;
    private final MessageGateway messages;
    private final MessageEventPublisherGateway publisher;
    private final ConversationResponder customerResponder;
    private final ConversationResponder adminResponder;
    private final AdminPhoneGateway adminPhones;
    private final TransactionGateway transactions;
    private final Clock clock;
    private final int batchSize;
    private final Duration retryDelay;

    /**
     * @param customerResponder answers customers (echo in Phase 1, AI attendant in Phase 3)
     * @param adminResponder    answers the tenant's administrator numbers (admin agent)
     */
    public ProcessDueConversationsUseCase(ConversationGateway conversations, MessageGateway messages,
                                          MessageEventPublisherGateway publisher,
                                          ConversationResponder customerResponder,
                                          ConversationResponder adminResponder, AdminPhoneGateway adminPhones,
                                          TransactionGateway transactions, Clock clock, int batchSize,
                                          Duration retryDelay) {
        this.conversations = conversations;
        this.messages = messages;
        this.publisher = publisher;
        this.customerResponder = customerResponder;
        this.adminResponder = adminResponder;
        this.adminPhones = adminPhones;
        this.transactions = transactions;
        this.clock = clock;
        this.batchSize = batchSize;
        this.retryDelay = retryDelay;
    }

    /** @return number of conversation blocks handled */
    public int execute() {
        Instant now = clock.instant();
        List<Block> blocks = TenantContextHolder.callAsSystem(() -> transactions.inTransaction(() ->
                conversations.lockDue(now, batchSize).stream()
                        .map(conversation -> {
                            conversations.clearPending(conversation.id());
                            return new Block(conversation, messages.claimUnprocessedInbound(conversation.id(), now));
                        })
                        .toList()));

        for (Block block : blocks) {
            TenantContextHolder.runInTenant(block.conversation().tenantId(), () -> handleSafely(block));
        }
        return blocks.size();
    }

    private void handleSafely(Block block) {
        try {
            handle(block);
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.ERROR, "Failed to process conversation " + block.conversation().id()
                    + "; will retry", e);
            reschedule(block);
        }
    }

    private void handle(Block block) {
        Conversation conversation = block.conversation();
        if (block.messages().isEmpty()) {
            return;
        }
        boolean admin = adminPhones.isAdmin(conversation.tenantId(),
                PhoneNumbers.canonical(conversation.customerPhone()));
        if (!admin && !conversation.isBotActive()) {
            // Paused bot: messages are already stored; the panel shows them (real-time push arrives in Phase 5).
            // Administrators are always answered (they may be the ones who paused it).
            return;
        }
        ConversationResponder responder = admin ? adminResponder : customerResponder;
        Optional<String> reply = responder.respond(conversation, block.messages());
        if (reply.isEmpty()) {
            return;
        }
        Instant now = clock.instant();
        Message outbound = transactions.inTransaction(() -> messages.create(
                Message.outbound(conversation.tenantId(), conversation.id(), SenderType.BOT, reply.get(), now)));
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
    }

    private void reschedule(Block block) {
        Instant now = clock.instant();
        Conversation c = block.conversation();
        transactions.inTransaction(() -> {
            messages.releaseClaim(block.messages().stream().map(Message::id).toList());
            Instant pendingSince = c.pendingSince() != null ? c.pendingSince() : now;
            conversations.scheduleProcessing(c.id(), pendingSince, now.plus(retryDelay), c.lastMessageAt(),
                    c.customerName());
            return null;
        });
    }
}
