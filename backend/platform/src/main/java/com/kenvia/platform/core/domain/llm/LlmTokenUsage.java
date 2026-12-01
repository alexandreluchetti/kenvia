package com.kenvia.platform.core.domain.llm;

/** Tokens consumed by one or more model calls (basis for usage-based billing per tenant). */
public record LlmTokenUsage(long inputTokens, long outputTokens, long cacheReadTokens, long cacheWriteTokens) {

    public static final LlmTokenUsage ZERO = new LlmTokenUsage(0, 0, 0, 0);

    public LlmTokenUsage plus(LlmTokenUsage other) {
        return new LlmTokenUsage(inputTokens + other.inputTokens, outputTokens + other.outputTokens,
                cacheReadTokens + other.cacheReadTokens, cacheWriteTokens + other.cacheWriteTokens);
    }
}
