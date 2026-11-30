package com.kenvia.platform.core.gateway;

import com.kenvia.platform.core.domain.Role;
import com.kenvia.platform.core.domain.User;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserGateway {

    User create(User user);

    Optional<User> findById(UUID id);

    Optional<User> findByEmail(String normalizedEmail);

    boolean existsByEmail(String normalizedEmail);

    boolean existsByRole(Role role);

    List<User> findAllByTenantId(UUID tenantId);
}
