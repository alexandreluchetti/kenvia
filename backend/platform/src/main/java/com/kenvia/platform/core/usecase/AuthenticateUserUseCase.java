package com.kenvia.platform.core.usecase;

import com.kenvia.api.tenant.TenantContextHolder;
import com.kenvia.platform.core.domain.AccessToken;
import com.kenvia.platform.core.domain.Tenant;
import com.kenvia.platform.core.domain.User;
import com.kenvia.platform.core.exception.InvalidCredentialsException;
import com.kenvia.platform.core.exception.ValidationException;
import com.kenvia.platform.core.gateway.PasswordHasherGateway;
import com.kenvia.platform.core.gateway.TenantGateway;
import com.kenvia.platform.core.gateway.TokenGateway;
import com.kenvia.platform.core.gateway.UserGateway;

import java.util.Optional;

/**
 * Logs a user in by e-mail and password. The lookup runs in system scope because the tenant is
 * not known yet (it is derived from the user).
 */
public class AuthenticateUserUseCase {

    public record Result(AccessToken token, User user) {
    }

    private final UserGateway userGateway;
    private final TenantGateway tenantGateway;
    private final PasswordHasherGateway passwordHasher;
    private final TokenGateway tokenGateway;

    public AuthenticateUserUseCase(UserGateway userGateway, TenantGateway tenantGateway,
                                   PasswordHasherGateway passwordHasher, TokenGateway tokenGateway) {
        this.userGateway = userGateway;
        this.tenantGateway = tenantGateway;
        this.passwordHasher = passwordHasher;
        this.tokenGateway = tokenGateway;
    }

    public Result execute(String email, String password) {
        String normalized;
        try {
            normalized = User.normalizeEmail(email);
        } catch (ValidationException e) {
            throw new InvalidCredentialsException();
        }
        if (password == null || password.isEmpty()) {
            throw new InvalidCredentialsException();
        }

        User user = TenantContextHolder.callAsSystem(() -> userGateway.findByEmail(normalized))
                .orElseThrow(InvalidCredentialsException::new);

        if (!passwordHasher.matches(password, user.passwordHash()) || !user.active()) {
            throw new InvalidCredentialsException();
        }
        if (user.tenantId() != null) {
            Optional<Tenant> tenant = TenantContextHolder.callAsSystem(() -> tenantGateway.findById(user.tenantId()));
            if (tenant.isEmpty() || !tenant.get().isActive()) {
                throw new InvalidCredentialsException();
            }
        }
        return new Result(tokenGateway.issue(user), user);
    }
}
