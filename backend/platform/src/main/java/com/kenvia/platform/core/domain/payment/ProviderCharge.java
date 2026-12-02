package com.kenvia.platform.core.domain.payment;

import java.time.Instant;

/**
 * What the provider returned when the charge was created.
 *
 * @param providerPaymentId provider's payment id (Pix), or null when it only exists once the customer pays (link)
 */
public record ProviderCharge(String providerPaymentId, String pixCopyPaste, String pixQrCodeBase64,
                             String checkoutUrl, Instant expiresAt) {
}
