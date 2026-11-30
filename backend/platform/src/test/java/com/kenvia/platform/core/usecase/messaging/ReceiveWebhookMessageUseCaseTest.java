package com.kenvia.platform.core.usecase.messaging;

import com.kenvia.api.tenant.TenantContextHolder;
import com.kenvia.platform.core.domain.messaging.InboundMessageReceived;
import com.kenvia.platform.core.domain.messaging.MessagingChannel;
import com.kenvia.platform.core.domain.messaging.MessagingProvider;
import com.kenvia.platform.core.gateway.MessageEventPublisherGateway;
import com.kenvia.platform.core.gateway.MessagingChannelGateway;
import com.kenvia.platform.core.gateway.WebhookReceiptGateway;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ReceiveWebhookMessageUseCaseTest {

    private static final Instant NOW = Instant.parse("2026-11-30T12:00:00Z");

    private final MessagingChannelGateway channels = mock(MessagingChannelGateway.class);
    private final WebhookReceiptGateway receipts = mock(WebhookReceiptGateway.class);
    private final MessageEventPublisherGateway publisher = mock(MessageEventPublisherGateway.class);
    private final ReceiveWebhookMessageUseCase useCase = new ReceiveWebhookMessageUseCase(channels, receipts,
            publisher, new DirectTransactions(), Clock.fixed(NOW, ZoneOffset.UTC));

    private final MessagingChannel channel = MessagingChannel.create(UUID.randomUUID(), MessagingProvider.EVOLUTION,
            "kenvia-ana", NOW);

    @Test
    void publishesNewMessageInTenantScope() {
        when(channels.findByInstanceName("kenvia-ana")).thenReturn(Optional.of(channel));
        when(receipts.registerIfNew(channel.tenantId(), MessagingProvider.EVOLUTION, "WA-1", NOW)).thenReturn(true);
        doAnswer(inv -> {
            assertThat(TenantContextHolder.currentTenantId()).contains(channel.tenantId());
            return null;
        }).when(publisher).publish(any(InboundMessageReceived.class));

        ReceiveWebhookMessageUseCase.Result result = useCase.execute(command("WA-1"));

        assertThat(result).isEqualTo(ReceiveWebhookMessageUseCase.Result.ACCEPTED);
        ArgumentCaptor<InboundMessageReceived> event = ArgumentCaptor.forClass(InboundMessageReceived.class);
        verify(publisher).publish(event.capture());
        assertThat(event.getValue().tenantId()).isEqualTo(channel.tenantId());
        assertThat(event.getValue().channelId()).isEqualTo(channel.id());
        assertThat(event.getValue().partitionKey()).isEqualTo(channel.tenantId() + ":5511999990000");
        assertThat(event.getValue().text()).isEqualTo("Oi");
    }

    @Test
    void duplicateIsNotPublished() {
        when(channels.findByInstanceName("kenvia-ana")).thenReturn(Optional.of(channel));
        when(receipts.registerIfNew(eq(channel.tenantId()), eq(MessagingProvider.EVOLUTION), eq("WA-1"), any()))
                .thenReturn(false);

        assertThat(useCase.execute(command("WA-1"))).isEqualTo(ReceiveWebhookMessageUseCase.Result.DUPLICATE);
        verify(publisher, never()).publish(any(InboundMessageReceived.class));
    }

    @Test
    void unknownInstanceIsIgnored() {
        when(channels.findByInstanceName("kenvia-ana")).thenReturn(Optional.empty());

        assertThat(useCase.execute(command("WA-1"))).isEqualTo(ReceiveWebhookMessageUseCase.Result.UNKNOWN_CHANNEL);
        verify(receipts, never()).registerIfNew(any(), any(), any(), any());
    }

    private static ReceiveWebhookMessageUseCase.Command command(String id) {
        return new ReceiveWebhookMessageUseCase.Command(MessagingProvider.EVOLUTION, "kenvia-ana", id,
                "5511999990000", "João", "Oi", NOW.minusSeconds(1));
    }
}
