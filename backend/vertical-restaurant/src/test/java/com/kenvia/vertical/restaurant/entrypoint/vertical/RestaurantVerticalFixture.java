package com.kenvia.vertical.restaurant.entrypoint.vertical;

import com.kenvia.capabilities.core.usecase.catalog.BusinessProfileUseCases;
import com.kenvia.capabilities.core.usecase.catalog.DeliveryFeeUseCases;
import com.kenvia.capabilities.core.usecase.catalog.MenuDraftUseCases;
import com.kenvia.capabilities.core.usecase.catalog.MenuUseCases;
import com.kenvia.capabilities.core.usecase.ordering.CartUseCases;
import com.kenvia.capabilities.core.usecase.ordering.OrderUseCases;
import com.kenvia.vertical.restaurant.core.usecase.RestaurantOrdering;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** Builds the restaurant vertical over an {@link InMemoryRestaurantStore}. */
final class RestaurantVerticalFixture {

    static final Duration CART_TTL = Duration.ofHours(12);

    private RestaurantVerticalFixture() {
    }

    static RestaurantOrdering ordering(InMemoryRestaurantStore store, Clock clock) {
        return new RestaurantOrdering(new MenuUseCases(store, store, clock),
                new BusinessProfileUseCases(store, store, clock), new DeliveryFeeUseCases(store, store),
                new CartUseCases(store, store, clock, CART_TTL), new OrderUseCases(store, store, store, clock, CART_TTL),
                clock);
    }

    static RestaurantVertical vertical(InMemoryRestaurantStore store, Clock clock) {
        return new RestaurantVertical(new MenuUseCases(store, store, clock),
                new MenuDraftUseCases(store, store, store, clock, Duration.ofHours(2)),
                new BusinessProfileUseCases(store, store, clock), ordering(store, clock));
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
