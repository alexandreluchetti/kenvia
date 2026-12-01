package com.kenvia.support;

import com.kenvia.platform.core.domain.llm.LlmMessage;
import com.kenvia.platform.core.domain.llm.LlmReply;
import com.kenvia.platform.core.domain.llm.LlmRequest;
import com.kenvia.platform.core.domain.llm.LlmStop;
import com.kenvia.platform.core.domain.llm.LlmTokenUsage;
import com.kenvia.platform.core.domain.llm.LlmToolCall;
import com.kenvia.platform.core.gateway.LlmGateway;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Deterministic stand-in for Claude in integration tests. It plays the admin agent the way the real model is
 * instructed to: free-text menu -> propose_menu; "ok" -> confirm_menu; then repeats what the tool returned.
 */
public class ScriptedLlmGateway implements LlmGateway {

    public static final String MENU_MESSAGE = "Hoje: frango assado, bife acebolado. P R$18, M R$22, G R$26";

    private static final LlmTokenUsage USAGE = new LlmTokenUsage(500, 50, 0, 0);
    private final AtomicInteger calls = new AtomicInteger();

    @Override
    public Session open(LlmRequest request) {
        String latest = request.history().isEmpty() ? "" : request.history().getLast().text();
        if (request.history().isEmpty() || request.history().getLast().role() != LlmMessage.Role.USER) {
            throw new IllegalStateException("History must end with the person's turn");
        }
        return outcomes -> {
            calls.incrementAndGet();
            if (outcomes.isEmpty()) {
                if (latest.contains("Hoje:")) {
                    return toolCall("propose_menu", Map.of(
                            "date", LocalDate.now(ZoneId.of("America/Sao_Paulo")).toString(),
                            "items", List.of(dish("Frango assado"), dish("Bife acebolado"))));
                }
                if (latest.strip().equalsIgnoreCase("ok")) {
                    return toolCall("confirm_menu", Map.of());
                }
                return text("Olá! Me mande o cardápio de hoje que eu atualizo.");
            }
            String result = outcomes.getFirst().content();
            int summary = result.indexOf("\n\n");
            return text(summary >= 0 ? result.substring(summary + 2) + "\n\nResponda *ok* para salvar." : result);
        };
    }

    public int calls() {
        return calls.get();
    }

    private static Map<String, Object> dish(String name) {
        return Map.of("name", name, "options", List.of(
                Map.of("label", "P", "price", 18), Map.of("label", "M", "price", 22), Map.of("label", "G", "price", 26)));
    }

    private static LlmReply toolCall(String name, Map<String, Object> input) {
        return new LlmReply("", List.of(new LlmToolCall("toolu_" + UUID.randomUUID(), name, input)),
                LlmStop.TOOL_USE, USAGE, "scripted-claude");
    }

    private static LlmReply text(String text) {
        return new LlmReply(text, List.of(), LlmStop.END_TURN, USAGE, "scripted-claude");
    }

    @TestConfiguration(proxyBeanMethods = false)
    public static class Config {

        @Bean
        @Primary
        ScriptedLlmGateway scriptedLlmGateway() {
            return new ScriptedLlmGateway();
        }
    }
}
