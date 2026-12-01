package com.kenvia.vertical.restaurant.core.domain;

import com.kenvia.capabilities.core.domain.catalog.BusinessProfile;
import com.kenvia.capabilities.core.domain.catalog.Money;
import com.kenvia.capabilities.core.domain.catalog.OpeningHours;
import com.kenvia.capabilities.core.domain.catalog.PaymentMethod;
import com.kenvia.capabilities.core.domain.ordering.Cart;
import com.kenvia.capabilities.core.domain.ordering.CartItem;
import com.kenvia.capabilities.core.domain.ordering.DeliveryAddress;
import com.kenvia.capabilities.core.domain.ordering.DeliveryFeeStatus;
import com.kenvia.capabilities.core.domain.ordering.Order;
import com.kenvia.capabilities.core.domain.ordering.PaymentChoice;

import java.time.DayOfWeek;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Customer-facing texts built by code (never by the LLM): cart summary, order confirmation, opening hours and
 * payment methods. Every amount shown to the customer comes from here.
 */
public final class OrderText {

    private static final Locale PT_BR = Locale.of("pt", "BR");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private OrderText() {
    }

    public static String cartSummary(Cart cart) {
        StringBuilder text = new StringBuilder("*Resumo do pedido*\n");
        lines(text, cart.items());
        text.append("\nSubtotal: ").append(Money.format(cart.subtotalCents()));
        if (cart.address() != null) {
            text.append('\n').append(fee(cart.address(), cart.feeStatus(), cart.deliveryFeeCents()));
        }
        text.append('\n').append(total(cart.totalCents(), cart.feeStatus()));
        if (cart.address() != null) {
            text.append("\n\n📍 ").append(address(cart.address()));
        }
        if (cart.payment() != null) {
            text.append("\n💳 ").append(payment(cart.payment()));
        }
        return text.toString();
    }

    public static String orderConfirmation(Order order) {
        StringBuilder text = new StringBuilder("✅ *Pedido nº ").append(order.number()).append(" confirmado!*\n");
        lines(text, order.items());
        text.append('\n').append(fee(order.address(), order.feeStatus(), order.deliveryFeeCents()));
        text.append('\n').append(total(order.totalCents(), order.feeStatus()));
        text.append("\n\n📍 ").append(address(order.address()));
        text.append("\n💳 ").append(payment(order.payment()));
        return text.toString();
    }

    /** e.g. "segunda a sexta: 10:30 às 14:30" lines; "não informado" when the business has no hours configured. */
    public static String openingHours(BusinessProfile profile) {
        if (profile.openingHours().isEmpty()) {
            return "Horário de funcionamento não informado.";
        }
        Map<DayOfWeek, String> byDay = new TreeMap<>();
        for (OpeningHours hours : profile.openingHours()) {
            byDay.merge(hours.day(), TIME.format(hours.opensAt()) + " às " + TIME.format(hours.closesAt()),
                    (a, b) -> a + " e " + b);
        }
        return byDay.entrySet().stream()
                .map(e -> "• " + e.getKey().getDisplayName(TextStyle.FULL, PT_BR) + ": " + e.getValue())
                .collect(Collectors.joining("\n"));
    }

    public static String paymentMethods(Set<PaymentMethod> methods) {
        return Arrays.stream(PaymentMethod.values()).filter(methods::contains).map(OrderText::method)
                .collect(Collectors.joining(", "));
    }

    public static String method(PaymentMethod method) {
        return switch (method) {
            case PIX -> "Pix";
            case CARD_LINK -> "cartão (link de pagamento)";
            case PAY_ON_DELIVERY -> "na entrega (dinheiro ou cartão)";
        };
    }

    private static void lines(StringBuilder text, List<CartItem> items) {
        for (int i = 0; i < items.size(); i++) {
            CartItem item = items.get(i);
            text.append(i + 1).append(". ").append(item.quantity()).append("x ").append(item.name())
                    .append(" (").append(item.option()).append(") — ").append(Money.format(item.totalCents()))
                    .append('\n');
            if (item.notes() != null) {
                text.append("   _obs.: ").append(item.notes()).append("_\n");
            }
        }
    }

    private static String fee(DeliveryAddress address, DeliveryFeeStatus status, Long feeCents) {
        return status == DeliveryFeeStatus.KNOWN
                ? "Entrega (" + address.neighborhood() + "): " + Money.format(feeCents)
                : "Entrega (" + address.neighborhood() + "): a confirmar pelo restaurante";
    }

    private static String total(long totalCents, DeliveryFeeStatus status) {
        return status == DeliveryFeeStatus.KNOWN
                ? "*Total: " + Money.format(totalCents) + "*"
                : "*Total: " + Money.format(totalCents) + " + taxa de entrega*";
    }

    private static String address(DeliveryAddress address) {
        return address.street() + " — " + address.neighborhood()
                + (address.reference() == null ? "" : " (ref.: " + address.reference() + ")");
    }

    private static String payment(PaymentChoice payment) {
        if (payment.method() != PaymentMethod.PAY_ON_DELIVERY) {
            return method(payment.method());
        }
        if (!payment.cash()) {
            return "na entrega, no cartão (maquininha)";
        }
        return payment.changeForCents() == null ? "na entrega, em dinheiro (sem troco)"
                : "na entrega, em dinheiro (troco para " + Money.format(payment.changeForCents()) + ")";
    }
}
