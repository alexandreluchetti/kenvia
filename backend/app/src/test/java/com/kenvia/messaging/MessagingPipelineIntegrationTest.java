package com.kenvia.messaging;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kenvia.api.tenant.TenantContextHolder;
import com.kenvia.platform.core.usecase.CreateTenantUseCase;
import com.kenvia.support.AbstractIntegrationTest;
import com.kenvia.support.RecordingMessagingGateway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Whole Phase 1 pipeline with real Kafka and PostgreSQL:
 * webhook -> dedupe -> messages.inbound -> conversation + debounce -> echo bot -> messages.outbound -> provider.
 */
class MessagingPipelineIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;
    @Autowired
    CreateTenantUseCase createTenant;
    @Autowired
    RecordingMessagingGateway whatsapp;
    @Autowired
    JdbcTemplate jdbc;

    private UUID tenantId;
    private String instance;
    private String customer;

    @BeforeEach
    void connectTenantWhatsApp() throws Exception {
        String slug = "pipe-" + UUID.randomUUID().toString().substring(0, 8);
        tenantId = createTenant.execute(new CreateTenantUseCase.Command(slug, "Marmitaria " + slug, "restaurant",
                "Dono", slug + "@example.com", "password-123")).tenant().id();
        instance = "kenvia-" + slug;
        customer = "55119" + ThreadLocalRandom.current().nextInt(10_000_000, 99_999_999);

        mvc.perform(post("/api/platform/tenants/{id}/whatsapp/connect", tenantId)
                        .header("Authorization", "Bearer " + adminToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.instanceName").value(instance))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.qrCodeBase64").value("data:image/png;base64,FAKEQR"));
        assertThat(whatsapp.provisioned())
                .contains(instance + " -> http://app.test/webhooks/evolution?token=" + WEBHOOK_TOKEN);
    }

    @Test
    void burstOfMessagesGetsOneEchoWithTheWholeBlock() throws Exception {
        webhook("WA-" + UUID.randomUUID(), "Oi").andExpect(jsonPath("$.result").value("ACCEPTED"));
        webhook("WA-" + UUID.randomUUID(), "Quero uma marmita").andExpect(jsonPath("$.result").value("ACCEPTED"));

        await().atMost(Duration.ofSeconds(20)).untilAsserted(() ->
                assertThat(whatsapp.sentTo(customer)).singleElement().satisfies(sent -> {
                    assertThat(sent.instanceName()).isEqualTo(instance);
                    assertThat(sent.text()).isEqualTo("Eco: Oi\nQuero uma marmita");
                }));
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(countMessages("OUTBOUND", "SENT")).isEqualTo(1));
        assertThat(countMessages("INBOUND", "RECEIVED")).isEqualTo(2);
    }

    @Test
    void duplicatedWebhookIsProcessedOnlyOnce() throws Exception {
        String id = "WA-" + UUID.randomUUID();
        webhook(id, "Bom dia").andExpect(jsonPath("$.result").value("ACCEPTED"));
        webhook(id, "Bom dia").andExpect(jsonPath("$.result").value("DUPLICATE"));

        await().atMost(Duration.ofSeconds(20)).until(() -> !whatsapp.sentTo(customer).isEmpty());
        // give a duplicate a chance to show up: two debounce windows
        Thread.sleep(2_500);
        assertThat(whatsapp.sentTo(customer)).singleElement()
                .satisfies(sent -> assertThat(sent.text()).isEqualTo("Eco: Bom dia"));
        assertThat(countMessages("INBOUND", "RECEIVED")).isEqualTo(1);
    }

    @Test
    void conversationsAreIsolatedByTenant() throws Exception {
        webhook("WA-" + UUID.randomUUID(), "Oi").andExpect(status().isOk());
        await().atMost(Duration.ofSeconds(20)).until(() -> !whatsapp.sentTo(customer).isEmpty());

        UUID otherTenant = createTenant.execute(new CreateTenantUseCase.Command(
                "other-" + UUID.randomUUID().toString().substring(0, 8), "Outra", "restaurant", "Outro",
                "other-" + UUID.randomUUID() + "@example.com", "password-123")).tenant().id();

        Integer visibleToOwner = TenantContextHolder.callInTenant(tenantId,
                () -> jdbc.queryForObject("select count(*) from messages", Integer.class));
        Integer visibleToOther = TenantContextHolder.callInTenant(otherTenant, () -> jdbc.queryForObject(
                "select (select count(*) from conversations) + (select count(*) from messages)"
                        + " + (select count(*) from messaging_channels) + (select count(*) from webhook_receipts)",
                Integer.class));

        assertThat(visibleToOwner).isGreaterThanOrEqualTo(2);
        assertThat(visibleToOther).isZero();
    }

    @Test
    void ignoresMessagesSentByTheBusinessItself() throws Exception {
        mvc.perform(post("/webhooks/evolution").param("token", WEBHOOK_TOKEN).contentType(MediaType.APPLICATION_JSON)
                        .content(payload("WA-" + UUID.randomUUID(), "eco do próprio bot", true)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("IGNORED"));
    }

    @Test
    void rejectsWrongWebhookToken() throws Exception {
        mvc.perform(post("/webhooks/evolution").param("token", "wrong-token").contentType(MediaType.APPLICATION_JSON)
                        .content(payload("WA-1", "oi", false)))
                .andExpect(status().isUnauthorized());
    }

    private org.springframework.test.web.servlet.ResultActions webhook(String id, String text) throws Exception {
        return mvc.perform(post("/webhooks/evolution").param("token", WEBHOOK_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content(payload(id, text, false)))
                .andExpect(status().isOk());
    }

    private String payload(String id, String text, boolean fromMe) throws Exception {
        return json.writeValueAsString(Map.of(
                "event", "messages.upsert",
                "instance", instance,
                "data", Map.of(
                        "key", Map.of("remoteJid", customer + "@s.whatsapp.net", "fromMe", fromMe, "id", id),
                        "pushName", "Cliente Teste",
                        "message", Map.of("conversation", text),
                        "messageType", "conversation",
                        "messageTimestamp", System.currentTimeMillis() / 1000)));
    }

    private int countMessages(String direction, String status) {
        return TenantContextHolder.callInTenant(tenantId, () -> jdbc.queryForObject("""
                select count(*) from messages m join conversations c on c.id = m.conversation_id
                 where c.customer_phone = ? and m.direction = ? and m.status = ?""",
                Integer.class, customer, direction, status));
    }

    private String adminToken() throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", ADMIN_EMAIL, "password", ADMIN_PASSWORD))))
                .andReturn().getResponse().getContentAsString();
        JsonNode node = json.readTree(body);
        return node.get("accessToken").asText();
    }
}
