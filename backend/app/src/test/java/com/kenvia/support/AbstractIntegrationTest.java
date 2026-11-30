package com.kenvia.support;

import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Boots the whole app against a real PostgreSQL (Testcontainers), reproducing production roles:
 * Flyway runs as the container superuser (owner) and the app connects as {@value #APP_ROLE},
 * a plain LOGIN role without SUPERUSER/BYPASSRLS, so RLS policies are really exercised.
 * The container is shared by every integration test (singleton pattern) and stopped by Ryuk.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class AbstractIntegrationTest {

    protected static final String APP_ROLE = "kenvia_app";
    private static final String APP_PASSWORD = "app-test-password";

    public static final String ADMIN_EMAIL = "admin@kenvia.test";
    public static final String ADMIN_PASSWORD = "admin-test-password";

    protected static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    static {
        POSTGRES.start();
        createAppRole();
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", () -> APP_ROLE);
        registry.add("spring.datasource.password", () -> APP_PASSWORD);
        registry.add("spring.flyway.user", POSTGRES::getUsername);
        registry.add("spring.flyway.password", POSTGRES::getPassword);
        registry.add("spring.flyway.placeholders.approle", () -> APP_ROLE);
        registry.add("kenvia.security.jwt.secret", () -> "test-only-secret-with-at-least-32-bytes!!");
        registry.add("kenvia.bootstrap.admin.email", () -> ADMIN_EMAIL);
        registry.add("kenvia.bootstrap.admin.password", () -> ADMIN_PASSWORD);
    }

    private static void createAppRole() {
        try (Connection connection = DriverManager.getConnection(POSTGRES.getJdbcUrl(), POSTGRES.getUsername(),
                POSTGRES.getPassword());
             Statement statement = connection.createStatement()) {
            statement.execute("create role " + APP_ROLE + " login password '" + APP_PASSWORD
                    + "' nosuperuser nobypassrls");
        } catch (SQLException e) {
            throw new IllegalStateException("Could not create application role", e);
        }
    }
}
