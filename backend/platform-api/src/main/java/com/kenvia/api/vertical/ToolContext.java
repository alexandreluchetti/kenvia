package com.kenvia.api.vertical;

import com.kenvia.api.tenant.TenantContext;

import java.util.Objects;
import java.util.UUID;

/**
 * Context of a tool call: which tenant, conversation and customer it belongs to.
 *
 * @param latestUserText the text the person sent in this turn (the debounced block). Lets handlers enforce rules
 *                       in code instead of trusting the LLM, e.g. "only save after an explicit confirmation".
 */
public record ToolContext(TenantContext tenant, UUID conversationId, String customerPhone, String latestUserText) {

    public ToolContext {
        Objects.requireNonNull(tenant, "tenant");
        latestUserText = latestUserText == null ? "" : latestUserText;
    }
}
