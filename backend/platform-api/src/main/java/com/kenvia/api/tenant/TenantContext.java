package com.kenvia.api.tenant;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Read-only view of the tenant handed to verticals (e.g. to build the system prompt).
 *
 * @param tenantId       tenant identifier
 * @param tenantName     display name of the business
 * @param verticalId     id of the vertical the tenant uses (e.g. "restaurant")
 * @param verticalConfig vertical specific configuration (persisted as JSONB)
 */
public record TenantContext(UUID tenantId, String tenantName, String verticalId, Map<String, Object> verticalConfig) {

    public TenantContext {
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(verticalId, "verticalId");
        verticalConfig = verticalConfig == null ? Map.of() : Map.copyOf(verticalConfig);
    }
}
