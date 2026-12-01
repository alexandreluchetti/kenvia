package com.kenvia.capabilities.core.usecase.catalog;

import com.kenvia.capabilities.core.domain.catalog.Menu;
import com.kenvia.capabilities.core.domain.catalog.MenuDraft;
import com.kenvia.capabilities.core.domain.catalog.MenuItem;
import com.kenvia.capabilities.core.domain.catalog.MenuSource;
import com.kenvia.capabilities.core.exception.CatalogNotFoundException;
import com.kenvia.capabilities.core.gateway.catalog.CatalogTransactionGateway;
import com.kenvia.capabilities.core.gateway.catalog.MenuDraftGateway;
import com.kenvia.capabilities.core.gateway.catalog.MenuGateway;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Two-step menu update used by the WhatsApp admin agent: a draft is proposed from free text, shown back to the
 * administrator, and only becomes the menu of the date after an explicit confirmation.
 */
public class MenuDraftUseCases {

    private final MenuDraftGateway drafts;
    private final MenuGateway menus;
    private final CatalogTransactionGateway transactions;
    private final Clock clock;
    private final Duration draftTtl;

    public MenuDraftUseCases(MenuDraftGateway drafts, MenuGateway menus, CatalogTransactionGateway transactions,
                             Clock clock, Duration draftTtl) {
        this.drafts = drafts;
        this.menus = menus;
        this.transactions = transactions;
        this.clock = clock;
        this.draftTtl = draftTtl;
    }

    /** Validates and stores the draft (replacing any previous one). Nothing is published yet. */
    public MenuDraft propose(LocalDate date, List<MenuItem> items, String notes, String requestedBy) {
        UUID tenantId = CatalogTenant.require();
        Instant now = clock.instant();
        MenuDraft draft = new MenuDraft(tenantId, date, items, notes, requestedBy, now, now.plus(draftTtl));
        transactions.inTransaction(() -> {
            drafts.saveDraft(draft);
            return null;
        });
        return draft;
    }

    public Optional<MenuDraft> pending() {
        Instant now = clock.instant();
        return drafts.findDraft(CatalogTenant.require()).filter(draft -> !draft.isExpired(now));
    }

    /** Publishes the pending draft as the menu of its date. */
    public Menu confirm() {
        UUID tenantId = CatalogTenant.require();
        return transactions.inTransaction(() -> {
            MenuDraft draft = drafts.findDraft(tenantId).filter(d -> !d.isExpired(clock.instant()))
                    .orElseThrow(() -> new CatalogNotFoundException(
                            "Não há cardápio aguardando confirmação (ele expira em " + draftTtl.toHours() + "h)."));
            Menu menu = menus.save(new Menu(UUID.randomUUID(), tenantId, draft.date(), draft.items(), draft.notes(),
                    MenuSource.WHATSAPP, clock.instant()));
            drafts.deleteDraft(tenantId);
            return menu;
        });
    }

    public boolean discard() {
        UUID tenantId = CatalogTenant.require();
        return transactions.inTransaction(() -> drafts.deleteDraft(tenantId));
    }
}
