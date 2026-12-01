package com.kenvia.capabilities.core.usecase.catalog;

import com.kenvia.api.tenant.TenantContextHolder;
import com.kenvia.capabilities.core.exception.CatalogForbiddenException;

import java.util.UUID;

final class CatalogTenant {

    private CatalogTenant() {
    }

    static UUID require() {
        return TenantContextHolder.currentTenantId()
                .orElseThrow(() -> new CatalogForbiddenException("Operação disponível apenas para usuários de um estabelecimento."));
    }
}
