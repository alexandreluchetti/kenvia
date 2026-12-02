package com.kenvia.capabilities.core.usecase.ordering;

import com.kenvia.api.tenant.TenantContextHolder;
import com.kenvia.capabilities.core.exception.CatalogForbiddenException;

import java.util.UUID;

final class OrderingTenant {

    private OrderingTenant() {
    }

    static UUID require() {
        return TenantContextHolder.currentTenantId()
                .orElseThrow(() -> new CatalogForbiddenException("Operação disponível apenas dentro de um estabelecimento."));
    }
}
