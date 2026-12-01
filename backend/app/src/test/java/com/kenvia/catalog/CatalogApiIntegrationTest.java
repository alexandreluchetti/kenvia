package com.kenvia.catalog;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kenvia.api.tenant.TenantContextHolder;
import com.kenvia.support.AbstractIntegrationTest;
import com.kenvia.support.ApiClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Panel API of the catalog capability: establishment, delivery fees, menu of the day; roles and tenant isolation. */
class CatalogApiIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;
    @Autowired
    JdbcTemplate jdbc;

    private ApiClient api;
    private ApiClient.TenantAccount tenant;

    @BeforeEach
    void setUp() throws Exception {
        api = new ApiClient(mvc, json);
        tenant = api.newRestaurant("catalog");
    }

    @Test
    void ownerConfiguresTheEstablishment() throws Exception {
        api.put(tenant.ownerToken(), Map.of(
                        "displayName", "Marmitaria da Ana",
                        "address", "Rua das Flores, 10",
                        "timezone", "America/Sao_Paulo",
                        "paymentMethods", List.of("PIX", "PAY_ON_DELIVERY"),
                        "openingHours", List.of(
                                Map.of("day", "MONDAY", "opensAt", "10:30", "closesAt", "14:30"),
                                Map.of("day", "TUESDAY", "opensAt", "10:30", "closesAt", "14:30"))),
                        "/api/catalog/profile")
                .andExpect(status().isOk());

        api.get(tenant.ownerToken(), "/api/catalog/profile")
                .andExpect(jsonPath("$.displayName").value("Marmitaria da Ana"))
                .andExpect(jsonPath("$.paymentMethods.length()").value(2))
                .andExpect(jsonPath("$.openingHours[0].day").value("MONDAY"))
                .andExpect(jsonPath("$.openingHours[0].opensAt").value("10:30:00"));

        api.put(tenant.ownerToken(), Map.of("timezone", "Mars/Olympus"), "/api/catalog/profile")
                .andExpect(status().isBadRequest());
    }

    @Test
    void deliveryFeesByNeighborhood() throws Exception {
        api.put(tenant.ownerToken(), List.of(Map.of("neighborhood", "Centro", "feeCents", 500),
                        Map.of("neighborhood", "Jardim São Paulo", "feeCents", 800)), "/api/catalog/delivery-fees")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        api.put(tenant.ownerToken(), List.of(Map.of("neighborhood", "Centro", "feeCents", 500),
                        Map.of("neighborhood", "centro ", "feeCents", 600)), "/api/catalog/delivery-fees")
                .andExpect(status().isBadRequest());
    }

    @Test
    void menuOfTheDayCanBeSavedAndCopied() throws Exception {
        Map<String, Object> menu = Map.of("items", List.of(Map.of("name", "Frango assado",
                "options", List.of(Map.of("label", "P", "priceCents", 1800), Map.of("label", "G", "priceCents", 2600)))),
                "notes", "Acompanha arroz e feijão");

        api.put(tenant.ownerToken(), menu, "/api/catalog/menus/{date}", "2030-01-10")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source").value("PANEL"))
                .andExpect(jsonPath("$.items[0].id").isNotEmpty());

        api.post(tenant.ownerToken(), Map.of(), "/api/catalog/menus/{date}/copy-from/{source}", "2030-01-11",
                        "2030-01-10")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].name").value("Frango assado"));

        api.put(tenant.ownerToken(), Map.of("items", List.of(Map.of("name", "Sem preço", "options", List.of()))),
                "/api/catalog/menus/{date}", "2030-01-12").andExpect(status().isBadRequest());
    }

    @Test
    void attendantReadsButCannotEdit() throws Exception {
        api.put(tenant.ownerToken(), Map.of("items", List.of(Map.of("name", "Frango",
                "options", List.of(Map.of("label", "Único", "priceCents", 2000))))), "/api/catalog/menus/{date}",
                "2030-02-01").andExpect(status().isOk());
        api.post(tenant.ownerToken(), Map.of("name", "Bia", "email", tenant.slug() + "-bia@example.com",
                "password", "password-123", "role", "TENANT_ATTENDANT"), "/api/users").andExpect(status().isCreated());
        String attendant = api.login(tenant.slug() + "-bia@example.com", "password-123");

        api.get(attendant, "/api/catalog/menus/{date}", "2030-02-01").andExpect(status().isOk());
        api.put(attendant, Map.of("items", List.of(Map.of("name", "X",
                        "options", List.of(Map.of("label", "U", "priceCents", 1))))), "/api/catalog/menus/{date}",
                "2030-02-01").andExpect(status().isForbidden());
        api.get(api.adminToken(), "/api/catalog/profile").andExpect(status().isForbidden());
    }

    @Test
    void catalogIsIsolatedByTenant() throws Exception {
        api.put(tenant.ownerToken(), Map.of("items", List.of(Map.of("name", "Segredo da casa",
                "options", List.of(Map.of("label", "Único", "priceCents", 3000))))), "/api/catalog/menus/{date}",
                "2030-03-01").andExpect(status().isOk());
        api.put(tenant.ownerToken(), List.of(Map.of("neighborhood", "Centro", "feeCents", 500)),
                "/api/catalog/delivery-fees").andExpect(status().isOk());
        ApiClient.TenantAccount other = api.newRestaurant("other");

        api.get(other.ownerToken(), "/api/catalog/menus/{date}", "2030-03-01").andExpect(status().isNotFound());
        JsonNode fees = api.read(api.get(other.ownerToken(), "/api/catalog/delivery-fees"));
        assertThat(fees).isEmpty();

        Integer visible = TenantContextHolder.callInTenant(UUID.fromString(other.tenantId()), () ->
                jdbc.queryForObject("""
                        select (select count(*) from daily_menus) + (select count(*) from delivery_fees)
                             + (select count(*) from business_profiles) + (select count(*) from business_hours)
                             + (select count(*) from menu_drafts) + (select count(*) from tenant_admin_phones)
                             + (select count(*) from llm_usage)""", Integer.class));
        assertThat(visible).isZero();
    }
}
