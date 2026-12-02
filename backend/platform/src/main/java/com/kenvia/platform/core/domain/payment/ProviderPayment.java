package com.kenvia.platform.core.domain.payment;

import com.kenvia.api.payment.ChargeStatus;

/**
 * A payment as read from the provider's own API (the source of truth; webhook bodies are only a hint).
 *
 * @param externalReference our charge id, as sent when the charge was created (may be null for foreign payments)
 */
public record ProviderPayment(String providerPaymentId, String externalReference, ChargeStatus status,
                              long amountCents) {
}
