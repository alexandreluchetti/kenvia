package com.kenvia.platform.core.usecase.payment;

import com.kenvia.api.event.DomainEventPublisher;
import com.kenvia.api.event.PaymentStatusChanged;
import com.kenvia.api.payment.ChargeStatus;
import com.kenvia.api.tenant.TenantContextHolder;
import com.kenvia.platform.core.domain.payment.Charge;
import com.kenvia.platform.core.domain.payment.ProviderPayment;
import com.kenvia.platform.core.gateway.ChargeGateway;
import com.kenvia.platform.core.gateway.PaymentProviderGateway;
import com.kenvia.platform.core.gateway.TransactionGateway;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Handles a payment notification (webhook). The notification only says "payment X changed": the status, the amount
 * and the charge it belongs to are read from the provider's API, so a forged or replayed webhook cannot mark anything
 * as paid. Idempotent by state: a status already recorded changes nothing and publishes nothing.
 */
public class ProcessPaymentNotificationUseCase {

    public enum Result {
        /** The charge changed and {@link PaymentStatusChanged} was published. */
        UPDATED,
        /** Same status as recorded (duplicate or out-of-order delivery). */
        UNCHANGED,
        /** Not one of our charges (unknown payment, foreign reference). */
        IGNORED,
        /** Paid amount differs from the charge: not marked as paid, logged for the staff to check. */
        AMOUNT_MISMATCH
    }

    private static final System.Logger LOG = System.getLogger(ProcessPaymentNotificationUseCase.class.getName());

    private final PaymentProviderGateway provider;
    private final ChargeGateway charges;
    private final TransactionGateway transactions;
    private final DomainEventPublisher events;
    private final Clock clock;

    public ProcessPaymentNotificationUseCase(PaymentProviderGateway provider, ChargeGateway charges,
                                             TransactionGateway transactions, DomainEventPublisher events,
                                             Clock clock) {
        this.provider = provider;
        this.charges = charges;
        this.transactions = transactions;
        this.events = events;
        this.clock = clock;
    }

    /**
     * @param providerPaymentId the payment id the notification refers to
     * @throws RuntimeException when the provider cannot be read (the webhook should answer an error so the provider
     *                          retries later)
     */
    public Result execute(String providerPaymentId) {
        if (providerPaymentId == null || providerPaymentId.isBlank()) {
            return Result.IGNORED;
        }
        Optional<ProviderPayment> fetched = provider.findPayment(providerPaymentId);
        Optional<UUID> chargeId = fetched.map(ProviderPayment::externalReference).flatMap(ProcessPaymentNotificationUseCase::uuid);
        if (chargeId.isEmpty()) {
            LOG.log(System.Logger.Level.INFO, "Payment {0} is not one of our charges", providerPaymentId);
            return Result.IGNORED;
        }
        ProviderPayment payment = fetched.get();
        // the notification carries no tenant: find the charge's tenant, then work inside its scope
        Optional<Charge> found = TenantContextHolder.callAsSystem(() ->
                transactions.inTransaction(() -> charges.findById(chargeId.get())));
        if (found.isEmpty()) {
            LOG.log(System.Logger.Level.WARNING, "Payment {0} references unknown charge {1}", providerPaymentId,
                    chargeId.get());
            return Result.IGNORED;
        }
        return TenantContextHolder.callInTenant(found.get().tenantId(), () -> apply(found.get(), payment));
    }

    private Result apply(Charge charge, ProviderPayment payment) {
        if (payment.status() == ChargeStatus.PAID && payment.amountCents() != charge.amountCents()) {
            LOG.log(System.Logger.Level.ERROR, "Charge {0}: paid {1} cents but {2} were charged; not marked as paid",
                    charge.id(), payment.amountCents(), charge.amountCents());
            return Result.AMOUNT_MISMATCH;
        }
        if (charge.status() == payment.status() || !charge.canMoveTo(payment.status())) {
            return Result.UNCHANGED;
        }
        Instant now = clock.instant();
        boolean updated = transactions.inTransaction(() -> charges.updateStatus(charge.id(), charge.status(),
                payment.status(), payment.providerPaymentId(), now));
        if (!updated) {
            return Result.UNCHANGED; // a concurrent delivery of the same notification won
        }
        events.publish(new PaymentStatusChanged(UUID.randomUUID(), charge.tenantId(), now, charge.id(),
                charge.referenceId(), charge.method(), payment.status(), charge.amountCents()));
        return Result.UPDATED;
    }

    private static Optional<UUID> uuid(String value) {
        try {
            return Optional.of(UUID.fromString(value));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
