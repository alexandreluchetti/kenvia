package com.kenvia.platform.core.usecase.messaging;

import com.kenvia.api.tenant.TenantContext;
import com.kenvia.api.vertical.ToolDefinition;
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
import java.util.stream.Collectors;

/**
 * Answers a debounced block with one of the tenant's vertical agents: resolves the tenant and its vertical, builds
 * the history (last N stored messages) and runs the {@link AgentRunner}. Subclasses choose the agent (prompt and
 * tools) and may act on the side effects requested by the tools.
 */
public abstract class AgentConversationResponder implements ConversationResponder {

    private final TenantGateway tenants;
    private final VerticalRegistryGateway verticals;
    private final MessageGateway messages;
    private final AgentRunner agentRunner;
    private final int historyLimit;

    protected AgentConversationResponder(TenantGateway tenants, VerticalRegistryGateway verticals,
                                         MessageGateway messages, AgentRunner agentRunner, int historyLimit) {
        this.tenants = tenants;
        this.verticals = verticals;
        this.messages = messages;
        this.agentRunner = agentRunner;
        this.historyLimit = historyLimit;
    }

    /** Short agent name for usage records, e.g. "admin" or "customer". */
    protected abstract String agent();

    protected abstract String systemPrompt(Vertical vertical, TenantContext context);

    protected abstract List<ToolDefinition> tools(Vertical vertical);

    /**
     * Called after the turn with the side effects the tools requested (default: none handled).
     *
     * @return extra messages to send after the reply, in order
     */
    protected List<String> afterTurn(Conversation conversation, AgentRunner.Result result) {
        return List.of();
    }

    @Override
    public List<String> respond(Conversation conversation, List<Message> block) {
        Tenant tenant = tenants.findById(conversation.tenantId())
                .orElseThrow(() -> new NotFoundException("Estabelecimento não encontrado."));
        Vertical vertical = verticals.find(tenant.verticalId())
                .orElseThrow(() -> new NotFoundException("Vertical não instalada: " + tenant.verticalId()));
        TenantContext context = new TenantContext(tenant.id(), tenant.name(), tenant.verticalId(),
                tenant.verticalConfig());

        String latest = block.stream().map(Message::content).collect(Collectors.joining("\n"));
        List<LlmMessage> history = toHistory(messages.findRecent(conversation.id(), historyLimit));

        AgentRunner.Result result = agentRunner.run(new AgentRunner.Request(context, conversation.id(),
                conversation.customerPhone(), conversation.customerName(), agent(),
                systemPrompt(vertical, context), history, tools(vertical), latest, block.getLast().createdAt()));
        List<String> followUps = afterTurn(conversation, result);
        List<String> out = new ArrayList<>();
        if (result.reply() != null && !result.reply().isBlank()) {
            out.add(result.reply());
        }
        out.addAll(followUps);
        return out;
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
