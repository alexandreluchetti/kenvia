package com.kenvia.platform.core.usecase;

import com.kenvia.platform.core.domain.Role;
import com.kenvia.platform.core.domain.User;
import com.kenvia.platform.core.gateway.PasswordHasherGateway;
import com.kenvia.platform.core.gateway.TransactionGateway;
import com.kenvia.platform.core.gateway.UserGateway;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.Optional;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BootstrapPlatformAdminUseCaseTest {

    private final UserGateway users = mock(UserGateway.class);
    private final PasswordHasherGateway hasher = mock(PasswordHasherGateway.class);
    private final TransactionGateway tx = new TransactionGateway() {
        @Override
        public <T> T inTransaction(Supplier<T> action) {
            return action.get();
        }
    };
    private final BootstrapPlatformAdminUseCase useCase =
            new BootstrapPlatformAdminUseCase(users, hasher, tx, Clock.systemUTC());

    @Test
    void createsAdminWhenNoneExists() {
        when(users.existsByRole(Role.PLATFORM_ADMIN)).thenReturn(false);
        when(hasher.hash(any())).thenReturn("hashed");
        when(users.create(any())).thenAnswer(inv -> inv.getArgument(0));

        Optional<User> admin = useCase.execute("admin@kenvia.local", "s3nha-segura", "Admin");

        assertThat(admin).hasValueSatisfying(user -> {
            assertThat(user.role()).isEqualTo(Role.PLATFORM_ADMIN);
            assertThat(user.tenantId()).isNull();
        });
    }

    @Test
    void isIdempotent() {
        when(users.existsByRole(Role.PLATFORM_ADMIN)).thenReturn(true);

        assertThat(useCase.execute("admin@kenvia.local", "s3nha-segura", "Admin")).isEmpty();
        verify(users, never()).create(any());
    }
}
