package com.kenvia.platform.dataprovider.persistence.user;

import com.kenvia.platform.core.domain.Role;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserJpaRepository extends JpaRepository<UserJpaEntity, UUID> {

    Optional<UserJpaEntity> findByEmail(String email);

    boolean existsByEmail(String email);

    boolean existsByRole(Role role);

    List<UserJpaEntity> findAllByTenantIdOrderByName(UUID tenantId);
}
