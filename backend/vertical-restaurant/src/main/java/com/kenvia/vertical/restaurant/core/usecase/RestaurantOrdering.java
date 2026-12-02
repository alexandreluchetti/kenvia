package com.kenvia.vertical.restaurant.core.usecase;

import com.kenvia.capabilities.core.domain.catalog.BusinessProfile;
import com.kenvia.capabilities.core.domain.catalog.DeliveryFee;
import com.kenvia.capabilities.core.domain.catalog.Menu;
import com.kenvia.capabilities.core.domain.catalog.MenuItem;
import com.kenvia.capabilities.core.domain.catalog.PaymentMethod;
import com.kenvia.capabilities.core.domain.ordering.Cart;
import com.kenvia.capabilities.core.domain.ordering.CartItem;
import com.kenvia.capabilities.core.domain.ordering.DeliveryAddress;
import com.kenvia.capabilities.core.domain.ordering.Order;
import com.kenvia.capabilities.core.domain.ordering.PaymentChoice;
import com.kenvia.capabilities.core.exception.OrderingException;
import com.kenvia.capabilities.core.usecase.catalog.BusinessProfileUseCases;
import com.kenvia.capabilities.core.usecase.catalog.DeliveryFeeUseCases;
import com.kenvia.capabilities.core.usecase.catalog.MenuUseCases;
import com.kenvia.capabilities.core.usecase.ordering.CartUseCases;
import com.kenvia.capabilities.core.usecase.ordering.OrderUseCases;
import com.kenvia.vertical.restaurant.core.domain.Confirmation;
import com.kenvia.vertical.restaurant.core.domain.OrderText;

import java.text.Normalizer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The restaurant's ordering rules, applied by code whatever the LLM decides:
 * <ul>
 *   <li>orders are only taken while the establishment is open;</li>
 *   <li>only items and options of today's menu can be added, at the menu's price;</li>
 *   <li>only payment methods the establishment accepts;</li>
 *   <li>an order is placed only from the summary the customer saw, after an explicit "sim" sent after it.</li>
 * </ul>
 */
public class RestaurantOrdering {

    /** A repeated "sim" right after an order was placed returns that order instead of failing. */
    static final Duration REPEATED_CONFIRMATION_WINDOW = Duration.ofMinutes(10);

    public record AddressResult(Cart cart, boolean feeKnown) {
    }

    /** @param alreadyPlaced true when the order had been placed by an earlier confirmation */
    public record PlacedOrder(Order order, boolean alreadyPlaced) {
    }

    private final MenuUseCases menus;
    private final BusinessProfileUseCases profiles;
    private final DeliveryFeeUseCases fees;
    private final CartUseCases carts;
    private final OrderUseCases orders;
    private final Clock clock;

    public RestaurantOrdering(MenuUseCases menus, BusinessProfileUseCases profiles, DeliveryFeeUseCases fees,
                              CartUseCases carts, OrderUseCases orders, Clock clock) {
        this.menus = menus;
        this.profiles = profiles;
        this.fees = fees;
        this.carts = carts;
        this.orders = orders;
        this.clock = clock;
    }

    public BusinessProfile profile() {
        return profiles.get();
    }

    public boolean isOpenNow() {
        return profiles.get().isOpenAt(clock.instant());
    }

    public Optional<Menu> todayMenu() {
        return menus.get(profiles.today());
    }

    public Optional<Cart> cart(UUID conversationId) {
        return carts.current(conversationId);
    }

    public Cart addItem(CartUseCases.Owner owner, String itemName, String optionLabel, int quantity, String notes) {
        requireOpen();
        Menu menu = todayMenu().orElseThrow(() -> new OrderingException("Não há cardápio cadastrado para hoje."));
        MenuItem item = findItem(menu, itemName);
        MenuItem.Option option = findOption(item, optionLabel);
        return carts.addItem(owner, new CartItem(UUID.randomUUID(), item.id(), item.name(), option.label(),
                option.priceCents(), quantity, notes));
    }

    public Cart updateItem(CartUseCases.Owner owner, int line, Integer quantity, String notes) {
        return carts.updateItem(owner, line, quantity, notes);
    }

    public Cart removeItem(CartUseCases.Owner owner, int line) {
        return carts.removeItem(owner, line);
    }

    public Optional<DeliveryFee> deliveryFee(String neighborhood) {
        return fees.find(neighborhood);
    }

