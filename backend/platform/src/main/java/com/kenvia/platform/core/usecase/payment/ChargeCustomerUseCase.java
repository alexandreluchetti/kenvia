package com.kenvia.platform.core.usecase.payment;

import com.kenvia.api.payment.ChargeRequest;
import com.kenvia.api.payment.ChargeStatus;
import com.kenvia.api.payment.PaymentCharge;
import com.kenvia.api.payment.PaymentPort;
import com.kenvia.api.payment.PaymentUnavailableException;
import com.kenvia.platform.core.domain.payment.Charge;
import com.kenvia.platform.core.domain.payment.ProviderCharge;
import com.kenvia.platform.core.gateway.ChargeGateway;
import com.kenvia.platform.core.gateway.PaymentProviderGateway;
import com.kenvia.platform.core.gateway.TransactionGateway;
import com.kenvia.platform.core.usecase.CurrentTenant;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * {@link PaymentPort} for verticals: creates a charge at the provider, or reuses the one still payable for the same
 * reference, method and amount, so asking twice never charges twice. The charge row is stored before calling the
 * provider (its id is the external reference the provider's notifications carry back).
 */
public class ChargeCustomerUseCase implements PaymentPort {

    private static final System.Logger LOG = System.getLogger(ChargeCustomerUseCase.class.getName());

    private final ChargeGateway charges;
    private final PaymentProviderGateway provider;
    private final TransactionGateway transactions;
    private final Clock clock;

    public ChargeCustomerUseCase(ChargeGateway charges, PaymentProviderGateway provider,
                                 TransactionGateway transactions, Clock clock) {
        this.charges = charges;
        this.provider = provider;
        this.transactions = transactions;
        this.clock = clock;
    }

    @Override
    public PaymentCharge charge(ChargeRequest request) {
        UUID tenantId = CurrentTenant.require();
        Instant now = clock.instant();
        Optional<Charge> payable = transactions.inTransaction(() -> charges.findByReference(request.referenceId(),
                        request.method()).stream()
                .filter(c -> c.amountCents() == request.amountCents() && c.isPayableAt(now))
                .findFirst());
        if (payable.isPresent()) {
            return payable.get().toPaymentCharge();
        }

        Charge charge = Charge.start(tenantId, request.referenceId(), request.method(), request.amountCents(),
                request.description(), now);
        transactions.inTransaction(() -> {
            charges.create(charge);
            return null;
        });
        ProviderCharge created;
        try {
            created = provider.create(charge, request.payerPhone(), request.payerName());
        } catch (RuntimeException e) {
            transactions.inTransaction(() -> charges.updateStatus(charge.id(), ChargeStatus.PENDING,
                    ChargeStatus.FAILED, null, clock.instant()));
            LOG.log(System.Logger.Level.ERROR, "Could not create charge " + charge.id() + " at the provider", e);
            throw e instanceof PaymentUnavailableException unavailable ? unavailable
                    : new PaymentUnavailableException("Payment provider failed", e);
        }
        Charge withData = charge.withProviderData(created);
        transactions.inTransaction(() -> {
            charges.saveProviderData(withData);
            return null;
        });
        return withData.toPaymentCharge();
    }
}
