package com.kenvia.platform.core.usecase;

import com.kenvia.api.tenant.TenantContextHolder;
import com.kenvia.platform.core.domain.Tenant;
import com.kenvia.platform.core.gateway.TenantGateway;

import java.util.List;

/** Platform admin operation: lists every tenant. */
public class ListTenantsUseCase {

    private final TenantGateway tenantGateway;

    public ListTenantsUseCase(TenantGateway tenantGateway) {
        this.tenantGateway = tenantGateway;
    }

    public List<Tenant> execute() {
        return TenantContextHolder.callAsSystem(tenantGateway::findAll);
    }
}
