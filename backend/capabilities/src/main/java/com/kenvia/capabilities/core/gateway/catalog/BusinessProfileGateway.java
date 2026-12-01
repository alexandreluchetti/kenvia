package com.kenvia.capabilities.core.gateway.catalog;

import com.kenvia.capabilities.core.domain.catalog.BusinessProfile;

import java.util.Optional;
import java.util.UUID;

public interface BusinessProfileGateway {

    Optional<BusinessProfile> find(UUID tenantId);

    /** Inserts or replaces the profile, including its opening hours. */
    BusinessProfile save(BusinessProfile profile);
}
