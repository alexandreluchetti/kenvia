package com.kenvia.vertical.restaurant.core.domain;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;

/**
 * Deterministic check that the administrator explicitly confirmed. The LLM decides when to call the confirm tool,
 * but the tool only saves when the person's own latest message is an affirmative answer.
 */
public final class Confirmation {

    private static final Set<String> AFFIRMATIVE = Set.of("ok", "okay", "okk", "sim", "s", "confirmo", "confirma",
            "confirmar", "confirmado", "confirmada", "pode", "salvar", "salva", "salve", "certo", "isso", "beleza",
            "blz", "perfeito", "correto", "fechado", "manda", "👍", "✅");
    private static final Set<String> NEGATIVE = Set.of("nao", "n", "errado", "errada", "erro", "corrige", "corrigir",
            "corrija", "troca", "trocar", "muda", "mudar", "altera", "alterar", "cancela", "cancelar", "espera",
            "falta", "faltou", "mas");

    private Confirmation() {
    }

    public static boolean isExplicitYes(String message) {
        if (message == null || message.isBlank()) {
            return false;
        }
        String normalized = Normalizer.normalize(message, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT);
        String[] words = normalized.replaceAll("[^\\p{L}\\p{N}👍✅]+", " ").strip().split("\\s+");
        if (words.length > 8 || Arrays.stream(words).anyMatch(NEGATIVE::contains)) {
            return false;
        }
        return Arrays.stream(words).anyMatch(AFFIRMATIVE::contains);
    }
}
