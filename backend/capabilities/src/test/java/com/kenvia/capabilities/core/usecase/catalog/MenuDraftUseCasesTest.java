package com.kenvia.capabilities.core.usecase.catalog;

import com.kenvia.api.tenant.TenantContextHolder;
import com.kenvia.capabilities.core.domain.catalog.Menu;
import com.kenvia.capabilities.core.domain.catalog.MenuItem;
import com.kenvia.capabilities.core.domain.catalog.MenuSource;
import com.kenvia.capabilities.core.exception.CatalogForbiddenException;
import com.kenvia.capabilities.core.exception.CatalogNotFoundException;
import com.kenvia.capabilities.core.exception.CatalogValidationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MenuDraftUseCasesTest {

    private static final Instant NOW = Instant.parse("2026-12-01T13:00:00Z");
    private static final LocalDate DAY = LocalDate.parse("2026-12-01");

    private final InMemoryCatalog store = new InMemoryCatalog();
    private final MutableClock clock = new MutableClock(NOW);
    private final MenuDraftUseCases drafts = new MenuDraftUseCases(store, store, store, clock, Duration.ofHours(2));
    private final MenuUseCases menus = new MenuUseCases(store, store, clock);
    private final UUID tenantId = UUID.randomUUID();

    @BeforeEach
    void scope() {
        TenantContextHolder.setTenant(tenantId);
    }

    @AfterEach
    void clear() {
        TenantContextHolder.clear();
    }

    @Test
    void draftIsOnlyPublishedAfterConfirmation() {
        drafts.propose(DAY, items(), "Feijão todo dia", "5511999990000");

        assertThat(menus.get(DAY)).isEmpty();
        assertThat(drafts.pending()).isPresent();

        Menu menu = drafts.confirm();

        assertThat(menu.source()).isEqualTo(MenuSource.WHATSAPP);
        assertThat(menu.items()).extracting(MenuItem::name).containsExactly("Frango assado", "Bife acebolado");
        assertThat(menus.get(DAY)).contains(menu);
        assertThat(drafts.pending()).isEmpty();
    }

    @Test
    void expiredDraftCannotBeConfirmed() {
        drafts.propose(DAY, items(), null, "5511999990000");
        clock.advance(Duration.ofHours(3));

        assertThat(drafts.pending()).isEmpty();
        assertThatThrownBy(drafts::confirm).isInstanceOf(CatalogNotFoundException.class);
        assertThat(menus.get(DAY)).isEmpty();
    }

    @Test
    void newProposalReplacesThePreviousDraft() {
        drafts.propose(DAY, items(), null, "5511999990000");
        drafts.propose(DAY, List.of(item("Peixe frito", 20_00)), null, "5511999990000");

        assertThat(drafts.confirm().items()).extracting(MenuItem::name).containsExactly("Peixe frito");
    }

    @Test
    void discardRemovesTheDraft() {
        drafts.propose(DAY, items(), null, "5511999990000");

        assertThat(drafts.discard()).isTrue();
        assertThat(drafts.pending()).isEmpty();
    }

    @Test
    void invalidMenusAreRejected() {
        assertThatThrownBy(() -> drafts.propose(DAY, List.of(), null, "x"))
                .isInstanceOf(CatalogValidationException.class);
        assertThatThrownBy(() -> drafts.propose(DAY, List.of(item("Frango", 18_00), item("frango", 19_00)), null, "x"))
                .isInstanceOf(CatalogValidationException.class);
        assertThatThrownBy(() -> new MenuItem(null, "Frango", null, List.of(new MenuItem.Option("P", 0))))
                .isInstanceOf(CatalogValidationException.class);
    }

    @Test
    void requiresTenantScope() {
        TenantContextHolder.clear();

        assertThatThrownBy(() -> menus.get(DAY)).isInstanceOf(CatalogForbiddenException.class);
    }

    @Test
    void copyCreatesTheMenuOfAnotherDay() {
        menus.save(DAY, items(), null, MenuSource.PANEL);

        Menu copy = menus.copy(DAY, DAY.plusDays(1));

        assertThat(copy.date()).isEqualTo(DAY.plusDays(1));
        assertThat(copy.items()).extracting(MenuItem::name).containsExactly("Frango assado", "Bife acebolado");
        assertThat(copy.items().getFirst().id()).isNotEqualTo(menus.get(DAY).orElseThrow().items().getFirst().id());
    }

    private static List<MenuItem> items() {
        List<MenuItem.Option> sizes = List.of(new MenuItem.Option("P", 18_00), new MenuItem.Option("M", 22_00),
                new MenuItem.Option("G", 26_00));
        return List.of(new MenuItem(null, "Frango assado", null, sizes),
                new MenuItem(null, "Bife acebolado", null, sizes));
    }

    private static MenuItem item(String name, long price) {
        return new MenuItem(null, name, null, List.of(new MenuItem.Option("Único", price)));
    }

    static final class MutableClock extends Clock {

        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
