package com.kenvia.platform.core.domain.llm;

/** Why the model stopped. */
public enum LlmStop {
    END_TURN,
    TOOL_USE,
    MAX_TOKENS,
    REFUSAL,
    OTHER
}
