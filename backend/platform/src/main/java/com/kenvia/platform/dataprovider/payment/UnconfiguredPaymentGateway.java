package com.kenvia.platform.dataprovider.payment;

import com.kenvia.api.payment.PaymentUnavailableException;
import com.kenvia.platform.core.domain.payment.Charge;
import com.kenvia.platform.core.domain.payment.ProviderCharge;
import com.kenvia.platform.core.domain.payment.ProviderPayment;
import com.kenvia.platform.core.gateway.PaymentProviderGateway;

import java.util.Optional;

/**
 * Used when no payment provider credentials are configured (e.g. local dev without Mercado Pago): online payments
 * are unavailable and the attendant falls back to "the restaurant will send the payment details".
 */
public class UnconfiguredPaymentGateway implements PaymentProviderGateway {

    @Override
    public ProviderCharge create(Charge charge, String payerPhone, String payerName) {
        throw new PaymentUnavailableException("No payment provider configured (MERCADOPAGO_ACCESS_TOKEN)");
    }

    @Override
    public Optional<ProviderPayment> findPayment(String providerPaymentId) {
        return Optional.empty();
    }
}
