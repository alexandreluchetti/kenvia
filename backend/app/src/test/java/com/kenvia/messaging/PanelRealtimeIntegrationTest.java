package com.kenvia.messaging;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kenvia.support.AbstractIntegrationTest;
import com.kenvia.support.ApiClient;
import com.kenvia.support.RecordingMessagingGateway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.messaging.converter.MappingJackson2MessageConverter;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

import java.lang.reflect.Type;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Phase 5 acceptance (real time): a panel connected over STOMP/WebSocket sees customer messages, the take-over and
 * new orders as they happen, and only for its own establishment.
 */
class PanelRealtimeIntegrationTest extends AbstractIntegrationTest {

    private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");

    /** What the panel receives on /topic/tenants/{tenantId}. */
    public record Event(String type, UUID conversationId, UUID messageId, String name) {
    }

    @LocalServerPort
    int port;
    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;
    @Autowired
    RecordingMessagingGateway whatsapp;

    private ApiClient api;
    private ApiClient.TenantAccount tenant;
    private String attendant;
    private String customer;
    private WebSocketStompClient stomp;
    private final List<StompSession> sessions = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        api = new ApiClient(mvc, json);
        tenant = api.newRestaurant("realtime");
        api.connectWhatsApp(tenant);
        attendant = api.newAttendant(tenant, "Bia");
        customer = "5521" + ThreadLocalRandom.current().nextInt(10_000_000, 99_999_999);
        stomp = new WebSocketStompClient(new StandardWebSocketClient());
        stomp.setMessageConverter(new MappingJackson2MessageConverter());
    }

    @AfterEach
    void tearDown() {
        sessions.stream().filter(StompSession::isConnected).forEach(StompSession::disconnect);
        stomp.stop();
    }

    @Test
    void thePanelSeesMessagesTakeOversAndOrdersAsTheyHappen() throws Exception {
        setUpMenuAndOpenStore();
        BlockingQueue<Event> events = subscribe(connect(attendant), "/topic/tenants/" + tenant.tenantId());

        say("quero 2 frango M"); // waits for the bot's answer, so the next message is a block of its own
        Event inbound = next(events, e -> e.type().equals("MESSAGE"));
        assertThat(inbound.conversationId()).isNotNull();
        UUID conversationId = inbound.conversationId();
        // the bot's answer too
        next(events, e -> e.type().equals("MESSAGE") && !e.messageId().equals(inbound.messageId()));

        // the order is placed through WhatsApp: the kanban learns about it
        say("Rua das Flores, 10, bairro Centro");
        say("vou pagar em dinheiro, troco pra 100");
        say("pode fechar");
        say("sim");
        assertThat(next(events, e -> e.type().equals("DOMAIN_EVENT") && "OrderPlaced".equals(e.name())))
                .isNotNull();

        api.post(attendant, Map.of(), "/api/conversations/{id}/take-over", conversationId)
                .andExpect(status().isOk());
        assertThat(next(events, e -> e.type().equals("CONVERSATION")).conversationId()).isEqualTo(conversationId);
    }

    @Test
    void aPanelOnlyListensToItsOwnEstablishment() throws Exception {
        ApiClient.TenantAccount other = api.newRestaurant("realtime-other");
        BlockingQueue<Event> mine = subscribe(connect(attendant), "/topic/tenants/" + tenant.tenantId());

        // subscribing to another establishment's topic: the server refuses and closes the session
        StompSession intruder = connect(attendant);
        BlockingQueue<Event> theirs = subscribe(intruder, "/topic/tenants/" + other.tenantId());
        await().atMost(Duration.ofSeconds(10)).until(() -> !intruder.isConnected());

        api.connectWhatsApp(other);
        api.whatsappMessage(other.instanceName(), customer, "oi");
        api.whatsappMessage(tenant.instanceName(), customer, "oi");
        next(mine, e -> e.type().equals("MESSAGE"));
        assertThat(theirs).isEmpty();
    }

    @Test
    void connectingRequiresAnEstablishmentUser() {
        assertThatThrownBy(() -> connect(null)).isInstanceOf(ExecutionException.class);
        assertThatThrownBy(() -> connect("not-a-jwt")).isInstanceOf(ExecutionException.class);
        assertThatThrownBy(() -> connect(api.adminToken())).isInstanceOf(ExecutionException.class);
    }

    private StompSession connect(String token) throws Exception {
        StompHeaders headers = new StompHeaders();
        if (token != null) {
            headers.add("Authorization", "Bearer " + token);
        }
        StompSession session = stomp.connectAsync("ws://localhost:" + port + "/ws", new WebSocketHttpHeaders(),
                headers, new StompSessionHandlerAdapter() {
                }).get(10, TimeUnit.SECONDS);
        sessions.add(session);
        return session;
    }

    private static BlockingQueue<Event> subscribe(StompSession session, String destination) {
        BlockingQueue<Event> received = new LinkedBlockingQueue<>();
        session.subscribe(destination, new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return Event.class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                received.add((Event) payload);
            }
        });
        return received;
    }

    /** Waits for the first event that matches, skipping the others. */
    private static Event next(BlockingQueue<Event> events, Predicate<Event> matching) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        while (System.nanoTime() < deadline) {
            Event event = events.poll(500, TimeUnit.MILLISECONDS);
            if (event != null && matching.test(event)) {
                return event;
            }
        }
        throw new AssertionError("No matching panel event within 20 s");
    }

    private void say(String text) throws Exception {
        int before = whatsapp.sentTo(customer).size();
        api.whatsappMessage(tenant.instanceName(), customer, text);
        await().atMost(Duration.ofSeconds(20)).until(() -> whatsapp.sentTo(customer).size() > before);
    }

    private void setUpMenuAndOpenStore() throws Exception {
        api.put(tenant.ownerToken(), List.of(Map.of("neighborhood", "Centro", "feeCents", 500)),
                "/api/catalog/delivery-fees").andExpect(status().isOk());
        api.put(tenant.ownerToken(), Map.of("items", List.of(Map.of("name", "Frango assado", "options", List.of(
                        Map.of("label", "P", "priceCents", 1800), Map.of("label", "M", "priceCents", 2200))))),
                "/api/catalog/menus/{date}", LocalDate.now(SAO_PAULO)).andExpect(status().isOk());
        api.put(tenant.ownerToken(), Map.of(
                "displayName", "Marmitaria Teste",
                "timezone", SAO_PAULO.getId(),
                "paymentMethods", List.of("PIX", "PAY_ON_DELIVERY"),
                "openingHours", Arrays.stream(DayOfWeek.values())
                        .map(day -> Map.of("day", day.name(), "opensAt", "00:00", "closesAt", "23:59"))
                        .toList()), "/api/catalog/profile").andExpect(status().isOk());
    }
}
