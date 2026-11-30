package com.kenvia.platform.entrypoint.webhook.evolution;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kenvia.platform.core.domain.messaging.ChannelStatus;
import com.kenvia.platform.core.domain.messaging.MessagingProvider;
import com.kenvia.platform.core.usecase.messaging.ReceiveWebhookMessageUseCase;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class EvolutionWebhookMapperTest {

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void mapsPlainTextMessage() throws Exception {
        ReceiveWebhookMessageUseCase.Command command = EvolutionWebhookMapper.toMessageCommand(json.readTree("""
                {"event":"messages.upsert","instance":"kenvia-ana",
                 "data":{"key":{"remoteJid":"5511999990000@s.whatsapp.net","fromMe":false,"id":"3EB0A1"},
                         "pushName":"João","message":{"conversation":"Oi, tudo bem?"},
                         "messageType":"conversation","messageTimestamp":1764504000}}
                """)).orElseThrow();

        assertThat(command.provider()).isEqualTo(MessagingProvider.EVOLUTION);
        assertThat(command.instanceName()).isEqualTo("kenvia-ana");
        assertThat(command.externalId()).isEqualTo("3EB0A1");
        assertThat(command.customerPhone()).isEqualTo("5511999990000");
        assertThat(command.customerName()).isEqualTo("João");
        assertThat(command.text()).isEqualTo("Oi, tudo bem?");
        assertThat(command.sentAt()).isEqualTo(Instant.ofEpochSecond(1764504000));
    }

    @Test
    void mapsExtendedTextAndStringTimestamp() throws Exception {
        ReceiveWebhookMessageUseCase.Command command = EvolutionWebhookMapper.toMessageCommand(json.readTree("""
                {"event":"messages.upsert","instance":"kenvia-ana",
                 "data":{"key":{"remoteJid":"5511999990000@s.whatsapp.net","fromMe":false,"id":"X2"},
                         "message":{"extendedTextMessage":{"text":"quero marmita"}},"messageTimestamp":"1764504000"}}
                """)).orElseThrow();

        assertThat(command.text()).isEqualTo("quero marmita");
        assertThat(command.sentAt()).isEqualTo(Instant.ofEpochSecond(1764504000));
    }

    @Test
    void usesAlternativeJidWhenAddressedByLid() throws Exception {
        ReceiveWebhookMessageUseCase.Command command = EvolutionWebhookMapper.toMessageCommand(json.readTree("""
                {"event":"messages.upsert","instance":"kenvia-ana",
                 "data":{"key":{"remoteJid":"123456789@lid","remoteJidAlt":"5511988887777@s.whatsapp.net",
                                "fromMe":false,"id":"X3"},"message":{"conversation":"oi"}}}
                """)).orElseThrow();

        assertThat(command.customerPhone()).isEqualTo("5511988887777");
    }

    @Test
    void unsupportedMediaBecomesPlaceholder() throws Exception {
        ReceiveWebhookMessageUseCase.Command command = EvolutionWebhookMapper.toMessageCommand(json.readTree("""
                {"event":"messages.upsert","instance":"kenvia-ana",
                 "data":{"key":{"remoteJid":"5511999990000@s.whatsapp.net","fromMe":false,"id":"X4"},
                         "message":{"audioMessage":{}},"messageType":"audioMessage"}}
                """)).orElseThrow();

        assertThat(command.text()).isEqualTo("[mensagem não suportada: audioMessage]");
    }

    @Test
    void ignoresOwnMessagesGroupsAndBroadcasts() throws Exception {
        assertThat(EvolutionWebhookMapper.toMessageCommand(payload("5511999990000@s.whatsapp.net", true))).isEmpty();
        assertThat(EvolutionWebhookMapper.toMessageCommand(payload("120363000000@g.us", false))).isEmpty();
        assertThat(EvolutionWebhookMapper.toMessageCommand(payload("status@broadcast", false))).isEmpty();
    }

    @Test
    void mapsConnectionUpdates() throws Exception {
        assertThat(EvolutionWebhookMapper.toChannelStatus(json.readTree("""
                {"event":"connection.update","instance":"kenvia-ana","data":{"state":"open"}}"""))).contains(
                ChannelStatus.CONNECTED);
        assertThat(EvolutionWebhookMapper.toChannelStatus(json.readTree("""
                {"event":"connection.update","instance":"kenvia-ana","data":{"state":"close"}}"""))).contains(
                ChannelStatus.DISCONNECTED);
    }

    private JsonNode payload(String remoteJid, boolean fromMe) throws Exception {
        return json.readTree("""
                {"event":"messages.upsert","instance":"kenvia-ana",
                 "data":{"key":{"remoteJid":"%s","fromMe":%s,"id":"X"},"message":{"conversation":"oi"}}}
                """.formatted(remoteJid, fromMe));
    }
}
