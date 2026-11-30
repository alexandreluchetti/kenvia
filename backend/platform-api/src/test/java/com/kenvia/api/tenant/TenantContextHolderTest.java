package com.kenvia.api.tenant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class TenantContextHolderTest {

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    void noScopeByDefault() {
        assertThat(TenantContextHolder.currentScope()).isEmpty();
        assertThat(TenantContextHolder.currentTenantId()).isEmpty();
        assertThat(TenantContextHolder.isSystemScope()).isFalse();
    }

    @Test
    void nestedScopesAreRestored() {
        UUID tenantA = UUID.randomUUID();
        TenantContextHolder.setTenant(tenantA);

        boolean insideSystem = TenantContextHolder.callAsSystem(TenantContextHolder::isSystemScope);

        assertThat(insideSystem).isTrue();
        assertThat(TenantContextHolder.currentTenantId()).contains(tenantA);
    }

    @Test
    void scopeIsRemovedWhenThereWasNoPreviousScope() {
        UUID tenant = UUID.randomUUID();

        UUID seen = TenantContextHolder.callInTenant(tenant, () -> TenantContextHolder.currentTenantId().orElseThrow());

        assertThat(seen).isEqualTo(tenant);
        assertThat(TenantContextHolder.currentScope()).isEmpty();
    }
}
