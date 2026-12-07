package com.kenvia.platform.core.usecase.messaging;

import com.kenvia.platform.core.domain.messaging.BotStatus;
import com.kenvia.platform.core.domain.messaging.Conversation;
import com.kenvia.platform.core.domain.messaging.Message;
import com.kenvia.platform.core.domain.messaging.MessageDirection;
import com.kenvia.platform.core.domain.messaging.MessageStatus;
import com.kenvia.platform.core.domain.messaging.MessagingChannel;
import com.kenvia.platform.core.domain.messaging.MessagingProvider;
import com.kenvia.platform.core.domain.messaging.OutboundMessageRequested;
import com.kenvia.platform.core.domain.messaging.SenderType;
import com.kenvia.platform.core.exception.MessagingProviderException;
import com.kenvia.platform.core.gateway.ConversationGateway;
import com.kenvia.platform.core.gateway.MessageGateway;
import com.kenvia.platform.core.gateway.MessagingChannelGateway;
import com.kenvia.platform.core.gateway.MessagingGateway;
import com.kenvia.platform.core.gateway.PanelNotificationGateway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SendOutboundMessageUseCaseTest {

    private static final Instant NOW = Instant.parse("2026-11-30T12:00:00Z");

    private final MessageGateway messages = mock(MessageGateway.class);
    private final ConversationGateway conversations = mock(ConversationGateway.class);
    private final MessagingChannelGateway channels = mock(MessagingChannelGateway.class);
    private final MessagingGateway messaging = mock(MessagingGateway.class);
    private final SendOutboundMessageUseCase useCase = new SendOutboundMessageUseCase(messages, conversations,
            channels, messaging, new DirectTransactions(), PanelNotificationGateway.NONE, Clock.fixed(NOW, ZoneOffset.UTC));

    private final UUID tenantId = UUID.randomUUID();
    private final MessagingChannel channel = MessagingChannel.create(tenantId, MessagingProvider.EVOLUTION,
            "kenvia-ana", NOW);
    private final Conversation conversation = new Conversation(UUID.randomUUID(), tenantId, channel.id(),
            "5511999990000", "João", BotStatus.ACTIVE, null, null, NOW, NOW);
    private Message pending;

    @BeforeEach
    void setUp() {
        pending = Message.outbound(tenantId, conversation.id(), SenderType.BOT, "Eco: Oi", NOW);
        when(conversations.findById(conversation.id())).thenReturn(Optional.of(conversation));
        when(channels.findById(channel.id())).thenReturn(Optional.of(channel));
    }

    @Test
    void sendsAndMarksAsSent() {
        when(messages.findById(pending.id())).thenReturn(Optional.of(pending));
        when(messaging.sendText("kenvia-ana", "5511999990000", "Eco: Oi")).thenReturn("WA-OUT-1");

        assertThat(useCase.execute(event())).isEqualTo(SendOutboundMessageUseCase.Result.SENT);
        verify(messages).markSent(pending.id(), "WA-OUT-1", NOW);
    }

    @Test
    void alreadySentIsNotResent() {
        Message sent = new Message(pending.id(), tenantId, conversation.id(), MessageDirection.OUTBOUND,
                SenderType.BOT, "Eco: Oi", "WA-OUT-1", MessageStatus.SENT, null, NOW, null, NOW, null);
        when(messages.findById(pending.id())).thenReturn(Optional.of(sent));

        assertThat(useCase.execute(event())).isEqualTo(SendOutboundMessageUseCase.Result.ALREADY_SENT);
        verify(messaging, never()).sendText(any(), any(), any());
    }

    @Test
    void providerFailureMarksFailedAndRethrowsForRetry() {
        when(messages.findById(pending.id())).thenReturn(Optional.of(pending));
        when(messaging.sendText(any(), any(), any())).thenThrow(new MessagingProviderException("instance offline"));

        assertThatThrownBy(() -> useCase.execute(event())).isInstanceOf(MessagingProviderException.class);
        verify(messages).markFailed(pending.id(), "instance offline");
    }

    private OutboundMessageRequested event() {
        return new OutboundMessageRequested(UUID.randomUUID(), tenantId, conversation.id(), pending.id(),
                conversation.customerPhone(), NOW);
    }
}
