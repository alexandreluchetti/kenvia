package com.kenvia.capabilities.entrypoint.catalog;

import com.kenvia.capabilities.core.domain.catalog.MenuSource;
import com.kenvia.capabilities.core.exception.CatalogNotFoundException;
import com.kenvia.capabilities.core.exception.CatalogValidationException;
import com.kenvia.capabilities.core.usecase.catalog.BusinessProfileUseCases;
import com.kenvia.capabilities.core.usecase.catalog.DeliveryFeeUseCases;
import com.kenvia.capabilities.core.usecase.catalog.MenuUseCases;
import com.kenvia.capabilities.entrypoint.catalog.CatalogDtos.DeliveryFeeDto;
import com.kenvia.capabilities.entrypoint.catalog.CatalogDtos.ItemDto;
import com.kenvia.capabilities.entrypoint.catalog.CatalogDtos.MenuDto;
import com.kenvia.capabilities.entrypoint.catalog.CatalogDtos.MenuRequest;
import com.kenvia.capabilities.entrypoint.catalog.CatalogDtos.OpeningHoursDto;
import com.kenvia.capabilities.entrypoint.catalog.CatalogDtos.ProfileDto;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/**
 * Establishment registration and menu of the day (panel). Everything is scoped to the caller's tenant.
 * Owners edit; attendants can read.
 */
@RestController
@RequestMapping("/api/catalog")
public class CatalogController {

    private static final String READ = "hasAnyRole('TENANT_OWNER','TENANT_ATTENDANT')";
    private static final String WRITE = "hasRole('TENANT_OWNER')";

    private final BusinessProfileUseCases profiles;
    private final DeliveryFeeUseCases fees;
    private final MenuUseCases menus;

    public CatalogController(BusinessProfileUseCases profiles, DeliveryFeeUseCases fees, MenuUseCases menus) {
        this.profiles = profiles;
        this.fees = fees;
        this.menus = menus;
    }

    @GetMapping("/profile")
    @PreAuthorize(READ)
    public ProfileDto profile() {
        return ProfileDto.from(profiles.get());
    }

    @PutMapping("/profile")
    @PreAuthorize(WRITE)
    public ProfileDto updateProfile(@Valid @RequestBody ProfileDto request) {
        return ProfileDto.from(profiles.update(new BusinessProfileUseCases.UpdateCommand(
                request.displayName(), request.phone(), request.address(), zone(request.timezone()),
                request.paymentMethods(),
                request.openingHours() == null ? List.of()
                        : request.openingHours().stream().map(OpeningHoursDto::toDomain).toList())));
    }

    @GetMapping("/delivery-fees")
    @PreAuthorize(READ)
    public List<DeliveryFeeDto> deliveryFees() {
        return fees.list().stream().map(DeliveryFeeDto::from).toList();
    }

    @PutMapping("/delivery-fees")
    @PreAuthorize(WRITE)
    public List<DeliveryFeeDto> replaceDeliveryFees(@Valid @RequestBody List<@Valid DeliveryFeeDto> request) {
        return fees.replaceAll(request.stream().map(DeliveryFeeDto::toDomain).toList()).stream()
                .map(DeliveryFeeDto::from).toList();
    }

    @GetMapping("/menus/{date}")
    @PreAuthorize(READ)
    public MenuDto menu(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return menus.get(date).map(MenuDto::from)
                .orElseThrow(() -> new CatalogNotFoundException("Não há cardápio cadastrado em " + date + "."));
    }

    @PutMapping("/menus/{date}")
    @PreAuthorize(WRITE)
    public MenuDto saveMenu(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                            @Valid @RequestBody MenuRequest request) {
        return MenuDto.from(menus.save(date, request.items().stream().map(ItemDto::toDomain).toList(),
                request.notes(), MenuSource.PANEL));
    }

    @PostMapping("/menus/{date}/copy-from/{sourceDate}")
    @PreAuthorize(WRITE)
    public MenuDto copyMenu(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                            @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate sourceDate) {
        return MenuDto.from(menus.copy(sourceDate, date));
    }

    private static ZoneId zone(String timezone) {
        if (timezone == null || timezone.isBlank()) {
            return null;
        }
        try {
            return ZoneId.of(timezone);
        } catch (DateTimeException e) {
            throw new CatalogValidationException("Fuso horário inválido: " + timezone);
        }
    }
}
