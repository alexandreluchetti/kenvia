package com.kenvia.platform.dataprovider.messaging.evolution;

import com.kenvia.platform.core.domain.messaging.ChannelConnection;
import com.kenvia.platform.core.domain.messaging.ChannelStatus;
import com.kenvia.platform.core.exception.MessagingProviderException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Contract of the Evolution API v2 adapter: requests and responses mirror what a real Evolution 2.3 instance
 * accepts/returns (captured against the docker compose container).
 */
class EvolutionMessagingGatewayContractTest {

    private static final String BASE = "http://evolution.test";
    private static final String WEBHOOK = "http://app:8080/webhooks/evolution?token=secret";

    private MockRestServiceServer server;
    private EvolutionMessagingGateway gateway;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE).defaultHeader("apikey", "global-key");
        server = MockRestServiceServer.bindTo(builder).build();
        gateway = new EvolutionMessagingGateway(builder.build(), 1200);
    }

    @Test
    void provisionCreatesMissingInstanceSetsWebhookAndReturnsQr() {
        server.expect(requestTo(BASE + "/instance/connectionState/kenvia-ana"))
                .andExpect(header("apikey", "global-key"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND).contentType(MediaType.APPLICATION_JSON).body("""
                        {"status":404,"error":"Not Found","response":{"message":["The \\"kenvia-ana\\" instance does not exist"]}}"""));
        server.expect(requestTo(BASE + "/instance/create")).andExpect(method(HttpMethod.POST))
                .andExpect(content().json("""
                        {"instanceName":"kenvia-ana","qrcode":true,"integration":"WHATSAPP-BAILEYS"}"""))
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"instance\":{\"instanceName\":\"kenvia-ana\",\"status\":\"connecting\"}}"));
        server.expect(requestTo(BASE + "/webhook/set/kenvia-ana")).andExpect(method(HttpMethod.POST))
                .andExpect(content().json("""
                        {"webhook":{"enabled":true,"url":"%s","byEvents":false,"base64":false,
                                    "events":["MESSAGES_UPSERT","CONNECTION_UPDATE"]}}""".formatted(WEBHOOK)))
                .andRespond(withSuccess("{\"enabled\":true}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE + "/instance/connect/kenvia-ana")).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"pairingCode":null,"code":"2@abc","base64":"data:image/png;base64,iVBOR","count":1}""",
                        MediaType.APPLICATION_JSON));

        ChannelConnection connection = gateway.provision("kenvia-ana", WEBHOOK);

        assertThat(connection.status()).isEqualTo(ChannelStatus.PENDING);
        assertThat(connection.qrCodeBase64()).isEqualTo("data:image/png;base64,iVBOR");
        assertThat(connection.pairingCode()).isNull();
        server.verify();
    }

    @Test
    void provisionOfConnectedInstanceOnlyRefreshesWebhook() {
        server.expect(requestTo(BASE + "/instance/connectionState/kenvia-ana"))
                .andRespond(withSuccess("{\"instance\":{\"instanceName\":\"kenvia-ana\",\"state\":\"open\"}}",
                        MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE + "/webhook/set/kenvia-ana"))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        ChannelConnection connection = gateway.provision("kenvia-ana", WEBHOOK);

        assertThat(connection.status()).isEqualTo(ChannelStatus.CONNECTED);
        server.verify();
    }

    @Test
    void sendTextUsesTypingDelayAndReturnsMessageId() {
        server.expect(requestTo(BASE + "/message/sendText/kenvia-ana")).andExpect(method(HttpMethod.POST))
                .andExpect(content().json("{\"number\":\"5511999990000\",\"text\":\"Eco: Oi\",\"delay\":1200}"))
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON).body("""
                        {"key":{"remoteJid":"5511999990000@s.whatsapp.net","fromMe":true,"id":"BAE5OUT"},
                         "status":"PENDING"}"""));

        assertThat(gateway.sendText("kenvia-ana", "5511999990000", "Eco: Oi")).isEqualTo("BAE5OUT");
        server.verify();
    }

    @Test
    void providerErrorBecomesMessagingProviderException() {
        server.expect(requestTo(BASE + "/message/sendText/kenvia-ana"))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"status\":500,\"response\":{\"message\":\"Cannot read properties of undefined\"}}"));

        assertThatThrownBy(() -> gateway.sendText("kenvia-ana", "5511999990000", "oi"))
                .isInstanceOf(MessagingProviderException.class)
                .hasMessageContaining("500");
    }
}
