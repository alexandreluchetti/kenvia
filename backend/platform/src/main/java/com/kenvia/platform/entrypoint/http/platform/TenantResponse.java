package com.kenvia.platform.entrypoint.http.platform;

import com.kenvia.platform.core.domain.Tenant;
import com.kenvia.platform.core.domain.TenantStatus;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record TenantResponse(UUID id, String slug, String name, String verticalId, TenantStatus status,
                             Map<String, Object> verticalConfig, Instant createdAt) {

    public static TenantResponse from(Tenant tenant) {
        return new TenantResponse(tenant.id(), tenant.slug(), tenant.name(), tenant.verticalId(), tenant.status(),
                tenant.verticalConfig(), tenant.createdAt());
    }
}
