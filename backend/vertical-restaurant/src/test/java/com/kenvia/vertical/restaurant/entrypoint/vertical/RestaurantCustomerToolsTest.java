package com.kenvia.vertical.restaurant.entrypoint.vertical;

import com.kenvia.api.event.PaymentStatusChanged;
import com.kenvia.api.payment.ChargeMethod;
import com.kenvia.api.payment.ChargeStatus;
import com.kenvia.api.tenant.TenantContext;
import com.kenvia.api.tenant.TenantContextHolder;
import com.kenvia.api.vertical.ConversationAction;
import com.kenvia.api.vertical.ToolContext;
import com.kenvia.api.vertical.ToolDefinition;
import com.kenvia.api.vertical.ToolResult;
import com.kenvia.capabilities.core.domain.catalog.BusinessProfile;
import com.kenvia.capabilities.core.domain.catalog.DeliveryFee;
import com.kenvia.capabilities.core.domain.catalog.Menu;
import com.kenvia.capabilities.core.domain.catalog.MenuItem;
import com.kenvia.capabilities.core.domain.catalog.MenuSource;
import com.kenvia.capabilities.core.domain.catalog.OpeningHours;
import com.kenvia.capabilities.core.domain.catalog.PaymentMethod;
import com.kenvia.capabilities.core.domain.ordering.DeliveryFeeStatus;
import com.kenvia.capabilities.core.domain.ordering.Order;
import com.kenvia.capabilities.core.domain.ordering.OrderPaymentChanged;
import com.kenvia.capabilities.core.domain.ordering.OrderPlaced;
import com.kenvia.capabilities.core.domain.ordering.OrderStatusChanged;
import com.kenvia.capabilities.core.exception.OrderingException;
import com.kenvia.capabilities.core.usecase.ordering.OrderUseCases;
import com.kenvia.capabilities.core.domain.ordering.OrderStatus;
import com.kenvia.capabilities.core.domain.ordering.PaymentStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Customer attendant tools: rules enforced by code, totals computed by code. */
class RestaurantCustomerToolsTest {

    // 2026-12-01 (Tuesday) 15:00Z = 12:00 in São Paulo
    private static final Instant NOON = Instant.parse("2026-12-01T15:00:00Z");
    private static final LocalDate TODAY = LocalDate.parse("2026-12-01");

