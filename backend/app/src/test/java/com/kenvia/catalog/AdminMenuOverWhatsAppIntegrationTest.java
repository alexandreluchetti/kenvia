package com.kenvia.catalog;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kenvia.api.tenant.TenantContextHolder;
import com.kenvia.support.AbstractIntegrationTest;
import com.kenvia.support.ApiClient;
import com.kenvia.support.RecordingMessagingGateway;
import com.kenvia.support.ScriptedLlmGateway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Phase 2 acceptance: the owner sends the menu in free text over WhatsApp, receives the interpreted summary,
 * confirms, and the menu is saved for the date. Real Kafka/Postgres; Claude replaced by {@link ScriptedLlmGateway}.
 */
class AdminMenuOverWhatsAppIntegrationTest extends AbstractIntegrationTest {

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
    /** registered with the 9th digit; WhatsApp delivers it without (both must match). */
    private String adminRegistered;
    private String adminAsDelivered;
    private LocalDate today;

    @BeforeEach
    void setUp() throws Exception {
        api = new ApiClient(mvc, json);
        tenant = api.newRestaurant("menu");
        api.connectWhatsApp(tenant);
        String eightDigits = String.valueOf(ThreadLocalRandom.current().nextInt(10_000_000, 99_999_999));
        adminRegistered = "55119" + eightDigits;
        adminAsDelivered = "5511" + eightDigits;
        api.put(tenant.ownerToken(), List.of(Map.of("phone", "+" + adminRegistered, "name", "Ana (dona)")),
                        "/api/settings/admin-phones")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].phone").value(adminRegistered));
        today = LocalDate.now(ZoneId.of("America/Sao_Paulo"));
    }

    @Test
    void ownerUpdatesTheMenuOfTheDayByWhatsAppWithConfirmation() throws Exception {
        api.whatsappMessage(tenant.instanceName(), adminAsDelivered, ScriptedLlmGateway.MENU_MESSAGE);

        await().atMost(Duration.ofSeconds(20)).until(() -> whatsapp.sentTo(adminAsDelivered).size() == 1);
        String summary = whatsapp.sentTo(adminAsDelivered).getFirst().text();
        assertThat(summary)
                .contains("• *Frango assado* — P R$ 18,00 · M R$ 22,00 · G R$ 26,00")
                .contains("• *Bife acebolado* — P R$ 18,00 · M R$ 22,00 · G R$ 26,00")
                .contains("ok");
        // interpreted, but not saved before the confirmation
        api.get(tenant.ownerToken(), "/api/catalog/menus/{date}", today).andExpect(status().isNotFound());

        api.whatsappMessage(tenant.instanceName(), adminAsDelivered, "ok");

        await().atMost(Duration.ofSeconds(20)).until(() -> whatsapp.sentTo(adminAsDelivered).size() == 2);
        assertThat(whatsapp.sentTo(adminAsDelivered).get(1).text()).contains("salvo com 2 item(ns)");

        JsonNode menu = api.read(api.get(tenant.ownerToken(), "/api/catalog/menus/{date}", today)
                .andExpect(status().isOk()));
        assertThat(menu.at("/source").asText()).isEqualTo("WHATSAPP");
        assertThat(menu.at("/items").findValuesAsText("name")).containsExactly("Frango assado", "Bife acebolado");
        assertThat(menu.at("/items/0/options/2/priceCents").asLong()).isEqualTo(2600);

        Integer usageRows = TenantContextHolder.callInTenant(UUID.fromString(tenant.tenantId()), () ->
                jdbc.queryForObject("select count(*) from llm_usage where agent = 'admin'", Integer.class));
        assertThat(usageRows).isEqualTo(4); // two model calls per turn (tool call + final answer)
    }

    @Test
    void customersAreNotRoutedToTheAdminAgent() throws Exception {
        String customer = "5521" + ThreadLocalRandom.current().nextInt(10_000_000, 99_999_999);

        api.whatsappMessage(tenant.instanceName(), customer, ScriptedLlmGateway.MENU_MESSAGE);

        await().atMost(Duration.ofSeconds(20)).until(() -> !whatsapp.sentTo(customer).isEmpty());
        assertThat(whatsapp.sentTo(customer).getFirst().text()).startsWith("Eco: ");
        api.get(tenant.ownerToken(), "/api/catalog/menus/{date}", today).andExpect(status().isNotFound());
    }

    @Test
    void onlyTheOwnerManagesAdminNumbers() throws Exception {
        api.post(tenant.ownerToken(), Map.of("name", "Bia", "email", tenant.slug() + "-bia@example.com",
                "password", "password-123", "role", "TENANT_ATTENDANT"), "/api/users").andExpect(status().isCreated());
        String attendant = api.login(tenant.slug() + "-bia@example.com", "password-123");

        api.get(attendant, "/api/settings/admin-phones").andExpect(status().isForbidden());
        api.put(tenant.ownerToken(), List.of(Map.of("phone", "123")), "/api/settings/admin-phones")
                .andExpect(status().isBadRequest());
    }
}
