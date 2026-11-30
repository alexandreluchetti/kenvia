package com.kenvia.platform.dataprovider.kafka;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kenvia.platform.core.domain.messaging.InboundMessageReceived;
import com.kenvia.platform.core.domain.messaging.OutboundMessageRequested;
import com.kenvia.platform.core.gateway.MessageEventPublisherGateway;
import org.springframework.kafka.core.KafkaTemplate;

import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Publishes events as JSON. Key = {@code tenantId:customerPhone} (ordering per conversation). */
public class KafkaMessageEventPublisher implements MessageEventPublisherGateway {

    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper json;
    private final String inboundTopic;
    private final String outboundTopic;
    private final Duration sendTimeout;

    public KafkaMessageEventPublisher(KafkaTemplate<String, String> kafka, ObjectMapper json, String inboundTopic,
                                      String outboundTopic, Duration sendTimeout) {
        this.kafka = kafka;
        this.json = json;
        this.inboundTopic = inboundTopic;
        this.outboundTopic = outboundTopic;
        this.sendTimeout = sendTimeout;
    }

    @Override
    public void publish(InboundMessageReceived event) {
        send(inboundTopic, event.partitionKey(), event);
    }

    @Override
    public void publish(OutboundMessageRequested event) {
        send(outboundTopic, event.partitionKey(), event);
    }

    private void send(String topic, String key, Object event) {
        try {
            kafka.send(topic, key, json.writeValueAsString(event)).get(sendTimeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialize " + event.getClass().getSimpleName(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while publishing to " + topic, e);
        } catch (ExecutionException | TimeoutException e) {
            throw new IllegalStateException("Could not publish to " + topic, e);
        }
    }
}
