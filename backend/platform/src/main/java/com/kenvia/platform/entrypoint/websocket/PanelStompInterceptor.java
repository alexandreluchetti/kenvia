package com.kenvia.platform.entrypoint.websocket;

import com.kenvia.platform.core.domain.Role;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Security of the panel's WebSocket (STOMP). The handshake is public because browsers cannot set headers on it; the
 * JWT travels in the CONNECT frame ({@code Authorization: Bearer …}) and is validated like on the REST API.
 * <ul>
 *   <li>CONNECT: only owners and attendants of a tenant;</li>
 *   <li>SUBSCRIBE: only to the caller's own tenant topic ({@value #TOPIC_PREFIX}{tenantId});</li>
 *   <li>SEND: refused (the panel writes through the REST API).</li>
 * </ul>
 */
public class PanelStompInterceptor implements ChannelInterceptor {

    public static final String TOPIC_PREFIX = "/topic/tenants/";

    private static final Set<String> PANEL_ROLES = Set.of(Role.TENANT_OWNER.name(), Role.TENANT_ATTENDANT.name());

    private final JwtDecoder jwtDecoder;
    private final String tenantClaim;
    private final String rolesClaim;

    public PanelStompInterceptor(JwtDecoder jwtDecoder, String tenantClaim, String rolesClaim) {
        this.jwtDecoder = jwtDecoder;
        this.tenantClaim = tenantClaim;
        this.rolesClaim = rolesClaim;
    }

    public static String topic(UUID tenantId) {
        return TOPIC_PREFIX + tenantId;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null || accessor.getCommand() == null) {
            return message;
        }
        StompCommand command = accessor.getCommand();
        switch (command) {
            case CONNECT, STOMP -> accessor.setUser(authenticate(accessor.getFirstNativeHeader("Authorization")));
            case SUBSCRIBE -> {
                PanelPrincipal user = user(accessor);
                if (!topic(user.tenantId()).equals(accessor.getDestination())) {
                    throw new MessageDeliveryException("Destino não permitido.");
                }
            }
            case SEND -> throw new MessageDeliveryException("O painel não envia mensagens por este canal.");
            default -> {
                // UNSUBSCRIBE, DISCONNECT, ACK…: nothing to check
            }
        }
        return message;
    }

    private PanelPrincipal authenticate(String authorization) {
        if (authorization == null || !authorization.regionMatches(true, 0, "Bearer ", 0, 7)) {
            throw new MessageDeliveryException("Faça login para acompanhar o painel em tempo real.");
        }
        Jwt jwt;
        try {
            jwt = jwtDecoder.decode(authorization.substring(7).trim());
        } catch (JwtException e) {
            throw new MessageDeliveryException("Sessão inválida ou expirada.");
        }
        List<String> roles = jwt.getClaimAsStringList(rolesClaim);
        String tenantId = jwt.getClaimAsString(tenantClaim);
        if (tenantId == null || roles == null || roles.stream().noneMatch(PANEL_ROLES::contains)) {
            throw new MessageDeliveryException("O painel em tempo real é para usuários de um estabelecimento.");
        }
        return new PanelPrincipal(UUID.fromString(jwt.getSubject()), UUID.fromString(tenantId));
    }

    private static PanelPrincipal user(StompHeaderAccessor accessor) {
        if (accessor.getUser() instanceof PanelPrincipal principal) {
            return principal;
        }
        throw new MessageDeliveryException("Sessão não autenticada.");
    }
}
