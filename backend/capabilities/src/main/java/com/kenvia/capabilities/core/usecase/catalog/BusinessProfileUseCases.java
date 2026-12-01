package com.kenvia.capabilities.core.usecase.catalog;

import com.kenvia.capabilities.core.domain.catalog.BusinessProfile;
import com.kenvia.capabilities.core.domain.catalog.OpeningHours;
import com.kenvia.capabilities.core.domain.catalog.PaymentMethod;
import com.kenvia.capabilities.core.gateway.catalog.BusinessProfileGateway;
import com.kenvia.capabilities.core.gateway.catalog.CatalogTransactionGateway;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Reads and updates the establishment profile (name, address, timezone, payment methods, opening hours). */
public class BusinessProfileUseCases {

    public record UpdateCommand(String displayName, String phone, String address, ZoneId timezone,
                                Set<PaymentMethod> paymentMethods, List<OpeningHours> openingHours) {
    }

    private final BusinessProfileGateway profiles;
    private final CatalogTransactionGateway transactions;
    private final Clock clock;

    public BusinessProfileUseCases(BusinessProfileGateway profiles, CatalogTransactionGateway transactions,
                                   Clock clock) {
        this.profiles = profiles;
        this.transactions = transactions;
        this.clock = clock;
    }

    /** The current tenant's profile; an empty profile (default timezone) when not configured yet. */
    public BusinessProfile get() {
        UUID tenantId = CatalogTenant.require();
        return profiles.find(tenantId).orElseGet(() -> BusinessProfile.empty(tenantId));
    }

    public BusinessProfile update(UpdateCommand command) {
        UUID tenantId = CatalogTenant.require();
        BusinessProfile profile = new BusinessProfile(tenantId, command.displayName(), command.phone(),
                command.address(), command.timezone(), command.paymentMethods(), command.openingHours(),
                clock.instant());
        return transactions.inTransaction(() -> profiles.save(profile));
    }

    /** Today's date in the establishment's timezone. */
    public LocalDate today() {
        return get().today(clock.instant());
    }
}
