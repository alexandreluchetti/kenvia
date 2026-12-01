package com.kenvia.capabilities.core.domain.catalog;

import com.kenvia.capabilities.core.exception.CatalogValidationException;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * A dish/product of a menu with its sellable options (e.g. "Frango assado" with sizes P/M/G).
 * Prices live only on options, in cents.
 */
public record MenuItem(UUID id, String name, String description, List<Option> options) {

    /** @param label e.g. "P", "Média", "Único"; @param priceCents price of this option */
    public record Option(String label, long priceCents) {

        public Option {
            if (label == null || label.isBlank()) {
                throw new CatalogValidationException("Toda opção precisa de um nome (ex.: P, M, G).");
            }
            if (priceCents <= 0) {
                throw new CatalogValidationException("O preço de \"" + label.strip() + "\" deve ser maior que zero.");
            }
            label = label.strip();
        }
    }

    public MenuItem {
        if (id == null) {
            id = UUID.randomUUID();
        }
        if (name == null || name.isBlank()) {
            throw new CatalogValidationException("Todo item do cardápio precisa de um nome.");
        }
        name = name.strip();
        description = description == null || description.isBlank() ? null : description.strip();
        if (options == null || options.isEmpty()) {
            throw new CatalogValidationException("O item \"" + name + "\" precisa de pelo menos um preço.");
        }
        Set<String> labels = new HashSet<>();
        for (Option option : options) {
            if (!labels.add(option.label().toLowerCase(Locale.ROOT))) {
                throw new CatalogValidationException("O item \"" + name + "\" repete a opção " + option.label() + ".");
            }
        }
        options = List.copyOf(options);
    }
}
