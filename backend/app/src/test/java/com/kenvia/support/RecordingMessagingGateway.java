package com.kenvia.support;

import com.kenvia.platform.core.domain.messaging.ChannelConnection;
import com.kenvia.platform.core.domain.messaging.ChannelStatus;
import com.kenvia.platform.core.gateway.MessagingGateway;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/** Fake WhatsApp provider for integration tests: records what would be sent. */
public class RecordingMessagingGateway implements MessagingGateway {

    public record Sent(String instanceName, String customerPhone, String text) {
    }

    private final List<Sent> sent = new CopyOnWriteArrayList<>();
    private final List<String> provisioned = new CopyOnWriteArrayList<>();

    @Override
    public ChannelConnection provision(String instanceName, String webhookUrl) {
        provisioned.add(instanceName + " -> " + webhookUrl);
        return new ChannelConnection(instanceName, ChannelStatus.PENDING, "data:image/png;base64,FAKEQR", null);
    }

    @Override
    public String sendText(String instanceName, String customerPhone, String text) {
        sent.add(new Sent(instanceName, customerPhone, text));
        return "FAKE-" + UUID.randomUUID();
    }

    public List<Sent> sentTo(String customerPhone) {
        return sent.stream().filter(s -> s.customerPhone().equals(customerPhone)).toList();
    }

    public List<String> provisioned() {
        return List.copyOf(provisioned);
    }

    @TestConfiguration(proxyBeanMethods = false)
    public static class Config {

        @Bean
        @Primary
        RecordingMessagingGateway recordingMessagingGateway() {
            return new RecordingMessagingGateway();
        }
    }
}
