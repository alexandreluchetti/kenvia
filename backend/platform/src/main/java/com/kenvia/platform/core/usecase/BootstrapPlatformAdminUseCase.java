package com.kenvia.platform.core.usecase;

import com.kenvia.api.tenant.TenantContextHolder;
import com.kenvia.platform.core.domain.Role;
import com.kenvia.platform.core.domain.User;
import com.kenvia.platform.core.gateway.PasswordHasherGateway;
import com.kenvia.platform.core.gateway.TransactionGateway;
import com.kenvia.platform.core.gateway.UserGateway;

import java.time.Clock;
import java.util.Optional;

/**
 * Creates the first platform admin when none exists yet. Credentials come from the environment.
 * Idempotent: does nothing once any platform admin exists.
 */
public class BootstrapPlatformAdminUseCase {

    private final UserGateway userGateway;
    private final PasswordHasherGateway passwordHasher;
    private final TransactionGateway transactions;
    private final Clock clock;

    public BootstrapPlatformAdminUseCase(UserGateway userGateway, PasswordHasherGateway passwordHasher,
                                         TransactionGateway transactions, Clock clock) {
        this.userGateway = userGateway;
        this.passwordHasher = passwordHasher;
        this.transactions = transactions;
        this.clock = clock;
    }

    /** @return the created admin, or empty when a platform admin already exists */
    public Optional<User> execute(String email, String password, String name) {
        PasswordPolicy.validate(password);
        return TenantContextHolder.callAsSystem(() -> transactions.inTransaction(() -> {
            if (userGateway.existsByRole(Role.PLATFORM_ADMIN)) {
                return Optional.empty();
            }
            User admin = User.create(null, email, passwordHasher.hash(password), name, Role.PLATFORM_ADMIN, clock.instant());
            return Optional.of(userGateway.create(admin));
        }));
    }
}
