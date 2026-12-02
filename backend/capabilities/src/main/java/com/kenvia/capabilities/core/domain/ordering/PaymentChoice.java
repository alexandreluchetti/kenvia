package com.kenvia.capabilities.core.domain.ordering;

import com.kenvia.capabilities.core.domain.catalog.PaymentMethod;
import com.kenvia.capabilities.core.exception.OrderingException;

import java.util.Objects;

/**
 * How the customer will pay.
 *
 * @param cash           for {@link PaymentMethod#PAY_ON_DELIVERY}: true = cash, false = card machine
 * @param changeForCents for cash: the bill the customer will pay with (change is needed); null = no change needed
 */
public record PaymentChoice(PaymentMethod method, boolean cash, Long changeForCents) {

    public PaymentChoice {
        Objects.requireNonNull(method, "method");
        if (method != PaymentMethod.PAY_ON_DELIVERY) {
            cash = false;
            changeForCents = null;
        }
        if (!cash) {
            changeForCents = null;
        }
        if (changeForCents != null && changeForCents <= 0) {
            throw new OrderingException("Valor para troco inválido.");
        }
    }
}
