package com.kenvia.vertical.restaurant.core.domain;

import com.kenvia.api.payment.PaymentCharge;
import com.kenvia.capabilities.core.domain.catalog.Money;
import com.kenvia.capabilities.core.domain.catalog.PaymentMethod;
import com.kenvia.capabilities.core.domain.ordering.DeliveryFeeStatus;
import com.kenvia.capabilities.core.domain.ordering.Order;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;

/**
 * Texts of Phase 4, built by code: payment instructions (Pix code, card link), payment and status updates for the
 * customer, and the order summary for the staff. Amounts always come from the order or the charge.
 */
public final class PaymentText {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private PaymentText() {
    }

    /**
     * Messages sent right after the order confirmation. For Pix, the "copia e cola" code goes alone in the last
     * message, so the customer can copy it with one tap.
     */
    public static List<String> paymentInstructions(Order order, PaymentCharge charge, ZoneId zone) {
        String until = charge.expiresAt() == null ? "" : " Válido até " + time(charge.expiresAt(), zone) + ".";
        return switch (charge.method()) {
            case PIX -> List.of("💠 *Pix do pedido nº " + order.number() + "* — " + Money.format(charge.amountCents())
                    + "\nCopie o código da próxima mensagem e cole no app do seu banco, em *Pix copia e cola*."
                    + until, charge.pixCopyPaste());
            case CARD_LINK -> List.of("💳 *Pagamento do pedido nº " + order.number() + "* — "
                    + Money.format(charge.amountCents()) + "\nPague com cartão neste link:\n" + charge.checkoutUrl()
                    + "\n" + until.strip());
        };
    }

    /** Appended to the confirmation the customer receives, telling what happens with the payment. */
    public static String afterConfirmation(Order order, boolean chargeCreated) {
        if (!order.paysOnline()) {
            return "";
        }
        if (chargeCreated) {
            return order.payment().method() == PaymentMethod.PIX
                    ? "\n\nO código Pix vem a seguir. Assim que o pagamento cair, eu te aviso por aqui."
                    : "\n\nO link de pagamento vem a seguir. Assim que o pagamento for aprovado, eu te aviso por aqui.";
        }
        return order.feeStatus() == DeliveryFeeStatus.TO_CONFIRM
                ? "\n\nO restaurante vai confirmar a taxa de entrega e enviar os dados para o pagamento."
                : "\n\nO restaurante vai enviar os dados para o pagamento.";
    }

    /** New order for the staff (administrator numbers). */
    public static String newOrderForStaff(Order order) {
        String who = order.customerName() == null ? order.customerPhone()
                : order.customerName() + " (" + order.customerPhone() + ")";
        String confirmation = OrderText.orderConfirmation(order);
        // the confirmation starts with "✅ *Pedido nº N confirmado!*"; the staff gets its own header
        String body = confirmation.substring(confirmation.indexOf('\n') + 1);
        StringBuilder text = new StringBuilder("🧾 *Novo pedido nº ").append(order.number()).append("*\n")
                .append("Cliente: ").append(who).append("\n\n").append(body);
        if (order.feeStatus() == DeliveryFeeStatus.TO_CONFIRM) {
            text.append("\n\n⚠️ Bairro fora da tabela: combine a taxa de entrega com o cliente.");
        }
        if (order.paysOnline()) {
            text.append("\n\nPagamento: aguardando (").append(OrderText.method(order.payment().method())).append(").");
        }
        return text.toString();
    }

    public static String paidForCustomer(Order order) {
        return "✅ Pagamento do pedido nº " + order.number() + " recebido (" + Money.format(order.totalCents())
                + "). Obrigado!";
    }

    public static String paidForStaff(Order order) {
        return "💰 *Pedido nº " + order.number() + " pago* — " + Money.format(order.totalCents()) + " ("
                + OrderText.method(order.payment().method()) + ").";
    }

    public static String paymentFailedForCustomer(Order order) {
        return "O pagamento do pedido nº " + order.number() + " não foi concluído (expirou ou foi recusado). Se "
                + "quiser, peça aqui que eu gero um novo, ou combine outra forma com o restaurante.";
    }

    public static String paymentFailedForStaff(Order order) {
        return "⚠️ *Pagamento do pedido nº " + order.number() + " não concluído* (expirou ou foi recusado). "
                + "O cliente foi avisado.";
    }

    /** Customer message when the staff moves the order; empty for changes the customer need not hear about. */
    public static Optional<String> statusForCustomer(Order order) {
        String n = "nº " + order.number();
        return switch (order.status()) {
            case PREPARING -> Optional.of("👩‍🍳 Seu pedido " + n + " está sendo preparado.");
            case OUT_FOR_DELIVERY -> Optional.of("🛵 Seu pedido " + n + " saiu para entrega!");
            case DELIVERED -> Optional.of("Pedido " + n + " entregue. Bom apetite! 😋");
            case CANCELLED -> Optional.of("Seu pedido " + n + " foi cancelado. Se tiver dúvidas, responda por aqui.");
            case CREATED, CONFIRMED -> Optional.empty();
        };
    }

    private static String time(Instant instant, ZoneId zone) {
        return TIME.format(instant.atZone(zone));
    }
}
