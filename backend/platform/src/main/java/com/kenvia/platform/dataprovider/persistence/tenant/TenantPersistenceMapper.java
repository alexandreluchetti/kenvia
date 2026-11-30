package com.kenvia.platform.dataprovider.persistence.tenant;

import com.kenvia.platform.core.domain.Tenant;

final class TenantPersistenceMapper {

    private TenantPersistenceMapper() {
    }

    static TenantJpaEntity toNewEntity(Tenant tenant) {
        return new TenantJpaEntity(tenant.id(), tenant.slug(), tenant.name(), tenant.verticalId(),
                tenant.status(), tenant.verticalConfig(), tenant.createdAt(), true);
    }

    static Tenant toDomain(TenantJpaEntity entity) {
        return new Tenant(entity.getId(), entity.getSlug(), entity.getName(), entity.getVerticalId(),
                entity.getStatus(), entity.getVerticalConfig(), entity.getCreatedAt());
    }
}
