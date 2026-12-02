package com.kenvia.capabilities.core.exception;

/**
 * Business rule violation in the ordering capability (cart and orders). Shares the {@link CatalogException} base so
 * the same handlers (API error mapping, tool error results) apply to every capability. Messages are pt-BR.
 */
public class OrderingException extends CatalogException {

    public OrderingException(String message) {
        super(message);
    }
}
