package com.kenvia.vertical.restaurant.entrypoint.vertical;

import com.kenvia.capabilities.core.domain.catalog.BusinessProfile;
import com.kenvia.capabilities.core.domain.catalog.DeliveryFee;
import com.kenvia.capabilities.core.domain.catalog.Menu;
import com.kenvia.capabilities.core.domain.catalog.MenuDraft;
import com.kenvia.capabilities.core.domain.ordering.Cart;
import com.kenvia.capabilities.core.domain.ordering.Order;
import com.kenvia.capabilities.core.gateway.catalog.BusinessProfileGateway;
import com.kenvia.capabilities.core.gateway.catalog.CatalogTransactionGateway;
import com.kenvia.capabilities.core.gateway.catalog.DeliveryFeeGateway;
import com.kenvia.capabilities.core.gateway.catalog.MenuDraftGateway;
import com.kenvia.capabilities.core.gateway.catalog.MenuGateway;
import com.kenvia.capabilities.core.gateway.ordering.CartGateway;
import com.kenvia.capabilities.core.gateway.ordering.OrderGateway;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/** Minimal single-tenant in-memory catalog and ordering (the capability has its own tests). */
final class InMemoryRestaurantStore implements MenuGateway, MenuDraftGateway, BusinessProfileGateway,
        DeliveryFeeGateway, CartGateway, OrderGateway, CatalogTransactionGateway {

    final Map<LocalDate, Menu> menus = new HashMap<>();
    final Map<String, DeliveryFee> fees = new HashMap<>();
    final Map<UUID, Cart> carts = new HashMap<>();
    final List<Order> orders = new ArrayList<>();
    private MenuDraft draft;
    private BusinessProfile profile;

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

    /** Without a saved profile: default timezone (America/Sao_Paulo), no hours. */
    @Override
    public Optional<BusinessProfile> find(UUID tenantId) {
        return Optional.ofNullable(profile);
    }

    @Override
    public BusinessProfile save(BusinessProfile newProfile) {
        profile = newProfile;
        return newProfile;
    }

    @Override
    public List<DeliveryFee> list(UUID tenantId) {
        return List.copyOf(fees.values());
    }

    @Override
    public void replaceAll(UUID tenantId, List<DeliveryFee> newFees) {
        fees.clear();
        newFees.forEach(fee -> fees.put(fee.key(), fee));
    }

    @Override
    public Optional<DeliveryFee> findByKey(UUID tenantId, String neighborhoodKey) {
        return Optional.ofNullable(fees.get(neighborhoodKey));
    }

    @Override
    public Optional<Cart> findCart(UUID conversationId) {
        return Optional.ofNullable(carts.get(conversationId));
    }

    @Override
    public void saveCart(Cart cart) {
        carts.put(cart.conversationId(), cart);
    }

    @Override
    public void deleteCart(UUID conversationId) {
        carts.remove(conversationId);
    }

    @Override
    public int nextNumber(UUID tenantId) {
        return orders.size() + 1;
    }

    @Override
    public void create(Order order) {
        orders.add(order);
    }

    @Override
    public Optional<Order> findLatestByConversation(UUID conversationId) {
        return orders.stream().filter(o -> conversationId.equals(o.conversationId()))
                .max(Comparator.comparing(Order::createdAt));
    }

    @Override
    public List<Order> listCreatedBetween(UUID tenantId, Instant from, Instant to) {
        return orders.stream().filter(o -> !o.createdAt().isBefore(from) && o.createdAt().isBefore(to)).toList();
    }
}
