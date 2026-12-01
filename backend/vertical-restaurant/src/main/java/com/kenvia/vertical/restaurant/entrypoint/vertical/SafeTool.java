package com.kenvia.vertical.restaurant.entrypoint.vertical;

import com.kenvia.api.vertical.ToolContext;
import com.kenvia.api.vertical.ToolHandler;
import com.kenvia.api.vertical.ToolResult;
import com.kenvia.capabilities.core.exception.CatalogException;

import java.util.Map;
import java.util.function.BiFunction;

/** Business rule violations go back to the model as tool errors, so it can explain them or ask for a correction. */
final class SafeTool {

    private SafeTool() {
    }

    static ToolHandler of(BiFunction<ToolContext, Map<String, Object>, ToolResult> handler) {
        return (ctx, args) -> {
            try {
                return handler.apply(ctx, args);
            } catch (CatalogException e) {
                return ToolResult.failure(e.getMessage());
            }
        };
    }
}
