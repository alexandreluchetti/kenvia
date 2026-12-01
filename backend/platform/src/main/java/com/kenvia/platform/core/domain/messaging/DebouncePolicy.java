package com.kenvia.platform.core.domain.messaging;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * Customers often send several messages in a row; the bot answers the whole block at once.
 * Each new message pushes the due time to {@code now + window}, capped at {@code pendingSince + maxWait}
 * so a customer who keeps typing still gets an answer.
 */
public record DebouncePolicy(Duration window, Duration maxWait) {

    public DebouncePolicy {
        Objects.requireNonNull(window, "window");
        Objects.requireNonNull(maxWait, "maxWait");
        if (window.isNegative() || maxWait.compareTo(window) < 0) {
            throw new IllegalArgumentException("Debounce window must be >= 0 and maxWait >= window");
        }
    }

    public Instant dueAt(Instant pendingSince, Instant now) {
        Instant debounced = now.plus(window);
        Instant cap = pendingSince.plus(maxWait);
        return debounced.isAfter(cap) ? cap : debounced;
    }
}
