package com.kenvia.api.payment;

/**
 * Lets verticals and capabilities charge customers without knowing the payment provider (implemented by the
 * platform, ADR 0008). Must be called inside the tenant scope. When the provider confirms or fails the payment, the
 * platform publishes a {@link com.kenvia.api.event.PaymentStatusChanged} event to the tenant's vertical.
 */
public interface PaymentPort {

    /**
     * Creates the charge at the provider, or returns the one still payable for the same reference, method and amount
     * (idempotent: a repeated call never charges twice).
     *
     * @throws PaymentUnavailableException when no provider is configured or the provider refused/failed
     */
    PaymentCharge charge(ChargeRequest request);
}
