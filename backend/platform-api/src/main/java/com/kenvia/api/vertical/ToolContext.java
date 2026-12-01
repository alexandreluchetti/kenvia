package com.kenvia.api.vertical;

import com.kenvia.api.tenant.TenantContext;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Context of a tool call: which tenant, conversation and person it belongs to, and what the person said this turn.
 *
 * @param customerName    name the person uses on WhatsApp, when known (may be null)
 * @param latestUserText  the text the person sent in this turn (the debounced block). Lets handlers enforce rules in
 *                        code instead of trusting the LLM, e.g. "only save after an explicit confirmation".
 * @param latestMessageAt arrival of the last message of this turn. Lets handlers check that a confirmation was sent
 *                        after something was shown (e.g. the order summary); null when unknown
 */
public record ToolContext(TenantContext tenant, UUID conversationId, String customerPhone, String customerName,
                          String latestUserText, Instant latestMessageAt) {

    public ToolContext {
        Objects.requireNonNull(tenant, "tenant");
        latestUserText = latestUserText == null ? "" : latestUserText;
        customerName = customerName == null || customerName.isBlank() ? null : customerName.strip();
    }
}
