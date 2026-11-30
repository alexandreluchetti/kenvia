package com.kenvia.http;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kenvia.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** End-to-end through HTTP: login, JWT, roles and tenant isolation of the panel API. */

class AuthAndTenantApiIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;

    @Test
    void ownersOnlySeeUsersOfTheirOwnTenant() throws Exception {
        String admin = login(ADMIN_EMAIL, ADMIN_PASSWORD);
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String ownerA = "owner-a-" + suffix + "@example.com";
        String ownerB = "owner-b-" + suffix + "@example.com";
        String tenantA = createTenant(admin, "api-a-" + suffix, ownerA);
        String tenantB = createTenant(admin, "api-b-" + suffix, ownerB);

        String tokenA = login(ownerA, "password-123");
        String tokenB = login(ownerB, "password-123");

        mvc.perform(post("/api/users").header("Authorization", "Bearer " + tokenA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("name", "Atendente A",
                                "email", "attendant-a-" + suffix + "@example.com",
                                "password", "password-123", "role", "TENANT_ATTENDANT"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tenantId").value(tenantA));

        JsonNode usersOfA = getJson("/api/users", tokenA);
        JsonNode usersOfB = getJson("/api/users", tokenB);

        assertThat(usersOfA).hasSize(2);
        usersOfA.forEach(user -> assertThat(user.get("tenantId").asText()).isEqualTo(tenantA));
        assertThat(usersOfB).hasSize(1);
        assertThat(usersOfB.get(0).get("tenantId").asText()).isEqualTo(tenantB);
    }

    @Test
    void meReturnsTheLoggedUser() throws Exception {
        String admin = login(ADMIN_EMAIL, ADMIN_PASSWORD);

        mvc.perform(get("/api/me").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(ADMIN_EMAIL))
                .andExpect(jsonPath("$.role").value("PLATFORM_ADMIN"))
                .andExpect(jsonPath("$.tenantId").doesNotExist());
    }

    @Test
    void tenantOwnerCannotAccessPlatformArea() throws Exception {
        String admin = login(ADMIN_EMAIL, ADMIN_PASSWORD);
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String owner = "owner-" + suffix + "@example.com";
        createTenant(admin, "forbidden-" + suffix, owner);
        String ownerToken = login(owner, "password-123");

        mvc.perform(get("/api/platform/tenants").header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void platformAdminListsTenants() throws Exception {
        String admin = login(ADMIN_EMAIL, ADMIN_PASSWORD);
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        createTenant(admin, "listed-" + suffix, "listed-" + suffix + "@example.com");

        JsonNode tenants = getJson("/api/platform/tenants", admin);

        assertThat(tenants.findValuesAsText("slug")).contains("listed-" + suffix);
    }

    @Test
    void rejectsUnknownVertical() throws Exception {
        String admin = login(ADMIN_EMAIL, ADMIN_PASSWORD);

        mvc.perform(post("/api/platform/tenants").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("slug", "salao-x", "name", "Salão X",
                                "verticalId", "salon", "ownerName", "X", "ownerEmail", "x@example.com",
                                "ownerPassword", "password-123"))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void anonymousRequestsAreRejected() throws Exception {
        mvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/users")).andExpect(status().isUnauthorized());
    }

    @Test
    void wrongPasswordIsUnauthorized() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", ADMIN_EMAIL, "password", "wrong-password"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void healthIsPublicAndCorrelationIdIsEchoed() throws Exception {
        mvc.perform(get("/actuator/health").header("X-Correlation-Id", "test-corr-1"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Correlation-Id", "test-corr-1"));
    }

    private String createTenant(String adminToken, String slug, String ownerEmail) throws Exception {
        String body = mvc.perform(post("/api/platform/tenants").header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("slug", slug, "name", "Marmitaria " + slug,
                                "verticalId", "restaurant", "ownerName", "Dono", "ownerEmail", ownerEmail,
                                "ownerPassword", "password-123"))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body).at("/tenant/id").asText();
    }

    private String login(String email, String password) throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", email, "password", password))))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("accessToken").asText();
    }

    private JsonNode getJson(String path, String token) throws Exception {
        String body = mvc.perform(get(path).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body);
    }
}
