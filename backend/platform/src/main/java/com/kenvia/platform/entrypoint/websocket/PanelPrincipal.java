package com.kenvia.platform.entrypoint.websocket;

import java.security.Principal;
import java.util.UUID;

/** The user of a panel WebSocket session, authenticated by the JWT sent in the STOMP CONNECT frame. */
public record PanelPrincipal(UUID userId, UUID tenantId) implements Principal {

    @Override
    public String getName() {
        return userId.toString();
    }
}
