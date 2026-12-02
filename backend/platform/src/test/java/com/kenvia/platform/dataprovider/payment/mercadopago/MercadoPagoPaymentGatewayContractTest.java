package com.kenvia.platform.dataprovider.payment.mercadopago;

import com.kenvia.api.payment.ChargeMethod;
import com.kenvia.api.payment.ChargeStatus;
import com.kenvia.api.payment.PaymentUnavailableException;
import com.kenvia.platform.core.domain.payment.Charge;
import com.kenvia.platform.core.domain.payment.ProviderCharge;
import com.kenvia.platform.core.domain.payment.ProviderPayment;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Contract of the Mercado Pago adapter: requests follow the public REST API (v1 payments and checkout preferences)
 * and responses are trimmed versions of the documented payloads.
 */
class MercadoPagoPaymentGatewayContractTest {

    private static final String BASE = "https://api.mercadopago.test";
    private static final String WEBHOOK = "https://kenvia.example/webhooks/mercadopago?token=secret-token-123456";
    private static final Instant NOW = Instant.parse("2026-12-02T15:00:00Z");
    private static final UUID CHARGE_ID = UUID.fromString("7f1c3c56-1f7a-4d3e-9a43-5b0b1d2f9c10");

    private MockRestServiceServer server;
    private MercadoPagoPaymentGateway gateway;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE)
                .defaultHeader("Authorization", "Bearer TEST-token");
        server = MockRestServiceServer.bindTo(builder).build();
        gateway = new MercadoPagoPaymentGateway(builder.build(), WEBHOOK, "cliente-{phone}@example.com",
                Duration.ofMinutes(30), Duration.ofHours(2), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void pixChargeReturnsTheCopyAndPasteCode() {
        server.expect(requestTo(BASE + "/v1/payments")).andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer TEST-token"))
                .andExpect(header("X-Idempotency-Key", CHARGE_ID.toString()))
                .andExpect(content().json("""
                        {"transaction_amount":49.00,"description":"Pedido nº 1 — Marmitaria da Ana",
                         "payment_method_id":"pix","external_reference":"%s",
                         "date_of_expiration":"2026-12-02T15:30:00.000Z",
                         "payer":{"email":"cliente-5521900000001@example.com","first_name":"Ana"},
                         "notification_url":"%s"}""".formatted(CHARGE_ID, WEBHOOK), true))
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON).body("""
                        {"id":1325435641,"status":"pending","status_detail":"pending_waiting_transfer",
                         "transaction_amount":49,"external_reference":"%s",
                         "date_of_expiration":"2026-12-02T11:30:00.000-04:00",
                         "point_of_interaction":{"type":"PIX","transaction_data":{
                           "qr_code":"00020126580014br.gov.bcb.pix0136abc5204000053039865404",
                           "qr_code_base64":"iVBORw0KGgo=",
                           "ticket_url":"https://www.mercadopago.com.br/payments/1325435641/ticket"}}}"""
                        .formatted(CHARGE_ID)));

        ProviderCharge created = gateway.create(charge(ChargeMethod.PIX), "+55 21 90000-0001", "Ana");

        assertThat(created.providerPaymentId()).isEqualTo("1325435641");
        assertThat(created.pixCopyPaste()).startsWith("000201");
        assertThat(created.pixQrCodeBase64()).isEqualTo("iVBORw0KGgo=");
        assertThat(created.checkoutUrl()).contains("/ticket");
        assertThat(created.expiresAt()).isEqualTo(Instant.parse("2026-12-02T15:30:00Z"));
        server.verify();
    }

    @Test
    void cardLinkReturnsTheCheckoutUrl() {
        server.expect(requestTo(BASE + "/checkout/preferences")).andExpect(method(HttpMethod.POST))
                .andExpect(content().json("""
                        {"items":[{"id":"%s","title":"Pedido nº 1 — Marmitaria da Ana","quantity":1,
                                   "currency_id":"BRL","unit_price":49.00}],
                         "external_reference":"%s","expires":true,
                         "expiration_date_to":"2026-12-02T17:00:00.000Z",
                         "notification_url":"%s"}""".formatted(CHARGE_ID, CHARGE_ID, WEBHOOK)))
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON).body("""
                        {"id":"123-abc","init_point":"https://www.mercadopago.com.br/checkout/v1/redirect?pref_id=123-abc",
                         "sandbox_init_point":"https://sandbox.mercadopago.com.br/checkout/v1/redirect?pref_id=123-abc"}"""));

        ProviderCharge created = gateway.create(charge(ChargeMethod.CARD_LINK), "5521900000001", null);

        assertThat(created.providerPaymentId()).isNull();
        assertThat(created.checkoutUrl()).endsWith("pref_id=123-abc");
        assertThat(created.expiresAt()).isEqualTo(Instant.parse("2026-12-02T17:00:00Z"));
    }

    @Test
    void providerErrorsBecomePaymentUnavailable() {
        server.expect(requestTo(BASE + "/v1/payments")).andRespond(withStatus(HttpStatus.UNAUTHORIZED)
                .contentType(MediaType.APPLICATION_JSON).body("{\"message\":\"invalid access token\"}"));

        assertThatThrownBy(() -> gateway.create(charge(ChargeMethod.PIX), "5521900000001", "Ana"))
                .isInstanceOf(PaymentUnavailableException.class);
    }

    @Test
    void readsPaymentsAsTheSourceOfTruth() {
        server.expect(requestTo(BASE + "/v1/payments/1325435641")).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"id":1325435641,"status":"approved","status_detail":"accredited",
                         "transaction_amount":49.0,"external_reference":"%s"}""".formatted(CHARGE_ID),
                        MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE + "/v1/payments/999")).andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThat(gateway.findPayment("1325435641")).contains(
                new ProviderPayment("1325435641", CHARGE_ID.toString(), ChargeStatus.PAID, 4900));
        assertThat(gateway.findPayment("999")).isEmpty();
        assertThat(gateway.findPayment("../users/me")).isEmpty(); // never reaches the API
        server.verify();
    }

    @Test
    void mapsStatusesAndAmounts() {
        assertThat(MercadoPagoPaymentGateway.status("approved")).isEqualTo(ChargeStatus.PAID);
        assertThat(MercadoPagoPaymentGateway.status("in_process")).isEqualTo(ChargeStatus.PENDING);
        assertThat(MercadoPagoPaymentGateway.status("cancelled")).isEqualTo(ChargeStatus.FAILED);
        assertThat(MercadoPagoPaymentGateway.status("rejected")).isEqualTo(ChargeStatus.FAILED);
        assertThat(MercadoPagoPaymentGateway.status("charged_back")).isEqualTo(ChargeStatus.REFUNDED);
        assertThat(MercadoPagoPaymentGateway.amount(4905)).isEqualByComparingTo("49.05");
        assertThat(MercadoPagoPaymentGateway.cents(new BigDecimal("18.1"))).isEqualTo(1810);
    }

    private static Charge charge(ChargeMethod method) {
        return new Charge(CHARGE_ID, UUID.randomUUID(), UUID.randomUUID(), method, ChargeStatus.PENDING, 4900,
                "Pedido nº 1 — Marmitaria da Ana", null, null, null, null, null, NOW);
    }
}
