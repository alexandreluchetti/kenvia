package com.kenvia.platform.entrypoint.kafka;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kenvia.platform.core.domain.messaging.OutboundMessageRequested;
import com.kenvia.platform.core.usecase.messaging.SendOutboundMessageUseCase;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Consumes {@code messages.outbound}: delivers the message through the WhatsApp provider. Stateless. */
@Component
public class OutboundMessageConsumer {

    private final SendOutboundMessageUseCase sendOutbound;
    private final ObjectMapper json;

    public OutboundMessageConsumer(SendOutboundMessageUseCase sendOutbound, ObjectMapper json) {
        this.sendOutbound = sendOutbound;
        this.json = json;
    }

    @KafkaListener(topics = "${kenvia.messaging.topics.outbound}", groupId = "kenvia-outbound")
    public void consume(ConsumerRecord<String, String> record) {
        OutboundMessageRequested event = read(record.value());
        MDC.put("tenantId", event.tenantId().toString());
        MDC.put("conversationId", event.conversationId().toString());
        try {
            sendOutbound.execute(event);
        } finally {
            MDC.remove("tenantId");
            MDC.remove("conversationId");
        }
    }

    private OutboundMessageRequested read(String value) {
        try {
            return json.readValue(value, OutboundMessageRequested.class);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Malformed outbound message event", e);
        }
    }
}
