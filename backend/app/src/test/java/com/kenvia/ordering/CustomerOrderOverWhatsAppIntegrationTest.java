package com.kenvia.ordering;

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

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Phase 3 acceptance: a complete customer conversation over WhatsApp produces the right order, with the total
 * computed by code. Real Kafka/Postgres; Claude replaced by {@link ScriptedLlmGateway}.
 */
class CustomerOrderOverWhatsAppIntegrationTest extends AbstractIntegrationTest {

    private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");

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
    private String customer;
    private String owner;

    @BeforeEach
    void setUp() throws Exception {
        api = new ApiClient(mvc, json);
        tenant = api.newRestaurant("orders");
        api.connectWhatsApp(tenant);
        customer = "5521" + ThreadLocalRandom.current().nextInt(10_000_000, 99_999_999);
        owner = "5511" + ThreadLocalRandom.current().nextInt(10_000_000, 99_999_999);
        api.put(tenant.ownerToken(), List.of(Map.of("phone", owner, "name", "Ana (dona)")),
                "/api/settings/admin-phones").andExpect(status().isOk());
        api.put(tenant.ownerToken(), List.of(Map.of("neighborhood", "Centro", "feeCents", 500)),
                "/api/catalog/delivery-fees").andExpect(status().isOk());
        api.put(tenant.ownerToken(), Map.of("items", List.of(Map.of("name", "Frango assado", "options", List.of(
                        Map.of("label", "P", "priceCents", 1800), Map.of("label", "M", "priceCents", 2200),
                        Map.of("label", "G", "priceCents", 2600))))),
                "/api/catalog/menus/{date}", today()).andExpect(status().isOk());
    }

    @Test
    void completeConversationPlacesTheOrderWithTheTotalComputedByCode() throws Exception {
        openAllWeek();

        assertThat(say("oi, qual o cardápio de hoje?")).contains("• *Frango assado* — P R$ 18,00 · M R$ 22,00");
        assertThat(say("quero 2 frango M")).contains("1. 2x Frango assado (M) — R$ 44,00");
        assertThat(say("Rua das Flores, 10, bairro Centro")).contains("Entrega (Centro): R$ 5,00");
        assertThat(say("vou pagar em dinheiro, troco pra 100")).contains("troco para R$ 100,00");
        assertThat(say("pode fechar")).contains("*Resumo do pedido*").contains("*Total: R$ 49,00*");
        assertThat(say("sim")).contains("✅ *Pedido nº 1 confirmado!*").contains("*Total: R$ 49,00*");

        JsonNode orders = api.read(api.get(tenant.ownerToken(), "/api/orders").andExpect(status().isOk()));
        assertThat(orders).hasSize(1);
        JsonNode order = orders.get(0);
        assertThat(order.at("/number").asInt()).isEqualTo(1);
        assertThat(order.at("/customerPhone").asText()).isEqualTo(customer);
        assertThat(order.at("/items/0/quantity").asInt()).isEqualTo(2);
        assertThat(order.at("/items/0/unitPriceCents").asLong()).isEqualTo(2200);
        assertThat(order.at("/subtotalCents").asLong()).isEqualTo(4400);
        assertThat(order.at("/deliveryFeeCents").asLong()).isEqualTo(500);
        assertThat(order.at("/totalCents").asLong()).isEqualTo(4900);
        assertThat(order.at("/changeForCents").asLong()).isEqualTo(10000);
        assertThat(order.at("/status").asText()).isEqualTo("CONFIRMED");
        assertThat(order.at("/paymentStatus").asText()).isEqualTo("PAY_ON_DELIVERY");

        UUID tenantId = UUID.fromString(tenant.tenantId());
        assertThat(count(tenantId, "select count(*) from carts")).isZero();
        assertThat(count(tenantId, "select count(*) from llm_usage where agent = 'customer'")).isEqualTo(12);

        // isolation: another establishment sees neither the order nor the cart
        ApiClient.TenantAccount other = api.newRestaurant("other-orders");
        assertThat(api.read(api.get(other.ownerToken(), "/api/orders"))).isEmpty();
        assertThat(count(UUID.fromString(other.tenantId()),
                "select (select count(*) from orders) + (select count(*) from carts)")).isZero();
    }

    @Test
    void closedEstablishmentDoesNotTakeOrders() throws Exception {
        DayOfWeek tomorrow = today().getDayOfWeek().plus(1);
        setOpeningHours(List.of(tomorrow));

        assertThat(say("quero 2 frango M")).contains("fechado");

        assertThat(api.read(api.get(tenant.ownerToken(), "/api/orders"))).isEmpty();
    }

    @Test
    void askingForAPersonPausesTheBotAndWarnsTheOwner() throws Exception {
        openAllWeek();

        say("quero falar com um atendente");

        await().atMost(Duration.ofSeconds(20)).until(() -> !whatsapp.sentTo(owner).isEmpty());
        assertThat(whatsapp.sentTo(owner).getFirst().text())
                .contains("Atendimento humano solicitado").contains(customer).contains("Cliente pediu um atendente");
        String status = TenantContextHolder.callInTenant(UUID.fromString(tenant.tenantId()), () ->
                jdbc.queryForObject("select bot_status from conversations where customer_phone = ?", String.class,
                        customer));
        assertThat(status).isEqualTo("PAUSED");

        // paused: the next messages are stored but not answered
        api.whatsappMessage(tenant.instanceName(), customer, "alô?");
        await().during(Duration.ofSeconds(4)).atMost(Duration.ofSeconds(6))
                .until(() -> whatsapp.sentTo(customer).size() == 1);
    }

    /** Sends a customer message and waits for the bot's next reply. */
    private String say(String text) throws Exception {
        int before = whatsapp.sentTo(customer).size();
        api.whatsappMessage(tenant.instanceName(), customer, text);
        await().atMost(Duration.ofSeconds(20)).until(() -> whatsapp.sentTo(customer).size() > before);
        return whatsapp.sentTo(customer).get(before).text();
    }

    private void openAllWeek() throws Exception {
        setOpeningHours(Arrays.asList(DayOfWeek.values()));
    }

    private void setOpeningHours(List<DayOfWeek> days) throws Exception {
        api.put(tenant.ownerToken(), Map.of(
                "displayName", "Marmitaria Teste",
                "timezone", SAO_PAULO.getId(),
                "paymentMethods", List.of("PIX", "PAY_ON_DELIVERY"),
                "openingHours", days.stream()
                        .map(day -> Map.of("day", day.name(), "opensAt", "00:00", "closesAt", "23:59"))
                        .toList()), "/api/catalog/profile").andExpect(status().isOk());
    }

    private Integer count(UUID tenantId, String sql) {
        return TenantContextHolder.callInTenant(tenantId, () -> jdbc.queryForObject(sql, Integer.class));
    }

    private static LocalDate today() {
        return LocalDate.now(SAO_PAULO);
    }
}
