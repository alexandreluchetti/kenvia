package com.kenvia.platform.dataprovider.messaging.evolution;

import com.fasterxml.jackson.databind.JsonNode;
import com.kenvia.platform.core.domain.messaging.ChannelConnection;
import com.kenvia.platform.core.domain.messaging.ChannelStatus;
import com.kenvia.platform.core.exception.MessagingProviderException;
import com.kenvia.platform.core.gateway.MessagingGateway;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.List;
import java.util.Map;

/**
 * Adapter for Evolution API v2 (unofficial WhatsApp API, Baileys). FOR TESTS ONLY: numbers may be banned.
 * The {@link RestClient} must carry the base URL and the global {@code apikey} header.
 */
public class EvolutionMessagingGateway implements MessagingGateway {

    private final RestClient client;
    private final int typingDelayMillis;

    public EvolutionMessagingGateway(RestClient client, int typingDelayMillis) {
        this.client = client;
        this.typingDelayMillis = typingDelayMillis;
    }

    @Override
    public ChannelConnection provision(String instanceName, String webhookUrl) {
        try {
            String state = connectionState(instanceName);
            if (state == null) {
                client.post().uri("/instance/create")
                        .body(Map.of("instanceName", instanceName, "qrcode", true, "integration", "WHATSAPP-BAILEYS"))
                        .retrieve().toBodilessEntity();
            }
            client.post().uri("/webhook/set/{instance}", instanceName)
                    .body(Map.of("webhook", Map.of(
                            "enabled", true,
                            "url", webhookUrl,
                            "byEvents", false,
                            "base64", false,
                            "events", List.of("MESSAGES_UPSERT", "CONNECTION_UPDATE"))))
                    .retrieve().toBodilessEntity();

            if ("open".equals(state)) {
                return ChannelConnection.connected(instanceName);
            }
            JsonNode qr = client.get().uri("/instance/connect/{instance}", instanceName)
                    .retrieve().body(JsonNode.class);
            return new ChannelConnection(instanceName, ChannelStatus.PENDING, text(qr, "base64"), text(qr, "pairingCode"));
        } catch (RestClientException e) {
            throw failure("provision instance " + instanceName, e);
        }
    }

    @Override
    public String sendText(String instanceName, String customerPhone, String text) {
        try {
            JsonNode response = client.post().uri("/message/sendText/{instance}", instanceName)
                    .body(Map.of("number", customerPhone, "text", text, "delay", typingDelayMillis))
                    .retrieve().body(JsonNode.class);
            String id = response == null ? null : text(response.path("key"), "id");
            if (id == null) {
                throw new MessagingProviderException("Evolution sendText returned no message id");
            }
            return id;
        } catch (RestClientException e) {
            throw failure("send message via " + instanceName, e);
        }
    }

    /** @return "open", "connecting", "close"... or null when the instance does not exist */
    private String connectionState(String instanceName) {
        try {
            JsonNode body = client.get().uri("/instance/connectionState/{instance}", instanceName)
                    .retrieve().body(JsonNode.class);
            return body == null ? null : text(body.path("instance"), "state");
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode() == HttpStatus.NOT_FOUND) {
                return null;
            }
            throw e;
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    private static MessagingProviderException failure(String action, RestClientException e) {
        String detail = e instanceof RestClientResponseException r
                ? r.getStatusCode().value() + " " + r.getResponseBodyAsString()
                : e.getMessage();
        return new MessagingProviderException("Evolution API failed to " + action + ": " + detail, e);
    }
}
