package com.kenvia.platform.configuration.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * @param apiKey          Anthropic API key (env {@code ANTHROPIC_API_KEY}); when empty the agents answer
 *                        "unavailable" instead of failing
 * @param model           Claude model id
 * @param effort          thinking/token effort: low, medium, high, xhigh, max
 * @param maxTokens       max output tokens per model call
 * @param maxModelCalls   max model calls per agent turn (tool loop guard)
 * @param historyMessages stored messages sent as conversation context
 * @param refusalFallback server-side fallback model when Claude declines a request (beta)
 */
@ConfigurationProperties("kenvia.llm")
public record LlmProperties(String apiKey,
                            @DefaultValue("claude-opus-5-5") String model,
                            @DefaultValue("medium") String effort,
                            @DefaultValue("16000") long maxTokens,
                            @DefaultValue("8") int maxModelCalls,
                            @DefaultValue("20") int historyMessages,
                            @DefaultValue("true") boolean refusalFallback,
                            @DefaultValue("120s") Duration timeout,
                            @DefaultValue("2") int maxRetries) {
}
