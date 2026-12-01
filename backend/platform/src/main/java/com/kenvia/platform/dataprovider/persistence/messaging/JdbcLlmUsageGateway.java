package com.kenvia.platform.dataprovider.persistence.messaging;

import com.kenvia.platform.core.domain.llm.LlmTokenUsage;
import com.kenvia.platform.core.gateway.LlmUsageGateway;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

import static com.kenvia.platform.dataprovider.persistence.messaging.SqlTypes.ts;

@Component
public class JdbcLlmUsageGateway implements LlmUsageGateway {

    private final JdbcClient jdbc;

    public JdbcLlmUsageGateway(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void record(UUID tenantId, UUID conversationId, String agent, String model, LlmTokenUsage usage,
                       Instant at) {
        jdbc.sql("""
                        insert into llm_usage (id, tenant_id, conversation_id, agent, model, input_tokens, output_tokens,
                                               cache_read_tokens, cache_write_tokens, created_at)
                        values (:id, :tenantId, :conversationId, :agent, :model, :input, :output, :cacheRead,
                                :cacheWrite, :at)""")
                .param("id", UUID.randomUUID())
                .param("tenantId", tenantId)
                .param("conversationId", conversationId)
                .param("agent", agent)
                .param("model", model)
                .param("input", usage.inputTokens())
                .param("output", usage.outputTokens())
                .param("cacheRead", usage.cacheReadTokens())
                .param("cacheWrite", usage.cacheWriteTokens())
                .param("at", ts(at))
                .update();
    }
}
