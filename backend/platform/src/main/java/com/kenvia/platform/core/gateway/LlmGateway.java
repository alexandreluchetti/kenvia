package com.kenvia.platform.core.gateway;

import com.kenvia.platform.core.domain.llm.LlmReply;
import com.kenvia.platform.core.domain.llm.LlmRequest;
import com.kenvia.platform.core.domain.llm.LlmToolOutcome;

import java.util.List;

/**
 * Pluggable LLM provider (Claude via the Anthropic SDK first). The provider keeps the exact turn content
 * (e.g. thinking blocks, which must be sent back unchanged during a tool loop) inside the {@link Session},
 * so the core only deals with text, tool calls and tool results.
 *
 * <p>Throws {@link com.kenvia.platform.core.exception.LlmUnavailableException} for failures that retrying will
 * not fix (not configured, request rejected); any other runtime exception is transient.</p>
 */
public interface LlmGateway {

    Session open(LlmRequest request);

    interface Session {

        /**
         * Calls the model. Pass an empty list on the first call; afterwards, the outcomes of every tool call of
         * the previous reply.
         */
        LlmReply next(List<LlmToolOutcome> toolOutcomes);
    }
}
