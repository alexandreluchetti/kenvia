package com.kenvia.platform.core.gateway;

import com.kenvia.platform.core.domain.payment.Charge;
import com.kenvia.platform.core.domain.payment.ProviderCharge;
import com.kenvia.platform.core.domain.payment.ProviderPayment;

import java.util.Optional;

/** Payment provider (Mercado Pago in Phase 4). Implementations live in {@code dataprovider.payment}. */
public interface PaymentProviderGateway {

    /**
     * Creates the charge at the provider (Pix with QR code, or a card checkout link), with {@code charge.id()} as
     * external reference and idempotency key.
     *
     * @throws com.kenvia.api.payment.PaymentUnavailableException when not configured or the provider fails
     */
    ProviderCharge create(Charge charge, String payerPhone, String payerName);

    /** Reads a payment by the provider's id; empty when it does not exist (or no provider is configured). */
    Optional<ProviderPayment> findPayment(String providerPaymentId);
}
