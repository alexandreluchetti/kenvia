package com.kenvia.platform.dataprovider.payment.mercadopago;

import com.fasterxml.jackson.databind.JsonNode;
import com.kenvia.api.payment.ChargeMethod;
import com.kenvia.api.payment.ChargeStatus;
import com.kenvia.api.payment.PaymentUnavailableException;
import com.kenvia.platform.core.domain.payment.Charge;
import com.kenvia.platform.core.domain.payment.ProviderCharge;
import com.kenvia.platform.core.domain.payment.ProviderPayment;
import com.kenvia.platform.core.gateway.PaymentProviderGateway;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Mercado Pago REST API (works the same with test credentials, i.e. the sandbox):
 * <ul>
 *   <li>Pix: {@code POST /v1/payments} with {@code payment_method_id = pix} returns the QR code and the
 *   "copia e cola" code right away;</li>
 *   <li>card link: {@code POST /checkout/preferences} returns the checkout URL; the payment only exists once the
 *   customer pays;</li>
 *   <li>notifications: {@code GET /v1/payments/{id}} is the source of truth (status, amount, external reference).</li>
 * </ul>
 * Our charge id goes as {@code external_reference} and as {@code X-Idempotency-Key}.
 */
public class MercadoPagoPaymentGateway implements PaymentProviderGateway {

    private static final DateTimeFormatter MP_DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSXXX");

    private final RestClient client;
    private final String notificationUrl;
    private final String payerEmailTemplate;
    private final Duration pixExpiration;
    private final Duration cardLinkExpiration;
    private final Clock clock;

    /**
     * @param notificationUrl    public URL of our webhook, including its token (null = rely on the account's
     *                           webhook configured in the Mercado Pago panel)
     * @param payerEmailTemplate Pix requires a payer e-mail; {@code {phone}} is replaced by the customer's phone
     */
    public MercadoPagoPaymentGateway(RestClient client, String notificationUrl, String payerEmailTemplate,
                                     Duration pixExpiration, Duration cardLinkExpiration, Clock clock) {
        this.client = client;
        this.notificationUrl = notificationUrl;
        this.payerEmailTemplate = payerEmailTemplate;
        this.pixExpiration = pixExpiration;
        this.cardLinkExpiration = cardLinkExpiration;
        this.clock = clock;
    }

    @Override
    public ProviderCharge create(Charge charge, String payerPhone, String payerName) {
        try {
            return charge.method() == ChargeMethod.PIX ? createPix(charge, payerPhone, payerName)
                    : createCardLink(charge);
        } catch (RestClientException e) {
            throw new PaymentUnavailableException("Mercado Pago refused or failed to create charge " + charge.id()
                    + ": " + e.getMessage(), e);
        }
    }

    private ProviderCharge createPix(Charge charge, String payerPhone, String payerName) {
        Instant expiresAt = clock.instant().plus(pixExpiration);
        Map<String, Object> payer = new LinkedHashMap<>();
        payer.put("email", payerEmailTemplate.replace("{phone}", digits(payerPhone)));
        if (payerName != null && !payerName.isBlank()) {
            payer.put("first_name", payerName.strip());
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("transaction_amount", amount(charge.amountCents()));
        body.put("description", charge.description());
        body.put("payment_method_id", "pix");
        body.put("external_reference", charge.id().toString());
        body.put("date_of_expiration", MP_DATE.format(expiresAt.atOffset(ZoneOffset.UTC)));
        body.put("payer", payer);
        putNotificationUrl(body);

        JsonNode response = client.post().uri("/v1/payments")
                .header("X-Idempotency-Key", charge.id().toString())
                .body(body).retrieve().body(JsonNode.class);
        JsonNode data = response.path("point_of_interaction").path("transaction_data");
        String copyPaste = text(data, "qr_code");
        if (copyPaste == null) {
            throw new PaymentUnavailableException("Mercado Pago did not return the Pix code for charge " + charge.id());
        }
        return new ProviderCharge(text(response, "id"), copyPaste, text(data, "qr_code_base64"),
                text(data, "ticket_url"), date(response, "date_of_expiration").orElse(expiresAt));
    }

    private ProviderCharge createCardLink(Charge charge) {
        Instant now = clock.instant();
        Instant expiresAt = now.plus(cardLinkExpiration);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("items", List.of(Map.of("id", charge.id().toString(), "title", charge.description(),
                "quantity", 1, "currency_id", "BRL", "unit_price", amount(charge.amountCents()))));
        body.put("external_reference", charge.id().toString());
        body.put("expires", true);
        body.put("expiration_date_from", MP_DATE.format(now.atOffset(ZoneOffset.UTC)));
        body.put("expiration_date_to", MP_DATE.format(expiresAt.atOffset(ZoneOffset.UTC)));
        // card only: Pix has its own flow; boleto and ATM do not fit a meal delivery
        body.put("payment_methods", Map.of("excluded_payment_types",
                List.of(Map.of("id", "ticket"), Map.of("id", "atm"), Map.of("id", "bank_transfer"))));
        putNotificationUrl(body);

        JsonNode response = client.post().uri("/checkout/preferences")
                .header("X-Idempotency-Key", charge.id().toString())
                .body(body).retrieve().body(JsonNode.class);
        String url = text(response, "init_point");
        if (url == null) {
            throw new PaymentUnavailableException("Mercado Pago did not return the checkout link for " + charge.id());
        }
        return new ProviderCharge(null, null, null, url, expiresAt);
    }

    @Override
    public Optional<ProviderPayment> findPayment(String providerPaymentId) {
        if (!providerPaymentId.matches("\\d{1,30}")) {
            return Optional.empty(); // Mercado Pago payment ids are numeric; never put anything else in the URL
        }
        JsonNode payment;
        try {
            payment = client.get().uri("/v1/payments/{id}", providerPaymentId).retrieve().body(JsonNode.class);
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode() == HttpStatus.NOT_FOUND) {
                return Optional.empty();
            }
            throw e;
        }
        return Optional.of(new ProviderPayment(text(payment, "id"), text(payment, "external_reference"),
                status(text(payment, "status")), cents(payment.path("transaction_amount").decimalValue())));
    }

    /** Mercado Pago statuses -> ours. Unknown statuses count as still pending. */
    static ChargeStatus status(String mercadoPago) {
        return switch (mercadoPago == null ? "" : mercadoPago) {
            case "approved" -> ChargeStatus.PAID;
            case "rejected", "cancelled" -> ChargeStatus.FAILED;
            case "refunded", "charged_back" -> ChargeStatus.REFUNDED;
            default -> ChargeStatus.PENDING; // pending, in_process, authorized, in_mediation
        };
    }

    static BigDecimal amount(long cents) {
        return BigDecimal.valueOf(cents, 2);
    }

    static long cents(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP).movePointRight(2).longValueExact();
    }

    private void putNotificationUrl(Map<String, Object> body) {
        if (notificationUrl != null && !notificationUrl.isBlank()) {
            body.put("notification_url", notificationUrl);
        }
    }

    private static String digits(String phone) {
        return phone == null ? "cliente" : phone.replaceAll("\\D", "");
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isMissingNode() || value.isNull() || value.asText().isBlank() ? null : value.asText();
    }

    private static Optional<Instant> date(JsonNode node, String field) {
        String value = text(node, field);
        try {
            return value == null ? Optional.empty() : Optional.of(OffsetDateTime.parse(value).toInstant());
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }
}
