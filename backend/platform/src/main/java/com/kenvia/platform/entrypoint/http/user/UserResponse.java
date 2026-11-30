package com.kenvia.platform.entrypoint.http.user;

import com.kenvia.platform.core.domain.Role;
import com.kenvia.platform.core.domain.User;

import java.time.Instant;
import java.util.UUID;

public record UserResponse(UUID id, UUID tenantId, String email, String name, Role role, boolean active,
                           Instant createdAt) {

    public static UserResponse from(User user) {
        return new UserResponse(user.id(), user.tenantId(), user.email(), user.name(), user.role(), user.active(),
                user.createdAt());
    }
}
