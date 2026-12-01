package com.kenvia.platform.entrypoint.http.platform;

import com.kenvia.platform.core.domain.messaging.ChannelConnection;
import com.kenvia.platform.core.domain.messaging.ChannelStatus;
import com.kenvia.platform.core.usecase.messaging.ConnectMessagingChannelUseCase;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** PLATFORM_ADMIN area: connects a tenant's WhatsApp number (QR code from the provider). */
@RestController
@RequestMapping("/api/platform/tenants/{tenantId}/whatsapp")
public class MessagingChannelAdminController {

    public record ChannelConnectionResponse(String instanceName, ChannelStatus status, String qrCodeBase64,
                                            String pairingCode) {

        static ChannelConnectionResponse from(ChannelConnection connection) {
            return new ChannelConnectionResponse(connection.instanceName(), connection.status(),
                    connection.qrCodeBase64(), connection.pairingCode());
        }
    }

    private final ConnectMessagingChannelUseCase connectChannel;

    public MessagingChannelAdminController(ConnectMessagingChannelUseCase connectChannel) {
        this.connectChannel = connectChannel;
    }

    /** Idempotent: call again to refresh an expired QR code or to check whether the phone is linked. */
    @PostMapping("/connect")
    public ChannelConnectionResponse connect(@PathVariable UUID tenantId) {
        return ChannelConnectionResponse.from(connectChannel.execute(tenantId));
    }
}
