package com.kenvia.api.vertical;

import java.util.Objects;

/**
 * A tool (function) the LLM may call.
 *
 * @param name                 tool name as seen by the LLM, e.g. {@code get_today_menu}
 * @param description          what the tool does, used by the LLM to decide when to call it
 * @param parametersJsonSchema JSON Schema of the arguments object
 * @param handler              code executed when the LLM calls the tool
 */
public record ToolDefinition(String name, String description, String parametersJsonSchema, ToolHandler handler) {

    public ToolDefinition {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(description, "description");
        Objects.requireNonNull(parametersJsonSchema, "parametersJsonSchema");
        Objects.requireNonNull(handler, "handler");
    }
}
