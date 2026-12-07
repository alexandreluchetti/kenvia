package com.kenvia.platform.core.usecase.messaging;

import com.kenvia.platform.core.domain.messaging.BotStatus;
import com.kenvia.platform.core.domain.messaging.Conversation;
import com.kenvia.platform.core.domain.messaging.DebouncePolicy;
import com.kenvia.platform.core.domain.messaging.InboundMessageReceived;
import com.kenvia.platform.core.domain.messaging.Message;
import com.kenvia.platform.core.domain.messaging.MessagingProvider;
import com.kenvia.platform.core.gateway.ConversationGateway;
import com.kenvia.platform.core.domain.realtime.PanelEvent;
import com.kenvia.platform.core.gateway.MessageGateway;
import com.kenvia.platform.core.gateway.PanelNotificationGateway;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RegisterInboundMessageUseCaseTest {

    private static final Instant NOW = Instant.parse("2026-11-30T12:00:00Z");

    private final ConversationGateway conversations = mock(ConversationGateway.class);
    private final MessageGateway messages = mock(MessageGateway.class);
    private final PanelNotificationGateway panel = mock(PanelNotificationGateway.class);
    private final RegisterInboundMessageUseCase useCase = new RegisterInboundMessageUseCase(conversations, messages,
            new DirectTransactions(), new DebouncePolicy(Duration.ofSeconds(4), Duration.ofSeconds(15)),
            panel, Clock.fixed(NOW, ZoneOffset.UTC));

    private final UUID tenantId = UUID.randomUUID();
    private final UUID channelId = UUID.randomUUID();

    @Test
    void storesMessageAndSchedulesDebounce() {
        Conversation existing = conversation(null);
        when(conversations.findOrCreate(any())).thenReturn(existing);
        when(messages.createIfAbsent(any())).thenReturn(true);

        assertThat(useCase.execute(event("WA-1"))).isEqualTo(RegisterInboundMessageUseCase.Result.STORED);

        ArgumentCaptor<Message> stored = ArgumentCaptor.forClass(Message.class);
        verify(messages).createIfAbsent(stored.capture());
        assertThat(stored.getValue().conversationId()).isEqualTo(existing.id());
        assertThat(stored.getValue().externalId()).isEqualTo("WA-1");
        // arrival time, not the provider's second-precision timestamp (keeps the order of a burst)
        assertThat(stored.getValue().createdAt()).isEqualTo(NOW);
        verify(conversations).scheduleProcessing(existing.id(), NOW, NOW.plusSeconds(4), NOW, "João");
        // the panels see the message at once, whatever the bot does with it
        verify(panel).publish(existing.tenantId(), PanelEvent.message(existing.id(), stored.getValue().id()));
    }

    @Test
    void keepsPendingSinceSoMaxWaitCapsTheDelay() {
        Instant pendingSince = NOW.minusSeconds(13);
        when(conversations.findOrCreate(any())).thenReturn(conversation(pendingSince));
        when(messages.createIfAbsent(any())).thenReturn(true);

        useCase.execute(event("WA-2"));

        // now + 4s would be after pendingSince + 15s, so the cap wins
        verify(conversations).scheduleProcessing(any(), any(), any(), any(), any());
        ArgumentCaptor<Instant> due = ArgumentCaptor.forClass(Instant.class);
        verify(conversations).scheduleProcessing(any(), any(), due.capture(), any(), any());
        assertThat(due.getValue()).isEqualTo(pendingSince.plusSeconds(15));
    }

    @Test
    void redeliveredEventIsIgnored() {
        when(conversations.findOrCreate(any())).thenReturn(conversation(null));
        when(messages.createIfAbsent(any())).thenReturn(false);

        assertThat(useCase.execute(event("WA-1"))).isEqualTo(RegisterInboundMessageUseCase.Result.DUPLICATE);
        verify(conversations, never()).scheduleProcessing(any(), any(), any(), any(), any());
        verify(panel, never()).publish(any(), any());
    }

    private Conversation conversation(Instant pendingSince) {
        return new Conversation(UUID.randomUUID(), tenantId, channelId, "5511999990000", null, BotStatus.ACTIVE,
                pendingSince, pendingSince == null ? null : pendingSince.plusSeconds(4), NOW, NOW);
    }

    private InboundMessageReceived event(String externalId) {
        return new InboundMessageReceived(UUID.randomUUID(), tenantId, channelId, MessagingProvider.EVOLUTION,
                externalId, "5511999990000", "João", "Oi", NOW.minusSeconds(2), NOW);
    }
}
