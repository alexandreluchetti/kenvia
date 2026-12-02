package com.kenvia.platform.core.usecase.messaging;

import com.kenvia.api.tenant.TenantContext;
import com.kenvia.api.vertical.ToolDefinition;
import com.kenvia.api.vertical.Vertical;
import com.kenvia.platform.core.gateway.MessageGateway;
import com.kenvia.platform.core.gateway.TenantGateway;
import com.kenvia.platform.core.gateway.VerticalRegistryGateway;
import com.kenvia.platform.core.usecase.agent.AgentRunner;

import java.util.List;

/**
 * Answers the tenant's administrator numbers with the vertical's admin agent (admin prompt + admin tools),
 * e.g. "Hoje: frango assado, bife acebolado. P R$18, M R$22" -> menu summary -> "ok" -> menu saved.
 */
public class AdminConversationResponder extends AgentConversationResponder {

    static final String AGENT = "admin";

    public AdminConversationResponder(TenantGateway tenants, VerticalRegistryGateway verticals,
                                      MessageGateway messages, AgentRunner agentRunner, int historyLimit) {
        super(tenants, verticals, messages, agentRunner, historyLimit);
    }

    @Override
    protected String agent() {
        return AGENT;
    }

    @Override
    protected String systemPrompt(Vertical vertical, TenantContext context) {
        return vertical.adminSystemPrompt(context);
    }

    @Override
    protected List<ToolDefinition> tools(Vertical vertical) {
        return vertical.adminTools();
    }
}
