package com.kenvia.platform.configuration.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * @param webhookBaseUrl public base URL the payment provider uses to reach this app (must be reachable from the
 *                       internet, e.g. a tunnel in local dev). Blank = no notification URL is sent with charges.
 * @param webhookToken   shared secret appended to the payment webhook URL (defaults to the messaging one)
 */
@ConfigurationProperties("kenvia.payments")
public record PaymentProperties(String webhookBaseUrl, String webhookToken,
                                @DefaultValue MercadoPago mercadopago) {

    public PaymentProperties {
        if (webhookToken == null || webhookToken.length() < 16) {
            throw new IllegalStateException(
                    "kenvia.payments.webhook-token (KENVIA_PAYMENT_WEBHOOK_TOKEN) must have at least 16 characters");
        }
    }

    /** Notification URL sent with each charge; null when no public base URL is configured. */
    public String mercadoPagoWebhookUrl() {
        if (webhookBaseUrl == null || webhookBaseUrl.isBlank()) {
            return null;
        }
        String base = webhookBaseUrl.endsWith("/") ? webhookBaseUrl.substring(0, webhookBaseUrl.length() - 1)
                : webhookBaseUrl;
        return base + "/webhooks/mercadopago?token=" + webhookToken;
    }

    /**
     * @param accessToken        application access token (env {@code MERCADOPAGO_ACCESS_TOKEN}; test credentials use
     *                           the sandbox). Blank = online payments unavailable.
     * @param webhookSecret      secret to validate {@code x-signature} (env {@code MERCADOPAGO_WEBHOOK_SECRET})
     * @param payerEmailTemplate Pix requires a payer e-mail; {@code {phone}} is replaced by the customer's phone
     *                           (the default uses the reserved example.com domain, so nothing is ever delivered)
     */
    public record MercadoPago(@DefaultValue("https://api.mercadopago.com") String baseUrl, String accessToken,
                              String webhookSecret, @DefaultValue("10s") Duration timeout,
                              @DefaultValue("30m") Duration pixExpiration,
                              @DefaultValue("2h") Duration cardLinkExpiration,
                              @DefaultValue("cliente-{phone}@example.com") String payerEmailTemplate) {

        public boolean configured() {
            return accessToken != null && !accessToken.isBlank();
        }
    }
}
