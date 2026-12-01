package com.kenvia.platform.entrypoint.kafka;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kenvia.platform.core.domain.messaging.InboundMessageReceived;
import com.kenvia.platform.core.usecase.messaging.RegisterInboundMessageUseCase;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Consumes {@code messages.inbound}: stores the message and schedules the debounced reply. Stateless. */
@Component
public class InboundMessageConsumer {

    private final RegisterInboundMessageUseCase registerInbound;
    private final ObjectMapper json;

    public InboundMessageConsumer(RegisterInboundMessageUseCase registerInbound, ObjectMapper json) {
        this.registerInbound = registerInbound;
        this.json = json;
    }

    @KafkaListener(topics = "${kenvia.messaging.topics.inbound}", groupId = "kenvia-conversation")
    public void consume(ConsumerRecord<String, String> record) {
        InboundMessageReceived event = read(record.value());
        MDC.put("tenantId", event.tenantId().toString());
        try {
            registerInbound.execute(event);
        } finally {
            MDC.remove("tenantId");
        }
    }

    private InboundMessageReceived read(String value) {
        try {
            return json.readValue(value, InboundMessageReceived.class);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Malformed inbound message event", e);
        }
    }
}
