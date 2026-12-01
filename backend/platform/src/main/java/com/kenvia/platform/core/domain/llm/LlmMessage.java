package com.kenvia.platform.core.domain.llm;

import java.util.Objects;

/** A plain text turn of the conversation history sent to the model. */
public record LlmMessage(Role role, String text) {

    public enum Role { USER, ASSISTANT }

    public LlmMessage {
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(text, "text");
    }
}
