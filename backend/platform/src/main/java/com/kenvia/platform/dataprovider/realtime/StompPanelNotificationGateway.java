package com.kenvia.platform.dataprovider.realtime;

import com.kenvia.platform.core.domain.realtime.PanelEvent;
import com.kenvia.platform.core.gateway.PanelNotificationGateway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import java.util.UUID;

/**
 * Pushes panel events to {@code /topic/tenants/{tenantId}} on the in-memory STOMP broker. Only panels connected to
 * this instance receive them: running several instances needs a shared broker (see ADR 0009).
 */
public class StompPanelNotificationGateway implements PanelNotificationGateway {

    private static final Logger LOG = LoggerFactory.getLogger(StompPanelNotificationGateway.class);

    /** What the browser receives. */
    public record Payload(String type, UUID conversationId, UUID messageId, String name) {
    }

    private final SimpMessagingTemplate template;
    private final String topicPrefix;

    public StompPanelNotificationGateway(SimpMessagingTemplate template, String topicPrefix) {
        this.template = template;
        this.topicPrefix = topicPrefix;
    }

    @Override
    public void publish(UUID tenantId, PanelEvent event) {
        try {
            template.convertAndSend(topicPrefix + tenantId,
                    new Payload(event.type().name(), event.conversationId(), event.messageId(), event.name()));
        } catch (RuntimeException e) {
            LOG.warn("Could not push {} to the panels of tenant {}", event.type(), tenantId, e);
        }
    }
}
