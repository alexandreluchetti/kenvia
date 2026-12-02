package com.kenvia.vertical.restaurant.core.usecase;

import com.kenvia.api.event.DomainEvent;
import com.kenvia.api.event.PaymentStatusChanged;
import com.kenvia.api.notification.ConversationNotifier;
import com.kenvia.api.payment.ChargeMethod;
import com.kenvia.api.payment.ChargeRequest;
import com.kenvia.api.payment.PaymentCharge;
import com.kenvia.api.payment.PaymentPort;
import com.kenvia.api.payment.PaymentUnavailableException;
import com.kenvia.capabilities.core.domain.catalog.PaymentMethod;
import com.kenvia.capabilities.core.domain.ordering.DeliveryFeeStatus;
import com.kenvia.capabilities.core.domain.ordering.Order;
import com.kenvia.capabilities.core.domain.ordering.OrderPaymentChanged;
import com.kenvia.capabilities.core.domain.ordering.OrderStatusChanged;
import com.kenvia.capabilities.core.domain.ordering.PaymentStatus;
import com.kenvia.capabilities.core.exception.CatalogException;
import com.kenvia.capabilities.core.usecase.catalog.BusinessProfileUseCases;
import com.kenvia.capabilities.core.usecase.ordering.OrderUseCases;
import com.kenvia.vertical.restaurant.core.domain.PaymentText;

import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Payments and notifications of the restaurant (ADR 0008): charges the order online (Pix or card link) through the
 * platform's {@link PaymentPort}, records the provider's answer on the order and keeps customer and staff informed
 * when the payment or the order status changes.
 */
public class RestaurantPayments {

    private static final System.Logger LOG = System.getLogger(RestaurantPayments.class.getName());

    /** What happened when the customer asked for the payment data again. */
    public enum Outcome {
        SENT, NO_ORDER, ALREADY_PAID, PAY_ON_DELIVERY, FEE_TO_CONFIRM, NOT_PAYABLE, UNAVAILABLE
    }

    public record Resent(Outcome outcome, Order order, PaymentCharge charge) {
    }

    private final PaymentPort payments;
    private final OrderUseCases orders;
    private final BusinessProfileUseCases profiles;
    private final ConversationNotifier notifier;

    public RestaurantPayments(PaymentPort payments, OrderUseCases orders, BusinessProfileUseCases profiles,
                              ConversationNotifier notifier) {
        this.payments = payments;
        this.orders = orders;
        this.profiles = profiles;
        this.notifier = notifier;
    }

    public ZoneId zone() {
        return profiles.get().timezone();
    }

    /**
     * Charges the order online. Empty when it is paid on delivery, when the delivery fee is still to be confirmed
     * (the total is not final) or when the provider is unavailable (the staff sends the payment data instead).
     */
    public Optional<PaymentCharge> charge(Order order) {
        if (!order.paysOnline() || order.feeStatus() == DeliveryFeeStatus.TO_CONFIRM) {
            return Optional.empty();
        }
        String business = profiles.get().displayName();
        String description = "Pedido nº " + order.number() + (business == null ? "" : " — " + business);
        ChargeMethod method = order.payment().method() == PaymentMethod.PIX ? ChargeMethod.PIX : ChargeMethod.CARD_LINK;
        try {
            return Optional.of(payments.charge(new ChargeRequest(order.id(), method, order.totalCents(), description,
                    order.customerPhone(), order.customerName())));
        } catch (PaymentUnavailableException e) {
            LOG.log(System.Logger.Level.WARNING, "Online payment unavailable for order {0}: {1}", order.id(),
                    e.getMessage());
            return Optional.empty();
        }
    }

    /** The customer lost the Pix code, it expired, or they want the link again: same charge if still payable. */
    public Resent resend(UUID conversationId) {
        Optional<Order> latest = orders.latest(conversationId);
        if (latest.isEmpty()) {
            return new Resent(Outcome.NO_ORDER, null, null);
        }
        Order order = latest.get();
        if (order.paymentStatus() == PaymentStatus.PAID) {
            return new Resent(Outcome.ALREADY_PAID, order, null);
        }
        if (!order.paysOnline() || order.paymentStatus() == PaymentStatus.PAY_ON_DELIVERY) {
            return new Resent(Outcome.PAY_ON_DELIVERY, order, null);
        }
        if (order.paymentStatus() == PaymentStatus.REFUNDED || order.status().isFinal()) {
            return new Resent(Outcome.NOT_PAYABLE, order, null);
        }
        if (order.feeStatus() == DeliveryFeeStatus.TO_CONFIRM) {
            return new Resent(Outcome.FEE_TO_CONFIRM, order, null);
        }
        Optional<PaymentCharge> charge = charge(order);
        if (charge.isEmpty()) {
            return new Resent(Outcome.UNAVAILABLE, order, null);
        }
        if (order.paymentStatus() == PaymentStatus.FAILED) {
            order = orders.changePaymentStatus(order.id(), PaymentStatus.PENDING, OrderUseCases.CUSTOMER);
        }
        return new Resent(Outcome.SENT, order, charge.get());
    }

    public List<String> instructions(Order order, PaymentCharge charge) {
        return PaymentText.paymentInstructions(order, charge, zone());
    }

    /** Reacts to events of the restaurant's tenants (called by the platform inside the tenant scope). */
    public void onEvent(DomainEvent event) {
        switch (event) {
            case PaymentStatusChanged payment -> recordPayment(payment);
            case OrderPaymentChanged changed -> announcePayment(changed);
            case OrderStatusChanged changed -> announceStatus(changed);
            default -> {
            }
        }
    }

    /** The provider confirmed/failed the charge of an order: move the order's payment accordingly. */
    private void recordPayment(PaymentStatusChanged payment) {
        PaymentStatus target = switch (payment.status()) {
            case PAID -> PaymentStatus.PAID;
            case FAILED -> PaymentStatus.FAILED;
            case REFUNDED -> PaymentStatus.REFUNDED;
            case PENDING -> null;
        };
        if (target == null) {
            return;
        }
        try {
            // publishes OrderPaymentChanged, handled below
            orders.changePaymentStatus(payment.referenceId(), target, OrderUseCases.PAYMENT_PROVIDER);
        } catch (CatalogException e) {
            // e.g. an old Pix expiring after the order was switched to pay on delivery: nothing to do
            LOG.log(System.Logger.Level.INFO, "Payment {0} of order {1} not applied: {2}", payment.status(),
                    payment.referenceId(), e.getMessage());
        }
    }

    private void announcePayment(OrderPaymentChanged changed) {
        Order order = changed.order();
        if (order.conversationId() == null || !order.paysOnline()) {
            return;
        }
        if (order.paymentStatus() == PaymentStatus.PAID) {
            notifier.toCustomer(order.conversationId(), PaymentText.paidForCustomer(order));
            notifier.toStaff(order.conversationId(), PaymentText.paidForStaff(order));
        } else if (order.paymentStatus() == PaymentStatus.FAILED
                && OrderUseCases.PAYMENT_PROVIDER.equals(changed.actor())) {
            notifier.toCustomer(order.conversationId(), PaymentText.paymentFailedForCustomer(order));
            notifier.toStaff(order.conversationId(), PaymentText.paymentFailedForStaff(order));
        }
    }

    private void announceStatus(OrderStatusChanged changed) {
        Order order = changed.order();
        if (order.conversationId() == null || OrderUseCases.CUSTOMER.equals(changed.actor())) {
            return;
        }
        PaymentText.statusForCustomer(order).ifPresent(text -> notifier.toCustomer(order.conversationId(), text));
    }
}
