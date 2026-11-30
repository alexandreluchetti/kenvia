package com.kenvia.platform.core.usecase.messaging;

import com.kenvia.api.tenant.TenantContextHolder;
import com.kenvia.platform.core.domain.messaging.InboundMessageReceived;
import com.kenvia.platform.core.domain.messaging.MessagingChannel;
import com.kenvia.platform.core.domain.messaging.MessagingProvider;
import com.kenvia.platform.core.gateway.MessageEventPublisherGateway;
import com.kenvia.platform.core.gateway.MessagingChannelGateway;
import com.kenvia.platform.core.gateway.TransactionGateway;
import com.kenvia.platform.core.gateway.WebhookReceiptGateway;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Entry of every customer message: resolves the tenant from the provider instance, deduplicates by the
 * provider message id and publishes to {@code messages.inbound}.
 *
 * <p>The receipt insert and the (synchronous) publish share one transaction: if the broker is down the receipt
 * is rolled back and the provider's retry is accepted later. A crash between publish and commit can publish
 * twice; the inbound consumer is idempotent too (unique external id), so that is harmless.</p>
 */
public class ReceiveWebhookMessageUseCase {

    public record Command(MessagingProvider provider, String instanceName, String externalId, String customerPhone,
                          String customerName, String text, Instant sentAt) {
    }

    public enum Result { ACCEPTED, DUPLICATE, UNKNOWN_CHANNEL }

    private static final System.Logger LOG = System.getLogger(ReceiveWebhookMessageUseCase.class.getName());

    private final MessagingChannelGateway channels;
    private final WebhookReceiptGateway receipts;
    private final MessageEventPublisherGateway publisher;
    private final TransactionGateway transactions;
    private final Clock clock;

    public ReceiveWebhookMessageUseCase(MessagingChannelGateway channels, WebhookReceiptGateway receipts,
                                        MessageEventPublisherGateway publisher, TransactionGateway transactions,
                                        Clock clock) {
        this.channels = channels;
        this.receipts = receipts;
        this.publisher = publisher;
        this.transactions = transactions;
        this.clock = clock;
    }

    public Result execute(Command command) {
        Optional<MessagingChannel> channel =
                TenantContextHolder.callAsSystem(() -> channels.findByInstanceName(command.instanceName()));
        if (channel.isEmpty() || channel.get().provider() != command.provider()) {
            LOG.log(System.Logger.Level.WARNING, "Webhook for unknown channel {0} ignored", command.instanceName());
            return Result.UNKNOWN_CHANNEL;
        }
        MessagingChannel ch = channel.get();
        Instant now = clock.instant();

        return TenantContextHolder.callInTenant(ch.tenantId(), () -> transactions.inTransaction(() -> {
            if (!receipts.registerIfNew(ch.tenantId(), command.provider(), command.externalId(), now)) {
                return Result.DUPLICATE;
            }
            publisher.publish(new InboundMessageReceived(UUID.randomUUID(), ch.tenantId(), ch.id(), command.provider(),
                    command.externalId(), command.customerPhone(), command.customerName(), command.text(),
                    command.sentAt() != null ? command.sentAt() : now, now));
            return Result.ACCEPTED;
        }));
    }
}
