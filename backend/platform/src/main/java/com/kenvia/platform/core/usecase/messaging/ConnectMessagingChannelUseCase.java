package com.kenvia.platform.core.usecase.messaging;

import com.kenvia.api.tenant.TenantContextHolder;
import com.kenvia.platform.core.domain.Tenant;
import com.kenvia.platform.core.domain.messaging.ChannelConnection;
import com.kenvia.platform.core.domain.messaging.MessagingChannel;
import com.kenvia.platform.core.domain.messaging.MessagingProvider;
import com.kenvia.platform.core.exception.NotFoundException;
import com.kenvia.platform.core.gateway.MessagingChannelGateway;
import com.kenvia.platform.core.gateway.MessagingGateway;
import com.kenvia.platform.core.gateway.TenantGateway;
import com.kenvia.platform.core.gateway.TransactionGateway;

import java.time.Clock;
import java.util.UUID;

/**
 * Platform admin operation: connects (or reconnects) the WhatsApp number of a tenant. Idempotent: creates the
 * channel on first call, makes sure the provider instance and its webhook exist, and returns the QR code to
 * scan while the phone is not linked.
 */
public class ConnectMessagingChannelUseCase {

    static final String INSTANCE_PREFIX = "kenvia-";

    private final TenantGateway tenants;
    private final MessagingChannelGateway channels;
    private final MessagingGateway messaging;
    private final TransactionGateway transactions;
    private final Clock clock;
    private final MessagingProvider provider;
    private final String webhookUrl;

    public ConnectMessagingChannelUseCase(TenantGateway tenants, MessagingChannelGateway channels,
                                          MessagingGateway messaging, TransactionGateway transactions, Clock clock,
                                          MessagingProvider provider, String webhookUrl) {
        this.tenants = tenants;
        this.channels = channels;
        this.messaging = messaging;
        this.transactions = transactions;
        this.clock = clock;
        this.provider = provider;
        this.webhookUrl = webhookUrl;
    }

    public ChannelConnection execute(UUID tenantId) {
        return TenantContextHolder.callAsSystem(() -> {
            Tenant tenant = tenants.findById(tenantId)
                    .orElseThrow(() -> new NotFoundException("Estabelecimento não encontrado."));
            MessagingChannel channel = channels.findByTenantId(tenantId).orElseGet(() -> transactions.inTransaction(
                    () -> channels.create(MessagingChannel.create(tenantId, provider, INSTANCE_PREFIX + tenant.slug(),
                            clock.instant()))));

            ChannelConnection connection = messaging.provision(channel.instanceName(), webhookUrl);
            if (connection.status() != channel.status()) {
                transactions.inTransaction(() -> {
                    channels.updateStatus(channel.id(), connection.status());
                    return null;
                });
            }
            return connection;
        });
    }
}
