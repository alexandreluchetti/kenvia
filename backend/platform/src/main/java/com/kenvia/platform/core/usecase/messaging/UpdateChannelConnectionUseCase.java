package com.kenvia.platform.core.usecase.messaging;

import com.kenvia.api.tenant.TenantContextHolder;
import com.kenvia.platform.core.domain.messaging.ChannelStatus;
import com.kenvia.platform.core.gateway.MessagingChannelGateway;
import com.kenvia.platform.core.gateway.TransactionGateway;

/** Provider notified that a channel connected/disconnected (e.g. the owner scanned the QR code). */
public class UpdateChannelConnectionUseCase {

    private final MessagingChannelGateway channels;
    private final TransactionGateway transactions;

    public UpdateChannelConnectionUseCase(MessagingChannelGateway channels, TransactionGateway transactions) {
        this.channels = channels;
        this.transactions = transactions;
    }

    /** @return true when a known channel was updated */
    public boolean execute(String instanceName, ChannelStatus status) {
        return TenantContextHolder.callAsSystem(() -> transactions.inTransaction(() ->
                channels.findByInstanceName(instanceName)
                        .map(channel -> {
                            if (channel.status() != status) {
                                channels.updateStatus(channel.id(), status);
                            }
                            return true;
                        })
                        .orElse(false)));
    }
}
