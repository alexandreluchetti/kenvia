package com.kenvia.platform.core.domain.messaging;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DebouncePolicyTest {

    private static final Instant T0 = Instant.parse("2026-11-30T12:00:00Z");
    private final DebouncePolicy policy = new DebouncePolicy(Duration.ofSeconds(4), Duration.ofSeconds(15));

    @Test
    void eachMessagePushesTheDueTime() {
        assertThat(policy.dueAt(T0, T0)).isEqualTo(T0.plusSeconds(4));
        assertThat(policy.dueAt(T0, T0.plusSeconds(3))).isEqualTo(T0.plusSeconds(7));
    }

    @Test
    void maxWaitCapsACustomerWhoKeepsTyping() {
        assertThat(policy.dueAt(T0, T0.plusSeconds(14))).isEqualTo(T0.plusSeconds(15));
    }

    @Test
    void rejectsMaxWaitShorterThanWindow() {
        assertThatThrownBy(() -> new DebouncePolicy(Duration.ofSeconds(5), Duration.ofSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