    public AddressResult setAddress(CartUseCases.Owner owner, DeliveryAddress address) {
        Optional<DeliveryFee> fee = fees.find(address.neighborhood());
        Cart cart = carts.setAddress(owner, address, fee.map(DeliveryFee::feeCents).orElse(null));
        return new AddressResult(cart, fee.isPresent());
    }

    public Cart setPayment(CartUseCases.Owner owner, PaymentChoice payment) {
        Set<PaymentMethod> accepted = acceptedPaymentMethods();
        if (!accepted.contains(payment.method())) {
            throw new OrderingException("Forma de pagamento não aceita. Aceitamos: "
                    + OrderText.paymentMethods(accepted) + ".");
        }
        return carts.setPayment(owner, payment);
    }

    /** Methods the establishment accepts; without configuration, only payment on delivery. */
    public Set<PaymentMethod> acceptedPaymentMethods() {
        Set<PaymentMethod> configured = profiles.get().paymentMethods();
        return configured.isEmpty() ? Set.of(PaymentMethod.PAY_ON_DELIVERY) : configured;
    }

    /** Records that the customer is being shown the summary of the current cart (only for a complete cart). */
    public Cart review(CartUseCases.Owner owner) {
        Cart cart = carts.current(owner.conversationId())
                .filter(c -> !c.isEmpty())
                .orElseThrow(() -> new OrderingException("O carrinho está vazio."));
        return cart.isComplete() ? carts.markReviewed(owner) : cart;
    }

    /**
     * Places the order. Requires: open now, an explicit "sim" in the customer's latest message, and that this
     * message arrived after the customer was shown the summary of the current cart.
     */
    public PlacedOrder confirm(UUID conversationId, String latestUserText, Instant latestMessageAt) {
        Optional<Cart> cart = carts.current(conversationId).filter(c -> !c.isEmpty());
        if (cart.isEmpty()) {
            return orders.placedRecently(conversationId, REPEATED_CONFIRMATION_WINDOW)
                    .map(order -> new PlacedOrder(order, true))
                    .orElseThrow(() -> new OrderingException("O carrinho está vazio."));
        }
        requireOpen();
        if (!Confirmation.isExplicitYes(latestUserText)) {
            throw new OrderingException("""
                    O cliente ainda não confirmou explicitamente. Mostre o resumo (view_cart) e peça para \
                    responder "sim" para confirmar o pedido.""");
        }
        return new PlacedOrder(orders.place(conversationId, latestMessageAt), false);
    }

    private void requireOpen() {
        BusinessProfile profile = profiles.get();
        if (!profile.isOpenAt(clock.instant())) {
            throw new OrderingException("O estabelecimento está fechado agora e não aceita pedidos. Horários:\n"
                    + OrderText.openingHours(profile));
        }
    }

    private static MenuItem findItem(Menu menu, String name) {
        String wanted = normalize(name);
        if (wanted.isEmpty()) {
            throw new OrderingException("Informe qual prato do cardápio o cliente quer.");
        }
        List<MenuItem> exact = menu.items().stream().filter(i -> normalize(i.name()).equals(wanted)).toList();
        if (exact.size() == 1) {
            return exact.getFirst();
        }
        List<MenuItem> partial = menu.items().stream()
                .filter(i -> normalize(i.name()).contains(wanted) || wanted.contains(normalize(i.name())))
                .toList();
        if (partial.size() == 1) {
            return partial.getFirst();
        }
        throw new OrderingException("\"" + name + "\" não está no cardápio de hoje"
                + (partial.size() > 1 ? " (mais de um prato parecido)" : "") + ". Pratos de hoje: "
                + String.join(", ", menu.items().stream().map(MenuItem::name).toList()) + ".");
    }

    private static MenuItem.Option findOption(MenuItem item, String label) {
        if (label == null || label.isBlank()) {
            if (item.options().size() == 1) {
                return item.options().getFirst();
            }
            throw new OrderingException("Pergunte o tamanho de \"" + item.name() + "\": "
                    + String.join(", ", item.options().stream().map(MenuItem.Option::label).toList()) + ".");
        }
        String wanted = normalize(label);
        return item.options().stream()
                .filter(o -> normalize(o.label()).equals(wanted))
                .findFirst()
                .orElseThrow(() -> new OrderingException("\"" + item.name() + "\" não tem a opção \"" + label
                        + "\". Opções: " + String.join(", ", item.options().stream().map(MenuItem.Option::label)
                        .toList()) + "."));
    }

    static String normalize(String text) {
        if (text == null) {
            return "";
        }
        String noAccents = Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return noAccents.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").strip();
    }
}
