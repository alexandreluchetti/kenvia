package com.kenvia.platform.core.domain.llm;

/** A tool offered to the model. {@code inputJsonSchema} is a JSON Schema object, as text. */
public record LlmToolSpec(String name, String description, String inputJsonSchema) {
}
