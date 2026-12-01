package com.kenvia.api.vertical;

import java.util.List;

/**
 * Result returned to the LLM after a tool call.
 *
 * @param content serialized result (usually text or JSON) the LLM will read
 * @param error   true when the call failed and {@code content} describes the error
 * @param actions side effects the platform performs after the agent's turn (e.g. hand off to a human)
 */
public record ToolResult(String content, boolean error, List<ConversationAction> actions) {

    public ToolResult {
        actions = actions == null ? List.of() : List.copyOf(actions);
    }

    public ToolResult(String content, boolean error) {
        this(content, error, List.of());
    }

    public static ToolResult ok(String content) {
        return new ToolResult(content, false);
    }

    public static ToolResult ok(String content, ConversationAction... actions) {
        return new ToolResult(content, false, List.of(actions));
    }

    public static ToolResult failure(String message) {
        return new ToolResult(message, true);
    }
}
