package com.kenvia.platform.dataprovider.persistence.user;

import com.kenvia.platform.core.domain.Role;
import com.kenvia.platform.core.domain.User;
import com.kenvia.platform.core.gateway.UserGateway;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Tenant filtering is enforced by PostgreSQL RLS; explicit tenant filters are kept as defense in depth.
 */
@Component
public class JpaUserGateway implements UserGateway {

    private final UserJpaRepository repository;

    public JpaUserGateway(UserJpaRepository repository) {
        this.repository = repository;
    }

    @Override
    public User create(User user) {
        UserJpaEntity entity = new UserJpaEntity(user.id(), user.tenantId(), user.email(), user.passwordHash(),
                user.name(), user.role(), user.active(), user.createdAt(), true);
        return toDomain(repository.save(entity));
    }

    @Override
    public Optional<User> findById(UUID id) {
        return repository.findById(id).map(JpaUserGateway::toDomain);
    }

    @Override
    public Optional<User> findByEmail(String normalizedEmail) {
        return repository.findByEmail(normalizedEmail).map(JpaUserGateway::toDomain);
    }

    @Override
    public boolean existsByEmail(String normalizedEmail) {
        return repository.existsByEmail(normalizedEmail);
    }

    @Override
    public boolean existsByRole(Role role) {
        return repository.existsByRole(role);
    }

    @Override
    public List<User> findAllByTenantId(UUID tenantId) {
        return repository.findAllByTenantIdOrderByName(tenantId).stream().map(JpaUserGateway::toDomain).toList();
    }

    private static User toDomain(UserJpaEntity e) {
        return new User(e.getId(), e.getTenantId(), e.getEmail(), e.getPasswordHash(), e.getName(), e.getRole(),
                e.isActive(), e.getCreatedAt());
    }
}
