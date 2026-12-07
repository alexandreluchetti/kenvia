package com.kenvia.platform.configuration;

import com.kenvia.platform.configuration.properties.PanelProperties;
import com.kenvia.platform.core.gateway.PanelNotificationGateway;
import com.kenvia.platform.dataprovider.realtime.StompPanelNotificationGateway;
import com.kenvia.platform.dataprovider.security.JwtTokenProvider;
import com.kenvia.platform.entrypoint.websocket.PanelStompInterceptor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

/**
 * Real-time panel (ADR 0009): STOMP over WebSocket at {@code /ws}, in-memory broker, one topic per tenant.
 * The panel only listens; it writes through the REST API.
 */
@Configuration(proxyBeanMethods = false)
@EnableWebSocketMessageBroker
@EnableConfigurationProperties(PanelProperties.class)
public class RealtimeConfiguration implements WebSocketMessageBrokerConfigurer {

    private final PanelProperties properties;
    private final JwtDecoder jwtDecoder;

    public RealtimeConfiguration(PanelProperties properties, JwtDecoder jwtDecoder) {
        this.properties = properties;
        this.jwtDecoder = jwtDecoder;
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws").setAllowedOriginPatterns(properties.allowedOrigins().toArray(String[]::new));
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/topic");
        // no @MessageMapping: SEND frames are refused by the interceptor
        registry.setApplicationDestinationPrefixes("/app");
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(new PanelStompInterceptor(jwtDecoder, JwtTokenProvider.CLAIM_TENANT_ID,
                JwtTokenProvider.CLAIM_ROLES));
    }

    /** Lazy: the messaging template exists only once the broker is configured. */
    @Bean
    PanelNotificationGateway panelNotificationGateway(@Lazy SimpMessagingTemplate template) {
        return new StompPanelNotificationGateway(template, PanelStompInterceptor.TOPIC_PREFIX);
    }
}
