package com.kenvia.capabilities.core.usecase.catalog;

import com.kenvia.capabilities.core.domain.catalog.Menu;
import com.kenvia.capabilities.core.domain.catalog.MenuItem;
import com.kenvia.capabilities.core.domain.catalog.MenuSource;
import com.kenvia.capabilities.core.exception.CatalogNotFoundException;
import com.kenvia.capabilities.core.gateway.catalog.CatalogTransactionGateway;
import com.kenvia.capabilities.core.gateway.catalog.MenuGateway;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Menu of the day: read, save (replace) and copy from another day. Used by the panel and by the admin agent. */
public class MenuUseCases {

    private final MenuGateway menus;
    private final CatalogTransactionGateway transactions;
    private final Clock clock;

    public MenuUseCases(MenuGateway menus, CatalogTransactionGateway transactions, Clock clock) {
        this.menus = menus;
        this.transactions = transactions;
        this.clock = clock;
    }

    public Optional<Menu> get(LocalDate date) {
        return menus.findByDate(CatalogTenant.require(), date);
    }

    public Menu save(LocalDate date, List<MenuItem> items, String notes, MenuSource source) {
        UUID tenantId = CatalogTenant.require();
        Menu menu = new Menu(UUID.randomUUID(), tenantId, date, items, notes, source, clock.instant());
        return transactions.inTransaction(() -> menus.save(menu));
    }

    /** Copies the menu of {@code from} to {@code to} (replacing it), with new item ids. */
    public Menu copy(LocalDate from, LocalDate to) {
        Menu source = get(from).orElseThrow(() -> new CatalogNotFoundException("Não há cardápio em " + from + "."));
        List<MenuItem> items = source.items().stream()
                .map(item -> new MenuItem(null, item.name(), item.description(), item.options()))
                .toList();
        return save(to, items, source.notes(), MenuSource.PANEL);
    }
}
