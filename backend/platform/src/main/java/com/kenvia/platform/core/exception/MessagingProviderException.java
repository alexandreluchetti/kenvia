package com.kenvia.platform.core.exception;

/** The messaging provider (Evolution, WhatsApp Cloud API) rejected or failed a request. */
public class MessagingProviderException extends RuntimeException {

    public MessagingProviderException(String message) {
        super(message);
    }

    public MessagingProviderException(String message, Throwable cause) {
        super(message, cause);
    }
}
