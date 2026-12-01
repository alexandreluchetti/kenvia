package com.kenvia.platform.core.domain.llm;

import java.util.Map;

/** The model asked to run a tool. {@code input} holds the parsed JSON arguments. */
public record LlmToolCall(String id, String name, Map<String, Object> input) {

    public LlmToolCall {
        input = input == null ? Map.of() : input;
    }
}
