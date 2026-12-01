package com.kenvia.capabilities.core.domain.catalog;

import com.kenvia.capabilities.core.exception.CatalogValidationException;

import java.text.Normalizer;
import java.util.Locale;

/**
 * Delivery fee charged for a neighborhood. Lookups use {@link #keyOf(String)} so that "Jardim São Paulo",
 * "jardim sao paulo" and " JARDIM  SÃO PAULO " are the same neighborhood.
 */
public record DeliveryFee(String neighborhood, long feeCents) {

    public DeliveryFee {
        if (neighborhood == null || neighborhood.isBlank()) {
            throw new CatalogValidationException("O bairro é obrigatório.");
        }
        if (feeCents < 0) {
            throw new CatalogValidationException("A taxa de entrega não pode ser negativa (" + neighborhood + ").");
        }
        neighborhood = neighborhood.strip().replaceAll("\\s+", " ");
    }

    public String key() {
        return keyOf(neighborhood);
    }

    public static String keyOf(String neighborhood) {
        String noAccents = Normalizer.normalize(neighborhood, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return noAccents.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").strip();
    }
}
