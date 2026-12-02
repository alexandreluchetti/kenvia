package com.kenvia.ordering;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kenvia.api.payment.ChargeStatus;
import com.kenvia.api.tenant.TenantContextHolder;
import com.kenvia.platform.core.domain.payment.Charge;
import com.kenvia.support.AbstractIntegrationTest;
import com.kenvia.support.ApiClient;
import com.kenvia.support.FakePaymentProvider;
import com.kenvia.support.RecordingMessagingGateway;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Phase 4 acceptance: an order paid by Pix becomes PAID when the payment webhook arrives, the owner receives the
 * order summary on WhatsApp, and the customer follows the order through its lifecycle. Real Kafka/Postgres; Claude
 * and Mercado Pago replaced by {@code ScriptedLlmGateway} and {@link FakePaymentProvider}.
 */
class PixPaymentOverWhatsAppIntegrationTest extends AbstractIntegrationTest {

    private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;
    @Autowired
    RecordingMessagingGateway whatsapp;
    @Autowired
    FakePaymentProvider mercadoPago;
    @Autowired
    JdbcTemplate jdbc;

    private ApiClient api;
    private ApiClient.TenantAccount tenant;
    private String customer;
    private String owner;

    @BeforeEach
    void setUp() throws Exception {
        api = new ApiClient(mvc, json);
        tenant = api.newRestaurant("pix");
        api.connectWhatsApp(tenant);
        customer = "5521" + ThreadLocalRandom.current().nextInt(10_000_000, 99_999_999);
        owner = "5511" + ThreadLocalRandom.current().nextInt(10_000_000, 99_999_999);
        api.put(tenant.ownerToken(), List.of(Map.of("phone", owner, "name", "Ana (dona)")),
                "/api/settings/admin-phones").andExpect(status().isOk());
        api.put(tenant.ownerToken(), List.of(Map.of("neighborhood", "Centro", "feeCents", 500)),
                "/api/catalog/delivery-fees").andExpect(status().isOk());
        api.put(tenant.ownerToken(), Map.of("items", List.of(Map.of("name", "Frango assado", "options", List.of(
                        Map.of("label", "P", "priceCents", 1800), Map.of("label", "M", "priceCents", 2200))))),
                "/api/catalog/menus/{date}", LocalDate.now(SAO_PAULO)).andExpect(status().isOk());
        api.put(tenant.ownerToken(), Map.of(
                "displayName", "Marmitaria Teste",
                "timezone", SAO_PAULO.getId(),
                "paymentMethods", List.of("PIX", "PAY_ON_DELIVERY"),
                "openingHours", Arrays.stream(DayOfWeek.values())
                        .map(day -> Map.of("day", day.name(), "opensAt", "00:00", "closesAt", "23:59"))
                        .toList()), "/api/catalog/profile").andExpect(status().isOk());
    }

    @Test
    void pixOrderBecomesPaidWhenTheWebhookArrivesAndEveryoneIsNotified() throws Exception {
        say("quero 2 frango M");
        say("Rua das Flores, 10, bairro Centro");
        assertThat(say("vou pagar no pix")).contains("Pix");
        assertThat(say("pode fechar")).contains("*Total: R$ 49,00*");

        List<String> afterYes = sayAndCollect("sim", 3);
        assertThat(afterYes.get(0)).contains("✅ *Pedido nº 1 confirmado!*").contains("O código Pix vem a seguir");
        assertThat(afterYes.get(1)).contains("Pix do pedido nº 1").contains("R$ 49,00");
        assertThat(afterYes.get(2)).startsWith("00020126PIX-"); // alone, ready to copy

        // the owner gets the order summary on WhatsApp
        await().atMost(Duration.ofSeconds(20)).until(() -> !whatsapp.sentTo(owner).isEmpty());
        assertThat(whatsapp.sentTo(owner).getFirst().text()).contains("Novo pedido nº 1")
                .contains("*Total: R$ 49,00*").contains("Pagamento: aguardando (Pix)");

        JsonNode order = api.read(api.get(tenant.ownerToken(), "/api/orders")).get(0);
        UUID orderId = UUID.fromString(order.at("/id").asText());
        assertThat(order.at("/paymentStatus").asText()).isEqualTo("PENDING");
        Charge charge = mercadoPago.created().stream().filter(c -> c.referenceId().equals(orderId)).findFirst()
                .orElseThrow();
        assertThat(charge.amountCents()).isEqualTo(4900);
        String paymentId = mercadoPago.paymentIdOf(charge);

        // a notification before the customer pays changes nothing; a wrong token is refused
        api.mercadoPagoNotification(WEBHOOK_TOKEN, paymentId).andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("UNCHANGED"));
        api.mercadoPagoNotification("wrong-token-0000000000", paymentId).andExpect(status().isUnauthorized());

