package com.kenvia.capabilities.core.domain.catalog;

import com.kenvia.capabilities.core.exception.CatalogValidationException;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Money is always handled as integer cents; formatting follows pt-BR ("R$ 18,50"). */
public final class Money {

    private Money() {
    }

    public static String format(long cents) {
        long abs = Math.abs(cents);
        String formatted = String.format("R$ %d,%02d", abs / 100, abs % 100);
        return cents < 0 ? "-" + formatted : formatted;
    }

    /** Converts a decimal amount in reais (e.g. 18.5) to cents, rejecting more than 2 decimal places. */
    public static long cents(BigDecimal reais) {
        if (reais == null || reais.signum() < 0) {
            throw new CatalogValidationException("Valor inválido: " + reais);
        }
        try {
            return reais.setScale(2, RoundingMode.UNNECESSARY).movePointRight(2).longValueExact();
        } catch (ArithmeticException e) {
            throw new CatalogValidationException("Valor com mais de 2 casas decimais: " + reais);
        }
    }
}
