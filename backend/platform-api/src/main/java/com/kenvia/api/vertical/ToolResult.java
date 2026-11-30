package com.kenvia.api.vertical;

/**
 * Result returned to the LLM after a tool call.
 *
 * @param content serialized result (usually JSON) the LLM will read
 * @param error   true when the call failed and {@code content} describes the error
 */
public record ToolResult(String content, boolean error) {

    public static ToolResult ok(String content) {
        return new ToolResult(content, false);
    }

    public static ToolResult failure(String message) {
        return new ToolResult(message, true);
    }
}
