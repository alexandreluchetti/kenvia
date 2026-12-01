package com.kenvia.capabilities.core.domain.catalog;

import com.kenvia.capabilities.core.exception.CatalogValidationException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Data of the establishment used by the attendant: how to call it, where it is, when it is open and how it gets paid.
 */
public record BusinessProfile(UUID tenantId, String displayName, String phone, String address, ZoneId timezone,
                              Set<PaymentMethod> paymentMethods, List<OpeningHours> openingHours, Instant updatedAt) {

    public static final ZoneId DEFAULT_TIMEZONE = ZoneId.of("America/Sao_Paulo");

    public BusinessProfile {
        Objects.requireNonNull(tenantId, "tenantId");
        timezone = timezone == null ? DEFAULT_TIMEZONE : timezone;
        displayName = displayName == null ? null : displayName.strip();
        paymentMethods = paymentMethods == null || paymentMethods.isEmpty()
                ? Set.of() : Set.copyOf(EnumSet.copyOf(paymentMethods));
        openingHours = openingHours == null ? List.of() : openingHours.stream()
                .sorted(Comparator.comparing(OpeningHours::day).thenComparing(OpeningHours::opensAt))
                .toList();
        validateNoOverlap(openingHours);
    }

    /** Profile of a tenant that has not configured anything yet. */
    public static BusinessProfile empty(UUID tenantId) {
        return new BusinessProfile(tenantId, null, null, null, DEFAULT_TIMEZONE, Set.of(), List.of(), null);
    }

    public LocalDate today(Instant now) {
        return now.atZone(timezone).toLocalDate();
    }

    public boolean isOpenAt(Instant instant) {
        ZonedDateTime local = instant.atZone(timezone);
        return openingHours.stream().anyMatch(h -> h.contains(local.getDayOfWeek(), local.toLocalTime()));
    }

    private static void validateNoOverlap(List<OpeningHours> sorted) {
        for (int i = 1; i < sorted.size(); i++) {
            OpeningHours previous = sorted.get(i - 1);
            OpeningHours current = sorted.get(i);
            if (previous.day() == current.day() && current.opensAt().isBefore(previous.closesAt())) {
                throw new CatalogValidationException("Horários sobrepostos em " + current.day() + ".");
            }
        }
    }
}
