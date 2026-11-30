package com.kenvia.platform.core.usecase;

import com.kenvia.api.tenant.TenantContextHolder;
import com.kenvia.platform.core.domain.Role;
import com.kenvia.platform.core.domain.Tenant;
import com.kenvia.platform.core.domain.User;
import com.kenvia.platform.core.exception.ConflictException;
import com.kenvia.platform.core.exception.ValidationException;
import com.kenvia.platform.core.gateway.PasswordHasherGateway;
import com.kenvia.platform.core.gateway.TenantGateway;
import com.kenvia.platform.core.gateway.TransactionGateway;
import com.kenvia.platform.core.gateway.UserGateway;
import com.kenvia.platform.core.gateway.VerticalRegistryGateway;

import java.time.Clock;
import java.time.Instant;

/** Platform admin operation: registers a new business together with its owner account. */
public class CreateTenantUseCase {

    public record Command(String slug, String name, String verticalId,
                          String ownerName, String ownerEmail, String ownerPassword) {
    }

    public record Result(Tenant tenant, User owner) {
    }

    private final TenantGateway tenantGateway;
    private final UserGateway userGateway;
    private final VerticalRegistryGateway verticalRegistry;
    private final PasswordHasherGateway passwordHasher;
    private final TransactionGateway transactions;
    private final Clock clock;

    public CreateTenantUseCase(TenantGateway tenantGateway, UserGateway userGateway,
                               VerticalRegistryGateway verticalRegistry, PasswordHasherGateway passwordHasher,
                               TransactionGateway transactions, Clock clock) {
        this.tenantGateway = tenantGateway;
        this.userGateway = userGateway;
        this.verticalRegistry = verticalRegistry;
        this.passwordHasher = passwordHasher;
        this.transactions = transactions;
        this.clock = clock;
    }

    public Result execute(Command command) {
        if (!verticalRegistry.exists(command.verticalId())) {
            throw new ValidationException("Vertical desconhecida: " + command.verticalId()
                    + ". Disponíveis: " + verticalRegistry.availableIds());
        }
        PasswordPolicy.validate(command.ownerPassword());
        Instant now = clock.instant();
        Tenant tenant = Tenant.create(command.slug(), command.name(), command.verticalId(), now);
        User owner = User.create(tenant.id(), command.ownerEmail(),
                passwordHasher.hash(command.ownerPassword()), command.ownerName(), Role.TENANT_OWNER, now);

        return TenantContextHolder.callAsSystem(() -> transactions.inTransaction(() -> {
            if (tenantGateway.existsBySlug(tenant.slug())) {
                throw new ConflictException("Já existe um estabelecimento com o identificador " + tenant.slug() + ".");
            }
            if (userGateway.existsByEmail(owner.email())) {
                throw new ConflictException("Já existe um usuário com o e-mail " + owner.email() + ".");
            }
            return new Result(tenantGateway.create(tenant), userGateway.create(owner));
        }));
    }
}
