package com.kenvia.api.payment;

import java.time.Instant;
import java.util.UUID;

/**
 * A charge created at the payment provider.
 *
 * @param pixCopyPaste    Pix "copia e cola" code (PIX only)
 * @param pixQrCodeBase64 PNG of the Pix QR code, base64 (PIX only)
 * @param checkoutUrl     payment page (CARD_LINK; for PIX, the provider's page with the QR code, when available)
 * @param expiresAt       after this the customer can no longer pay it (null = provider default)
 */
public record PaymentCharge(UUID id, UUID referenceId, ChargeMethod method, ChargeStatus status, long amountCents,
                            String pixCopyPaste, String pixQrCodeBase64, String checkoutUrl, Instant expiresAt) {
}
