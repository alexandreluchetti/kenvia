package com.kenvia.api.payment;

/** The charge could not be created (provider not configured, down or refusing). The caller decides the fallback. */
public class PaymentUnavailableException extends RuntimeException {

    public PaymentUnavailableException(String message) {
        super(message);
    }

    public PaymentUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
