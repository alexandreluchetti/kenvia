package com.kenvia.archfixture.compliant.core;

import com.kenvia.api.tenant.TenantContextHolder;

import java.util.UUID;

/** FIXTURE: compliant core class (JDK + platform-api only). Used only by ArchitectureRulesSelfTest. */
public class PureUseCase {

    public UUID currentTenant() {
        return TenantContextHolder.currentTenantId().orElseThrow();
    }
}
