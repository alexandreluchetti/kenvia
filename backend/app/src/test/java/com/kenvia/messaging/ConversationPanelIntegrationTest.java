package com.kenvia.messaging;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kenvia.api.tenant.TenantContextHolder;
import com.kenvia.support.AbstractIntegrationTest;
import com.kenvia.support.ApiClient;
import com.kenvia.support.RecordingMessagingGateway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Phase 5 acceptance (REST side): an attendant takes a conversation over, answers from the panel and hands it back
 * to the bot. Real Kafka/Postgres; WhatsApp and Claude faked (messages without keywords are echoed by the bot).
 */
class ConversationPanelIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;
    @Autowired
    RecordingMessagingGateway whatsapp;
    @Autowired
    JdbcTemplate jdbc;

    private ApiClient api;
    private ApiClient.TenantAccount tenant;
    private String attendant;
    private String customer;

    @BeforeEach
    void setUp() throws Exception {
        api = new ApiClient(mvc, json);
        tenant = api.newRestaurant("panel");
        api.connectWhatsApp(tenant);
        attendant = api.newAttendant(tenant, "Ana");
        customer = "5521" + ThreadLocalRandom.current().nextInt(10_000_000, 99_999_999);
    }

    @Test
    void attendantTakesOverAnswersFromThePanelAndHandsBackToTheBot() throws Exception {
        assertThat(say("oi")).isEqualTo("Eco: oi");

        JsonNode listed = api.read(api.get(attendant, "/api/conversations")).get(0);
        UUID conversationId = UUID.fromString(listed.at("/id").asText());
        assertThat(listed.at("/customerPhone").asText()).isEqualTo(customer);
        assertThat(listed.at("/botStatus").asText()).isEqualTo("ACTIVE");
        assertThat(listed.at("/admin").asBoolean()).isFalse();
        assertThat(listed.at("/lastMessage/senderType").asText()).isEqualTo("BOT");
        assertThat(listed.at("/lastMessage/content").asText()).isEqualTo("Eco: oi");

        // answering is only possible after taking the conversation over
        api.post(attendant, Map.of("text", "Oi!"), "/api/conversations/{id}/messages", conversationId)
                .andExpect(status().isConflict());

        api.post(attendant, Map.of(), "/api/conversations/{id}/take-over", conversationId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.botStatus").value("PAUSED"))
                .andExpect(jsonPath("$.assignedUserName").value("Ana"));

        // the bot stays quiet; the customer's message is stored and shown in the panel
        int sentBefore = whatsapp.sentTo(customer).size();
        api.whatsappMessage(tenant.instanceName(), customer, "tem alguém aí?");
        await().atMost(Duration.ofSeconds(20)).until(() -> processed(conversationId, "tem alguém aí?"));
        assertThat(whatsapp.sentTo(customer)).hasSize(sentBefore);

        api.post(attendant, Map.of("text", "Oi! Aqui é a Ana, em que posso ajudar?"),
                        "/api/conversations/{id}/messages", conversationId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.senderType").value("HUMAN"));
        await().atMost(Duration.ofSeconds(20)).until(() -> whatsapp.sentTo(customer).size() > sentBefore);
        assertThat(whatsapp.sentTo(customer).getLast().text()).isEqualTo("Oi! Aqui é a Ana, em que posso ajudar?");

        JsonNode history = api.read(api.get(attendant, "/api/conversations/{id}/messages", conversationId));
        assertThat(history).extracting(m -> m.at("/senderType").asText() + ":" + m.at("/content").asText())
                .containsExactly("CUSTOMER:oi", "BOT:Eco: oi", "CUSTOMER:tem alguém aí?",
                        "HUMAN:Oi! Aqui é a Ana, em que posso ajudar?");
        assertThat(history.get(3).at("/authorName").asText()).isEqualTo("Ana");
        await().atMost(Duration.ofSeconds(20)).until(() -> "SENT".equals(api.read(api.get(attendant,
                "/api/conversations/{id}/messages", conversationId)).get(3).at("/status").asText()));

        // back to the bot: it answers again
        api.post(attendant, Map.of(), "/api/conversations/{id}/hand-back", conversationId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.botStatus").value("ACTIVE"))
                .andExpect(jsonPath("$.assignedUserId").doesNotExist());
        assertThat(say("voltei")).isEqualTo("Eco: voltei");
    }

    @Test
    void conversationsBelongToTheirEstablishmentOnly() throws Exception {
        say("oi");
        UUID conversationId = UUID.fromString(api.read(api.get(tenant.ownerToken(), "/api/conversations"))
                .get(0).at("/id").asText());

        ApiClient.TenantAccount other = api.newRestaurant("other-panel");
        assertThat(api.read(api.get(other.ownerToken(), "/api/conversations"))).isEmpty();
        api.get(other.ownerToken(), "/api/conversations/{id}/messages", conversationId)
                .andExpect(status().isNotFound());
        api.post(other.ownerToken(), Map.of(), "/api/conversations/{id}/take-over", conversationId)
                .andExpect(status().isNotFound());

        // the platform administrator has no conversations panel
        api.get(api.adminToken(), "/api/conversations").andExpect(status().isForbidden());
    }

    @Test
    void administratorNumbersAreFlaggedAsStaff() throws Exception {
        String owner = "5511" + ThreadLocalRandom.current().nextInt(10_000_000, 99_999_999);
        api.put(tenant.ownerToken(), List.of(Map.of("phone", owner, "name", "Dona")), "/api/settings/admin-phones")
                .andExpect(status().isOk());
        say("oi");
        api.whatsappMessage(tenant.instanceName(), owner, "bom dia");

        await().atMost(Duration.ofSeconds(20)).until(() ->
                api.read(api.get(attendant, "/api/conversations")).size() == 2);
        JsonNode conversations = api.read(api.get(attendant, "/api/conversations"));
        for (JsonNode c : conversations) {
            assertThat(c.at("/admin").asBoolean()).isEqualTo(owner.equals(c.at("/customerPhone").asText()));
        }
    }

    private String say(String text) throws Exception {
        int before = whatsapp.sentTo(customer).size();
        api.whatsappMessage(tenant.instanceName(), customer, text);
        await().atMost(Duration.ofSeconds(20)).until(() -> whatsapp.sentTo(customer).size() > before);
        return whatsapp.sentTo(customer).get(before).text();
    }

    private boolean processed(UUID conversationId, String content) {
        Integer count = TenantContextHolder.callInTenant(UUID.fromString(tenant.tenantId()), () ->
                jdbc.queryForObject("select count(*) from messages where conversation_id = ? and content = ?"
                        + " and processed_at is not null", Integer.class, conversationId, content));
        return count != null && count > 0;
    }
}
