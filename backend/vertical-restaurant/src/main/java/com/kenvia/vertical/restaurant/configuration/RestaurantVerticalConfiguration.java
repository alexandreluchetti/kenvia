package com.kenvia.vertical.restaurant.configuration;

import com.kenvia.api.notification.ConversationNotifier;
import com.kenvia.api.payment.PaymentPort;
import com.kenvia.api.vertical.Vertical;
import com.kenvia.capabilities.core.usecase.catalog.BusinessProfileUseCases;
import com.kenvia.capabilities.core.usecase.catalog.DeliveryFeeUseCases;
import com.kenvia.capabilities.core.usecase.catalog.MenuDraftUseCases;
import com.kenvia.capabilities.core.usecase.catalog.MenuUseCases;
import com.kenvia.capabilities.core.usecase.ordering.CartUseCases;
import com.kenvia.capabilities.core.usecase.ordering.OrderUseCases;
import com.kenvia.vertical.restaurant.core.usecase.RestaurantOrdering;
import com.kenvia.vertical.restaurant.core.usecase.RestaurantPayments;
import com.kenvia.vertical.restaurant.entrypoint.vertical.RestaurantVertical;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration(proxyBeanMethods = false)
public class RestaurantVerticalConfiguration {

    @Bean
    RestaurantOrdering restaurantOrdering(MenuUseCases menus, BusinessProfileUseCases profiles,
                                          DeliveryFeeUseCases fees, CartUseCases carts, OrderUseCases orders,
                                          Clock clock) {
        return new RestaurantOrdering(menus, profiles, fees, carts, orders, clock);
    }

    @Bean
    RestaurantPayments restaurantPayments(PaymentPort payments, OrderUseCases orders, BusinessProfileUseCases profiles,
                                          ConversationNotifier notifier) {
        return new RestaurantPayments(payments, orders, profiles, notifier);
    }

    @Bean
    Vertical restaurantVertical(MenuUseCases menus, MenuDraftUseCases drafts, BusinessProfileUseCases profiles,
                                RestaurantOrdering ordering, RestaurantPayments payments) {
        return new RestaurantVertical(menus, drafts, profiles, ordering, payments);
    }
}
