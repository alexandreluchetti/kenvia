package com.kenvia.platform.core.usecase.messaging;

import com.kenvia.api.vertical.ConversationAction;
import com.kenvia.platform.core.domain.llm.LlmTokenUsage;
import com.kenvia.platform.core.domain.messaging.AdminPhone;
import com.kenvia.platform.core.domain.messaging.BotStatus;
import com.kenvia.platform.core.domain.messaging.Conversation;
import com.kenvia.platform.core.gateway.AdminPhoneGateway;
import com.kenvia.platform.core.gateway.ConversationGateway;
import com.kenvia.platform.core.domain.realtime.PanelEvent;
import com.kenvia.platform.core.gateway.MessageGateway;
import com.kenvia.platform.core.gateway.PanelNotificationGateway;
import com.kenvia.platform.core.gateway.TenantGateway;
import com.kenvia.platform.core.gateway.VerticalRegistryGateway;
import com.kenvia.platform.core.usecase.agent.AgentRunner;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CustomerConversationResponderTest {

    private static final Instant NOW = Instant.parse("2026-12-01T15:00:00Z");

    private final ConversationGateway conversations = mock(ConversationGateway.class);
    private final StaffNotifier staff = mock(StaffNotifier.class);
    private final PanelNotificationGateway panel = mock(PanelNotificationGateway.class);
    private final CustomerConversationResponder responder = new CustomerConversationResponder(
            mock(TenantGateway.class), mock(VerticalRegistryGateway.class), mock(MessageGateway.class),
            mock(AgentRunner.class), 20, conversations, staff, new DirectTransactions(), panel,
            Clock.fixed(NOW, ZoneOffset.UTC));
    private final Conversation conversation = Conversation.start(UUID.randomUUID(), UUID.randomUUID(),
            "5511988887777", "Bruno", NOW);

    @Test
    void handOffPausesTheBotOnceAndWarnsTheStaff() {
        responder.afterTurn(conversation, result(
                new ConversationAction.HandOffToHuman("Reclamação"),
                new ConversationAction.HandOffToHuman("Reclamação de novo")));

        verify(conversations, times(1)).updateBotStatus(conversation.id(), BotStatus.PAUSED, null, NOW);
        verify(panel, times(1)).publish(conversation.tenantId(), PanelEvent.conversation(conversation.id()));
        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        verify(staff, times(1)).notify(eq(conversation), text.capture());
        assertThat(text.getValue()).contains("Bruno (5511988887777)").contains("Motivo: Reclamação")
                .contains("pausado");
    }

    @Test
    void notificationsDoNotPauseTheBot() {
        responder.afterTurn(conversation, result(new ConversationAction.NotifyStaff("Bairro fora da tabela")));

        verify(conversations, never()).updateBotStatus(any(), any(), any(), any());
        verify(staff).notify(conversation, "Bairro fora da tabela");
    }

    @Test
    void messagesForTheCustomerGoOutVerbatimAfterTheReplyInOrder() {
        List<String> followUps = responder.afterTurn(conversation, result(
                new ConversationAction.NotifyStaff("Novo pedido"),
                new ConversationAction.SendToCustomer("Pix do pedido nº 1"),
                new ConversationAction.SendToCustomer("00020126CODE")));

        assertThat(followUps).containsExactly("Pix do pedido nº 1", "00020126CODE");
        verify(staff).notify(conversation, "Novo pedido");
    }

    @Test
    void staffIsWarnedOnEveryAdministratorNumberThroughTheCustomersChannel() {
        AdminPhoneGateway phones = mock(AdminPhoneGateway.class);
        OutboundMessageSender sender = mock(OutboundMessageSender.class);
        when(phones.list(conversation.tenantId())).thenReturn(List.of(
                new AdminPhone(conversation.tenantId(), "5511900000001", "Ana"),
                new AdminPhone(conversation.tenantId(), "5511900000002", null)));
        when(conversations.findOrCreate(any())).thenAnswer(call -> call.getArgument(0));
        StaffNotifier notifier = new StaffNotifier(phones, conversations, sender, new DirectTransactions(),
                Clock.fixed(NOW, ZoneOffset.UTC));

        assertThat(notifier.notify(conversation, "Atenção")).isEqualTo(2);

        ArgumentCaptor<Conversation> staffConversation = ArgumentCaptor.forClass(Conversation.class);
        verify(sender, times(2)).sendBotMessage(staffConversation.capture(), eq("Atenção"));
        assertThat(staffConversation.getAllValues()).extracting(Conversation::customerPhone)
                .containsExactly("5511900000001", "5511900000002");
        assertThat(staffConversation.getAllValues()).allSatisfy(c ->
                assertThat(c.channelId()).isEqualTo(conversation.channelId()));
    }

    private static AgentRunner.Result result(ConversationAction... actions) {
        return new AgentRunner.Result("ok", true, 1, LlmTokenUsage.ZERO, List.of(actions));
    }
}
