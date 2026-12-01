package com.kenvia.capabilities.core.usecase.ordering;

import com.kenvia.capabilities.core.domain.ordering.Cart;
import com.kenvia.capabilities.core.domain.ordering.CartItem;
import com.kenvia.capabilities.core.domain.ordering.DeliveryAddress;
import com.kenvia.capabilities.core.domain.ordering.DeliveryFeeStatus;
import com.kenvia.capabilities.core.domain.ordering.PaymentChoice;
import com.kenvia.capabilities.core.gateway.catalog.CatalogTransactionGateway;
import com.kenvia.capabilities.core.gateway.ordering.CartGateway;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;

/**
 * Cart of a customer conversation. Prices and rules about what may be sold come from the caller (the vertical,
 * which reads the menu); this class only keeps the cart consistent and computes totals. A cart idle for longer
 * than the TTL is discarded, so yesterday's half-finished order never resurfaces.
 */
public class CartUseCases {

    /** Who the cart belongs to. */
    public record Owner(UUID conversationId, String customerPhone, String customerName) {
    }

    private final CartGateway carts;
    private final CatalogTransactionGateway transactions;
    private final Clock clock;
    private final Duration cartTtl;

    public CartUseCases(CartGateway carts, CatalogTransactionGateway transactions, Clock clock, Duration cartTtl) {
        this.carts = carts;
        this.transactions = transactions;
        this.clock = clock;
        this.cartTtl = cartTtl;
    }

    /** The current (non-expired) cart of the conversation. */
    public Optional<Cart> current(UUID conversationId) {
        OrderingTenant.require();
        return carts.findCart(conversationId).filter(cart -> !isExpired(cart, clock.instant()));
    }

    public Cart addItem(Owner owner, CartItem item) {
        return change(owner, (cart, now) -> cart.add(item, now));
    }

    /** @param line 1-based position; null quantity/notes keep the current value */
    public Cart updateItem(Owner owner, int line, Integer quantity, String notes) {
        return change(owner, (cart, now) -> cart.update(line, quantity, notes, now));
    }

    public Cart removeItem(Owner owner, int line) {
        return change(owner, (cart, now) -> cart.remove(line, now));
    }

    /** @param feeCents the fee from the establishment's table, or null when the neighborhood is not in it */
    public Cart setAddress(Owner owner, DeliveryAddress address, Long feeCents) {
        DeliveryFeeStatus status = feeCents == null ? DeliveryFeeStatus.TO_CONFIRM : DeliveryFeeStatus.KNOWN;
        return change(owner, (cart, now) -> cart.withAddress(address, status, feeCents, now));
    }

    public Cart setPayment(Owner owner, PaymentChoice payment) {
        return change(owner, (cart, now) -> cart.withPayment(payment, now));
    }

    /** Marks the current version as shown to the customer (required before placing the order). */
    public Cart markReviewed(Owner owner) {
        return change(owner, (cart, now) -> cart.reviewed(now));
    }

    public void clear(UUID conversationId) {
        OrderingTenant.require();
        transactions.inTransaction(() -> {
            carts.deleteCart(conversationId);
            return null;
        });
    }

    private Cart change(Owner owner, BiFunction<Cart, Instant, Cart> change) {
        UUID tenantId = OrderingTenant.require();
        return transactions.inTransaction(() -> {
            Instant now = clock.instant();
            Cart cart = carts.findCart(owner.conversationId())
                    .filter(existing -> !isExpired(existing, now))
                    .orElseGet(() -> Cart.empty(owner.conversationId(), tenantId, owner.customerPhone(),
                            owner.customerName(), now));
            Cart changed = change.apply(cart, now);
            carts.saveCart(changed);
            return changed;
        });
    }

    private boolean isExpired(Cart cart, Instant now) {
        return !now.isBefore(cart.updatedAt().plus(cartTtl));
    }
}
