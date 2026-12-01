package com.kenvia.capabilities.core.exception;

/** Base of the capabilities' business errors (catalog and ordering). Messages are shown to users, so they are in pt-BR. */
public abstract class CatalogException extends RuntimeException {

    protected CatalogException(String message) {
        super(message);
    }
}
