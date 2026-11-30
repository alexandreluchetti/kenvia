package com.kenvia.platform.core.domain;

import com.kenvia.platform.core.exception.ValidationException;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * A business that subscribes to the platform. Differentiated only by data: name, vertical and config.
 */
public record Tenant(
        UUID id,
        String slug,
        String name,
        String verticalId,
        TenantStatus status,
        Map<String, Object> verticalConfig,
        Instant createdAt) {

    private static final Pattern SLUG = Pattern.compile("^[a-z0-9](?:[a-z0-9-]{1,61}[a-z0-9])$");

    public Tenant {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(createdAt, "createdAt");
        if (slug == null || !SLUG.matcher(slug).matches()) {
            throw new ValidationException("Slug inválido: use de 3 a 63 caracteres minúsculos, números ou hífen.");
        }
        if (name == null || name.isBlank()) {
            throw new ValidationException("O nome do estabelecimento é obrigatório.");
        }
        if (verticalId == null || verticalId.isBlank()) {
            throw new ValidationException("A vertical é obrigatória.");
        }
        name = name.strip();
        verticalConfig = verticalConfig == null ? Map.of() : Map.copyOf(verticalConfig);
    }

    public static Tenant create(String slug, String name, String verticalId, Instant now) {
        return new Tenant(UUID.randomUUID(), slug, name, verticalId, TenantStatus.ACTIVE, Map.of(), now);
    }

    public boolean isActive() {
        return status == TenantStatus.ACTIVE;
    }
}
