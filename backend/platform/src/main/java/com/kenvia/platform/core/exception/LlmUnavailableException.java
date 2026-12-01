package com.kenvia.platform.core.exception;

/** The LLM cannot serve this request and retrying will not help (not configured, invalid request, auth). */
public class LlmUnavailableException extends RuntimeException {

    public LlmUnavailableException(String message) {
        super(message);
    }

    public LlmUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
