package com.kenvia.platform.core.domain;

import com.kenvia.platform.core.exception.ValidationException;

import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * A person who logs into the panel. Platform admins have no tenant; every other role belongs to one tenant.
 * E-mail is unique across the whole platform, so login does not need the tenant.
 */
public record User(
        UUID id,
        UUID tenantId,
        String email,
        String passwordHash,
        String name,
        Role role,
        boolean active,
        Instant createdAt) {

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    public User {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(passwordHash, "passwordHash");
        Objects.requireNonNull(createdAt, "createdAt");
        email = normalizeEmail(email);
        if (name == null || name.isBlank()) {
            throw new ValidationException("O nome do usuário é obrigatório.");
        }
        name = name.strip();
        if (role.isTenantScoped() && tenantId == null) {
            throw new ValidationException("Usuários de estabelecimento precisam de um tenant.");
        }
        if (!role.isTenantScoped() && tenantId != null) {
            throw new ValidationException("Administradores da plataforma não pertencem a um tenant.");
        }
    }

    public static User create(UUID tenantId, String email, String passwordHash, String name, Role role, Instant now) {
        return new User(UUID.randomUUID(), tenantId, email, passwordHash, name, role, true, now);
    }

    public static String normalizeEmail(String email) {
        if (email == null || !EMAIL.matcher(email.strip()).matches()) {
            throw new ValidationException("E-mail inválido.");
        }
        return email.strip().toLowerCase(Locale.ROOT);
    }
}
