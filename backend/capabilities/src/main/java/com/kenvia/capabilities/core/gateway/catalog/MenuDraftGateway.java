package com.kenvia.capabilities.core.gateway.catalog;

import com.kenvia.capabilities.core.domain.catalog.MenuDraft;

import java.util.Optional;
import java.util.UUID;

public interface MenuDraftGateway {

    Optional<MenuDraft> findDraft(UUID tenantId);

    /** Replaces any previous draft of the tenant. */
    void saveDraft(MenuDraft draft);

    boolean deleteDraft(UUID tenantId);
}
