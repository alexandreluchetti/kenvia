package com.kenvia.support;

import com.kenvia.platform.core.domain.llm.LlmMessage;
import com.kenvia.platform.core.domain.llm.LlmReply;
import com.kenvia.platform.core.domain.llm.LlmRequest;
import com.kenvia.platform.core.domain.llm.LlmStop;
import com.kenvia.platform.core.domain.llm.LlmTokenUsage;
import com.kenvia.platform.core.domain.llm.LlmToolCall;
import com.kenvia.platform.core.domain.llm.LlmToolOutcome;
import com.kenvia.platform.core.gateway.LlmGateway;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Deterministic stand-in for Claude in integration tests. It plays each agent the way the real model is instructed
 * to, choosing tools by keywords of the person's latest message and then repeating what the tool returned:
 * <ul>
 *   <li>admin: free-text menu -> propose_menu; "ok" -> confirm_menu;</li>
 *   <li>customer: "cardápio" -> get_today_menu; "quero 2 frango m" -> add_to_cart; "rua ..., bairro X" ->
 *   set_delivery_address; "dinheiro" / "pix" -> set_payment_method; "fechar" -> view_cart; "sim" ->
 *   confirm_order; "atendente" -> request_human; anything else -> "Eco: ..." (keeps the pipeline tests simple).</li>
 * </ul>
 */
public class ScriptedLlmGateway implements LlmGateway {

    public static final String MENU_MESSAGE = "Hoje: frango assado, bife acebolado. P R$18, M R$22, G R$26";

    private static final LlmTokenUsage USAGE = new LlmTokenUsage(500, 50, 0, 0);
    private final AtomicInteger calls = new AtomicInteger();

    @Override
    public Session open(LlmRequest request) {
        if (request.history().isEmpty() || request.history().getLast().role() != LlmMessage.Role.USER) {
            throw new IllegalStateException("History must end with the person's turn");
        }
        String latest = request.history().getLast().text();
        boolean admin = request.systemPrompt().contains("assistente administrativo");
        return outcomes -> {
            calls.incrementAndGet();
            if (outcomes.isEmpty()) {
                return admin ? adminTurn(latest) : customerTurn(latest);
            }
            return text(answer(outcomes.getFirst(), admin));
        };
    }

    public int calls() {
        return calls.get();
    }

    private static LlmReply adminTurn(String latest) {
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

    private static LlmReply customerTurn(String latest) {
        String text = latest.toLowerCase(Locale.ROOT);
        if (text.contains("cardápio")) {
            return toolCall("get_today_menu", Map.of());
        }
        if (text.contains("quero 2 frango m")) {
            return toolCall("add_to_cart", Map.of("item", "frango assado", "option", "M", "quantity", 2));
        }
        if (text.contains("rua ") && text.contains("bairro ")) {
            String neighborhood = latest.substring(text.indexOf("bairro ") + "bairro ".length()).strip();
            return toolCall("set_delivery_address", Map.of("street", "Rua das Flores, 10",
                    "neighborhood", neighborhood));
        }
        if (text.contains("dinheiro")) {
            return toolCall("set_payment_method", Map.of("method", "PAY_ON_DELIVERY", "cash", true,
                    "change_for", 100));
        }
        if (text.contains("pix")) {
            return toolCall("set_payment_method", Map.of("method", "PIX"));
        }
        if (text.contains("fechar")) {
            return toolCall("view_cart", Map.of());
        }
        if (text.strip().equals("sim")) {
            return toolCall("confirm_order", Map.of());
        }
        if (text.contains("atendente")) {
            return toolCall("request_human", Map.of("reason", "Cliente pediu um atendente"));
        }
        return text("Eco: " + latest);
    }

    /** What the model says after a tool: the message the tool asked to send (the text after the instructions). */
    private static String answer(LlmToolOutcome outcome, boolean admin) {
        if (outcome.error()) {
            return "Não consegui: " + outcome.content();
        }
        String result = outcome.content();
        int message = result.indexOf("\n\n");
        String body = message >= 0 ? result.substring(message + 2) : result;
        if (admin && result.contains("NÃO publicado")) {
            return body + "\n\nResponda *ok* para salvar.";
        }
        return body;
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
