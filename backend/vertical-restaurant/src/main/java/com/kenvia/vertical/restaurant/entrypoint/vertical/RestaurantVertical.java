package com.kenvia.vertical.restaurant.entrypoint.vertical;

import com.kenvia.api.tenant.TenantContext;
import com.kenvia.api.vertical.ToolDefinition;
import com.kenvia.api.vertical.Vertical;
import com.kenvia.vertical.restaurant.core.domain.RestaurantConfig;

import java.util.List;

/**
 * Entry point of the restaurant niche into the platform. Prompt and tools are filled in Phase 3;
 * in Phase 0 it only registers the vertical so tenants can be created with {@code verticalId = "restaurant"}.
 */
public class RestaurantVertical implements Vertical {

    public static final String ID = "restaurant";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String systemPrompt(TenantContext ctx) {
        return "Você é o atendente virtual de " + ctx.tenantName() + ", um restaurante de marmitas. "
                + "Seja cordial, natural e use mensagens curtas, adequadas ao WhatsApp.";
    }

    @Override
    public List<ToolDefinition> customerTools() {
        return List.of();
    }

    @Override
    public List<ToolDefinition> adminTools() {
        return List.of();
    }

    @Override
    public Class<?> configType() {
        return RestaurantConfig.class;
    }
}
