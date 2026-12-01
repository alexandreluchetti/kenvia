package com.kenvia.platform.configuration.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

@ConfigurationProperties("kenvia.conversation")
public record ConversationProperties(@DefaultValue Debounce debounce) {

    /**
     * @param window       quiet time after the last customer message before the bot answers the block
     * @param maxWait      upper bound since the first pending message (customer who keeps typing)
     * @param pollInterval how often due conversations are checked
     * @param batchSize    max conversations claimed per poll
     * @param retryDelay   delay before retrying a block whose processing failed
     */
    public record Debounce(@DefaultValue("4s") Duration window,
                           @DefaultValue("15s") Duration maxWait,
                           @DefaultValue("1s") Duration pollInterval,
                           @DefaultValue("50") int batchSize,
                           @DefaultValue("30s") Duration retryDelay) {
    }
}
