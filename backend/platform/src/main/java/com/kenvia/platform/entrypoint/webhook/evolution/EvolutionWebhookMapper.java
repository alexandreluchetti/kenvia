package com.kenvia.platform.entrypoint.webhook.evolution;

import com.fasterxml.jackson.databind.JsonNode;
import com.kenvia.platform.core.domain.messaging.ChannelStatus;
import com.kenvia.platform.core.domain.messaging.MessagingProvider;
import com.kenvia.platform.core.usecase.messaging.ReceiveWebhookMessageUseCase;

import java.time.Instant;
import java.util.Optional;

/**
 * Translates Evolution API v2 webhook payloads into use case commands. Ignores what the bot must not answer:
 * messages sent by the business itself ({@code fromMe}), groups, status broadcasts and newsletters.
 */
final class EvolutionWebhookMapper {

    static final String EVENT_MESSAGES_UPSERT = "messages.upsert";
    static final String EVENT_CONNECTION_UPDATE = "connection.update";

    private EvolutionWebhookMapper() {
    }

    static Optional<ReceiveWebhookMessageUseCase.Command> toMessageCommand(JsonNode payload) {
        String instance = text(payload, "instance");
        JsonNode data = payload.path("data");
        JsonNode key = data.path("key");
        String externalId = text(key, "id");
        String remoteJid = text(key, "remoteJid");
        if (instance == null || externalId == null || remoteJid == null || key.path("fromMe").asBoolean(false)) {
            return Optional.empty();
        }
        if (remoteJid.endsWith("@g.us") || remoteJid.endsWith("@broadcast") || remoteJid.endsWith("@newsletter")) {
            return Optional.empty();
        }
        // Newer WhatsApp versions address users by LID; the phone number then comes in an alternative field.
        String jid = remoteJid.endsWith("@lid")
                ? firstNonNull(text(key, "remoteJidAlt"), text(key, "senderPn"), remoteJid)
                : remoteJid;
        String phone = jid.substring(0, jid.indexOf('@') < 0 ? jid.length() : jid.indexOf('@')).replaceAll("\\D", "");
        if (phone.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new ReceiveWebhookMessageUseCase.Command(MessagingProvider.EVOLUTION, instance, externalId,
                phone, text(data, "pushName"), messageText(data), timestamp(data)));
    }

    static Optional<ChannelStatus> toChannelStatus(JsonNode payload) {
        return switch (String.valueOf(text(payload.path("data"), "state"))) {
            case "open" -> Optional.of(ChannelStatus.CONNECTED);
            case "close" -> Optional.of(ChannelStatus.DISCONNECTED);
            case "connecting" -> Optional.of(ChannelStatus.PENDING);
            default -> Optional.empty();
        };
    }

    private static String messageText(JsonNode data) {
        JsonNode message = data.path("message");
        String text = firstNonNull(text(message, "conversation"), text(message.path("extendedTextMessage"), "text"),
                text(message.path("imageMessage"), "caption"), text(message.path("videoMessage"), "caption"));
        if (text != null && !text.isBlank()) {
            return text;
        }
        String type = text(data, "messageType");
        return "[mensagem não suportada: " + (type == null ? "desconhecida" : type) + "]";
    }

    private static Instant timestamp(JsonNode data) {
        JsonNode ts = data.get("messageTimestamp");
        if (ts == null || ts.isNull()) {
            return null;
        }
        long seconds = ts.isNumber() ? ts.asLong() : Long.parseLong(ts.asText("0"));
        return seconds > 0 ? Instant.ofEpochSecond(seconds) : null;
    }

    static String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value == null || value.isNull() || value.isMissingNode() ? null : value.asText();
    }

    @SafeVarargs
    private static <T> T firstNonNull(T... values) {
        for (T value : values) {
            if (value != null) {
                return value;
            }
        }
        return null;
    }
}
