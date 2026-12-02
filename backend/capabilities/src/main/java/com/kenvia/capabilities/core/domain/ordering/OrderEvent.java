package com.kenvia.capabilities.core.domain.ordering;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * One entry of an order's history: a status or payment status change, who made it and when.
 *
 * @param from  previous value (null when the order was created)
 * @param actor "customer" (placed through the attendant), "payment" (provider webhook) or "user:&lt;id&gt;" (panel)
 */
public record OrderEvent(UUID id, UUID tenantId, UUID orderId, Kind kind, String from, String to, String actor,
                         Instant createdAt) {

    public enum Kind {
        STATUS, PAYMENT
    }

    public OrderEvent {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(orderId, "orderId");
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(to, "to");
        Objects.requireNonNull(actor, "actor");
        Objects.requireNonNull(createdAt, "createdAt");
    }

    public static OrderEvent status(Order order, OrderStatus from, String actor, Instant at) {
        return new OrderEvent(UUID.randomUUID(), order.tenantId(), order.id(), Kind.STATUS,
                from == null ? null : from.name(), order.status().name(), actor, at);
    }

    public static OrderEvent payment(Order order, PaymentStatus from, String actor, Instant at) {
        return new OrderEvent(UUID.randomUUID(), order.tenantId(), order.id(), Kind.PAYMENT,
                from == null ? null : from.name(), order.paymentStatus().name(), actor, at);
    }
}
