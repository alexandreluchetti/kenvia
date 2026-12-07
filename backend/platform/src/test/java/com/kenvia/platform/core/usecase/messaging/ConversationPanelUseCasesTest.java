package com.kenvia.platform.core.usecase.messaging;

import com.kenvia.api.tenant.TenantContextHolder;
import com.kenvia.platform.core.domain.messaging.AdminPhone;
import com.kenvia.platform.core.domain.messaging.BotStatus;
import com.kenvia.platform.core.domain.messaging.Conversation;
import com.kenvia.platform.core.domain.messaging.ConversationView;
import com.kenvia.platform.core.domain.messaging.Message;
import com.kenvia.platform.core.domain.messaging.OutboundMessageRequested;
import com.kenvia.platform.core.domain.messaging.SenderType;
import com.kenvia.platform.core.domain.realtime.PanelEvent;
import com.kenvia.platform.core.exception.ConflictException;
import com.kenvia.platform.core.exception.ForbiddenOperationException;
import com.kenvia.platform.core.exception.NotFoundException;
import com.kenvia.platform.core.exception.ValidationException;
import com.kenvia.platform.core.gateway.AdminPhoneGateway;
import com.kenvia.platform.core.gateway.ConversationGateway;
import com.kenvia.platform.core.gateway.MessageEventPublisherGateway;
import com.kenvia.platform.core.gateway.MessageGateway;
import com.kenvia.platform.core.gateway.PanelNotificationGateway;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ConversationPanelUseCasesTest {

    private static final Instant NOW = Instant.parse("2026-12-07T15:00:00Z");

    private final UUID tenantId = UUID.randomUUID();
    private final UUID attendant = UUID.randomUUID();
    private final ConversationGateway conversations = mock(ConversationGateway.class);
    private final MessageGateway messages = mock(MessageGateway.class);
    private final AdminPhoneGateway adminPhones = mock(AdminPhoneGateway.class);
    private final MessageEventPublisherGateway publisher = mock(MessageEventPublisherGateway.class);
    private final PanelNotificationGateway panel = mock(PanelNotificationGateway.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final ConversationPanelUseCases useCases = new ConversationPanelUseCases(conversations, messages,
            adminPhones, new OutboundMessageSender(messages, conversations, publisher, panel, new DirectTransactions(),
            clock), panel, new DirectTransactions(), clock);

    private final Conversation active = Conversation.start(tenantId, UUID.randomUUID(), "5521988887777", "Bruno",
            NOW);
    private final Conversation paused = new Conversation(active.id(), tenantId, active.channelId(),
            active.customerPhone(), active.customerName(), BotStatus.PAUSED, null, null, NOW, NOW);

    @Test
    void takingOverPausesTheBotForTheAttendantAndTellsThePanels() {
        when(conversations.findById(active.id())).thenReturn(Optional.of(active));
        when(conversations.findView(active.id())).thenReturn(Optional.of(view(paused, attendant)));

        ConversationPanelUseCases.Item item = inTenant(() -> useCases.takeOver(active.id(), attendant));

        verify(conversations).updateBotStatus(active.id(), BotStatus.PAUSED, attendant, NOW);
        verify(panel).publish(tenantId, PanelEvent.conversation(active.id()));
        assertThat(item.view().assignedUserId()).isEqualTo(attendant);
    }

    @Test
    void handingBackResumesTheBotAndClearsTheAttendant() {
        when(conversations.findById(active.id())).thenReturn(Optional.of(paused));
        when(conversations.findView(active.id())).thenReturn(Optional.of(view(active, null)));

        inTenant(() -> useCases.handBack(active.id()));

        verify(conversations).updateBotStatus(active.id(), BotStatus.ACTIVE, null, NOW);
        verify(panel).publish(tenantId, PanelEvent.conversation(active.id()));
    }

    @Test
    void theAttendantAnswersOnlyAfterTakingOver() {
        when(conversations.findById(active.id())).thenReturn(Optional.of(active));

        assertThatThrownBy(() -> inTenant(() -> useCases.reply(active.id(), attendant, "Oi, aqui é a Ana")))
                .isInstanceOf(ConflictException.class).hasMessageContaining("Assuma a conversa");
        verify(messages, never()).create(any());
    }

    @Test
    void replyIsStoredAsTheAttendantsMessageAndQueuedForDelivery() {
        when(conversations.findById(active.id())).thenReturn(Optional.of(paused));
        when(messages.create(any())).thenAnswer(call -> call.getArgument(0));

        Message sent = inTenant(() -> useCases.reply(active.id(), attendant, "  Oi, aqui é a Ana  "));

        ArgumentCaptor<Message> stored = ArgumentCaptor.forClass(Message.class);
        verify(messages).create(stored.capture());
        assertThat(stored.getValue().senderType()).isEqualTo(SenderType.HUMAN);
        assertThat(stored.getValue().authorUserId()).isEqualTo(attendant);
        assertThat(stored.getValue().content()).isEqualTo("Oi, aqui é a Ana");
        assertThat(sent.id()).isEqualTo(stored.getValue().id());
        verify(conversations).touch(active.id(), NOW);
        verify(publisher).publish(any(OutboundMessageRequested.class));
        verify(panel).publish(tenantId, PanelEvent.message(active.id(), sent.id()));
    }

    @Test
    void emptyRepliesAreRefused() {
        assertThatThrownBy(() -> inTenant(() -> useCases.reply(active.id(), attendant, "   ")))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    void anotherTenantsConversationIsNotFound() {
        // RLS hides it: the gateway finds nothing
        when(conversations.findById(active.id())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> inTenant(() -> useCases.takeOver(active.id(), attendant)))
                .isInstanceOf(NotFoundException.class);
        verify(panel, never()).publish(any(), any());
    }

    @Test
    void administratorNumbersAreFlaggedInTheList() {
        Conversation staff = Conversation.start(tenantId, active.channelId(), "5511999990000", "Dona", NOW);
        when(adminPhones.list(tenantId)).thenReturn(List.of(new AdminPhone(tenantId, "551199990000", "Dona")));
        when(conversations.listViews(100)).thenReturn(List.of(view(active, null), view(staff, null)));

        List<ConversationPanelUseCases.Item> items = inTenant(() -> useCases.list(100));

        assertThat(items).extracting(ConversationPanelUseCases.Item::admin).containsExactly(false, true);
    }

    @Test
    void onlyUsersOfAnEstablishmentUseThePanel() {
        assertThatThrownBy(() -> useCases.list(10)).isInstanceOf(ForbiddenOperationException.class);
    }

    private <T> T inTenant(Supplier<T> action) {
        return TenantContextHolder.callInTenant(tenantId, action);
    }

    private static ConversationView view(Conversation conversation, UUID assigned) {
        return new ConversationView(conversation, assigned, assigned == null ? null : "Ana", NOW, null);
    }
}
