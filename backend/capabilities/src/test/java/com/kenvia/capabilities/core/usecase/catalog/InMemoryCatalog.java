package com.kenvia.capabilities.core.usecase.catalog;

import com.kenvia.capabilities.core.domain.catalog.BusinessProfile;
import com.kenvia.capabilities.core.domain.catalog.DeliveryFee;
import com.kenvia.capabilities.core.domain.catalog.Menu;
import com.kenvia.capabilities.core.domain.catalog.MenuDraft;
import com.kenvia.capabilities.core.gateway.catalog.BusinessProfileGateway;
import com.kenvia.capabilities.core.gateway.catalog.CatalogTransactionGateway;
import com.kenvia.capabilities.core.gateway.catalog.DeliveryFeeGateway;
import com.kenvia.capabilities.core.gateway.catalog.MenuDraftGateway;
import com.kenvia.capabilities.core.gateway.catalog.MenuGateway;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/** In-memory catalog gateways for pure unit tests. */
public class InMemoryCatalog implements BusinessProfileGateway, DeliveryFeeGateway, MenuGateway, MenuDraftGateway,
        CatalogTransactionGateway {

    private final Map<UUID, BusinessProfile> profiles = new HashMap<>();
    private final Map<UUID, List<DeliveryFee>> fees = new HashMap<>();
    private final Map<String, Menu> menus = new HashMap<>();
    private final Map<UUID, MenuDraft> drafts = new HashMap<>();

    @Override
    public <T> T inTransaction(Supplier<T> action) {
        return action.get();
    }

    @Override
    public Optional<BusinessProfile> find(UUID tenantId) {
        return Optional.ofNullable(profiles.get(tenantId));
    }

    @Override
    public BusinessProfile save(BusinessProfile profile) {
        profiles.put(profile.tenantId(), profile);
        return profile;
    }

    @Override
    public List<DeliveryFee> list(UUID tenantId) {
        return fees.getOrDefault(tenantId, List.of());
    }

    @Override
    public void replaceAll(UUID tenantId, List<DeliveryFee> newFees) {
        fees.put(tenantId, new ArrayList<>(newFees));
    }

    @Override
    public Optional<DeliveryFee> findByKey(UUID tenantId, String key) {
        return list(tenantId).stream().filter(f -> f.key().equals(key)).findFirst();
    }

    @Override
    public Optional<Menu> findByDate(UUID tenantId, LocalDate date) {
        return Optional.ofNullable(menus.get(tenantId + "/" + date));
    }

    @Override
    public Menu save(Menu menu) {
        menus.put(menu.tenantId() + "/" + menu.date(), menu);
        return menu;
    }

    @Override
    public Optional<MenuDraft> findDraft(UUID tenantId) {
        return Optional.ofNullable(drafts.get(tenantId));
    }

    @Override
    public void saveDraft(MenuDraft draft) {
        drafts.put(draft.tenantId(), draft);
    }

    @Override
    public boolean deleteDraft(UUID tenantId) {
        return drafts.remove(tenantId) != null;
    }
}
