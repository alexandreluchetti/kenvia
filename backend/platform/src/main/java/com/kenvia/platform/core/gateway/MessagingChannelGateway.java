package com.kenvia.platform.core.gateway;

import com.kenvia.platform.core.domain.messaging.ChannelStatus;
import com.kenvia.platform.core.domain.messaging.MessagingChannel;

import java.util.Optional;
import java.util.UUID;

public interface MessagingChannelGateway {

    MessagingChannel create(MessagingChannel channel);

    /** Used by the webhook (system scope) to find which tenant an instance belongs to. */
    Optional<MessagingChannel> findByInstanceName(String instanceName);

    Optional<MessagingChannel> findByTenantId(UUID tenantId);

    Optional<MessagingChannel> findById(UUID id);

    void updateStatus(UUID id, ChannelStatus status);
}
