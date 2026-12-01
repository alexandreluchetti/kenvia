package com.kenvia.platform.entrypoint.scheduler;

import com.kenvia.platform.core.usecase.messaging.ProcessDueConversationsUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/** Periodically hands debounced message blocks to the bot. Safe to run on every app instance. */
public class ConversationDebounceScheduler {

    private static final Logger log = LoggerFactory.getLogger(ConversationDebounceScheduler.class);

    private final ProcessDueConversationsUseCase processDue;

    public ConversationDebounceScheduler(ProcessDueConversationsUseCase processDue) {
        this.processDue = processDue;
    }

    @Scheduled(fixedDelayString = "${kenvia.conversation.debounce.poll-interval}")
    public void run() {
        try {
            int handled = processDue.execute();
            if (handled > 0) {
                log.debug("Processed {} debounced conversation block(s)", handled);
            }
        } catch (RuntimeException e) {
            log.error("Debounce processing failed", e);
        }
    }
}
