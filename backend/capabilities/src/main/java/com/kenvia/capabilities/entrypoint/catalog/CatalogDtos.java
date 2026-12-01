package com.kenvia.capabilities.entrypoint.catalog;

import com.kenvia.capabilities.core.domain.catalog.BusinessProfile;
import com.kenvia.capabilities.core.domain.catalog.DeliveryFee;
import com.kenvia.capabilities.core.domain.catalog.Menu;
import com.kenvia.capabilities.core.domain.catalog.MenuItem;
import com.kenvia.capabilities.core.domain.catalog.MenuSource;
import com.kenvia.capabilities.core.domain.catalog.OpeningHours;
import com.kenvia.capabilities.core.domain.catalog.PaymentMethod;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Panel API payloads. Money is always integer cents. */
public final class CatalogDtos {

    private CatalogDtos() {
    }

    public record OpeningHoursDto(@NotNull DayOfWeek day, @NotNull LocalTime opensAt, @NotNull LocalTime closesAt) {

        OpeningHours toDomain() {
            return new OpeningHours(day, opensAt, closesAt);
        }

        static OpeningHoursDto from(OpeningHours h) {
            return new OpeningHoursDto(h.day(), h.opensAt(), h.closesAt());
        }
    }

    public record ProfileDto(String displayName, String phone, String address, String timezone,
                             Set<PaymentMethod> paymentMethods, List<@Valid OpeningHoursDto> openingHours,
                             Instant updatedAt) {

        static ProfileDto from(BusinessProfile p) {
            return new ProfileDto(p.displayName(), p.phone(), p.address(), p.timezone().getId(), p.paymentMethods(),
                    p.openingHours().stream().map(OpeningHoursDto::from).toList(), p.updatedAt());
        }
    }

    public record DeliveryFeeDto(@NotBlank String neighborhood, @PositiveOrZero long feeCents) {

        DeliveryFee toDomain() {
            return new DeliveryFee(neighborhood, feeCents);
        }

        static DeliveryFeeDto from(DeliveryFee fee) {
            return new DeliveryFeeDto(fee.neighborhood(), fee.feeCents());
        }
    }

    public record OptionDto(@NotBlank String label, @Positive long priceCents) {
    }

    public record ItemDto(UUID id, @NotBlank String name, String description,
                          @NotEmpty List<@Valid OptionDto> options) {

        MenuItem toDomain() {
            return new MenuItem(id, name, description,
                    options.stream().map(o -> new MenuItem.Option(o.label(), o.priceCents())).toList());
        }

        static ItemDto from(MenuItem item) {
            return new ItemDto(item.id(), item.name(), item.description(),
                    item.options().stream().map(o -> new OptionDto(o.label(), o.priceCents())).toList());
        }
    }

    public record MenuRequest(@NotEmpty List<@Valid ItemDto> items, String notes) {
    }

    public record MenuDto(UUID id, LocalDate date, List<ItemDto> items, String notes, MenuSource source,
                          Instant updatedAt) {

        static MenuDto from(Menu menu) {
            return new MenuDto(menu.id(), menu.date(), menu.items().stream().map(ItemDto::from).toList(),
                    menu.notes(), menu.source(), menu.updatedAt());
        }
    }
}
