package com.kenvia.capabilities.core.domain.ordering;

import com.kenvia.capabilities.core.domain.catalog.PaymentMethod;
import com.kenvia.capabilities.core.exception.OrderingException;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CartTest {

    private static final Instant T0 = Instant.parse("2026-12-01T15:00:00Z");
    private final UUID menuItem = UUID.randomUUID();

    @Test
    void totalsAreComputedFromUnitPricesAndTheKnownFee() {
        Cart cart = empty()
                .add(line(menuItem, "M", 2200, 2, null), T0)
                .add(line(UUID.randomUUID(), "Único", 3000, 1, "sem farofa"), T0)
                .withAddress(new DeliveryAddress("Rua A, 10", "Centro", null), DeliveryFeeStatus.KNOWN, 500L, T0);

        assertThat(cart.subtotalCents()).isEqualTo(7400);
        assertThat(cart.totalCents()).isEqualTo(7900);
    }

    @Test
    void feeToConfirmIsNotPartOfTheTotal() {
        Cart cart = empty().add(line(menuItem, "P", 1800, 1, null), T0)
                .withAddress(new DeliveryAddress("Rua B", "Vila Nova", null), DeliveryFeeStatus.TO_CONFIRM, 999L, T0);

        assertThat(cart.deliveryFeeCents()).isNull();
        assertThat(cart.totalCents()).isEqualTo(1800);
    }

    @Test
    void sameProductIsMergedButDifferentRemarksAreNot() {
        Cart cart = empty()
                .add(line(menuItem, "M", 2200, 1, null), T0)
                .add(line(menuItem, "m", 2200, 2, null), T0)
                .add(line(menuItem, "M", 2200, 1, "sem cebola"), T0);

        assertThat(cart.items()).hasSize(2);
        assertThat(cart.items().getFirst().quantity()).isEqualTo(3);
    }

    @Test
    void anyChangeInvalidatesThePreviousReview() {
        Cart reviewed = complete().reviewed(T0);
        assertThat(reviewed.wasReviewedBefore(T0.plusSeconds(1))).isTrue();
        assertThat(reviewed.wasReviewedBefore(T0)).isFalse(); // a reply must come after the summary

        Cart changed = reviewed.update(1, 3, null, T0.plusSeconds(5));
        assertThat(changed.isReviewed()).isFalse();
        assertThat(changed.wasReviewedBefore(T0.plusSeconds(10))).isFalse();
    }

    @Test
    void missingPartsAreListedAndInvalidLinesRejected() {
        assertThat(empty().missing()).containsExactly("itens do pedido",
                "endereço de entrega (rua, número e bairro)", "forma de pagamento");
        assertThatThrownBy(() -> empty().remove(1, T0)).isInstanceOf(OrderingException.class)
                .hasMessageContaining("vazio");
        assertThatThrownBy(() -> line(menuItem, "M", 2200, 0, null)).isInstanceOf(OrderingException.class);
    }

    @Test
    void cashChangeMustCoverTheTotal() {
        Cart cart = complete().withPayment(new PaymentChoice(PaymentMethod.PAY_ON_DELIVERY, true, 2000L), T0);
        assertThat(cart.changeIsInsufficient()).isTrue();

        PaymentChoice pix = new PaymentChoice(PaymentMethod.PIX, true, 5000L);
        assertThat(pix.cash()).isFalse();
        assertThat(pix.changeForCents()).isNull();
    }

    @Test
    void orderFreezesTheCartAndGoesToTheKitchenConfirmed() {
        Order order = Order.placeFrom(complete().reviewed(T0), 7, T0);

        assertThat(order.number()).isEqualTo(7);
        assertThat(order.totalCents()).isEqualTo(2700);
        assertThat(order.status()).isEqualTo(OrderStatus.CONFIRMED);
        assertThat(order.paymentStatus()).isEqualTo(PaymentStatus.PENDING);
    }

    private Cart complete() {
        return empty().add(line(menuItem, "M", 2200, 1, null), T0)
                .withAddress(new DeliveryAddress("Rua A, 10", "Centro", null), DeliveryFeeStatus.KNOWN, 500L, T0)
                .withPayment(new PaymentChoice(PaymentMethod.PIX, false, null), T0);
    }

    private static Cart empty() {
        return Cart.empty(UUID.randomUUID(), UUID.randomUUID(), "5511999990000", "Ana", T0);
    }

    private static CartItem line(UUID menuItemId, String option, long price, int quantity, String notes) {
        return new CartItem(UUID.randomUUID(), menuItemId, "Prato", option, price, quantity, notes);
    }
}
