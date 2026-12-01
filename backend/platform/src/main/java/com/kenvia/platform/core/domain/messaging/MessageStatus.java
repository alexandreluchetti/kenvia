package com.kenvia.platform.core.domain.messaging;

/** Lifecycle of a message: inbound are RECEIVED; outbound go PENDING then SENT or FAILED. */
public enum MessageStatus {
    RECEIVED, PENDING, SENT, FAILED
}
