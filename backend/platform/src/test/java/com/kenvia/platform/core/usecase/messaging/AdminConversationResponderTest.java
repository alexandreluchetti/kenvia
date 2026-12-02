package com.kenvia.platform.core.usecase.messaging;

import com.kenvia.platform.core.domain.llm.LlmMessage;
import com.kenvia.platform.core.domain.messaging.Message;
import com.kenvia.platform.core.domain.messaging.PhoneNumbers;
import com.kenvia.platform.core.domain.messaging.SenderType;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class AdminConversationResponderTest {

    private final UUID tenant = UUID.randomUUID();
    private final UUID conversation = UUID.randomUUID();

    @Test
    void historyStartsWithTheUserAndMergesConsecutiveTurns() {
        List<LlmMessage> history = AgentConversationResponder.toHistory(List.of(
                outbound("Olá! (resposta antiga do bot)"),
                inbound("Hoje: frango assado"),
                inbound("P R$18, M R$22"),
                outbound("Resumo... responda ok"),
                inbound("ok")));

        assertThat(history).containsExactly(
                new LlmMessage(LlmMessage.Role.USER, "Hoje: frango assado\nP R$18, M R$22"),
                new LlmMessage(LlmMessage.Role.ASSISTANT, "Resumo... responda ok"),
                new LlmMessage(LlmMessage.Role.USER, "ok"));
    }

    @Test
    void brazilianMobilesMatchWithOrWithoutTheNinthDigit() {
        assertThat(PhoneNumbers.canonical("+55 (11) 99999-0000")).isEqualTo(PhoneNumbers.canonical("551199990000"));
        assertThat(PhoneNumbers.canonical("5511999990000")).isEqualTo("551199990000");
        assertThat(PhoneNumbers.canonical("14155550100")).isEqualTo("14155550100");
        assertThat(PhoneNumbers.isPlausible("123")).isFalse();
    }

    private Message inbound(String text) {
        return Message.inbound(tenant, conversation, UUID.randomUUID().toString(), text, Instant.now());
    }

    private Message outbound(String text) {
        return Message.outbound(tenant, conversation, SenderType.BOT, text, Instant.now());
    }
}
