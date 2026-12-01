package com.kenvia.capabilities.core.usecase.ordering;

import com.kenvia.capabilities.core.domain.catalog.Money;
import com.kenvia.capabilities.core.domain.ordering.Cart;
import com.kenvia.capabilities.core.domain.ordering.Order;
import com.kenvia.capabilities.core.exception.OrderingException;
import com.kenvia.capabilities.core.gateway.catalog.CatalogTransactionGateway;
import com.kenvia.capabilities.core.gateway.ordering.CartGateway;
import com.kenvia.capabilities.core.gateway.ordering.OrderGateway;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Turns a reviewed cart into an order, and lists orders. */
public class OrderUseCases {

    private final OrderGateway orders;
    private final CartGateway carts;
    private final CatalogTransactionGateway transactions;
    private final Clock clock;
    private final Duration cartTtl;

    public OrderUseCases(OrderGateway orders, CartGateway carts, CatalogTransactionGateway transactions, Clock clock,
                         Duration cartTtl) {
        this.orders = orders;
        this.carts = carts;
        this.transactions = transactions;
        this.clock = clock;
        this.cartTtl = cartTtl;
    }

    /**
     * Places the order from the conversation's cart, atomically: the cart must be complete and its exact current
     * version must have been shown to the customer before the confirming message. The cart is removed afterwards.
     *
     * @param customerRepliedAt arrival of the customer's message that confirms the order
     */
    public Order place(UUID conversationId, Instant customerRepliedAt) {
        UUID tenantId = OrderingTenant.require();
        return transactions.inTransaction(() -> {
            Instant now = clock.instant();
            Cart cart = carts.findCart(conversationId)
                    .filter(c -> now.isBefore(c.updatedAt().plus(cartTtl)))
                    .filter(c -> !c.isEmpty())
                    .orElseThrow(() -> new OrderingException("O carrinho está vazio."));
            if (!cart.isComplete()) {
                throw new OrderingException("Ainda falta: " + String.join(", ", cart.missing()) + ".");
            }
            if (!cart.wasReviewedBefore(customerRepliedAt)) {
                throw new OrderingException(
                        "O cliente ainda não viu o resumo final deste pedido. Mostre o resumo (view_cart) e peça a confirmação.");
            }
            if (cart.changeIsInsufficient()) {
                throw new OrderingException("O valor para troco (" + Money.format(cart.payment().changeForCents())
                        + ") é menor que o total (" + Money.format(cart.totalCents()) + ").");
            }
            Order order = Order.placeFrom(cart, orders.nextNumber(tenantId), now);
            orders.create(order);
            carts.deleteCart(conversationId);
            return order;
        });
    }

    /** The conversation's last order, if placed within {@code window} (e.g. to answer a repeated confirmation). */
    public Optional<Order> placedRecently(UUID conversationId, Duration window) {
        OrderingTenant.require();
        Instant since = clock.instant().minus(window);
        return orders.findLatestByConversation(conversationId).filter(order -> order.createdAt().isAfter(since));
    }

    /** Orders of a day in the establishment's timezone, oldest first. */
    public List<Order> listForDay(LocalDate day, ZoneId zone) {
        UUID tenantId = OrderingTenant.require();
        return orders.listCreatedBetween(tenantId, day.atStartOfDay(zone).toInstant(),
                day.plusDays(1).atStartOfDay(zone).toInstant());
    }
}
