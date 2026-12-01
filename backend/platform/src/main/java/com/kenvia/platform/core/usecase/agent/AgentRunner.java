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
import com.kenvia.platform.core.domain.llm.LlmToolSpec;
import com.kenvia.platform.core.exception.LlmUnavailableException;
import com.kenvia.platform.core.gateway.LlmGateway;
import com.kenvia.platform.core.gateway.LlmUsageGateway;
import com.kenvia.platform.core.gateway.TransactionGateway;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Generic agent loop: model -> tool calls -> tool results -> model ... until a final text answer.
 * Tools come from the vertical ({@link ToolDefinition}); data and calculations always come from them, never from
 * the model. Every model call is recorded per tenant (tokens). Must run inside the tenant scope.
 */
public class AgentRunner {

    /**
     * @param agent          short agent name for usage records, e.g. "admin" or "attendant"
     * @param history        conversation so far, oldest first, ending with the person's latest turn
     * @param personName     the person's WhatsApp name, when known
     * @param latestUserText the person's latest turn (handed to tools for rule enforcement)
     * @param latestMessageAt arrival of the last message of that turn
     */
    public record Request(TenantContext tenant, UUID conversationId, String personPhone, String personName,
                          String agent, String systemPrompt, List<LlmMessage> history, List<ToolDefinition> tools,
                          String latestUserText, Instant latestMessageAt) {
    }

    /**
     * @param completed false when a fallback message had to be used
     * @param actions   side effects requested by the tools that ran (performed by the caller after the turn)
     */
    public record Result(String reply, boolean completed, int modelCalls, LlmTokenUsage usage,
                         List<ConversationAction> actions) {

        public Result {
            actions = List.copyOf(actions);
        }
    }

    static final String FALLBACK_REPLY =
            "Desculpe, não consegui concluir isso agora. Pode tentar de novo em instantes?";
    static final String UNAVAILABLE_REPLY =
            "O assistente automático está indisponível no momento. Um responsável vai verificar.";

    private static final System.Logger LOG = System.getLogger(AgentRunner.class.getName());

    private final LlmGateway llm;
    private final LlmUsageGateway usage;
    private final TransactionGateway transactions;
    private final Clock clock;
    private final int maxModelCalls;

    public AgentRunner(LlmGateway llm, LlmUsageGateway usage, TransactionGateway transactions, Clock clock,
                       int maxModelCalls) {
        this.llm = llm;
        this.usage = usage;
        this.transactions = transactions;
        this.clock = clock;
        this.maxModelCalls = maxModelCalls;
    }

    public Result run(Request request) {
        Map<String, ToolDefinition> tools = request.tools().stream()
                .collect(Collectors.toMap(ToolDefinition::name, Function.identity()));
        List<LlmToolSpec> specs = request.tools().stream()
                .map(t -> new LlmToolSpec(t.name(), t.description(), t.parametersJsonSchema()))
                .toList();
        ToolContext toolContext = new ToolContext(request.tenant(), request.conversationId(), request.personPhone(),
                request.personName(), request.latestUserText(), request.latestMessageAt());

        LlmTokenUsage total = LlmTokenUsage.ZERO;
        List<ConversationAction> actions = new ArrayList<>();
        int calls = 0;
        try {
            LlmGateway.Session session = llm.open(new LlmRequest(request.systemPrompt(), request.history(), specs));
            List<LlmToolOutcome> outcomes = List.of();
            while (calls < maxModelCalls) {
                LlmReply reply = session.next(outcomes);
                calls++;
                total = total.plus(reply.usage());
                record(request, reply);

                if (reply.wantsTools()) {
                    outcomes = execute(reply.toolCalls(), tools, toolContext, actions);
                    continue;
                }
                if (reply.stop() == LlmStop.REFUSAL || reply.text().isBlank()) {
                    LOG.log(System.Logger.Level.WARNING, "Agent {0} ended without a usable answer (stop={1})",
                            request.agent(), reply.stop());
                    return new Result(FALLBACK_REPLY, false, calls, total, actions);
                }
                return new Result(reply.text().strip(), true, calls, total, actions);
            }
            LOG.log(System.Logger.Level.WARNING, "Agent {0} exceeded {1} model calls", request.agent(), maxModelCalls);
            return new Result(FALLBACK_REPLY, false, calls, total, actions);
        } catch (LlmUnavailableException e) {
            LOG.log(System.Logger.Level.ERROR, "LLM unavailable for agent " + request.agent(), e);
            return new Result(UNAVAILABLE_REPLY, false, calls, total, actions);
        }
    }

    private List<LlmToolOutcome> execute(List<LlmToolCall> calls, Map<String, ToolDefinition> tools,
                                         ToolContext context, List<ConversationAction> actions) {
        List<LlmToolOutcome> outcomes = new ArrayList<>();
        for (LlmToolCall call : calls) {
            ToolDefinition tool = tools.get(call.name());
            if (tool == null) {
                outcomes.add(new LlmToolOutcome(call.id(), "Ferramenta desconhecida: " + call.name(), true));
                continue;
            }
            try {
                ToolResult result = tool.handler().handle(context, call.input());
                outcomes.add(new LlmToolOutcome(call.id(), result.content(), result.error()));
                actions.addAll(result.actions());
            } catch (RuntimeException e) {
                LOG.log(System.Logger.Level.WARNING, "Tool " + call.name() + " failed", e);
                String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                outcomes.add(new LlmToolOutcome(call.id(), "Erro ao executar " + call.name() + ": " + message, true));
            }
        }
        return outcomes;
    }

    private void record(Request request, LlmReply reply) {
        transactions.inTransaction(() -> {
            usage.record(request.tenant().tenantId(), request.conversationId(), request.agent(),
                    reply.model() == null ? "unknown" : reply.model(), reply.usage(), clock.instant());
            return null;
        });
    }
}
