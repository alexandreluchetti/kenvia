package com.kenvia.platform.core.usecase.agent;

import com.kenvia.api.tenant.TenantContext;
import com.kenvia.api.vertical.ConversationAction;
import com.kenvia.api.vertical.ToolContext;
import com.kenvia.api.vertical.ToolDefinition;
import com.kenvia.api.vertical.ToolResult;
import com.kenvia.platform.core.domain.llm.LlmMessage;
import com.kenvia.platform.core.domain.llm.LlmReply;
import com.kenvia.platform.core.domain.llm.LlmRequest;
import com.kenvia.platform.core.domain.llm.LlmStop;
import com.kenvia.platform.core.domain.llm.LlmTokenUsage;
import com.kenvia.platform.core.domain.llm.LlmToolCall;
import com.kenvia.platform.core.domain.llm.LlmToolOutcome;
import com.kenvia.platform.core.exception.LlmUnavailableException;
import com.kenvia.platform.core.gateway.LlmGateway;
import com.kenvia.platform.core.gateway.LlmUsageGateway;
import com.kenvia.platform.core.gateway.TransactionGateway;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class AgentRunnerTest {

    private static final LlmTokenUsage TOKENS = new LlmTokenUsage(100, 20, 80, 0);

    private final LlmUsageGateway usage = mock(LlmUsageGateway.class);
    private final TransactionGateway tx = new TransactionGateway() {
        @Override
        public <T> T inTransaction(Supplier<T> action) {
            return action.get();
        }
    };
    private final TenantContext tenant = new TenantContext(UUID.randomUUID(), "Marmitaria", "restaurant", Map.of());
    private final List<List<LlmToolOutcome>> sentOutcomes = new ArrayList<>();
    private final AtomicReference<ToolContext> seenContext = new AtomicReference<>();

    @Test
    void runsToolsUntilTheFinalAnswerAndRecordsEveryCall() {
        AgentRunner runner = runner(scripted(
                reply("", LlmStop.TOOL_USE, new LlmToolCall("call-1", "echo_tool", Map.of("value", "x"))),
                reply("Pronto: x", LlmStop.END_TURN)));

        AgentRunner.Result result = runner.run(request(List.of(echoTool())));

        assertThat(result.completed()).isTrue();
        assertThat(result.reply()).isEqualTo("Pronto: x");
        assertThat(result.modelCalls()).isEqualTo(2);
        assertThat(result.usage().inputTokens()).isEqualTo(200);
        assertThat(sentOutcomes.get(1)).containsExactly(new LlmToolOutcome("call-1", "echo: x", false));
        assertThat(seenContext.get().latestUserText()).isEqualTo("Oi");
        verify(usage, times(2)).record(eq(tenant.tenantId()), any(), eq("admin"), eq("claude-test"), eq(TOKENS), any());
    }

    @Test
    void toolFailuresAndUnknownToolsGoBackToTheModelAsErrors() {
        ToolDefinition failing = new ToolDefinition("failing_tool", "fails", "{}", (ctx, args) -> {
            throw new IllegalStateException("boom");
        });
        AgentRunner runner = runner(scripted(
                reply("", LlmStop.TOOL_USE, new LlmToolCall("a", "failing_tool", Map.of()),
                        new LlmToolCall("b", "ghost_tool", Map.of())),
                reply("Tive um problema.", LlmStop.END_TURN)));

        runner.run(request(List.of(failing)));

        assertThat(sentOutcomes.get(1)).satisfiesExactly(
                a -> assertThat(a.error()).isTrue(),
                b -> assertThat(b.content()).contains("Ferramenta desconhecida"));
    }

    @Test
    void sideEffectsRequestedByToolsAreReturnedToTheCaller() {
        ToolDefinition handOff = new ToolDefinition("request_human", "hand off", "{}", (ctx, args) ->
                ToolResult.ok("ok", new ConversationAction.HandOffToHuman("pediu uma pessoa")));
        AgentRunner runner = runner(scripted(
                reply("", LlmStop.TOOL_USE, new LlmToolCall("h", "request_human", Map.of())),
                reply("Já chamei alguém da equipe.", LlmStop.END_TURN)));

        AgentRunner.Result result = runner.run(request(List.of(handOff)));

        assertThat(result.actions()).containsExactly(new ConversationAction.HandOffToHuman("pediu uma pessoa"));
        assertThat(seenContextName()).isNull();
    }

    @Test
    void toolsSeeWhoIsTalkingAndWhenTheTurnArrived() {
        AgentRunner runner = runner(scripted(
                reply("", LlmStop.TOOL_USE, new LlmToolCall("call-1", "echo_tool", Map.of("value", "x"))),
                reply("ok", LlmStop.END_TURN)));

        runner.run(request(List.of(echoTool())));

        assertThat(seenContext.get().customerName()).isEqualTo("Ana");
        assertThat(seenContext.get().latestMessageAt()).isEqualTo(Instant.EPOCH);
    }

    private String seenContextName() {
        return seenContext.get() == null ? null : seenContext.get().customerName();
    }

    @Test
    void refusalUsesFallbackText() {
        AgentRunner runner = runner(scripted(reply("", LlmStop.REFUSAL)));

        AgentRunner.Result result = runner.run(request(List.of()));

        assertThat(result.completed()).isFalse();
        assertThat(result.reply()).isEqualTo(AgentRunner.FALLBACK_REPLY);
    }

    @Test
    void endlessToolLoopIsCut() {
        Deque<LlmReply> replies = new ArrayDeque<>();
        for (int i = 0; i < 10; i++) {
            replies.add(reply("", LlmStop.TOOL_USE, new LlmToolCall("c" + i, "echo_tool", Map.of("value", i))));
        }
        AgentRunner runner = new AgentRunner(scripted(replies.toArray(LlmReply[]::new)), usage, tx,
                Clock.fixed(Instant.EPOCH, ZoneOffset.UTC), 3);

        AgentRunner.Result result = runner.run(request(List.of(echoTool())));

        assertThat(result.modelCalls()).isEqualTo(3);
        assertThat(result.reply()).isEqualTo(AgentRunner.FALLBACK_REPLY);
    }

    @Test
    void unavailableLlmAnswersPolitely() {
        LlmGateway broken = request -> {
            throw new LlmUnavailableException("not configured");
        };
        AgentRunner runner = new AgentRunner(broken, usage, tx, Clock.systemUTC(), 8);

        assertThat(runner.run(request(List.of())).reply()).isEqualTo(AgentRunner.UNAVAILABLE_REPLY);
    }

    private AgentRunner runner(LlmGateway llm) {
        return new AgentRunner(llm, usage, tx, Clock.fixed(Instant.EPOCH, ZoneOffset.UTC), 8);
    }

    private AgentRunner.Request request(List<ToolDefinition> tools) {
        return new AgentRunner.Request(tenant, UUID.randomUUID(), "5511999990000", "Ana", "admin", "system",
                List.of(new LlmMessage(LlmMessage.Role.USER, "Oi")), tools, "Oi", Instant.EPOCH);
    }

    private ToolDefinition echoTool() {
        return new ToolDefinition("echo_tool", "echo", "{}", (ctx, args) -> {
            seenContext.set(ctx);
            return ToolResult.ok("echo: " + args.get("value"));
        });
    }

    private LlmGateway scripted(LlmReply... replies) {
        Deque<LlmReply> queue = new ArrayDeque<>(List.of(replies));
        return (LlmRequest request) -> outcomes -> {
            sentOutcomes.add(outcomes);
            return queue.removeFirst();
        };
    }

    private static LlmReply reply(String text, LlmStop stop, LlmToolCall... calls) {
        return new LlmReply(text, List.of(calls), stop, TOKENS, "claude-test");
    }
}
