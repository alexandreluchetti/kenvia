package com.kenvia.platform.configuration;

import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kenvia.platform.configuration.properties.LlmProperties;
import com.kenvia.platform.core.gateway.AdminPhoneGateway;
import com.kenvia.platform.core.gateway.LlmGateway;
import com.kenvia.platform.core.gateway.LlmUsageGateway;
import com.kenvia.platform.core.gateway.MessageGateway;
import com.kenvia.platform.core.gateway.TenantGateway;
import com.kenvia.platform.core.gateway.TransactionGateway;
import com.kenvia.platform.core.gateway.VerticalRegistryGateway;
import com.kenvia.platform.core.usecase.agent.AgentRunner;
import com.kenvia.platform.core.usecase.messaging.AdminConversationResponder;
import com.kenvia.platform.core.usecase.messaging.AdminPhoneUseCases;
import com.kenvia.platform.dataprovider.llm.UnconfiguredLlmGateway;
import com.kenvia.platform.dataprovider.llm.anthropic.AnthropicLlmGateway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/** LLM provider, agent orchestration and the administrative agent (Phase 2). */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(LlmProperties.class)
public class AgentConfiguration {

    private static final Logger log = LoggerFactory.getLogger(AgentConfiguration.class);

    @Bean
    LlmGateway llmGateway(LlmProperties properties, ObjectMapper json) {
        if (properties.apiKey() == null || properties.apiKey().isBlank()) {
            log.warn("ANTHROPIC_API_KEY not set: AI agents will answer that they are unavailable");
            return new UnconfiguredLlmGateway();
        }
        return new AnthropicLlmGateway(
                AnthropicOkHttpClient.builder()
                        .apiKey(properties.apiKey())
                        .timeout(properties.timeout())
                        .maxRetries(properties.maxRetries())
                        .build(),
                new AnthropicLlmGateway.Settings(properties.model(), properties.maxTokens(), properties.effort(),
                        properties.refusalFallback()),
                json);
    }

    @Bean
    AgentRunner agentRunner(LlmGateway llm, LlmUsageGateway usage, TransactionGateway tx, Clock clock,
                            LlmProperties properties) {
        return new AgentRunner(llm, usage, tx, clock, properties.maxModelCalls());
    }

    @Bean
    AdminConversationResponder adminConversationResponder(TenantGateway tenants, VerticalRegistryGateway verticals,
                                                          MessageGateway messages, AgentRunner agentRunner,
                                                          LlmProperties properties) {
        return new AdminConversationResponder(tenants, verticals, messages, agentRunner,
                properties.historyMessages());
    }

    @Bean
    AdminPhoneUseCases adminPhoneUseCases(AdminPhoneGateway phones, TransactionGateway tx) {
        return new AdminPhoneUseCases(phones, tx);
    }
}
