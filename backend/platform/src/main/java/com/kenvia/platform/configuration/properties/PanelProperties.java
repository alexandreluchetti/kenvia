package com.kenvia.platform.configuration.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.util.List;

/**
 * Web panel (Phase 5).
 *
 * @param allowedOrigins origins allowed to open the panel's WebSocket (Vite dev server, compose frontend). The socket
 *                       authenticates with the JWT in the STOMP CONNECT frame, never with cookies.
 */
@ConfigurationProperties("kenvia.panel")
public record PanelProperties(@DefaultValue({"http://localhost:*", "http://127.0.0.1:*"}) List<String> allowedOrigins) {
}
