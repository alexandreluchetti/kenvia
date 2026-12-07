package com.kenvia.platform.core.usecase.messaging;

import com.kenvia.api.tenant.TenantContext;
import com.kenvia.api.vertical.ConversationAction;
import com.kenvia.api.vertical.ToolDefinition;
import com.kenvia.api.vertical.Vertical;
import com.kenvia.platform.core.domain.messaging.BotStatus;
import com.kenvia.platform.core.domain.messaging.Conversation;
import com.kenvia.platform.core.gateway.ConversationGateway;
import com.kenvia.platform.core.domain.realtime.PanelEvent;
import com.kenvia.platform.core.gateway.MessageGateway;
import com.kenvia.platform.core.gateway.PanelNotificationGateway;
import com.kenvia.platform.core.gateway.TenantGateway;
import com.kenvia.platform.core.gateway.TransactionGateway;
import com.kenvia.platform.core.gateway.VerticalRegistryGateway;
import com.kenvia.platform.core.usecase.agent.AgentRunner;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;

/**
 * The AI attendant: answers customers with the vertical's prompt and customer tools, then performs the side effects
 * the tools asked for. A hand-off pauses the bot in this conversation (the customer's next messages are only
 * stored) and warns the staff; the reply of this turn still goes out (e.g. "vou chamar um atendente"). Messages
 * the tools asked to send verbatim (e.g. a Pix code) go out right after the reply.
 */
public class CustomerConversationResponder extends AgentConversationResponder {

    static final String AGENT = "customer";

    private final ConversationGateway conversations;
    private final StaffNotifier staff;
    private final TransactionGateway transactions;
    private final PanelNotificationGateway panel;
    private final Clock clock;

    public CustomerConversationResponder(TenantGateway tenants, VerticalRegistryGateway verticals,
                                         MessageGateway messages, AgentRunner agentRunner, int historyLimit,
                                         ConversationGateway conversations, StaffNotifier staff,
                                         TransactionGateway transactions, PanelNotificationGateway panel,
                                         Clock clock) {
        super(tenants, verticals, messages, agentRunner, historyLimit);
        this.conversations = conversations;
        this.staff = staff;
        this.transactions = transactions;
        this.panel = panel;
        this.clock = clock;
    }

    @Override
    protected String agent() {
        return AGENT;
    }

    @Override
    protected String systemPrompt(Vertical vertical, TenantContext context) {
        return vertical.systemPrompt(context);
    }

    @Override
    protected List<ToolDefinition> tools(Vertical vertical) {
        return vertical.customerTools();
    }

    @Override
    protected List<String> afterTurn(Conversation conversation, AgentRunner.Result result) {
        List<String> followUps = new ArrayList<>();
        boolean handedOff = false;
        for (ConversationAction action : result.actions()) {
            switch (action) {
                case ConversationAction.HandOffToHuman handOff -> {
                    if (!handedOff) {
                        handedOff = true;
                        transactions.inTransaction(() -> {
                            conversations.updateBotStatus(conversation.id(), BotStatus.PAUSED, null,
                                    clock.instant());
                            return null;
                        });
                        panel.publish(conversation.tenantId(), PanelEvent.conversation(conversation.id()));
                        staff.notify(conversation, handOffText(conversation, handOff.reason()));
                    }
                }
                case ConversationAction.NotifyStaff notify -> staff.notify(conversation, notify.message());
                case ConversationAction.SendToCustomer send -> followUps.add(send.text());
            }
        }
        return followUps;
    }

    static String handOffText(Conversation conversation, String reason) {
        String who = conversation.customerName() == null ? conversation.customerPhone()
                : conversation.customerName() + " (" + conversation.customerPhone() + ")";
        return "🔔 *Atendimento humano solicitado*\nCliente: " + who + "\nMotivo: " + reason
                + "\n\nO robô foi pausado nesta conversa. Assuma e responda pelo painel (Conversas). Ao terminar, "
                + "devolva a conversa ao robô.";
    }
}
