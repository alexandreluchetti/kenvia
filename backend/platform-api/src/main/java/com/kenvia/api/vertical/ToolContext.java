package com.kenvia.api.vertical;

import com.kenvia.api.tenant.TenantContext;

import java.util.Objects;
import java.util.UUID;

/**
 * Context of a tool call: which tenant, conversation and customer it belongs to.
 */
public record ToolContext(TenantContext tenant, UUID conversationId, String customerPhone) {

    public ToolContext {
        Objects.requireNonNull(tenant, "tenant");
    }
}
