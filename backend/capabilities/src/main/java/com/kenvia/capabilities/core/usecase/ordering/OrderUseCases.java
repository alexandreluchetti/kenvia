package com.kenvia.capabilities.core.usecase.ordering;

import com.kenvia.api.event.DomainEvent;
import com.kenvia.api.event.DomainEventPublisher;
import com.kenvia.capabilities.core.domain.catalog.Money;
import com.kenvia.capabilities.core.domain.ordering.Cart;
import com.kenvia.capabilities.core.domain.ordering.Order;
import com.kenvia.capabilities.core.domain.ordering.OrderEvent;
import com.kenvia.capabilities.core.domain.ordering.OrderPaymentChanged;
import com.kenvia.capabilities.core.domain.ordering.OrderPlaced;
import com.kenvia.capabilities.core.domain.ordering.OrderStatus;
import com.kenvia.capabilities.core.domain.ordering.OrderStatusChanged;
import com.kenvia.capabilities.core.domain.ordering.PaymentStatus;
import com.kenvia.capabilities.core.exception.CatalogNotFoundException;
import com.kenvia.capabilities.core.exception.OrderingConflictException;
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

/**
 * Turns a reviewed cart into an order, moves orders through their lifecycle (status and payment status, ADR 0008)
 * and lists them. Every change is recorded in the order's history and published as a domain event after commit.
 */
public class OrderUseCases {

    /** Actor of changes made by the customer through the attendant. */
    public static final String CUSTOMER = "customer";
    /** Actor of changes made by the payment provider (webhook). */
    public static final String PAYMENT_PROVIDER = "payment";

    private final OrderGateway orders;
    private final CartGateway carts;
    private final CatalogTransactionGateway transactions;
    private final DomainEventPublisher events;
    private final Clock clock;
    private final Duration cartTtl;

    public OrderUseCases(OrderGateway orders, CartGateway carts, CatalogTransactionGateway transactions,
                         DomainEventPublisher events, Clock clock, Duration cartTtl) {
        this.orders = orders;
        this.carts = carts;
        this.transactions = transactions;
        this.events = events;
        this.clock = clock;
        this.cartTtl = cartTtl;
    }

    /** "user:&lt;id&gt;": actor of changes made by a panel user. */
    public static String user(String userId) {
        return "user:" + userId;
    }

    /**
     * Places the order from the conversation's cart, atomically: the cart must be complete and its exact current
     * version must have been shown to the customer before the confirming message. The cart is removed afterwards.
     *
     * @param customerRepliedAt arrival of the customer's message that confirms the order
     */
    public Order place(UUID conversationId, Instant customerRepliedAt) {
        UUID tenantId = OrderingTenant.require();
        Order placed = transactions.inTransaction(() -> {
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
            orders.addEvent(OrderEvent.status(order, null, CUSTOMER, now));
            orders.addEvent(OrderEvent.payment(order, null, CUSTOMER, now));
            carts.deleteCart(conversationId);
            return order;
        });
        events.publish(new OrderPlaced(UUID.randomUUID(), tenantId, placed.createdAt(), placed));
        return placed;
    }

    /** The conversation's last order, if placed within {@code window} (e.g. to answer a repeated confirmation). */
    public Optional<Order> placedRecently(UUID conversationId, Duration window) {
        OrderingTenant.require();
        Instant since = clock.instant().minus(window);
        return orders.findLatestByConversation(conversationId).filter(order -> order.createdAt().isAfter(since));
    }

    /** The conversation's last order, whenever it was placed. */
    public Optional<Order> latest(UUID conversationId) {
        OrderingTenant.require();
        return orders.findLatestByConversation(conversationId);
    }

    public Order get(UUID orderId) {
        OrderingTenant.require();
        return orders.findById(orderId).orElseThrow(() -> new CatalogNotFoundException("Pedido não encontrado."));
    }

    public List<OrderEvent> history(UUID orderId) {
        get(orderId);
        return orders.events(orderId);
    }

    /** Orders of a day in the establishment's timezone, oldest first. */
    public List<Order> listForDay(LocalDate day, ZoneId zone) {
        UUID tenantId = OrderingTenant.require();
        return orders.listCreatedBetween(tenantId, day.atStartOfDay(zone).toInstant(),
                day.plusDays(1).atStartOfDay(zone).toInstant());
    }

    /**
     * Moves the order to {@code target} if the lifecycle allows it. Asking for the current status again changes
     * nothing (idempotent) and publishes nothing.
     */
    public Order changeStatus(UUID orderId, OrderStatus target, String actor) {
        OrderingTenant.require();
        Change change = transactions.inTransaction(() -> {
            Order order = get(orderId);
            if (order.status() == target) {
                return new Change(order, null);
            }
            if (!order.status().canMoveTo(target)) {
                throw new OrderingException("Não é possível passar o pedido nº " + order.number() + " de "
                        + order.status() + " para " + target + ".");
            }
            Instant now = clock.instant();
            if (!orders.updateStatus(orderId, order.status(), target, now)) {
                throw new OrderingConflictException("O pedido acabou de ser alterado. Atualize e tente de novo.");
            }
            Order changed = order.withStatus(target);
            orders.addEvent(OrderEvent.status(changed, order.status(), actor, now));
            return new Change(changed, new OrderStatusChanged(UUID.randomUUID(), changed.tenantId(), now, changed,
                    order.status(), actor));
        });
        return change.publish(events);
    }

    /**
     * Moves the order's payment to {@code target} if allowed. Asking for the current payment status again changes
     * nothing (idempotent: a payment webhook delivered twice notifies once).
     */
    public Order changePaymentStatus(UUID orderId, PaymentStatus target, String actor) {
        OrderingTenant.require();
        Change change = transactions.inTransaction(() -> {
            Order order = get(orderId);
            if (order.paymentStatus() == target) {
                return new Change(order, null);
            }
            if (!order.paymentStatus().canMoveTo(target)) {
                throw new OrderingException("Não é possível passar o pagamento do pedido nº " + order.number()
                        + " de " + order.paymentStatus() + " para " + target + ".");
            }
            Instant now = clock.instant();
            if (!orders.updatePaymentStatus(orderId, order.paymentStatus(), target, now)) {
                throw new OrderingConflictException("O pedido acabou de ser alterado. Atualize e tente de novo.");
            }
            Order changed = order.withPaymentStatus(target);
            orders.addEvent(OrderEvent.payment(changed, order.paymentStatus(), actor, now));
            return new Change(changed, new OrderPaymentChanged(UUID.randomUUID(), changed.tenantId(), now,
                    changed, order.paymentStatus(), actor));
        });
        return change.publish(events);
    }

    /** The changed order plus the event to publish once the transaction committed (null = nothing changed). */
    private record Change(Order order, DomainEvent event) {

        Order publish(DomainEventPublisher publisher) {
            if (event != null) {
                publisher.publish(event);
            }
            return order;
        }
    }
}
