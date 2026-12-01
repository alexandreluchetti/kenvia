package com.kenvia.platform.core.usecase.messaging;

import com.kenvia.api.tenant.TenantContext;
import com.kenvia.api.vertical.Vertical;
import com.kenvia.platform.core.domain.Tenant;
import com.kenvia.platform.core.domain.llm.LlmMessage;
import com.kenvia.platform.core.domain.messaging.Conversation;
import com.kenvia.platform.core.domain.messaging.Message;
import com.kenvia.platform.core.domain.messaging.MessageDirection;
import com.kenvia.platform.core.exception.NotFoundException;
import com.kenvia.platform.core.gateway.MessageGateway;
import com.kenvia.platform.core.gateway.TenantGateway;
import com.kenvia.platform.core.gateway.VerticalRegistryGateway;
import com.kenvia.platform.core.usecase.agent.AgentRunner;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Answers the tenant's administrator numbers with the vertical's admin agent (admin prompt + admin tools),
 * e.g. "Hoje: frango assado, bife acebolado. P R$18, M R$22" -> menu summary -> "ok" -> menu saved.
 */
public class AdminConversationResponder implements ConversationResponder {

    static final String AGENT = "admin";

    private final TenantGateway tenants;
    private final VerticalRegistryGateway verticals;
    private final MessageGateway messages;
    private final AgentRunner agentRunner;
    private final int historyLimit;

    public AdminConversationResponder(TenantGateway tenants, VerticalRegistryGateway verticals,
                                      MessageGateway messages, AgentRunner agentRunner, int historyLimit) {
        this.tenants = tenants;
        this.verticals = verticals;
        this.messages = messages;
        this.agentRunner = agentRunner;
        this.historyLimit = historyLimit;
    }

    @Override
    public Optional<String> respond(Conversation conversation, List<Message> block) {
        Tenant tenant = tenants.findById(conversation.tenantId())
                .orElseThrow(() -> new NotFoundException("Estabelecimento não encontrado."));
        Vertical vertical = verticals.find(tenant.verticalId())
                .orElseThrow(() -> new NotFoundException("Vertical não instalada: " + tenant.verticalId()));
        TenantContext context = new TenantContext(tenant.id(), tenant.name(), tenant.verticalId(),
                tenant.verticalConfig());

        String latest = block.stream().map(Message::content).collect(Collectors.joining("\n"));
        List<LlmMessage> history = toHistory(messages.findRecent(conversation.id(), historyLimit));

        AgentRunner.Result result = agentRunner.run(new AgentRunner.Request(context, conversation.id(),
                conversation.customerPhone(), AGENT, vertical.adminSystemPrompt(context), history,
                vertical.adminTools(), latest));
        return Optional.of(result.reply());
    }

    /**
     * Stored messages -> alternating text turns: consecutive messages of the same side are merged and the history
     * starts with the person (the model API requires a user turn first).
     */
    static List<LlmMessage> toHistory(List<Message> stored) {
        List<LlmMessage> turns = new ArrayList<>();
        for (Message message : stored) {
            LlmMessage.Role role = message.direction() == MessageDirection.INBOUND
                    ? LlmMessage.Role.USER : LlmMessage.Role.ASSISTANT;
            if (turns.isEmpty() && role == LlmMessage.Role.ASSISTANT) {
                continue;
            }
            if (!turns.isEmpty() && turns.getLast().role() == role) {
                LlmMessage previous = turns.removeLast();
                turns.add(new LlmMessage(role, previous.text() + "\n" + message.content()));
            } else {
                turns.add(new LlmMessage(role, message.content()));
            }
        }
        return turns;
    }
}
