package com.kenvia.platform.core.domain.llm;

import java.util.List;

/**
 * One model response.
 *
 * @param text      concatenated text blocks (may be empty when the model only calls tools)
 * @param toolCalls tools the model wants to run (every one must be answered in the next call)
 */
public record LlmReply(String text, List<LlmToolCall> toolCalls, LlmStop stop, LlmTokenUsage usage, String model) {

    public LlmReply {
        text = text == null ? "" : text;
        toolCalls = toolCalls == null ? List.of() : List.copyOf(toolCalls);
        usage = usage == null ? LlmTokenUsage.ZERO : usage;
    }

    public boolean wantsTools() {
        return stop == LlmStop.TOOL_USE && !toolCalls.isEmpty();
    }
}
