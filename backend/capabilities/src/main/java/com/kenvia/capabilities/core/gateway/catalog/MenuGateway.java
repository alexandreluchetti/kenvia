package com.kenvia.capabilities.core.gateway.catalog;

import com.kenvia.capabilities.core.domain.catalog.Menu;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

public interface MenuGateway {

    Optional<Menu> findByDate(UUID tenantId, LocalDate date);

    /** Inserts the menu or replaces the menu of the same date. */
    Menu save(Menu menu);
}
