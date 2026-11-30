package com.kenvia.platform.dataprovider.persistence.messaging;

import com.kenvia.platform.core.domain.messaging.MessagingProvider;
import com.kenvia.platform.core.gateway.WebhookReceiptGateway;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

import static com.kenvia.platform.dataprovider.persistence.messaging.SqlTypes.ts;

@Component
public class JdbcWebhookReceiptGateway implements WebhookReceiptGateway {

    private final JdbcClient jdbc;

    public JdbcWebhookReceiptGateway(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean registerIfNew(UUID tenantId, MessagingProvider provider, String externalId, Instant receivedAt) {
        int inserted = jdbc.sql("""
                        insert into webhook_receipts (tenant_id, provider, external_id, received_at)
                        values (:tenantId, :provider, :externalId, :receivedAt)
                        on conflict do nothing""")
                .param("tenantId", tenantId)
                .param("provider", provider.name())
                .param("externalId", externalId)
                .param("receivedAt", ts(receivedAt))
                .update();
        return inserted == 1;
    }
}
