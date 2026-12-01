package com.kenvia.platform.core.domain.llm;

/** Result of a tool call, sent back to the model. */
public record LlmToolOutcome(String callId, String content, boolean error) {
}
