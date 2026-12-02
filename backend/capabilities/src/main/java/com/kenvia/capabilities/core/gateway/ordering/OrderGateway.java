package com.kenvia.capabilities.core.gateway.ordering;

import com.kenvia.capabilities.core.domain.ordering.Order;
import com.kenvia.capabilities.core.domain.ordering.OrderEvent;
import com.kenvia.capabilities.core.domain.ordering.OrderStatus;
import com.kenvia.capabilities.core.domain.ordering.PaymentStatus;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrderGateway {

    /**
     * Next order number of the tenant. Serialized per tenant until the end of the current transaction, so two
     * concurrent orders never get the same number. Must run inside a transaction.
     */
    int nextNumber(UUID tenantId);

    void create(Order order);

    Optional<Order> findById(UUID orderId);

    Optional<Order> findLatestByConversation(UUID conversationId);

    /** Orders created in [from, to), oldest first. */
    List<Order> listCreatedBetween(UUID tenantId, Instant from, Instant to);

    /** Compare-and-set: changes the status only if it is still {@code from}. @return false if it was not */
    boolean updateStatus(UUID orderId, OrderStatus from, OrderStatus to, Instant at);

    /** Compare-and-set on the payment status. @return false if it was not {@code from} anymore */
    boolean updatePaymentStatus(UUID orderId, PaymentStatus from, PaymentStatus to, Instant at);

    void addEvent(OrderEvent event);

    /** History of the order, oldest first. */
    List<OrderEvent> events(UUID orderId);
}
