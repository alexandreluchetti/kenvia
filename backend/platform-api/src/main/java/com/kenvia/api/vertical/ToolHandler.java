package com.kenvia.api.vertical;

import java.util.Map;

/** Executes a tool call. Data and calculations always come from code, never from the LLM. */
@FunctionalInterface
public interface ToolHandler {

    ToolResult handle(ToolContext context, Map<String, Object> arguments);
}
