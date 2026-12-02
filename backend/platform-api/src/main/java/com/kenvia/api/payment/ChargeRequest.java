package com.kenvia.api.payment;

import java.util.Objects;
import java.util.UUID;

/**
 * What to charge. The amount always comes from code (e.g. the order total), never from the LLM.
 *
 * @param referenceId what is being paid, e.g. the order id; events about the charge carry it back
 * @param description shown to the payer, e.g. "Pedido nº 12 — Marmitaria da Ana"
 * @param payerPhone  customer's phone (identifies the payer at the provider)
 */
public record ChargeRequest(UUID referenceId, ChargeMethod method, long amountCents, String description,
                            String payerPhone, String payerName) {

    public ChargeRequest {
        Objects.requireNonNull(referenceId, "referenceId");
        Objects.requireNonNull(method, "method");
        Objects.requireNonNull(description, "description");
        if (amountCents <= 0) {
            throw new IllegalArgumentException("amountCents must be positive");
        }
    }
}
