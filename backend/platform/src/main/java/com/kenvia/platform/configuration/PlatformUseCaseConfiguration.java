package com.kenvia.platform.configuration;

import com.kenvia.platform.configuration.properties.BootstrapAdminProperties;
import com.kenvia.platform.configuration.properties.JwtProperties;
import com.kenvia.platform.core.gateway.PasswordHasherGateway;
import com.kenvia.platform.core.gateway.TenantGateway;
import com.kenvia.platform.core.gateway.TokenGateway;
import com.kenvia.platform.core.gateway.TransactionGateway;
import com.kenvia.platform.core.gateway.UserGateway;
import com.kenvia.platform.core.gateway.VerticalRegistryGateway;
import com.kenvia.platform.core.usecase.AuthenticateUserUseCase;
import com.kenvia.platform.core.usecase.BootstrapPlatformAdminUseCase;
import com.kenvia.platform.core.usecase.CreateTenantUseCase;
import com.kenvia.platform.core.usecase.CreateUserUseCase;
import com.kenvia.platform.core.usecase.GetCurrentUserUseCase;
import com.kenvia.platform.core.usecase.ListTenantsUseCase;
import com.kenvia.platform.core.usecase.ListUsersUseCase;
import com.kenvia.platform.entrypoint.startup.PlatformAdminBootstrapRunner;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/** Use cases are plain Java classes; they are instantiated here, never annotated. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({JwtProperties.class, BootstrapAdminProperties.class})
public class PlatformUseCaseConfiguration {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    AuthenticateUserUseCase authenticateUserUseCase(UserGateway users, TenantGateway tenants,
                                                    PasswordHasherGateway hasher, TokenGateway tokens) {
        return new AuthenticateUserUseCase(users, tenants, hasher, tokens);
    }

    @Bean
    CreateTenantUseCase createTenantUseCase(TenantGateway tenants, UserGateway users, VerticalRegistryGateway verticals,
                                            PasswordHasherGateway hasher, TransactionGateway tx, Clock clock) {
        return new CreateTenantUseCase(tenants, users, verticals, hasher, tx, clock);
    }

    @Bean
    ListTenantsUseCase listTenantsUseCase(TenantGateway tenants) {
        return new ListTenantsUseCase(tenants);
    }

    @Bean
    CreateUserUseCase createUserUseCase(UserGateway users, PasswordHasherGateway hasher, TransactionGateway tx,
                                        Clock clock) {
        return new CreateUserUseCase(users, hasher, tx, clock);
    }

    @Bean
    ListUsersUseCase listUsersUseCase(UserGateway users) {
        return new ListUsersUseCase(users);
    }

    @Bean
    GetCurrentUserUseCase getCurrentUserUseCase(UserGateway users) {
        return new GetCurrentUserUseCase(users);
    }

    @Bean
    BootstrapPlatformAdminUseCase bootstrapPlatformAdminUseCase(UserGateway users, PasswordHasherGateway hasher,
                                                                TransactionGateway tx, Clock clock) {
        return new BootstrapPlatformAdminUseCase(users, hasher, tx, clock);
    }

    @Bean
    PlatformAdminBootstrapRunner platformAdminBootstrapRunner(BootstrapPlatformAdminUseCase useCase,
                                                              BootstrapAdminProperties properties) {
        return new PlatformAdminBootstrapRunner(useCase, properties.email(), properties.password(), properties.name());
    }
}
