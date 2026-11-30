package com.kenvia.platform.dataprovider.persistence.tenant;

import com.kenvia.platform.core.domain.Tenant;
import com.kenvia.platform.core.gateway.TenantGateway;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Component
public class JpaTenantGateway implements TenantGateway {

    private final TenantJpaRepository repository;

    public JpaTenantGateway(TenantJpaRepository repository) {
        this.repository = repository;
    }

    @Override
    public Tenant create(Tenant tenant) {
        return TenantPersistenceMapper.toDomain(repository.save(TenantPersistenceMapper.toNewEntity(tenant)));
    }

    @Override
    public Optional<Tenant> findById(UUID id) {
        return repository.findById(id).map(TenantPersistenceMapper::toDomain);
    }

    @Override
    public boolean existsBySlug(String slug) {
        return repository.existsBySlug(slug);
    }

    @Override
    public List<Tenant> findAll() {
        return repository.findAll(Sort.by("name")).stream().map(TenantPersistenceMapper::toDomain).toList();
    }
}
