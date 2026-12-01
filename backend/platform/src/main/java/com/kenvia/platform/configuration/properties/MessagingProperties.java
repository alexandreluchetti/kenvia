package com.kenvia.platform.configuration.properties;

import com.kenvia.platform.core.domain.messaging.MessagingProvider;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * @param provider       active WhatsApp provider
 * @param webhookBaseUrl public base URL of this app as seen by the provider (e.g. http://app:8080 in compose)
 * @param webhookToken   shared secret appended to the webhook URL (env {@code KENVIA_WEBHOOK_TOKEN})
 * @param typingDelay    "typing..." time shown before each bot message
 */
@ConfigurationProperties("kenvia.messaging")
public record MessagingProperties(
        @DefaultValue("EVOLUTION") MessagingProvider provider,
        String webhookBaseUrl,
        String webhookToken,
        @DefaultValue("1200ms") Duration typingDelay,
        @DefaultValue Evolution evolution,
        @DefaultValue Topics topics) {

    public MessagingProperties {
        if (webhookToken == null || webhookToken.length() < 16) {
            throw new IllegalStateException(
                    "kenvia.messaging.webhook-token (KENVIA_WEBHOOK_TOKEN) must be set with at least 16 characters");
        }
        if (webhookBaseUrl == null || webhookBaseUrl.isBlank()) {
            throw new IllegalStateException("kenvia.messaging.webhook-base-url (KENVIA_WEBHOOK_BASE_URL) must be set");
        }
    }

    public String evolutionWebhookUrl() {
        String base = webhookBaseUrl.endsWith("/") ? webhookBaseUrl.substring(0, webhookBaseUrl.length() - 1)
                : webhookBaseUrl;
        return base + "/webhooks/evolution?token=" + webhookToken;
    }

    /** @param apiKey global Evolution API key (env {@code EVOLUTION_API_KEY}) */
    public record Evolution(@DefaultValue("http://localhost:8081") String baseUrl, String apiKey,
                            @DefaultValue("10s") Duration timeout) {
    }

    public record Topics(@DefaultValue("messages.inbound") String inbound,
                         @DefaultValue("messages.outbound") String outbound,
                         @DefaultValue("3") int partitions,
                         @DefaultValue("1") short replicas,
                         @DefaultValue("10s") Duration sendTimeout) {
    }
}
