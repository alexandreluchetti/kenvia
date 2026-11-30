package com.kenvia.platform.core.usecase;

import com.kenvia.api.tenant.TenantContextHolder;
import com.kenvia.platform.core.domain.Role;
import com.kenvia.platform.core.domain.Tenant;
import com.kenvia.platform.core.domain.TenantStatus;
import com.kenvia.platform.core.domain.User;
import com.kenvia.platform.core.exception.ConflictException;
import com.kenvia.platform.core.exception.ValidationException;
import com.kenvia.platform.core.gateway.PasswordHasherGateway;
import com.kenvia.platform.core.gateway.TenantGateway;
import com.kenvia.platform.core.gateway.TransactionGateway;
import com.kenvia.platform.core.gateway.UserGateway;
import com.kenvia.platform.core.gateway.VerticalRegistryGateway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CreateTenantUseCaseTest {

    private static final Instant NOW = Instant.parse("2026-11-30T12:00:00Z");

    private final TenantGateway tenants = mock(TenantGateway.class);
    private final UserGateway users = mock(UserGateway.class);
    private final VerticalRegistryGateway verticals = mock(VerticalRegistryGateway.class);
    private final PasswordHasherGateway hasher = mock(PasswordHasherGateway.class);
    private final AtomicBoolean ranInSystemScope = new AtomicBoolean();
    private final TransactionGateway tx = new TransactionGateway() {
        @Override
        public <T> T inTransaction(java.util.function.Supplier<T> action) {
            ranInSystemScope.set(TenantContextHolder.isSystemScope());
            return action.get();
        }
    };

    private CreateTenantUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new CreateTenantUseCase(tenants, users, verticals, hasher, tx, Clock.fixed(NOW, ZoneOffset.UTC));
        when(verticals.exists("restaurant")).thenReturn(true);
        when(verticals.availableIds()).thenReturn(Set.of("restaurant"));
        when(hasher.hash(any())).thenReturn("hashed");
        when(tenants.create(any())).thenAnswer(inv -> inv.getArgument(0));
        when(users.create(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void createsTenantAndOwnerInSystemScope() {
        CreateTenantUseCase.Result result = useCase.execute(command("marmitaria-da-ana", "restaurant", "Ana@Example.com"));

        Tenant tenant = result.tenant();
        User owner = result.owner();
        assertThat(tenant.slug()).isEqualTo("marmitaria-da-ana");
        assertThat(tenant.status()).isEqualTo(TenantStatus.ACTIVE);
        assertThat(tenant.createdAt()).isEqualTo(NOW);
        assertThat(owner.tenantId()).isEqualTo(tenant.id());
        assertThat(owner.role()).isEqualTo(Role.TENANT_OWNER);
        assertThat(owner.email()).isEqualTo("ana@example.com");
        assertThat(owner.passwordHash()).isEqualTo("hashed");
        assertThat(ranInSystemScope).isTrue();
        assertThat(TenantContextHolder.currentScope()).isEmpty();
    }

    @Test
    void rejectsUnknownVertical() {
        assertThatThrownBy(() -> useCase.execute(command("salao-x", "salon", "x@example.com")))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("salon");
        verify(tenants, never()).create(any());
    }

    @Test
    void rejectsDuplicatedSlug() {
        when(tenants.existsBySlug("marmitaria-da-ana")).thenReturn(true);

        assertThatThrownBy(() -> useCase.execute(command("marmitaria-da-ana", "restaurant", "ana@example.com")))
                .isInstanceOf(ConflictException.class);
        verify(tenants, never()).create(any());
    }

    @Test
    void rejectsDuplicatedOwnerEmail() {
        when(users.existsByEmail("ana@example.com")).thenReturn(true);

        assertThatThrownBy(() -> useCase.execute(command("marmitaria-da-ana", "restaurant", "ana@example.com")))
                .isInstanceOf(ConflictException.class);
        verify(users, never()).create(any());
    }

    @Test
    void rejectsInvalidSlug() {
        assertThatThrownBy(() -> useCase.execute(command("Invalid Slug!", "restaurant", "ana@example.com")))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    void rejectsShortPassword() {
        CreateTenantUseCase.Command command = new CreateTenantUseCase.Command(
                "marmitaria-da-ana", "Marmitaria da Ana", "restaurant", "Ana", "ana@example.com", "123");

        assertThatThrownBy(() -> useCase.execute(command)).isInstanceOf(ValidationException.class);
    }

    private static CreateTenantUseCase.Command command(String slug, String vertical, String email) {
        return new CreateTenantUseCase.Command(slug, "Marmitaria da Ana", vertical, "Ana", email, "s3nha-segura");
    }
}
