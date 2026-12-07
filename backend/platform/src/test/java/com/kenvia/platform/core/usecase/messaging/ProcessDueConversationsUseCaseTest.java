package com.kenvia.platform.core.usecase.messaging;

import com.kenvia.platform.core.domain.messaging.BotStatus;
import com.kenvia.platform.core.domain.messaging.Conversation;
import com.kenvia.platform.core.domain.messaging.Message;
import com.kenvia.platform.core.domain.messaging.MessageDirection;
import com.kenvia.platform.core.domain.messaging.MessageStatus;
import com.kenvia.platform.core.domain.messaging.OutboundMessageRequested;
import com.kenvia.platform.core.domain.messaging.SenderType;
import com.kenvia.platform.core.gateway.ConversationGateway;
import com.kenvia.platform.core.gateway.MessageEventPublisherGateway;
import com.kenvia.platform.core.gateway.AdminPhoneGateway;
import com.kenvia.platform.core.gateway.MessageGateway;
import com.kenvia.platform.core.gateway.PanelNotificationGateway;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProcessDueConversationsUseCaseTest {

    private static final Instant NOW = Instant.parse("2026-11-30T12:00:00Z");

    private final ConversationGateway conversations = mock(ConversationGateway.class);
    private final MessageGateway messages = mock(MessageGateway.class);
    private final MessageEventPublisherGateway publisher = mock(MessageEventPublisherGateway.class);
    private final AdminPhoneGateway adminPhones = mock(AdminPhoneGateway.class);
    private final ConversationResponder adminResponder = mock(ConversationResponder.class);
    private final ProcessDueConversationsUseCase useCase = new ProcessDueConversationsUseCase(conversations, messages,
            new OutboundMessageSender(messages, conversations, publisher, PanelNotificationGateway.NONE,
                    new DirectTransactions(), Clock.fixed(NOW, ZoneOffset.UTC)),
            new EchoConversationResponder(), adminResponder, adminPhones, new DirectTransactions(),
            Clock.fixed(NOW, ZoneOffset.UTC), 50,
            Duration.ofSeconds(30));

    private final UUID tenantId = UUID.randomUUID();

    @Test
    void answersTheWholeBlockOnce() {
        Conversation conversation = conversation(BotStatus.ACTIVE);
        when(conversations.lockDue(NOW, 50)).thenReturn(List.of(conversation));
        when(messages.claimUnprocessedInbound(conversation.id(), NOW))
                .thenReturn(List.of(inbound(conversation, "Oi"), inbound(conversation, "Quero uma marmita")));
        when(messages.create(any())).thenAnswer(inv -> inv.getArgument(0));

        assertThat(useCase.execute()).isEqualTo(1);

        verify(conversations).clearPending(conversation.id());
        ArgumentCaptor<Message> reply = ArgumentCaptor.forClass(Message.class);
        verify(messages).create(reply.capture());
        assertThat(reply.getValue().content()).isEqualTo("Eco: Oi\nQuero uma marmita");
        assertThat(reply.getValue().direction()).isEqualTo(MessageDirection.OUTBOUND);
        assertThat(reply.getValue().senderType()).isEqualTo(SenderType.BOT);
        assertThat(reply.getValue().status()).isEqualTo(MessageStatus.PENDING);
        ArgumentCaptor<OutboundMessageRequested> event = ArgumentCaptor.forClass(OutboundMessageRequested.class);
        verify(publisher).publish(event.capture());
        assertThat(event.getValue().messageId()).isEqualTo(reply.getValue().id());
    }

    @Test
    void pausedBotOnlyKeepsTheMessages() {
        Conversation conversation = conversation(BotStatus.PAUSED);
        when(conversations.lockDue(NOW, 50)).thenReturn(List.of(conversation));
        when(messages.claimUnprocessedInbound(conversation.id(), NOW)).thenReturn(List.of(inbound(conversation, "Oi")));

        useCase.execute();

        verify(messages, never()).create(any());
        verify(publisher, never()).publish(any(OutboundMessageRequested.class));
    }

    @Test
    void adminNumberGoesToTheAdminAgentEvenWithBotPaused() {
        Conversation conversation = conversation(BotStatus.PAUSED);
        when(conversations.lockDue(NOW, 50)).thenReturn(List.of(conversation));
        when(messages.claimUnprocessedInbound(conversation.id(), NOW)).thenReturn(List.of(inbound(conversation, "Oi")));
        // stored with the 9th digit, WhatsApp sends without it: still the same admin
        when(adminPhones.isAdmin(tenantId, "551199990000")).thenReturn(true);
        when(adminResponder.respond(any(), any())).thenReturn(List.of("Olá, chefe!"));
        when(messages.create(any())).thenAnswer(inv -> inv.getArgument(0));

        useCase.execute();

        ArgumentCaptor<Message> reply = ArgumentCaptor.forClass(Message.class);
        verify(messages).create(reply.capture());
        assertThat(reply.getValue().content()).isEqualTo("Olá, chefe!");
    }

    @Test
    void failedBlockIsReleasedAndRescheduled() {
        Conversation conversation = conversation(BotStatus.ACTIVE);
        Message msg = inbound(conversation, "Oi");
        when(conversations.lockDue(NOW, 50)).thenReturn(List.of(conversation));
        when(messages.claimUnprocessedInbound(conversation.id(), NOW)).thenReturn(List.of(msg));
        when(messages.create(any())).thenAnswer(inv -> inv.getArgument(0));
        doThrow(new IllegalStateException("broker down")).when(publisher).publish(any(OutboundMessageRequested.class));

        useCase.execute();

        verify(messages).markFailed(any(), any());
        verify(messages).releaseClaim(List.of(msg.id()));
        verify(conversations).scheduleProcessing(eq(conversation.id()), any(), eq(NOW.plusSeconds(30)), any(), any());
    }

    private Conversation conversation(BotStatus status) {
        return new Conversation(UUID.randomUUID(), tenantId, UUID.randomUUID(), "551199990000", "João", status,
                NOW.minusSeconds(5), NOW.minusSeconds(1), NOW.minusSeconds(5), NOW.minusSeconds(60));
    }

    private Message inbound(Conversation c, String text) {
        return Message.inbound(tenantId, c.id(), UUID.randomUUID().toString(), text, NOW.minusSeconds(5));
    }
}
