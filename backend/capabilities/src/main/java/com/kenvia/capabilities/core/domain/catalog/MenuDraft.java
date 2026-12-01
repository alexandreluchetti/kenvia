package com.kenvia.capabilities.core.domain.catalog;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * A menu interpreted from a free-text message, waiting for the administrator's explicit confirmation.
 * At most one per tenant; it expires so that an old "ok" never publishes a stale menu.
 */
public record MenuDraft(UUID tenantId, LocalDate date, List<MenuItem> items, String notes, String requestedBy,
                        Instant createdAt, Instant expiresAt) {

    public MenuDraft {
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(expiresAt, "expiresAt");
        items = Menu.validItems(date, items);
        notes = notes == null || notes.isBlank() ? null : notes.strip();
    }

    public boolean isExpired(Instant now) {
        return !now.isBefore(expiresAt);
    }
}
