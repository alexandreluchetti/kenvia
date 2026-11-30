package com.kenvia.platform.core.usecase;

import com.kenvia.api.tenant.TenantContextHolder;
import com.kenvia.platform.core.domain.Role;
import com.kenvia.platform.core.domain.User;
import com.kenvia.platform.core.exception.ConflictException;
import com.kenvia.platform.core.exception.ValidationException;
import com.kenvia.platform.core.gateway.PasswordHasherGateway;
import com.kenvia.platform.core.gateway.TransactionGateway;
import com.kenvia.platform.core.gateway.UserGateway;

import java.time.Clock;
import java.util.UUID;

/** Tenant owner operation: adds a user (owner or attendant) to the current tenant. */
public class CreateUserUseCase {

    public record Command(String name, String email, String password, Role role) {
    }

    private final UserGateway userGateway;
    private final PasswordHasherGateway passwordHasher;
    private final TransactionGateway transactions;
    private final Clock clock;

    public CreateUserUseCase(UserGateway userGateway, PasswordHasherGateway passwordHasher,
                             TransactionGateway transactions, Clock clock) {
        this.userGateway = userGateway;
        this.passwordHasher = passwordHasher;
        this.transactions = transactions;
        this.clock = clock;
    }

    public User execute(Command command) {
        UUID tenantId = CurrentTenant.require();
        if (command.role() == null || !command.role().isTenantScoped()) {
            throw new ValidationException("Papel inválido para um usuário do estabelecimento.");
        }
        PasswordPolicy.validate(command.password());
        User user = User.create(tenantId, command.email(), passwordHasher.hash(command.password()),
                command.name(), command.role(), clock.instant());

        // E-mail is unique platform-wide; RLS would hide users of other tenants, so check in system scope.
        boolean emailTaken = TenantContextHolder.callAsSystem(() -> userGateway.existsByEmail(user.email()));
        if (emailTaken) {
            throw new ConflictException("Já existe um usuário com o e-mail " + user.email() + ".");
        }
        return transactions.inTransaction(() -> userGateway.create(user));
    }
}
