package com.kenvia.platform.entrypoint.webhook.evolution;

import com.fasterxml.jackson.databind.JsonNode;
import com.kenvia.platform.core.usecase.messaging.ReceiveWebhookMessageUseCase;
import com.kenvia.platform.core.usecase.messaging.UpdateChannelConnectionUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;

/**
 * Receives Evolution API events. Authenticated by a shared secret in the URL ({@code ?token=}), configured on
 * the instance webhook when the channel is provisioned. Always answers 2xx for well-formed but irrelevant events
 * so the provider does not retry them; idempotency is handled by the use case.
 */
@RestController
@RequestMapping("/webhooks/evolution")
public class EvolutionWebhookController {

    private static final Logger log = LoggerFactory.getLogger(EvolutionWebhookController.class);

    private final ReceiveWebhookMessageUseCase receiveMessage;
    private final UpdateChannelConnectionUseCase updateConnection;
    private final byte[] expectedToken;

    public EvolutionWebhookController(ReceiveWebhookMessageUseCase receiveMessage,
                                      UpdateChannelConnectionUseCase updateConnection,
                                      @Value("${kenvia.messaging.webhook-token}") String webhookToken) {
        this.receiveMessage = receiveMessage;
        this.updateConnection = updateConnection;
        this.expectedToken = webhookToken.getBytes(StandardCharsets.UTF_8);
    }

    @PostMapping
    public ResponseEntity<Map<String, String>> receive(@RequestParam(name = "token", required = false) String token,
                                                       @RequestBody JsonNode payload) {
        if (token == null || !MessageDigest.isEqual(expectedToken, token.getBytes(StandardCharsets.UTF_8))) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        String event = EvolutionWebhookMapper.text(payload, "event");
        if (EvolutionWebhookMapper.EVENT_MESSAGES_UPSERT.equals(event)) {
            String result = EvolutionWebhookMapper.toMessageCommand(payload)
                    .map(receiveMessage::execute)
                    .map(Enum::name)
                    .orElse("IGNORED");
            return ResponseEntity.ok(Map.of("result", result));
        }
        if (EvolutionWebhookMapper.EVENT_CONNECTION_UPDATE.equals(event)) {
            String instance = EvolutionWebhookMapper.text(payload, "instance");
            EvolutionWebhookMapper.toChannelStatus(payload).ifPresent(status -> {
                if (instance != null && updateConnection.execute(instance, status)) {
                    log.info("Channel {} is now {}", instance, status);
                }
            });
            return ResponseEntity.ok(Map.of("result", "OK"));
        }
        return ResponseEntity.ok(Map.of("result", "IGNORED"));
    }
}
