package com.kenvia.platform.core.usecase;

import com.kenvia.platform.core.domain.AccessToken;
import com.kenvia.platform.core.domain.Role;
import com.kenvia.platform.core.domain.Tenant;
import com.kenvia.platform.core.domain.TenantStatus;
import com.kenvia.platform.core.domain.User;
import com.kenvia.platform.core.exception.InvalidCredentialsException;
import com.kenvia.platform.core.gateway.PasswordHasherGateway;
import com.kenvia.platform.core.gateway.TenantGateway;
import com.kenvia.platform.core.gateway.TokenGateway;
import com.kenvia.platform.core.gateway.UserGateway;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuthenticateUserUseCaseTest {

    private static final Instant NOW = Instant.parse("2026-11-30T12:00:00Z");

    private final UserGateway users = mock(UserGateway.class);
    private final TenantGateway tenants = mock(TenantGateway.class);
    private final PasswordHasherGateway hasher = mock(PasswordHasherGateway.class);
    private final TokenGateway tokens = mock(TokenGateway.class);
    private final AuthenticateUserUseCase useCase = new AuthenticateUserUseCase(users, tenants, hasher, tokens);

    private final UUID tenantId = UUID.randomUUID();
    private final User owner = new User(UUID.randomUUID(), tenantId, "ana@example.com", "hash", "Ana",
            Role.TENANT_OWNER, true, NOW);

    @Test
    void issuesTokenForValidCredentials() {
        when(users.findByEmail("ana@example.com")).thenReturn(Optional.of(owner));
        when(hasher.matches("secret-123", "hash")).thenReturn(true);
        when(tenants.findById(tenantId)).thenReturn(Optional.of(tenant(TenantStatus.ACTIVE)));
        AccessToken token = new AccessToken("jwt", NOW.plusSeconds(60));
        when(tokens.issue(owner)).thenReturn(token);

        AuthenticateUserUseCase.Result result = useCase.execute("  ANA@example.com ", "secret-123");

        assertThat(result.token()).isEqualTo(token);
        assertThat(result.user()).isEqualTo(owner);
    }

    @Test
    void rejectsWrongPassword() {
        when(users.findByEmail("ana@example.com")).thenReturn(Optional.of(owner));
        when(hasher.matches("wrong", "hash")).thenReturn(false);

        assertThatThrownBy(() -> useCase.execute("ana@example.com", "wrong"))
                .isInstanceOf(InvalidCredentialsException.class);
        verify(tokens, never()).issue(any());
    }

    @Test
    void rejectsUnknownEmailWithSameError() {
        when(users.findByEmail("nobody@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute("nobody@example.com", "whatever"))
                .isInstanceOf(InvalidCredentialsException.class);
    }

    @Test
    void rejectsUserOfSuspendedTenant() {
        when(users.findByEmail("ana@example.com")).thenReturn(Optional.of(owner));
        when(hasher.matches("secret-123", "hash")).thenReturn(true);
        when(tenants.findById(tenantId)).thenReturn(Optional.of(tenant(TenantStatus.SUSPENDED)));

        assertThatThrownBy(() -> useCase.execute("ana@example.com", "secret-123"))
                .isInstanceOf(InvalidCredentialsException.class);
    }

    @Test
    void rejectsMalformedEmailAsInvalidCredentials() {
        assertThatThrownBy(() -> useCase.execute("not-an-email", "x"))
                .isInstanceOf(InvalidCredentialsException.class);
    }

    private Tenant tenant(TenantStatus status) {
        return new Tenant(tenantId, "marmitaria-da-ana", "Marmitaria da Ana", "restaurant", status, Map.of(), NOW);
    }
}
