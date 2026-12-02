package com.kenvia.capabilities.core.domain.ordering;

import com.kenvia.capabilities.core.domain.catalog.PaymentMethod;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * A placed order. Totals are frozen from the cart at confirmation time.
 *
 * @param number           sequential number per establishment, shown to the customer and the kitchen
 * @param deliveryFeeCents null when the fee is {@link DeliveryFeeStatus#TO_CONFIRM} (not part of the total yet)
 */
public record Order(UUID id, UUID tenantId, int number, UUID conversationId, String customerPhone,
                    String customerName, List<CartItem> items, DeliveryAddress address, DeliveryFeeStatus feeStatus,
                    long subtotalCents, Long deliveryFeeCents, long totalCents, PaymentChoice payment,
                    OrderStatus status, PaymentStatus paymentStatus, Instant createdAt) {

    public Order {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(customerPhone, "customerPhone");
        Objects.requireNonNull(address, "address");
        Objects.requireNonNull(feeStatus, "feeStatus");
        Objects.requireNonNull(payment, "payment");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(paymentStatus, "paymentStatus");
        Objects.requireNonNull(createdAt, "createdAt");
        items = List.copyOf(items);
        if (items.isEmpty()) {
            throw new IllegalArgumentException("An order needs items");
        }
    }

    /** Freezes a complete, reviewed cart into a confirmed order (it goes to the kitchen even before payment). */
    public static Order placeFrom(Cart cart, int number, Instant now) {
        PaymentStatus paymentStatus = cart.payment().method() == PaymentMethod.PAY_ON_DELIVERY
                ? PaymentStatus.PAY_ON_DELIVERY : PaymentStatus.PENDING;
        return new Order(UUID.randomUUID(), cart.tenantId(), number, cart.conversationId(), cart.customerPhone(),
                cart.customerName(), cart.items(), cart.address(), cart.feeStatus(), cart.subtotalCents(),
                cart.deliveryFeeCents(), cart.totalCents(), cart.payment(), OrderStatus.CONFIRMED, paymentStatus, now);
    }

    public Order withStatus(OrderStatus newStatus) {
        return new Order(id, tenantId, number, conversationId, customerPhone, customerName, items, address, feeStatus,
                subtotalCents, deliveryFeeCents, totalCents, payment, newStatus, paymentStatus, createdAt);
    }

    public Order withPaymentStatus(PaymentStatus newStatus) {
        return new Order(id, tenantId, number, conversationId, customerPhone, customerName, items, address, feeStatus,
                subtotalCents, deliveryFeeCents, totalCents, payment, status, newStatus, createdAt);
    }

    /** Paid online (Pix or card link), as opposed to cash or card machine on delivery. */
    public boolean paysOnline() {
        return payment.method() != PaymentMethod.PAY_ON_DELIVERY;
    }
}
