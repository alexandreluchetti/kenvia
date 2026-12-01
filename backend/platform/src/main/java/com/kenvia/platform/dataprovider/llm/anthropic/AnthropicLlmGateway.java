package com.kenvia.platform.dataprovider.llm.anthropic;

import com.anthropic.client.AnthropicClient;
import com.anthropic.core.JsonValue;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.models.messages.CacheControlEphemeral;
import com.anthropic.models.messages.ContentBlock;
import com.anthropic.models.messages.ContentBlockParam;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.TextBlockParam;
import com.anthropic.models.messages.Tool;
import com.anthropic.models.messages.ToolResultBlockParam;
import com.anthropic.models.messages.Usage;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kenvia.platform.core.domain.llm.LlmMessage;
import com.kenvia.platform.core.domain.llm.LlmReply;
import com.kenvia.platform.core.domain.llm.LlmRequest;
import com.kenvia.platform.core.domain.llm.LlmStop;
import com.kenvia.platform.core.domain.llm.LlmTokenUsage;
import com.kenvia.platform.core.domain.llm.LlmToolCall;
import com.kenvia.platform.core.domain.llm.LlmToolOutcome;
import com.kenvia.platform.core.domain.llm.LlmToolSpec;
import com.kenvia.platform.core.exception.LlmUnavailableException;
import com.kenvia.platform.core.gateway.LlmGateway;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Claude through the official Anthropic Java SDK (Messages API, manual tool loop).
 *
 * <ul>
 *     <li>Each {@link Session} keeps a request builder and appends every assistant response verbatim
 *     ({@code addMessage(Message)}), so thinking and tool_use blocks go back unchanged, as the API requires.</li>
 *     <li>The system prompt is marked for prompt caching (tools + system are a stable prefix).</li>
 *     <li>Refusals: optional server-side fallback ({@code fallbacks: "default"}, beta), plus the {@code refusal}
 *     stop reason is mapped so the agent answers with a safe fallback text.</li>
 *     <li>4xx other than 429 become {@link LlmUnavailableException} (retrying will not help); 429/5xx/network
 *     errors propagate as transient (the SDK already retried them).</li>
 * </ul>
 */
public class AnthropicLlmGateway implements LlmGateway {

    public record Settings(String model, long maxTokens, String effort, boolean refusalFallback) {
    }

    static final String FALLBACK_BETA = "server-side-fallback-2026-07-01";
    private static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() {
    };

    private final AnthropicClient client;
    private final Settings settings;
    private final ObjectMapper json;

    public AnthropicLlmGateway(AnthropicClient client, Settings settings, ObjectMapper json) {
        this.client = client;
        this.settings = settings;
        this.json = json;
    }

    @Override
    public Session open(LlmRequest request) {
        MessageCreateParams.Builder builder = MessageCreateParams.builder()
                .model(settings.model())
                .maxTokens(settings.maxTokens())
                .systemOfTextBlockParams(List.of(TextBlockParam.builder()
                        .text(request.systemPrompt())
                        .cacheControl(CacheControlEphemeral.builder().build())
                        .build()))
                .outputConfig(OutputConfig.builder().effort(OutputConfig.Effort.of(settings.effort())).build());
        if (settings.refusalFallback()) {
            builder.putAdditionalHeader("anthropic-beta", FALLBACK_BETA)
                    .putAdditionalBodyProperty("fallbacks", JsonValue.from("default"));
        }
        for (LlmToolSpec tool : request.tools()) {
            builder.addTool(toTool(tool));
        }
        for (LlmMessage message : request.history()) {
            if (message.role() == LlmMessage.Role.USER) {
                builder.addUserMessage(message.text());
            } else {
                builder.addAssistantMessage(message.text());
            }
        }
        return new AnthropicSession(builder);
    }

    private final class AnthropicSession implements Session {

        private final MessageCreateParams.Builder builder;

        private AnthropicSession(MessageCreateParams.Builder builder) {
            this.builder = builder;
        }

        @Override
        public LlmReply next(List<LlmToolOutcome> toolOutcomes) {
            if (!toolOutcomes.isEmpty()) {
                builder.addUserMessageOfContentBlockParams(toolOutcomes.stream()
                        .map(outcome -> ContentBlockParam.ofToolResult(ToolResultBlockParam.builder()
                                .toolUseId(outcome.callId())
                                .content(outcome.content())
                                .isError(outcome.error())
                                .build()))
                        .toList());
            }
            Message response = call(builder.build());
            builder.addMessage(response);
            return toReply(response);
        }
    }

    private Message call(MessageCreateParams params) {
        try {
            return client.messages().create(params);
        } catch (RateLimitException e) {
            throw e;
        } catch (AnthropicServiceException e) {
            int status = e.statusCode();
            if (status >= 400 && status < 500 && status != 408 && status != 409) {
                throw new LlmUnavailableException("Claude rejected the request (" + status + "): " + e.getMessage(), e);
            }
            throw e;
        }
    }

    private LlmReply toReply(Message response) {
        String text = response.content().stream()
                .flatMap(block -> block.text().stream())
                .map(textBlock -> textBlock.text())
                .collect(Collectors.joining("\n"));
        List<LlmToolCall> calls = response.content().stream()
                .flatMap(block -> block.toolUse().stream())
                .map(toolUse -> new LlmToolCall(toolUse.id(), toolUse.name(), toolUse._input().convert(MAP)))
                .toList();
        Usage usage = response.usage();
        LlmTokenUsage tokens = new LlmTokenUsage(usage.inputTokens(), usage.outputTokens(),
                usage.cacheReadInputTokens().orElse(0L), usage.cacheCreationInputTokens().orElse(0L));
        return new LlmReply(text, calls, stop(response), tokens, response.model().asString());
    }

    private static LlmStop stop(Message response) {
        StopReason reason = response.stopReason().orElse(null);
        if (StopReason.END_TURN.equals(reason)) {
            return LlmStop.END_TURN;
        }
        if (StopReason.TOOL_USE.equals(reason)) {
            return LlmStop.TOOL_USE;
        }
        if (StopReason.MAX_TOKENS.equals(reason)) {
            return LlmStop.MAX_TOKENS;
        }
        if (StopReason.REFUSAL.equals(reason)) {
            return LlmStop.REFUSAL;
        }
        return LlmStop.OTHER;
    }

    private Tool toTool(LlmToolSpec spec) {
        Map<String, Object> schema = parse(spec.inputJsonSchema(), spec.name());
        Tool.InputSchema.Builder input = Tool.InputSchema.builder();
        Object properties = schema.get("properties");
        if (properties instanceof Map<?, ?> props) {
            Tool.InputSchema.Properties.Builder propsBuilder = Tool.InputSchema.Properties.builder();
            props.forEach((name, definition) -> propsBuilder.putAdditionalProperty(String.valueOf(name),
                    JsonValue.from(definition)));
            input.properties(propsBuilder.build());
        }
        if (schema.get("required") instanceof List<?> required) {
            input.required(required.stream().map(String::valueOf).toList());
        }
        return Tool.builder()
                .name(spec.name())
                .description(spec.description())
                .inputSchema(input.build())
                .build();
    }

    private Map<String, Object> parse(String schema, String toolName) {
        try {
            return json.readValue(schema, MAP);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Invalid JSON schema for tool " + toolName, e);
        }
    }
}
