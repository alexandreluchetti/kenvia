package com.kenvia.platform.core.domain.llm;

import java.util.List;

/**
 * @param systemPrompt operator instructions (vertical prompt)
 * @param history      conversation so far, oldest first, starting with a USER turn and ending with the latest one
 * @param tools        tools the model may call
 */
public record LlmRequest(String systemPrompt, List<LlmMessage> history, List<LlmToolSpec> tools) {

    public LlmRequest {
        history = List.copyOf(history);
        tools = List.copyOf(tools);
    }
}
