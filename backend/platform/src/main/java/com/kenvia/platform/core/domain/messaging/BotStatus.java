package com.kenvia.platform.core.domain.messaging;

/** Whether the bot answers a conversation. PAUSED = a human took over; messages are only stored. */
public enum BotStatus {
    ACTIVE, PAUSED
}
