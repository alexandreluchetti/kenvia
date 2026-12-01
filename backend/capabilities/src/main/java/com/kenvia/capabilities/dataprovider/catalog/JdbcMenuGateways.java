package com.kenvia.capabilities.dataprovider.catalog;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kenvia.capabilities.core.domain.catalog.Menu;
import com.kenvia.capabilities.core.domain.catalog.MenuDraft;
import com.kenvia.capabilities.core.domain.catalog.MenuSource;
import com.kenvia.capabilities.core.gateway.catalog.MenuDraftGateway;
import com.kenvia.capabilities.core.gateway.catalog.MenuGateway;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import static com.kenvia.capabilities.dataprovider.catalog.CatalogSql.instant;
import static com.kenvia.capabilities.dataprovider.catalog.CatalogSql.ts;

/** Menus and menu drafts: items are stored as JSONB (the whole day's menu is replaced at once). */
@Component
public class JdbcMenuGateways implements MenuGateway, MenuDraftGateway {

    private final JdbcClient jdbc;
    private final MenuItemsJson items;
    private final RowMapper<Menu> menuMapper;
    private final RowMapper<MenuDraft> draftMapper;

    public JdbcMenuGateways(JdbcClient jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.items = new MenuItemsJson(json);
        this.menuMapper = (rs, i) -> new Menu(rs.getObject("id", UUID.class), rs.getObject("tenant_id", UUID.class),
                rs.getObject("menu_date", LocalDate.class), items.read(rs.getString("items")), rs.getString("notes"),
                MenuSource.valueOf(rs.getString("source")), instant(rs, "updated_at"));
        this.draftMapper = (rs, i) -> new MenuDraft(rs.getObject("tenant_id", UUID.class),
                rs.getObject("menu_date", LocalDate.class), items.read(rs.getString("items")), rs.getString("notes"),
                rs.getString("requested_by"), instant(rs, "created_at"), instant(rs, "expires_at"));
    }

    @Override
    public Optional<Menu> findByDate(UUID tenantId, LocalDate date) {
        return jdbc.sql("select * from daily_menus where tenant_id = :tenantId and menu_date = :date")
                .param("tenantId", tenantId).param("date", date).query(menuMapper).optional();
    }

    @Override
    public Menu save(Menu menu) {
        jdbc.sql("""
                        insert into daily_menus (id, tenant_id, menu_date, items, notes, source, updated_at)
                        values (:id, :tenantId, :date, cast(:items as jsonb), :notes, :source, :updatedAt)
                        on conflict (tenant_id, menu_date) do update
                           set items = excluded.items, notes = excluded.notes, source = excluded.source,
                               updated_at = excluded.updated_at""")
                .param("id", menu.id())
                .param("tenantId", menu.tenantId())
                .param("date", menu.date())
                .param("items", items.write(menu.items()))
                .param("notes", menu.notes())
                .param("source", menu.source().name())
                .param("updatedAt", ts(menu.updatedAt()))
                .update();
        return findByDate(menu.tenantId(), menu.date()).orElseThrow();
    }

    @Override
    public Optional<MenuDraft> findDraft(UUID tenantId) {
        return jdbc.sql("select * from menu_drafts where tenant_id = :tenantId")
                .param("tenantId", tenantId).query(draftMapper).optional();
    }

    @Override
    public void saveDraft(MenuDraft draft) {
        jdbc.sql("""
                        insert into menu_drafts (tenant_id, menu_date, items, notes, requested_by, created_at, expires_at)
                        values (:tenantId, :date, cast(:items as jsonb), :notes, :requestedBy, :createdAt, :expiresAt)
                        on conflict (tenant_id) do update
                           set menu_date = excluded.menu_date, items = excluded.items, notes = excluded.notes,
                               requested_by = excluded.requested_by, created_at = excluded.created_at,
                               expires_at = excluded.expires_at""")
                .param("tenantId", draft.tenantId())
                .param("date", draft.date())
                .param("items", items.write(draft.items()))
                .param("notes", draft.notes())
                .param("requestedBy", draft.requestedBy())
                .param("createdAt", ts(draft.createdAt()))
                .param("expiresAt", ts(draft.expiresAt()))
                .update();
    }

    @Override
    public boolean deleteDraft(UUID tenantId) {
        return jdbc.sql("delete from menu_drafts where tenant_id = :tenantId").param("tenantId", tenantId).update() > 0;
    }
}
