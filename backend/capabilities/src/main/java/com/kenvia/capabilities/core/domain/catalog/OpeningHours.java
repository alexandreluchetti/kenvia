package com.kenvia.capabilities.core.domain.catalog;

import com.kenvia.capabilities.core.exception.CatalogValidationException;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.Objects;

/** One opening window on a day of the week (e.g. MONDAY 10:30-14:30). A day may have several windows. */
public record OpeningHours(DayOfWeek day, LocalTime opensAt, LocalTime closesAt) {

    public OpeningHours {
        Objects.requireNonNull(day, "day");
        if (opensAt == null || closesAt == null || !opensAt.isBefore(closesAt)) {
            throw new CatalogValidationException("Horário inválido em " + day + ": a abertura deve ser antes do fechamento.");
        }
    }

    public boolean contains(DayOfWeek dayOfWeek, LocalTime time) {
        return day == dayOfWeek && !time.isBefore(opensAt) && time.isBefore(closesAt);
    }
}
