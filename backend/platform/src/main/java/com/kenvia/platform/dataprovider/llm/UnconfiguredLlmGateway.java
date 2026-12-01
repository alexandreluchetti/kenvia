package com.kenvia.platform.dataprovider.llm;

import com.kenvia.platform.core.domain.llm.LlmRequest;
import com.kenvia.platform.core.exception.LlmUnavailableException;
import com.kenvia.platform.core.gateway.LlmGateway;

/** Used when no LLM API key is configured: agents answer with a safe "unavailable" message. */
public class UnconfiguredLlmGateway implements LlmGateway {

    @Override
    public Session open(LlmRequest request) {
        throw new LlmUnavailableException("LLM is not configured (set ANTHROPIC_API_KEY)");
    }
}
