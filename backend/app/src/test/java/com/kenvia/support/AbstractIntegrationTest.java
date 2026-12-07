package com.kenvia.support;

import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.kafka.KafkaContainer;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;

/**
 * Boots the whole app against real PostgreSQL and Kafka (Testcontainers), reproducing production roles:
 * Flyway runs as the container superuser (owner) and the app connects as {@value #APP_ROLE},
 * a plain LOGIN role without SUPERUSER/BYPASSRLS, so RLS policies are really exercised.
 * The WhatsApp provider is replaced by {@link RecordingMessagingGateway} and Mercado Pago by
 * {@link FakePaymentProvider}.
 * Containers are shared by every integration test (singleton pattern) and stopped by Ryuk.
 */
// a real port: the panel WebSocket is tested end to end (MockMvc keeps working for the REST API)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({RecordingMessagingGateway.Config.class, ScriptedLlmGateway.Config.class, FakePaymentProvider.Config.class})
public abstract class AbstractIntegrationTest {

    protected static final String APP_ROLE = "kenvia_app";
    private static final String APP_PASSWORD = "app-test-password";

    public static final String ADMIN_EMAIL = "admin@kenvia.test";
    public static final String ADMIN_PASSWORD = "admin-test-password";
    public static final String WEBHOOK_TOKEN = "test-webhook-token-0123456789";

    // generous startup timeouts: slow/loaded Docker hosts (CI runners, laptops running compose) were flaky
    protected static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine")
            .withStartupTimeout(Duration.ofMinutes(2));
    protected static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:3.9.1")
            .withStartupTimeout(Duration.ofMinutes(3));

    static {
        POSTGRES.start();
        KAFKA.start();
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
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
        registry.add("kenvia.security.jwt.secret", () -> "test-only-secret-with-at-least-32-bytes!!");
        registry.add("kenvia.bootstrap.admin.email", () -> ADMIN_EMAIL);
        registry.add("kenvia.bootstrap.admin.password", () -> ADMIN_PASSWORD);
        registry.add("kenvia.messaging.webhook-base-url", () -> "http://app.test");
        registry.add("kenvia.messaging.webhook-token", () -> WEBHOOK_TOKEN);
        registry.add("kenvia.messaging.evolution.api-key", () -> "unused-in-tests");
        registry.add("kenvia.conversation.debounce.window", () -> "1s");
        registry.add("kenvia.conversation.debounce.max-wait", () -> "5s");
        registry.add("kenvia.conversation.debounce.poll-interval", () -> "100ms");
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
