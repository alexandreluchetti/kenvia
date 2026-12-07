package com.kenvia.platform.entrypoint.websocket;

import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

import java.security.Principal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PanelStompInterceptorTest {

    private final UUID tenantId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private final JwtDecoder decoder = mock(JwtDecoder.class);
    private final PanelStompInterceptor interceptor = new PanelStompInterceptor(decoder, "tid", "roles");
    private final MessageChannel channel = mock(MessageChannel.class);

    @Test
    void connectWithATenantTokenAuthenticatesTheSession() {
        when(decoder.decode("good")).thenReturn(jwt(tenantId.toString(), "TENANT_ATTENDANT"));

        Message<?> result = interceptor.preSend(connect("Bearer good"), channel);

        Principal user = StompHeaderAccessor.wrap(result).getUser();
        assertThat(user).isEqualTo(new PanelPrincipal(userId, tenantId));
    }

    @Test
    void connectWithoutAValidTokenIsRefused() {
        when(decoder.decode("bad")).thenThrow(new BadJwtException("expired"));

        assertThatThrownBy(() -> interceptor.preSend(connect(null), channel))
                .isInstanceOf(MessageDeliveryException.class);
        assertThatThrownBy(() -> interceptor.preSend(connect("Bearer bad"), channel))
                .isInstanceOf(MessageDeliveryException.class);
    }

    @Test
    void platformAdministratorsHaveNoTenantPanel() {
        when(decoder.decode("admin")).thenReturn(jwt(null, "PLATFORM_ADMIN"));

        assertThatThrownBy(() -> interceptor.preSend(connect("Bearer admin"), channel))
                .isInstanceOf(MessageDeliveryException.class);
    }

    @Test
    void subscriptionsAreLimitedToTheUsersOwnTenant() {
        PanelPrincipal user = new PanelPrincipal(userId, tenantId);

        assertThat(interceptor.preSend(subscribe(user, PanelStompInterceptor.topic(tenantId)), channel)).isNotNull();
        assertThatThrownBy(() -> interceptor.preSend(subscribe(user,
                PanelStompInterceptor.topic(UUID.randomUUID())), channel))
                .isInstanceOf(MessageDeliveryException.class);
        assertThatThrownBy(() -> interceptor.preSend(subscribe(null, PanelStompInterceptor.topic(tenantId)), channel))
                .isInstanceOf(MessageDeliveryException.class);
    }

    @Test
    void thePanelCannotSendThroughTheSocket() {
        StompHeaderAccessor send = StompHeaderAccessor.create(StompCommand.SEND);
        send.setDestination("/app/anything");
        send.setUser(new PanelPrincipal(userId, tenantId));

        assertThatThrownBy(() -> interceptor.preSend(message(send), channel))
                .isInstanceOf(MessageDeliveryException.class);
    }

    private Jwt jwt(String tenant, String role) {
        Jwt.Builder builder = Jwt.withTokenValue("token").header("alg", "HS256").subject(userId.toString())
                .claim("roles", List.of(role));
        if (tenant != null) {
            builder.claim("tid", tenant);
        }
        return builder.build();
    }

    private static Message<byte[]> connect(String authorization) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.CONNECT);
        if (authorization != null) {
            accessor.addNativeHeader("Authorization", authorization);
        }
        return message(accessor);
    }

    private static Message<byte[]> subscribe(Principal user, String destination) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.SUBSCRIBE);
        accessor.setDestination(destination);
        accessor.setSubscriptionId("sub-1");
        if (user != null) {
            accessor.setUser(user);
        }
        return message(accessor);
    }

    private static Message<byte[]> message(StompHeaderAccessor accessor) {
        accessor.setLeaveMutable(true);
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }
}
