package com.kenvia.capabilities.core.domain.catalog;

import com.kenvia.capabilities.core.exception.CatalogValidationException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CatalogDomainTest {

    @Test
    void moneyIsFormattedInBrazilianReais() {
        assertThat(Money.format(1800)).isEqualTo("R$ 18,00");
        assertThat(Money.format(1850)).isEqualTo("R$ 18,50");
        assertThat(Money.format(5)).isEqualTo("R$ 0,05");
        assertThat(Money.cents(new BigDecimal("18.5"))).isEqualTo(1850);
        assertThatThrownBy(() -> Money.cents(new BigDecimal("18.555"))).isInstanceOf(CatalogValidationException.class);
    }

    @Test
    void neighborhoodLookupIgnoresAccentsCaseAndSpacing() {
        DeliveryFee fee = new DeliveryFee("  Jardim  São Paulo ", 500);

        assertThat(fee.neighborhood()).isEqualTo("Jardim São Paulo");
        assertThat(fee.key()).isEqualTo(DeliveryFee.keyOf("jardim sao paulo")).isEqualTo(DeliveryFee.keyOf("JARDIM SÃO-PAULO"));
    }

    @Test
    void openingHoursUseTheBusinessTimezone() {
        BusinessProfile profile = new BusinessProfile(UUID.randomUUID(), "Marmitaria", null, null, null,
                Set.of(PaymentMethod.PIX), List.of(new OpeningHours(DayOfWeek.TUESDAY, LocalTime.of(10, 30),
                LocalTime.of(14, 30))), null);

        // 2026-12-01 is a Tuesday; 13:00Z = 10:00 in São Paulo (closed), 14:00Z = 11:00 (open)
        assertThat(profile.isOpenAt(Instant.parse("2026-12-01T13:00:00Z"))).isFalse();
        assertThat(profile.isOpenAt(Instant.parse("2026-12-01T14:00:00Z"))).isTrue();
        assertThat(profile.today(Instant.parse("2026-12-02T02:00:00Z"))).hasToString("2026-12-01");
    }

    @Test
    void overlappingHoursAreRejected() {
        assertThatThrownBy(() -> new BusinessProfile(UUID.randomUUID(), null, null, null, null, Set.of(), List.of(
                new OpeningHours(DayOfWeek.MONDAY, LocalTime.of(10, 0), LocalTime.of(14, 0)),
                new OpeningHours(DayOfWeek.MONDAY, LocalTime.of(13, 0), LocalTime.of(15, 0))), null))
                .isInstanceOf(CatalogValidationException.class);
    }
}
