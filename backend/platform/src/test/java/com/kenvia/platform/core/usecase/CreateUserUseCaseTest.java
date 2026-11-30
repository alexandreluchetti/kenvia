package com.kenvia.platform.core.usecase;

import com.kenvia.api.tenant.TenantContextHolder;
import com.kenvia.platform.core.domain.Role;
import com.kenvia.platform.core.domain.User;
import com.kenvia.platform.core.exception.ConflictException;
import com.kenvia.platform.core.exception.ForbiddenOperationException;
import com.kenvia.platform.core.exception.ValidationException;
import com.kenvia.platform.core.gateway.PasswordHasherGateway;
import com.kenvia.platform.core.gateway.TransactionGateway;
import com.kenvia.platform.core.gateway.UserGateway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CreateUserUseCaseTest {

    private final UserGateway users = mock(UserGateway.class);
    private final PasswordHasherGateway hasher = mock(PasswordHasherGateway.class);
    private final TransactionGateway tx = new TransactionGateway() {
        @Override
        public <T> T inTransaction(Supplier<T> action) {
            return action.get();
        }
    };
    private final CreateUserUseCase useCase = new CreateUserUseCase(users, hasher, tx,
            Clock.fixed(Instant.parse("2026-11-30T12:00:00Z"), ZoneOffset.UTC));

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    void createsAttendantInCurrentTenant() {
        UUID tenantId = UUID.randomUUID();
        TenantContextHolder.setTenant(tenantId);
        when(hasher.hash(any())).thenReturn("hashed");
        when(users.create(any())).thenAnswer(inv -> inv.getArgument(0));

        User created = useCase.execute(new CreateUserUseCase.Command("Bia", "bia@example.com", "s3nha-segura",
                Role.TENANT_ATTENDANT));

        assertThat(created.tenantId()).isEqualTo(tenantId);
        assertThat(created.role()).isEqualTo(Role.TENANT_ATTENDANT);
    }

    @Test
    void requiresTenantScope() {
        assertThatThrownBy(() -> useCase.execute(new CreateUserUseCase.Command("Bia", "bia@example.com",
                "s3nha-segura", Role.TENANT_ATTENDANT)))
                .isInstanceOf(ForbiddenOperationException.class);
    }

    @Test
    void cannotCreatePlatformAdmin() {
        TenantContextHolder.setTenant(UUID.randomUUID());

        assertThatThrownBy(() -> useCase.execute(new CreateUserUseCase.Command("Eve", "eve@example.com",
                "s3nha-segura", Role.PLATFORM_ADMIN)))
                .isInstanceOf(ValidationException.class);
        verify(users, never()).create(any());
    }

    @Test
    void rejectsEmailUsedByAnyTenant() {
        TenantContextHolder.setTenant(UUID.randomUUID());
        when(hasher.hash(any())).thenReturn("hashed");
        when(users.existsByEmail("bia@example.com")).thenReturn(true);

        assertThatThrownBy(() -> useCase.execute(new CreateUserUseCase.Command("Bia", "bia@example.com",
                "s3nha-segura", Role.TENANT_ATTENDANT)))
                .isInstanceOf(ConflictException.class);
    }
}
