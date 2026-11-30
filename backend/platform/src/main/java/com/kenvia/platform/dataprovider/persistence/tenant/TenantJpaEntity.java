package com.kenvia.platform.dataprovider.persistence.tenant;

import com.kenvia.platform.core.domain.TenantStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.domain.Persistable;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "tenants")
public class TenantJpaEntity implements Persistable<UUID> {

    @Id
    private UUID id;

    @Column(nullable = false, unique = true)
    private String slug;

    @Column(nullable = false)
    private String name;

    @Column(name = "vertical_id", nullable = false)
    private String verticalId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TenantStatus status;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "vertical_config", nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> verticalConfig = new HashMap<>();

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Transient
    private boolean isNew;

    protected TenantJpaEntity() {
    }

    TenantJpaEntity(UUID id, String slug, String name, String verticalId, TenantStatus status,
                    Map<String, Object> verticalConfig, Instant createdAt, boolean isNew) {
        this.id = id;
        this.slug = slug;
        this.name = name;
        this.verticalId = verticalId;
        this.status = status;
        this.verticalConfig = new HashMap<>(verticalConfig);
        this.createdAt = createdAt;
        this.isNew = isNew;
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        this.isNew = false;
    }

    @Override
    public UUID getId() {
        return id;
    }

    @Override
    public boolean isNew() {
        return isNew;
    }

    public String getSlug() {
        return slug;
    }

    public String getName() {
        return name;
    }

    public String getVerticalId() {
        return verticalId;
    }

    public TenantStatus getStatus() {
        return status;
    }

    public Map<String, Object> getVerticalConfig() {
        return verticalConfig;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