    private final RestaurantVerticalFixture.MutableClock clock = new RestaurantVerticalFixture.MutableClock(NOON);
    private final InMemoryRestaurantStore store = new InMemoryRestaurantStore();
    private final RestaurantVerticalFixture.FakePayments payments = new RestaurantVerticalFixture.FakePayments(clock);
    private final RestaurantVerticalFixture.RecordingNotifier notifier = new RestaurantVerticalFixture.RecordingNotifier();
    private final RestaurantVertical vertical = RestaurantVerticalFixture.vertical(store, clock, payments, notifier);
    private final UUID tenantId = UUID.randomUUID();
    private final TenantContext tenant = new TenantContext(tenantId, "Marmitaria da Ana", "restaurant", Map.of());
    private final UUID conversation = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        TenantContextHolder.setTenant(tenantId);
        openOn(DayOfWeek.TUESDAY, Set.of(PaymentMethod.PIX, PaymentMethod.PAY_ON_DELIVERY));
        store.replaceAll(tenantId, List.of(new DeliveryFee("Centro", 500)));
        List<MenuItem.Option> sizes = List.of(new MenuItem.Option("P", 1800), new MenuItem.Option("M", 2200),
                new MenuItem.Option("G", 2600));
        store.save(new Menu(UUID.randomUUID(), tenantId, TODAY, List.of(
                new MenuItem(null, "Frango assado", null, sizes),
                new MenuItem(null, "Bife acebolado", null, sizes),
                new MenuItem(null, "Feijoada", null, List.of(new MenuItem.Option("Único", 3000)))),
                null, MenuSource.PANEL, NOON));
    }

    @AfterEach
    void clear() {
        TenantContextHolder.clear();
    }

    @Test
    void exposesTheCustomerToolsAndAnHonestPrompt() {
        assertThat(vertical.customerTools()).extracting(ToolDefinition::name).containsExactly(
                "get_business_info", "get_today_menu", "add_to_cart", "update_cart_item", "remove_from_cart",
                "view_cart", "set_delivery_address", "get_delivery_fee", "set_payment_method", "confirm_order",
                "create_payment", "request_human");
        assertThat(vertical.systemPrompt(tenant))
                .contains("Marmitaria da Ana")
                .contains("terça-feira, 01/12/2026")
                .contains("robô")
                .contains("nunca faça contas");
    }

    @Test
    void completeOrderWithTotalsComputedByCode() {
        assertThat(call("add_to_cart", "quero 2 frango M", Map.of("item", "frango assado", "option", "M",
                "quantity", 2)).content()).contains("1. 2x Frango assado (M) — R$ 44,00");
        call("add_to_cart", "e uma feijoada sem farofa", Map.of("item", "Feijoada", "notes", "sem farofa"));
        assertThat(call("set_delivery_address", "Rua A, 10, Centro",
                Map.of("street", "Rua A, 10", "neighborhood", "centro")).content())
                .contains("Taxa de entrega para centro: R$ 5,00");
        call("set_payment_method", "dinheiro, troco pra 100",
                Map.of("method", "PAY_ON_DELIVERY", "cash", true, "change_for", 100));

        ToolResult summary = call("view_cart", "pode fechar", Map.of());
        assertThat(summary.content())
                .contains("2. 1x Feijoada (Único) — R$ 30,00")
                .contains("_obs.: sem farofa_")
                .contains("Subtotal: R$ 74,00")
                .contains("Entrega (centro): R$ 5,00")
                .contains("*Total: R$ 79,00*")
                .contains("em dinheiro (troco para R$ 100,00)");

        clock.advance(Duration.ofSeconds(30));
        ToolResult confirmed = call("confirm_order", "sim", Map.of());

        assertThat(confirmed.error()).isFalse();
        assertThat(confirmed.content()).contains("✅ *Pedido nº 1 confirmado!*").contains("*Total: R$ 79,00*");
        assertThat(store.orders).singleElement().satisfies(order -> {
            assertThat(order.totalCents()).isEqualTo(7900);
            assertThat(order.subtotalCents()).isEqualTo(7400);
            assertThat(order.deliveryFeeCents()).isEqualTo(500);
            assertThat(order.status()).isEqualTo(OrderStatus.CONFIRMED);
            assertThat(order.paymentStatus()).isEqualTo(PaymentStatus.PAY_ON_DELIVERY);
            assertThat(order.customerName()).isEqualTo("Ana");
        });
        assertThat(store.carts).isEmpty();
    }

    @Test
    void confirmationMustComeAfterTheSummaryInAnExplicitYes() {
        readyCart();
        call("view_cart", "fecha", Map.of());

        // same turn as the summary: the customer has not seen it yet
        assertThat(call("confirm_order", "sim", Map.of(), NOON).content()).contains("não viu o resumo");
        clock.advance(Duration.ofSeconds(30));
        assertThat(call("confirm_order", "não, quero mudar o endereço", Map.of()).error()).isTrue();
        assertThat(store.orders).isEmpty();

        assertThat(call("confirm_order", "sim, pode confirmar", Map.of()).error()).isFalse();
        // a repeated "sim" returns the same order instead of failing or duplicating
        ToolResult again = call("confirm_order", "sim", Map.of());
        assertThat(again.content()).contains("já tinha sido registrado").contains("Pedido nº 1");
        assertThat(again.actions()).isEmpty(); // no second charge, no second warning to the owner
        assertThat(store.orders).hasSize(1);
        assertThat(payments.requests).hasSize(1);
    }

    @Test
    void pixOrderSendsTheCodeRightAfterTheConfirmationAndWarnsTheOwner() {
        ToolResult confirmed = placePixOrder();

        assertThat(confirmed.content()).contains("✅ *Pedido nº 1 confirmado!*").contains("O código Pix vem a seguir");
        Order order = store.orders.getFirst();
        assertThat(payments.requests).singleElement().satisfies(request -> {
            assertThat(request.referenceId()).isEqualTo(order.id());
            assertThat(request.method()).isEqualTo(ChargeMethod.PIX);
            assertThat(request.amountCents()).isEqualTo(3100); // G 26,00 + entrega 5,00, from the order
        });
        assertThat(confirmed.actions()).hasSize(3);
        assertThat(confirmed.actions().getFirst()).isInstanceOfSatisfying(ConversationAction.NotifyStaff.class,
                staff -> assertThat(staff.message()).contains("Novo pedido nº 1").contains("Ana (5511999990000)")
                        .contains("*Total: R$ 31,00*").contains("Pagamento: aguardando (Pix)"));
        assertThat(confirmed.actions().subList(1, 3)).extracting(a -> ((ConversationAction.SendToCustomer) a).text())
                .satisfiesExactly(
                        intro -> assertThat(intro).contains("Pix do pedido nº 1").contains("R$ 31,00")
                                .contains("Válido até 12:30"),
                        code -> assertThat(code).isEqualTo("00020126PIX-COPIA-E-COLA"));
    }

    @Test
    void providerOutageStillConfirmsTheOrderAndAsksTheStaffToSendThePayment() {
        payments.available = false;

        ToolResult confirmed = placePixOrder();

        assertThat(confirmed.error()).isFalse();
        assertThat(confirmed.content()).contains("vai enviar os dados para o pagamento");
        assertThat(confirmed.actions()).hasSize(2).allMatch(a -> a instanceof ConversationAction.NotifyStaff);
        assertThat(((ConversationAction.NotifyStaff) confirmed.actions().getLast()).message())
                .contains("Não consegui gerar o pagamento online do pedido nº 1");
        assertThat(store.orders.getFirst().paymentStatus()).isEqualTo(PaymentStatus.PENDING);
    }

    @Test
    void createPaymentResendsTheChargeAndReopensAFailedPayment() {
        placePixOrder();
        Order order = store.orders.getFirst();
        RestaurantVerticalFixture.orders(store, clock).changePaymentStatus(order.id(), PaymentStatus.FAILED,
                OrderUseCases.PAYMENT_PROVIDER);

        ToolResult resent = call("create_payment", "o pix expirou, manda outro", Map.of());

        assertThat(resent.content()).contains("vêm a seguir").doesNotContain("PIX-COPIA-E-COLA");
        assertThat(resent.actions()).hasSize(2).allMatch(a -> a instanceof ConversationAction.SendToCustomer);
        assertThat(store.orders.getFirst().paymentStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(payments.requests).hasSize(2);
    }

    @Test
    void createPaymentWithoutOnlinePaymentChargesNothing() {
        assertThat(call("create_payment", "manda o pix", Map.of()).error()).isTrue();

        readyCart();
        call("set_payment_method", "na entrega", Map.of("method", "PAY_ON_DELIVERY"));
        call("view_cart", "fecha", Map.of());
        clock.advance(Duration.ofSeconds(5));
        call("confirm_order", "sim", Map.of());

        assertThat(call("create_payment", "manda o pix", Map.of()).content()).contains("pago na entrega");
        assertThat(payments.requests).isEmpty();
    }

    @Test
    void confirmedPaymentMarksTheOrderPaidAndNotifiesCustomerAndOwnerOnce() {
        placePixOrder();
        assertThat(store.published).singleElement().isInstanceOf(OrderPlaced.class); // the panel learns about it
        store.published.clear();
        Order order = store.orders.getFirst();
        PaymentStatusChanged paid = new PaymentStatusChanged(UUID.randomUUID(), tenantId, clock.instant(),
                UUID.randomUUID(), order.id(), ChargeMethod.PIX, ChargeStatus.PAID, 3100);

        vertical.onEvent(paid);
        vertical.onEvent(paid); // provider delivered the notification twice
        store.published.forEach(vertical::onEvent); // what the platform does after each commit

        assertThat(store.orders.getFirst().paymentStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(store.published).singleElement().isInstanceOf(OrderPaymentChanged.class);
        assertThat(notifier.toCustomer()).containsExactly("✅ Pagamento do pedido nº 1 recebido (R$ 31,00). Obrigado!");
        assertThat(notifier.toStaff()).singleElement().asString().contains("Pedido nº 1 pago").contains("R$ 31,00");
    }

    @Test
    void staffMovingTheOrderNotifiesTheCustomerAndInvalidMovesAreRefused() {
        placePixOrder();
        store.published.clear();
        UUID orderId = store.orders.getFirst().id();
        OrderUseCases orders = RestaurantVerticalFixture.orders(store, clock);

        assertThatThrownBy(() -> orders.changeStatus(orderId, OrderStatus.DELIVERED, OrderUseCases.user("u1")))
                .isInstanceOf(OrderingException.class);
        orders.changeStatus(orderId, OrderStatus.PREPARING, OrderUseCases.user("u1"));
        orders.changeStatus(orderId, OrderStatus.OUT_FOR_DELIVERY, OrderUseCases.user("u1"));
        store.published.forEach(vertical::onEvent);

        assertThat(store.published).allMatch(e -> e instanceof OrderStatusChanged);
        assertThat(notifier.toCustomer()).containsExactly("👩‍🍳 Seu pedido nº 1 está sendo preparado.",
                "🛵 Seu pedido nº 1 saiu para entrega!");
        assertThat(store.orderEvents).extracting(e -> e.kind() + ":" + e.from() + "->" + e.to() + " by " + e.actor())
                .containsExactly("STATUS:null->CONFIRMED by customer", "PAYMENT:null->PENDING by customer",
                        "STATUS:CONFIRMED->PREPARING by user:u1", "STATUS:PREPARING->OUT_FOR_DELIVERY by user:u1");
    }

    /** Pix order of 1 frango G (R$ 26,00) + entrega Centro (R$ 5,00), confirmed after the summary. */
    private ToolResult placePixOrder() {
        readyCart();
        call("view_cart", "fecha", Map.of());
        clock.advance(Duration.ofSeconds(30));
        return call("confirm_order", "sim", Map.of());
    }

    @Test
    void anyChangeAfterTheSummaryRequiresANewSummary() {
        readyCart();
        call("view_cart", "fecha", Map.of());
        clock.advance(Duration.ofSeconds(10));
        call("add_to_cart", "põe mais um bife P", Map.of("item", "bife", "option", "P"));
        clock.advance(Duration.ofSeconds(10));

        assertThat(call("confirm_order", "sim", Map.of()).content()).contains("não viu o resumo");
    }

    @Test
    void onlyItemsAndOptionsOfTodaysMenu() {
        ToolResult unknown = call("add_to_cart", "quero lasanha", Map.of("item", "Lasanha", "option", "M"));
        assertThat(unknown.error()).isTrue();
        assertThat(unknown.content()).contains("Frango assado, Bife acebolado, Feijoada");

        assertThat(call("add_to_cart", "frango", Map.of("item", "Frango assado")).content())
                .contains("Pergunte o tamanho").contains("P, M, G");
        assertThat(call("add_to_cart", "frango gigante", Map.of("item", "Frango assado", "option", "GG")).error())
                .isTrue();
        assertThat(store.carts).isEmpty();
    }

    @Test
    void closedStoreDoesNotTakeOrders() {
        clock.advance(Duration.ofHours(12)); // midnight in São Paulo

        ToolResult result = call("add_to_cart", "quero 1 frango P", Map.of("item", "Frango assado", "option", "P"));

        assertThat(result.error()).isTrue();
        assertThat(result.content()).contains("fechado").contains("terça-feira: 00:00 às 23:59");
        assertThat(call("get_business_info", "vcs estão abertos?", Map.of()).content()).contains("Fechado agora");
    }

    @Test
    void unknownNeighborhoodWarnsTheStaffAndKeepsTheFeeToConfirm() {
        call("add_to_cart", "1 frango P", Map.of("item", "Frango assado", "option", "P"));

        ToolResult address = call("set_delivery_address", "Rua B, 5, Vila Nova",
                Map.of("street", "Rua B, 5", "neighborhood", "Vila Nova"));

        assertThat(address.content()).contains("Entrega (Vila Nova): a confirmar pelo restaurante")
                .contains("*Total: R$ 18,00 + taxa de entrega*");
        assertThat(address.actions()).singleElement().isInstanceOfSatisfying(ConversationAction.NotifyStaff.class,
                notify -> assertThat(notify.message()).contains("Vila Nova").contains("Ana (5511999990000)"));

        call("set_payment_method", "pix", Map.of("method", "PIX"));
        call("view_cart", "fecha", Map.of());
        clock.advance(Duration.ofSeconds(5));
        assertThat(call("confirm_order", "ok", Map.of()).content())
                .contains("vai confirmar a taxa de entrega").contains("dados para o pagamento");
        Order order = store.orders.getFirst();
        assertThat(order.feeStatus()).isEqualTo(DeliveryFeeStatus.TO_CONFIRM);
        assertThat(order.deliveryFeeCents()).isNull();
        assertThat(order.paymentStatus()).isEqualTo(PaymentStatus.PENDING);
        assertThat(payments.requests).isEmpty(); // the total is not final: no charge until the fee is confirmed
    }

    @Test
    void paymentMustBeAcceptedAndCashMustCoverTheTotal() {
        call("add_to_cart", "2 feijoadas", Map.of("item", "Feijoada", "quantity", 2));

        assertThat(call("set_payment_method", "cartão", Map.of("method", "CARD_LINK")).content())
                .contains("não aceita").contains("Pix, na entrega");
        assertThat(call("set_payment_method", "dinheiro, troco pra 50",
                Map.of("method", "PAY_ON_DELIVERY", "cash", true, "change_for", "50")).content())
                .contains("menor que o total");
    }

    @Test
    void noMenuTodayHandsOffToAPerson() {
        store.menus.clear();

        ToolResult result = call("get_today_menu", "qual o cardápio?", Map.of());

        assertThat(result.actions()).singleElement().isInstanceOf(ConversationAction.HandOffToHuman.class);
    }

    @Test
    void customerCanAskForAPerson() {
        ToolResult result = call("request_human", "quero falar com alguém", Map.of("reason", "Reclamação do pedido"));

        assertThat(result.actions()).containsExactly(new ConversationAction.HandOffToHuman("Reclamação do pedido"));
    }

    @Test
    void cartLinesCanBeChangedAndRemoved() {
        call("add_to_cart", "1 frango P", Map.of("item", "Frango assado", "option", "P"));
        call("add_to_cart", "1 bife G", Map.of("item", "Bife acebolado", "option", "G"));

        assertThat(call("update_cart_item", "frango são 3", Map.of("line", 1, "quantity", 3)).content())
                .contains("1. 3x Frango assado (P) — R$ 54,00");
        assertThat(call("remove_from_cart", "tira o bife", Map.of("line", 2)).content())
                .doesNotContain("Bife").contains("Subtotal: R$ 54,00");
        assertThat(call("remove_from_cart", "tira o 5", Map.of("line", 5)).error()).isTrue();
    }

    private void readyCart() {
        call("add_to_cart", "1 frango G", Map.of("item", "Frango assado", "option", "G"));
        call("set_delivery_address", "Rua A, 10, Centro", Map.of("street", "Rua A, 10", "neighborhood", "Centro"));
        call("set_payment_method", "pix", Map.of("method", "PIX"));
    }

    private void openOn(DayOfWeek day, Set<PaymentMethod> payments) {
        store.save(new BusinessProfile(tenantId, null, null, "Rua das Flores, 10", null, payments,
                List.of(new OpeningHours(day, LocalTime.MIDNIGHT, LocalTime.of(23, 59))), NOON));
    }

    private ToolResult call(String tool, String latestUserText, Map<String, Object> args) {
        return call(tool, latestUserText, args, clock.instant());
    }

    private ToolResult call(String tool, String latestUserText, Map<String, Object> args, Instant messageAt) {
        ToolDefinition definition = vertical.customerTools().stream().filter(t -> t.name().equals(tool)).findFirst()
                .orElseThrow();
        return definition.handler().handle(new ToolContext(tenant, conversation, "5511999990000", "Ana",
                latestUserText, messageAt), args);
    }
}
