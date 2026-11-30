package com.kenvia.platform.core.exception;

/** Base class for business rule violations. Messages are shown to end users, so they are in pt-BR. */
public abstract class BusinessException extends RuntimeException {

    protected BusinessException(String message) {
        super(message);
    }
}
