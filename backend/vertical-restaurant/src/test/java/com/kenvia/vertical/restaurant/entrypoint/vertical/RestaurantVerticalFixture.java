package com.kenvia.vertical.restaurant.entrypoint.vertical;

import com.kenvia.api.notification.ConversationNotifier;
import com.kenvia.api.payment.ChargeRequest;
import com.kenvia.api.payment.ChargeStatus;
import com.kenvia.api.payment.PaymentCharge;
import com.kenvia.api.payment.PaymentPort;
import com.kenvia.api.payment.PaymentUnavailableException;
import com.kenvia.capabilities.core.usecase.catalog.BusinessProfileUseCases;
import com.kenvia.capabilities.core.usecase.catalog.DeliveryFeeUseCases;
import com.kenvia.capabilities.core.usecase.catalog.MenuDraftUseCases;
import com.kenvia.capabilities.core.usecase.catalog.MenuUseCases;
import com.kenvia.capabilities.core.usecase.ordering.CartUseCases;
import com.kenvia.capabilities.core.usecase.ordering.OrderUseCases;
import com.kenvia.vertical.restaurant.core.usecase.RestaurantOrdering;
import com.kenvia.vertical.restaurant.core.usecase.RestaurantPayments;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Builds the restaurant vertical over an {@link InMemoryRestaurantStore} and fake platform ports. */
final class RestaurantVerticalFixture {

    static final Duration CART_TTL = Duration.ofHours(12);

    private RestaurantVerticalFixture() {
    }

    static OrderUseCases orders(InMemoryRestaurantStore store, Clock clock) {
        return new OrderUseCases(store, store, store, store, clock, CART_TTL);
    }

    static RestaurantOrdering ordering(InMemoryRestaurantStore store, Clock clock) {
        return new RestaurantOrdering(new MenuUseCases(store, store, clock),
                new BusinessProfileUseCases(store, store, clock), new DeliveryFeeUseCases(store, store),
                new CartUseCases(store, store, clock, CART_TTL), orders(store, clock), clock);
    }

    static RestaurantPayments payments(InMemoryRestaurantStore store, Clock clock, FakePayments payments,
                                       RecordingNotifier notifier) {
        return new RestaurantPayments(payments, orders(store, clock), new BusinessProfileUseCases(store, store, clock),
                notifier);
    }

    static RestaurantVertical vertical(InMemoryRestaurantStore store, Clock clock) {
        return vertical(store, clock, new FakePayments(clock), new RecordingNotifier());
    }

    static RestaurantVertical vertical(InMemoryRestaurantStore store, Clock clock, FakePayments payments,
                                       RecordingNotifier notifier) {
        return new RestaurantVertical(new MenuUseCases(store, store, clock),
                new MenuDraftUseCases(store, store, store, clock, Duration.ofHours(2)),
                new BusinessProfileUseCases(store, store, clock), ordering(store, clock),
                payments(store, clock, payments, notifier));
    }

    /** Payment port that "creates" charges in memory; can be switched off to simulate a provider outage. */
    static final class FakePayments implements PaymentPort {

        final List<ChargeRequest> requests = new ArrayList<>();
        boolean available = true;
        private final Clock clock;

        FakePayments(Clock clock) {
            this.clock = clock;
        }

        @Override
        public PaymentCharge charge(ChargeRequest request) {
            if (!available) {
                throw new PaymentUnavailableException("provider down");
            }
            requests.add(request);
            return new PaymentCharge(UUID.randomUUID(), request.referenceId(), request.method(), ChargeStatus.PENDING,
                    request.amountCents(), "00020126PIX-COPIA-E-COLA", "QR==", "https://pay.example/checkout",
                    clock.instant().plus(Duration.ofMinutes(30)));
        }
    }

    /** Records what would be sent outside the agent's turn. */
    static final class RecordingNotifier implements ConversationNotifier {

        record Sent(UUID conversationId, boolean staff, String text) {
        }

        final List<Sent> sent = new ArrayList<>();

        @Override
        public void toCustomer(UUID conversationId, String text) {
            sent.add(new Sent(conversationId, false, text));
        }

        @Override
        public void toStaff(UUID conversationId, String text) {
            sent.add(new Sent(conversationId, true, text));
        }

        List<String> toCustomer() {
            return sent.stream().filter(s -> !s.staff()).map(Sent::text).toList();
        }

        List<String> toStaff() {
            return sent.stream().filter(Sent::staff).map(Sent::text).toList();
        }
    }

    /** A clock the test can move forward (e.g. to send the customer's reply after the summary). */
    static final class MutableClock extends Clock {

        private Instant now;

        MutableClock(Instant start) {
            this.now = start;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
