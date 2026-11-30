package com.kenvia.platform.core.gateway;

import com.kenvia.platform.core.domain.Tenant;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TenantGateway {

    Tenant create(Tenant tenant);

    Optional<Tenant> findById(UUID id);

    boolean existsBySlug(String slug);

    List<Tenant> findAll();
}
