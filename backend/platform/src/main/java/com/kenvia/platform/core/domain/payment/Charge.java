package com.kenvia.platform.core.domain.payment;

import com.kenvia.api.payment.ChargeMethod;
import com.kenvia.api.payment.ChargeStatus;
import com.kenvia.api.payment.PaymentCharge;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * A charge to a customer at the payment provider. Its id goes to the provider as the external reference, so every
 * provider notification is matched back to it (and to its tenant) without trusting the notification itself.
 *
 * @param providerPaymentId provider's id of the (latest) payment attempt; null until the provider reports one
 */
public record Charge(UUID id, UUID tenantId, UUID referenceId, ChargeMethod method, ChargeStatus status,
                     long amountCents, String description, String providerPaymentId, String pixCopyPaste,
                     String pixQrCodeBase64, String checkoutUrl, Instant expiresAt, Instant createdAt) {

    public Charge {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(referenceId, "referenceId");
        Objects.requireNonNull(method, "method");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(description, "description");
        Objects.requireNonNull(createdAt, "createdAt");
        if (amountCents <= 0) {
            throw new IllegalArgumentException("amountCents must be positive");
        }
    }

    public static Charge start(UUID tenantId, UUID referenceId, ChargeMethod method, long amountCents,
                               String description, Instant now) {
        return new Charge(UUID.randomUUID(), tenantId, referenceId, method, ChargeStatus.PENDING, amountCents,
                description, null, null, null, null, null, now);
    }

    /** Still pending and not expired: the customer can pay it, so it is reused instead of charging again. */
    public boolean isPayableAt(Instant now) {
        return status == ChargeStatus.PENDING && (expiresAt == null || now.isBefore(expiresAt))
                && (pixCopyPaste != null || checkoutUrl != null);
    }

    /**
     * Provider statuses may arrive late or out of order: PENDING -> anything; FAILED -> PAID (a card retried on the
     * same link) or REFUNDED; PAID -> REFUNDED; REFUNDED is final.
     */
    public boolean canMoveTo(ChargeStatus target) {
        return switch (status) {
            case PENDING -> target != ChargeStatus.PENDING;
            case FAILED -> target == ChargeStatus.PAID || target == ChargeStatus.REFUNDED;
            case PAID -> target == ChargeStatus.REFUNDED;
            case REFUNDED -> false;
        };
    }

    public Charge withProviderData(ProviderCharge created) {
        return new Charge(id, tenantId, referenceId, method, status, amountCents, description,
                created.providerPaymentId(), created.pixCopyPaste(), created.pixQrCodeBase64(), created.checkoutUrl(),
                created.expiresAt(), createdAt);
    }

    public PaymentCharge toPaymentCharge() {
        return new PaymentCharge(id, referenceId, method, status, amountCents, pixCopyPaste, pixQrCodeBase64,
                checkoutUrl, expiresAt);
    }
}
