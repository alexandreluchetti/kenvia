package com.kenvia.platform.entrypoint.webhook.mercadopago;

import com.fasterxml.jackson.databind.JsonNode;
import com.kenvia.platform.core.usecase.payment.ProcessPaymentNotificationUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;

/**
 * Receives Mercado Pago notifications ({@code notification_url} of each charge). Authenticated by the shared token
 * in the URL and, when the webhook secret is configured, by the {@code x-signature} HMAC. Only "payment changed"
 * notifications matter; the payment itself is then read from Mercado Pago's API by the use case (ADR 0008).
 * Answers 2xx for irrelevant notifications so they are not retried, and 5xx when Mercado Pago could not be read,
 * so it retries later.
 */
@RestController
@RequestMapping("/webhooks/mercadopago")
public class MercadoPagoWebhookController {

    private static final Logger log = LoggerFactory.getLogger(MercadoPagoWebhookController.class);

    private final ProcessPaymentNotificationUseCase processNotification;
    private final byte[] expectedToken;
    private final String signatureSecret;

    public MercadoPagoWebhookController(ProcessPaymentNotificationUseCase processNotification,
                                        @Value("${kenvia.payments.webhook-token}") String webhookToken,
                                        @Value("${kenvia.payments.mercadopago.webhook-secret:}") String secret) {
        this.processNotification = processNotification;
        this.expectedToken = webhookToken.getBytes(StandardCharsets.UTF_8);
        this.signatureSecret = secret;
    }

    @PostMapping
    public ResponseEntity<Map<String, String>> receive(
            @RequestParam(name = "token", required = false) String token,
            @RequestParam(name = "data.id", required = false) String queryDataId,
            @RequestParam(name = "type", required = false) String queryType,
            @RequestParam(name = "topic", required = false) String topic,
            @RequestParam(name = "id", required = false) String legacyId,
            @RequestHeader(name = "x-signature", required = false) String signature,
            @RequestHeader(name = "x-request-id", required = false) String requestId,
            @RequestBody(required = false) JsonNode body) {
        if (token == null || !MessageDigest.isEqual(expectedToken, token.getBytes(StandardCharsets.UTF_8))) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (signatureSecret != null && !signatureSecret.isBlank()
                && !MercadoPagoSignature.isValid(signatureSecret, signature, requestId, queryDataId)) {
            log.warn("Mercado Pago notification with invalid signature (request {})", requestId);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        String type = first(queryType, body == null ? null : text(body.path("type")), topic);
        if (!"payment".equals(type)) {
            return ResponseEntity.ok(Map.of("result", "IGNORED"));
        }
        String paymentId = first(queryDataId, body == null ? null : text(body.path("data").path("id")), legacyId);
        ProcessPaymentNotificationUseCase.Result result = processNotification.execute(paymentId);
        if (result != ProcessPaymentNotificationUseCase.Result.IGNORED) {
            log.info("Mercado Pago payment {}: {}", paymentId, result);
        }
        return ResponseEntity.ok(Map.of("result", result.name()));
    }

    private static String first(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }

    private static String text(JsonNode node) {
        return node.isMissingNode() || node.isNull() ? null : node.asText();
    }
}
