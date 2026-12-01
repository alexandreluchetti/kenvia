package com.kenvia.capabilities.core.domain.catalog;

import com.kenvia.capabilities.core.exception.CatalogValidationException;

import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** The menu (catalog) of one day. Saving a menu for a date replaces the previous one of that date. */
public record Menu(UUID id, UUID tenantId, LocalDate date, List<MenuItem> items, String notes, MenuSource source,
                   Instant updatedAt) {

    public Menu {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(updatedAt, "updatedAt");
        items = validItems(date, items);
        notes = notes == null || notes.isBlank() ? null : notes.strip();
    }

    static List<MenuItem> validItems(LocalDate date, List<MenuItem> items) {
        if (date == null) {
            throw new CatalogValidationException("A data do cardápio é obrigatória.");
        }
        if (items == null || items.isEmpty()) {
            throw new CatalogValidationException("O cardápio precisa de pelo menos um item.");
        }
        Set<String> names = new HashSet<>();
        for (MenuItem item : items) {
            if (!names.add(item.name().toLowerCase(Locale.ROOT))) {
                throw new CatalogValidationException("O item \"" + item.name() + "\" aparece duas vezes.");
            }
        }
        return List.copyOf(items);
    }
}