        // the customer pays: Mercado Pago notifies (twice, as it does on retries)
        mercadoPago.settle(paymentId, ChargeStatus.PAID, 4900);
        int customerBefore = whatsapp.sentTo(customer).size();
        api.mercadoPagoNotification(WEBHOOK_TOKEN, paymentId).andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("UPDATED"));
        api.mercadoPagoNotification(WEBHOOK_TOKEN, paymentId).andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("UNCHANGED"));

        assertThat(api.read(api.get(tenant.ownerToken(), "/api/orders/{id}", orderId))
                .at("/order/paymentStatus").asText()).isEqualTo("PAID");
        await().atMost(Duration.ofSeconds(20)).until(() -> whatsapp.sentTo(customer).size() > customerBefore);
        assertThat(whatsapp.sentTo(customer).getLast().text())
                .isEqualTo("✅ Pagamento do pedido nº 1 recebido (R$ 49,00). Obrigado!");
        await().atMost(Duration.ofSeconds(20)).until(() -> whatsapp.sentTo(owner).size() == 2);
        assertThat(whatsapp.sentTo(owner).getLast().text()).contains("Pedido nº 1 pago").contains("R$ 49,00");

        // the kitchen moves the order; the customer follows it
        api.patch(tenant.ownerToken(), Map.of("status", "DELIVERED"), "/api/orders/{id}/status", orderId)
                .andExpect(status().isBadRequest());
        api.patch(tenant.ownerToken(), Map.of("status", "PREPARING"), "/api/orders/{id}/status", orderId)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PREPARING"));
        api.patch(tenant.ownerToken(), Map.of("status", "OUT_FOR_DELIVERY"), "/api/orders/{id}/status", orderId)
                .andExpect(status().isOk());
        await().atMost(Duration.ofSeconds(20)).until(() -> whatsapp.sentTo(customer).stream()
                .anyMatch(m -> m.text().contains("saiu para entrega")));

        JsonNode history = api.read(api.get(tenant.ownerToken(), "/api/orders/{id}", orderId)).at("/history");
        assertThat(history).extracting(e -> e.at("/kind").asText() + ":" + e.at("/to").asText() + ":"
                        + e.at("/actor").asText().replaceAll("user:.*", "user"))
                .containsExactly("STATUS:CONFIRMED:customer", "PAYMENT:PENDING:customer", "PAYMENT:PAID:payment",
                        "STATUS:PREPARING:user", "STATUS:OUT_FOR_DELIVERY:user");

        // isolation: another establishment sees neither the charge nor the history
        ApiClient.TenantAccount other = api.newRestaurant("other-pix");
        api.get(other.ownerToken(), "/api/orders/{id}", orderId).andExpect(status().isNotFound());
        Integer visible = TenantContextHolder.callInTenant(UUID.fromString(other.tenantId()), () ->
                jdbc.queryForObject("select (select count(*) from payment_charges) + (select count(*) from order_events)",
                        Integer.class));
        assertThat(visible).isZero();
    }

    /** Sends a customer message and returns the bot's next reply. */
    private String say(String text) throws Exception {
        return sayAndCollect(text, 1).getFirst();
    }

    /** Sends a customer message and returns the next {@code count} messages the customer receives. */
    private List<String> sayAndCollect(String text, int count) throws Exception {
        int before = whatsapp.sentTo(customer).size();
        api.whatsappMessage(tenant.instanceName(), customer, text);
        await().atMost(Duration.ofSeconds(20)).until(() -> whatsapp.sentTo(customer).size() >= before + count);
        return whatsapp.sentTo(customer).subList(before, before + count).stream()
                .map(RecordingMessagingGateway.Sent::text).toList();
    }
}
