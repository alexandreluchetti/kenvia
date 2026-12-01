package com.kenvia.platform.core.gateway;

import com.kenvia.platform.core.domain.llm.LlmTokenUsage;

import java.time.Instant;
import java.util.UUID;

/** Records tokens consumed per tenant (future usage-based billing). */
public interface LlmUsageGateway {

    void record(UUID tenantId, UUID conversationId, String agent, String model, LlmTokenUsage usage, Instant at);
}
