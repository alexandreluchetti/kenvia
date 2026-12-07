package com.kenvia.platform.core.gateway;

import com.kenvia.platform.core.domain.realtime.PanelEvent;

import java.util.UUID;

/**
 * Pushes events to the tenant's open panels (WebSocket). Best effort: implementations never throw, because a panel
 * that misses a push still shows the change on its next reload, and the change itself is already committed.
 */
@FunctionalInterface
public interface PanelNotificationGateway {

    PanelNotificationGateway NONE = (tenantId, event) -> {
    };

    void publish(UUID tenantId, PanelEvent event);
}
