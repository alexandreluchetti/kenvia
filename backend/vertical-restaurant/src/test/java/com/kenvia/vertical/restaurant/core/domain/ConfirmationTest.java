package com.kenvia.vertical.restaurant.core.domain;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class ConfirmationTest {

    @ParameterizedTest
    @ValueSource(strings = {"ok", "OK!", "Ok, pode salvar", "confirmo", "Sim", "isso mesmo", "pode", "👍", "Confirmar."})
    void explicitYes(String message) {
        assertThat(Confirmation.isExplicitYes(message)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "não", "Não, o G é 27", "ok mas troca o frango por peixe", "o preço está errado",
            "Hoje: frango assado, bife acebolado. P R$18, M R$22, G R$26", "quanto custa?",
            "ok ok ok vamos ver aqui depois eu te falo melhor amanhã"})
    void notAConfirmation(String message) {
        assertThat(Confirmation.isExplicitYes(message)).isFalse();
    }
}
