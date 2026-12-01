package com.kenvia.vertical.restaurant.entrypoint.vertical;

import com.kenvia.api.tenant.TenantContext;
import com.kenvia.api.tenant.TenantContextHolder;
import com.kenvia.api.vertical.ToolContext;
import com.kenvia.api.vertical.ToolDefinition;
import com.kenvia.api.vertical.ToolResult;
import com.kenvia.capabilities.core.domain.catalog.MenuSource;
import com.kenvia.capabilities.core.usecase.catalog.MenuUseCases;
import com.kenvia.vertical.restaurant.core.domain.RestaurantConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class RestaurantVerticalTest {

    // 2026-12-01 13:00Z = 10:00 in São Paulo, Tuesday
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-01T13:00:00Z"), ZoneOffset.UTC);
    private static final LocalDate TODAY = LocalDate.parse("2026-12-01");

    private final InMemoryRestaurantStore store = new InMemoryRestaurantStore();
    private final MenuUseCases menus = new MenuUseCases(store, store, CLOCK);
    private final RestaurantVertical vertical = RestaurantVerticalFixture.vertical(store, CLOCK);
    private final UUID tenantId = UUID.randomUUID();
    private final TenantContext tenant = new TenantContext(tenantId, "Marmitaria da Ana", "restaurant", Map.of());

    @BeforeEach
    void scope() {
        TenantContextHolder.setTenant(tenantId);
    }

    @AfterEach
    void clear() {
        TenantContextHolder.clear();
    }

    @Test
    void exposesStableIdAndConfigType() {
        assertThat(vertical.id()).isEqualTo("restaurant");
        assertThat(vertical.configType()).isEqualTo(RestaurantConfig.class);
        assertThat(vertical.adminTools()).extracting(ToolDefinition::name)
                .containsExactly("get_menu", "propose_menu", "confirm_menu", "discard_menu");
    }

    @Test
    void adminPromptKnowsTodayInTheBusinessTimezone() {
        assertThat(vertical.adminSystemPrompt(tenant))
                .contains("Marmitaria da Ana")
                .contains("terça-feira, 01/12/2026")
                .contains("2026-12-01");
    }

    @Test
    void proposeReturnsSummaryBuiltByCodeAndDoesNotPublish() {
        ToolResult result = call("propose_menu", "Hoje: frango assado, bife acebolado. P R$18, M R$22, G R$26",
                proposal());

        assertThat(result.error()).isFalse();
        assertThat(result.content())
                .contains("NÃO publicado")
                .contains("*Cardápio de terça-feira, 01/12/2026*")
                .contains("• *Frango assado* — P R$ 18,00 · M R$ 22,00 · G R$ 26,00")
                .contains("• *Bife acebolado* — P R$ 18,00 · M R$ 22,00 · G R$ 26,00");
        assertThat(menus.get(TODAY)).isEmpty();
    }

    @Test
    void confirmOnlySavesAfterAnExplicitYesFromTheAdministrator() {
        call("propose_menu", "Hoje: frango assado...", proposal());

        ToolResult notConfirmed = call("confirm_menu", "o preço do G está errado", Map.of());
        assertThat(notConfirmed.error()).isTrue();
        assertThat(menus.get(TODAY)).isEmpty();

        ToolResult confirmed = call("confirm_menu", "ok, pode salvar", Map.of());
        assertThat(confirmed.error()).isFalse();
        assertThat(confirmed.content()).contains("salvo com 2 item(ns)");
        assertThat(menus.get(TODAY)).hasValueSatisfying(menu -> {
            assertThat(menu.items()).hasSize(2);
            assertThat(menu.source()).isEqualTo(MenuSource.WHATSAPP);
        });
    }

    @Test
    void confirmWithoutDraftFails() {
        assertThat(call("confirm_menu", "ok", Map.of()).error()).isTrue();
    }

    @Test
    void pastDatesAndMissingPricesAreReportedBackToTheModel() {
        assertThat(call("propose_menu", "ontem", Map.of("date", "2026-11-30", "items", proposal().get("items")))
                .content()).contains("já passou");
        ToolResult missingPrice = call("propose_menu", "hoje: frango", Map.of("date", "2026-12-01",
                "items", List.of(Map.of("name", "Frango", "options", List.of(Map.of("label", "P"))))));
        assertThat(missingPrice.error()).isTrue();
        assertThat(missingPrice.content()).contains("Preço ausente");
    }

    @Test
    void getMenuShowsTheSavedMenu() {
        call("propose_menu", "x", proposal());
        call("confirm_menu", "confirmo", Map.of());

        assertThat(call("get_menu", "qual o cardápio de hoje?", Map.of()).content()).contains("Frango assado");
        assertThat(call("get_menu", "e amanhã?", Map.of("date", "2026-12-02")).content())
                .contains("Não há cardápio salvo");
    }

    private ToolResult call(String tool, String latestUserText, Map<String, Object> args) {
        ToolDefinition definition = vertical.adminTools().stream().filter(t -> t.name().equals(tool)).findFirst()
                .orElseThrow();
        return definition.handler().handle(new ToolContext(tenant, UUID.randomUUID(), "5511999990000", "Ana",
                latestUserText, CLOCK.instant()), args);
    }

    private static Map<String, Object> proposal() {
        List<Map<String, Object>> sizes = List.of(Map.of("label", "P", "price", 18), Map.of("label", "M", "price", 22),
                Map.of("label", "G", "price", 26.0));
        return Map.of("date", "2026-12-01", "items", List.of(
                Map.of("name", "Frango assado", "options", sizes),
                Map.of("name", "Bife acebolado", "options", sizes)));
    }

}
