package com.kenvia.platform.core.usecase;

import com.kenvia.api.tenant.TenantContextHolder;
import com.kenvia.platform.core.exception.ForbiddenOperationException;

import java.util.UUID;

final class CurrentTenant {

    private CurrentTenant() {
    }

    static UUID require() {
        return TenantContextHolder.currentTenantId()
                .orElseThrow(() -> new ForbiddenOperationException("Operação disponível apenas para usuários de um estabelecimento."));
    }
}
