package com.kenvia.platform.dataprovider.llm.anthropic;

import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kenvia.platform.core.domain.llm.LlmMessage;
import com.kenvia.platform.core.domain.llm.LlmReply;
import com.kenvia.platform.core.domain.llm.LlmRequest;
import com.kenvia.platform.core.domain.llm.LlmStop;
import com.kenvia.platform.core.domain.llm.LlmToolOutcome;
import com.kenvia.platform.core.domain.llm.LlmToolSpec;
import com.kenvia.platform.core.exception.LlmUnavailableException;
import com.kenvia.platform.core.gateway.LlmGateway;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Contract of the Claude adapter against a local stub of {@code POST /v1/messages}: what the SDK sends (system with
 * cache_control, tools, effort, fallbacks, tool loop with thinking blocks replayed) and how responses are mapped.
 */
class AnthropicLlmGatewayContractTest {

    private final ObjectMapper json = new ObjectMapper();
    private final List<JsonNode> requests = new ArrayList<>();
    private final List<String> betaHeaders = new ArrayList<>();
    private final Deque<int[]> statuses = new ArrayDeque<>();
    private final Deque<String> responses = new ArrayDeque<>();
    private HttpServer server;
    private AnthropicLlmGateway gateway;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/messages", exchange -> {
            requests.add(json.readTree(exchange.getRequestBody()));
            betaHeaders.add(exchange.getRequestHeaders().getFirst("anthropic-beta"));
            byte[] body = responses.removeFirst().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(statuses.isEmpty() ? 200 : statuses.removeFirst()[0], body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.start();
        gateway = new AnthropicLlmGateway(AnthropicOkHttpClient.builder()
                .apiKey("test-key")
                .baseUrl("http://127.0.0.1:" + server.getAddress().getPort())
                .maxRetries(0)
                .timeout(Duration.ofSeconds(10))
                .build(),
                new AnthropicLlmGateway.Settings("claude-opus-5-5", 16000, "medium", true), json);
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void toolLoopReplaysTheAssistantTurnUnchangedAndSendsToolResults() {
        responses.add("""
                {"id":"msg_1","type":"message","role":"assistant","model":"claude-opus-5-5",
                 "content":[
                   {"type":"thinking","thinking":"","signature":"sig-abc"},
                   {"type":"tool_use","id":"toolu_1","name":"propose_menu",
                    "input":{"date":"2026-12-01","items":[{"name":"Frango","options":[{"label":"P","price":18}]}]}}],
                 "stop_reason":"tool_use","stop_sequence":null,
                 "usage":{"input_tokens":1200,"output_tokens":80,"cache_read_input_tokens":1000,
                          "cache_creation_input_tokens":0}}""");
        responses.add("""
                {"id":"msg_2","type":"message","role":"assistant","model":"claude-opus-5-5",
                 "content":[{"type":"text","text":"Confere o resumo? Responda ok."}],
                 "stop_reason":"end_turn","stop_sequence":null,
                 "usage":{"input_tokens":1300,"output_tokens":20}}""");

        LlmGateway.Session session = gateway.open(new LlmRequest("Você é o assistente.",
                List.of(new LlmMessage(LlmMessage.Role.USER, "Hoje: frango P R$18")),
                List.of(new LlmToolSpec("propose_menu", "Guarda o rascunho.", """
                        {"type":"object","properties":{"date":{"type":"string"}},"required":["date"]}"""))));

        LlmReply first = session.next(List.of());
        assertThat(first.stop()).isEqualTo(LlmStop.TOOL_USE);
        assertThat(first.toolCalls()).singleElement().satisfies(call -> {
            assertThat(call.id()).isEqualTo("toolu_1");
            assertThat(call.name()).isEqualTo("propose_menu");
            assertThat(call.input()).containsEntry("date", "2026-12-01");
            assertThat(call.input().get("items")).isInstanceOf(List.class);
        });
        assertThat(first.usage().cacheReadTokens()).isEqualTo(1000);
        assertThat(first.model()).isEqualTo("claude-opus-5-5");

        LlmReply second = session.next(List.of(new LlmToolOutcome("toolu_1", "Resumo: Frango P R$ 18,00", false)));
        assertThat(second.stop()).isEqualTo(LlmStop.END_TURN);
        assertThat(second.text()).isEqualTo("Confere o resumo? Responda ok.");

        JsonNode request1 = requests.get(0);
        assertThat(request1.at("/model").asText()).isEqualTo("claude-opus-5-5");
        assertThat(request1.at("/system/0/text").asText()).isEqualTo("Você é o assistente.");
        assertThat(request1.at("/system/0/cache_control/type").asText()).isEqualTo("ephemeral");
        assertThat(request1.at("/output_config/effort").asText()).isEqualTo("medium");
        assertThat(request1.at("/fallbacks").asText()).isEqualTo("default");
        assertThat(betaHeaders.get(0)).contains(AnthropicLlmGateway.FALLBACK_BETA);
        assertThat(request1.at("/tools/0/name").asText()).isEqualTo("propose_menu");
        assertThat(request1.at("/tools/0/input_schema/properties/date/type").asText()).isEqualTo("string");
        assertThat(request1.at("/tools/0/input_schema/required/0").asText()).isEqualTo("date");
        assertThat(request1.at("/messages/0/role").asText()).isEqualTo("user");

        JsonNode messages = requests.get(1).at("/messages");
        assertThat(messages).hasSize(3);
        assertThat(messages.at("/1/role").asText()).isEqualTo("assistant");
        assertThat(messages.at("/1/content/0/type").asText()).isEqualTo("thinking");
        assertThat(messages.at("/1/content/0/signature").asText()).isEqualTo("sig-abc");
        assertThat(messages.at("/1/content/1/id").asText()).isEqualTo("toolu_1");
        assertThat(messages.at("/2/role").asText()).isEqualTo("user");
        assertThat(messages.at("/2/content/0/type").asText()).isEqualTo("tool_result");
        assertThat(messages.at("/2/content/0/tool_use_id").asText()).isEqualTo("toolu_1");
        assertThat(messages.at("/2/content/0/content").asText()).isEqualTo("Resumo: Frango P R$ 18,00");
    }

    @Test
    void refusalIsMapped() {
        responses.add("""
                {"id":"msg_3","type":"message","role":"assistant","model":"claude-opus-5-5","content":[],
                 "stop_reason":"refusal","stop_sequence":null,"usage":{"input_tokens":10,"output_tokens":0}}""");

        LlmReply reply = gateway.open(new LlmRequest("s", List.of(new LlmMessage(LlmMessage.Role.USER, "x")),
                List.of())).next(List.of());

        assertThat(reply.stop()).isEqualTo(LlmStop.REFUSAL);
        assertThat(reply.text()).isEmpty();
    }

    @Test
    void invalidRequestIsNotRetryable() {
        statuses.add(new int[]{400});
        responses.add("""
                {"type":"error","error":{"type":"invalid_request_error","message":"bad tool schema"}}""");

        LlmGateway.Session session = gateway.open(new LlmRequest("s",
                List.of(new LlmMessage(LlmMessage.Role.USER, "x")), List.of()));

        assertThatThrownBy(() -> session.next(List.of()))
                .isInstanceOf(LlmUnavailableException.class)
                .hasMessageContaining("400");
    }

    @Test
    void fallbackCanBeDisabled() {
        AnthropicLlmGateway noFallback = new AnthropicLlmGateway(AnthropicOkHttpClient.builder()
                .apiKey("k").baseUrl("http://127.0.0.1:" + server.getAddress().getPort()).maxRetries(0).build(),
                new AnthropicLlmGateway.Settings("claude-opus-5-5", 1000, "low", false), json);
        responses.add("""
                {"id":"m","type":"message","role":"assistant","model":"claude-opus-5-5",
                 "content":[{"type":"text","text":"oi"}],"stop_reason":"end_turn","stop_sequence":null,
                 "usage":{"input_tokens":1,"output_tokens":1}}""");

        noFallback.open(new LlmRequest("s", List.of(new LlmMessage(LlmMessage.Role.USER, "x")), List.of()))
                .next(List.of());

        assertThat(requests.getLast().has("fallbacks")).isFalse();
        assertThat(requests.getLast().at("/output_config/effort").asText()).isEqualTo("low");
        assertThat(Map.of("beta", String.valueOf(betaHeaders.getLast())).get("beta"))
                .doesNotContain(AnthropicLlmGateway.FALLBACK_BETA);
    }
}
