package com.kenvia.platform.core.domain.messaging;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * A WhatsApp number of a tenant, connected through a provider. {@code instanceName} is the provider-side
 * identifier used to route webhooks back to the tenant.
 */
public record MessagingChannel(UUID id, UUID tenantId, MessagingProvider provider, String instanceName,
                               ChannelStatus status, Instant createdAt) {

    public MessagingChannel {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(provider, "provider");
        Objects.requireNonNull(instanceName, "instanceName");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(createdAt, "createdAt");
    }

    public static MessagingChannel create(UUID tenantId, MessagingProvider provider, String instanceName, Instant now) {
        return new MessagingChannel(UUID.randomUUID(), tenantId, provider, instanceName, ChannelStatus.PENDING, now);
    }
}
