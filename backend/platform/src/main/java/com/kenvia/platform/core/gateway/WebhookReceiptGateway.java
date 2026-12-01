package com.kenvia.platform.core.gateway;

import com.kenvia.platform.core.domain.messaging.MessagingProvider;

import java.time.Instant;
import java.util.UUID;

/** Idempotency of webhooks: remembers provider message ids already accepted. */
public interface WebhookReceiptGateway {

    /** @return true if the id was not seen before (and is now registered); false for a duplicate */
    boolean registerIfNew(UUID tenantId, MessagingProvider provider, String externalId, Instant receivedAt);
}
