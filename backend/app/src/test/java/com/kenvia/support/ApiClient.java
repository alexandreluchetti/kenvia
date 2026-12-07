package com.kenvia.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Small helper around MockMvc for the panel API and the WhatsApp webhook in integration tests. */
public final class ApiClient {

    public record TenantAccount(String tenantId, String slug, String ownerEmail, String ownerToken) {

        public String instanceName() {
            return "kenvia-" + slug;
        }
    }

    private final MockMvc mvc;
    private final ObjectMapper json;

    public ApiClient(MockMvc mvc, ObjectMapper json) {
        this.mvc = mvc;
        this.json = json;
    }

    public String login(String email, String password) throws Exception {
        String body = mvc.perform(MockMvcRequestBuilders.post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", email, "password", password))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("accessToken").asText();
    }

    public String adminToken() throws Exception {
        return login(AbstractIntegrationTest.ADMIN_EMAIL, AbstractIntegrationTest.ADMIN_PASSWORD);
    }

    /** Creates a restaurant tenant through the platform admin API and logs its owner in. */
    public TenantAccount newRestaurant(String prefix) throws Exception {
        String slug = prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
        String ownerEmail = slug + "@example.com";
        JsonNode created = read(post(adminToken(), Map.of("slug", slug, "name", "Marmitaria " + slug,
                "verticalId", "restaurant", "ownerName", "Dono", "ownerEmail", ownerEmail,
                "ownerPassword", "password-123"), "/api/platform/tenants").andExpect(status().isCreated()));
        return new TenantAccount(created.at("/tenant/id").asText(), slug, ownerEmail,
                login(ownerEmail, "password-123"));
    }

    /** Creates an attendant of the tenant (through the owner) and returns their token. */
    public String newAttendant(TenantAccount tenant, String name) throws Exception {
        String email = name.toLowerCase(java.util.Locale.ROOT) + "-" + UUID.randomUUID().toString().substring(0, 8)
                + "@example.com";
        post(tenant.ownerToken(), Map.of("name", name, "email", email, "password", "password-123",
                "role", "TENANT_ATTENDANT"), "/api/users").andExpect(status().isCreated());
        return login(email, "password-123");
    }

    /** Connects the tenant's WhatsApp channel (the provider is faked in tests). */
    public void connectWhatsApp(TenantAccount tenant) throws Exception {
        post(adminToken(), Map.of(), "/api/platform/tenants/{id}/whatsapp/connect", tenant.tenantId())
                .andExpect(status().isOk());
    }

    public ResultActions get(String token, String path, Object... vars) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.get(path, vars).header("Authorization", "Bearer " + token));
    }

    public ResultActions put(String token, Object payload, String path, Object... vars) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.put(path, vars).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(payload)));
    }

    public ResultActions post(String token, Object payload, String path, Object... vars) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.post(path, vars).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(payload)));
    }

    public ResultActions patch(String token, Object payload, String path, Object... vars) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.patch(path, vars).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(payload)));
    }

    /** Posts a Mercado Pago "payment changed" notification, as sent to the notification_url of a charge. */
    public ResultActions mercadoPagoNotification(String token, String paymentId) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.post("/webhooks/mercadopago")
                .param("token", token).param("data.id", paymentId).param("type", "payment")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("action", "payment.updated", "api_version", "v1",
                        "type", "payment", "live_mode", false, "data", Map.of("id", paymentId)))));
    }

    public JsonNode read(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }

    /** Posts an Evolution "messages.upsert" webhook as if {@code phone} had sent {@code text}. */
    public ResultActions whatsappMessage(String instance, String phone, String text) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.post("/webhooks/evolution")
                        .param("token", AbstractIntegrationTest.WEBHOOK_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "event", "messages.upsert",
                                "instance", instance,
                                "data", Map.of(
                                        "key", Map.of("remoteJid", phone + "@s.whatsapp.net", "fromMe", false,
                                                "id", "WA-" + UUID.randomUUID()),
                                        "pushName", "Pessoa Teste",
                                        "message", Map.of("conversation", text),
                                        "messageTimestamp", System.currentTimeMillis() / 1000)))))
                .andExpect(status().isOk());
    }
}
