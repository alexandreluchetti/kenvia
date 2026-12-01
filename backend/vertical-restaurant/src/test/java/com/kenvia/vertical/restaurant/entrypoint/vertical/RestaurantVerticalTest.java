package com.kenvia.vertical.restaurant.entrypoint.vertical;

import com.kenvia.api.tenant.TenantContext;
import com.kenvia.api.tenant.TenantContextHolder;
import com.kenvia.api.vertical.ToolContext;
import com.kenvia.api.vertical.ToolDefinition;
import com.kenvia.api.vertical.ToolResult;
import com.kenvia.capabilities.core.domain.catalog.BusinessProfile;
import com.kenvia.capabilities.core.domain.catalog.Menu;
import com.kenvia.capabilities.core.domain.catalog.MenuDraft;
import com.kenvia.capabilities.core.domain.catalog.MenuSource;
import com.kenvia.capabilities.core.gateway.catalog.BusinessProfileGateway;
import com.kenvia.capabilities.core.gateway.catalog.CatalogTransactionGateway;
import com.kenvia.capabilities.core.gateway.catalog.MenuDraftGateway;
import com.kenvia.capabilities.core.gateway.catalog.MenuGateway;
import com.kenvia.capabilities.core.usecase.catalog.BusinessProfileUseCases;
import com.kenvia.capabilities.core.usecase.catalog.MenuDraftUseCases;
import com.kenvia.capabilities.core.usecase.catalog.MenuUseCases;
import com.kenvia.vertical.restaurant.core.domain.RestaurantConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

class RestaurantVerticalTest {

    // 2026-12-01 13:00Z = 10:00 in São Paulo, Tuesday
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-01T13:00:00Z"), ZoneOffset.UTC);
    private static final LocalDate TODAY = LocalDate.parse("2026-12-01");

    private final Store store = new Store();
    private final MenuUseCases menus = new MenuUseCases(store, store, CLOCK);
    private final RestaurantVertical vertical = new RestaurantVertical(menus,
            new MenuDraftUseCases(store, store, store, CLOCK, Duration.ofHours(2)),
            new BusinessProfileUseCases(store, store, CLOCK));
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
        return definition.handler().handle(new ToolContext(tenant, UUID.randomUUID(), "5511999990000",
                latestUserText), args);
    }

    private static Map<String, Object> proposal() {
        List<Map<String, Object>> sizes = List.of(Map.of("label", "P", "price", 18), Map.of("label", "M", "price", 22),
                Map.of("label", "G", "price", 26.0));
        return Map.of("date", "2026-12-01", "items", List.of(
                Map.of("name", "Frango assado", "options", sizes),
                Map.of("name", "Bife acebolado", "options", sizes)));
    }

    /** Minimal in-memory catalog (the capability has its own tests). */
    private static final class Store implements MenuGateway, MenuDraftGateway, BusinessProfileGateway,
            CatalogTransactionGateway {

        private final Map<LocalDate, Menu> menus = new HashMap<>();
        private MenuDraft draft;

        @Override
        public <T> T inTransaction(Supplier<T> action) {
            return action.get();
        }

        @Override
        public Optional<Menu> findByDate(UUID tenantId, LocalDate date) {
            return Optional.ofNullable(menus.get(date));
        }

        @Override
        public Menu save(Menu menu) {
            menus.put(menu.date(), menu);
            return menu;
        }

        @Override
        public Optional<MenuDraft> findDraft(UUID tenantId) {
            return Optional.ofNullable(draft);
        }

        @Override
        public void saveDraft(MenuDraft newDraft) {
            draft = newDraft;
        }

        @Override
        public boolean deleteDraft(UUID tenantId) {
            boolean existed = draft != null;
            draft = null;
            return existed;
        }

        /** No profile configured: default timezone (America/Sao_Paulo). */
        @Override
        public Optional<BusinessProfile> find(UUID tenantId) {
            return Optional.empty();
        }

        @Override
        public BusinessProfile save(BusinessProfile profile) {
            return profile;
        }
    }
}
