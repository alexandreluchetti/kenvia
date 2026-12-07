package com.kenvia.capabilities.core.exception;

/** The order changed concurrently (e.g. two attendants moved it at the same time): reload and try again. */
public class OrderingConflictException extends OrderingException {

    public OrderingConflictException(String message) {
        super(message);
    }
}
