package com.kenvia.capabilities.configuration;

import com.kenvia.api.event.DomainEventPublisher;
import com.kenvia.capabilities.core.gateway.catalog.BusinessProfileGateway;
import com.kenvia.capabilities.core.gateway.catalog.CatalogTransactionGateway;
import com.kenvia.capabilities.core.gateway.catalog.DeliveryFeeGateway;
import com.kenvia.capabilities.core.gateway.catalog.MenuDraftGateway;
import com.kenvia.capabilities.core.gateway.catalog.MenuGateway;
import com.kenvia.capabilities.core.usecase.catalog.BusinessProfileUseCases;
import com.kenvia.capabilities.core.usecase.catalog.DeliveryFeeUseCases;
import com.kenvia.capabilities.core.usecase.catalog.MenuDraftUseCases;
import com.kenvia.capabilities.core.usecase.catalog.MenuUseCases;
import com.kenvia.capabilities.core.gateway.ordering.CartGateway;
import com.kenvia.capabilities.core.gateway.ordering.OrderGateway;
import com.kenvia.capabilities.core.usecase.ordering.CartUseCases;
import com.kenvia.capabilities.core.usecase.ordering.OrderUseCases;
import com.kenvia.capabilities.dataprovider.catalog.SpringCatalogTransactionGateway;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Clock;
import java.time.Duration;

/** Wires the catalog and ordering capabilities. Use cases are plain Java classes. */
@Configuration(proxyBeanMethods = false)
public class CapabilitiesConfiguration {

    @Bean
    CatalogTransactionGateway catalogTransactionGateway(PlatformTransactionManager transactionManager) {
        return new SpringCatalogTransactionGateway(transactionManager);
    }

    @Bean
    BusinessProfileUseCases businessProfileUseCases(BusinessProfileGateway profiles, CatalogTransactionGateway tx,
                                                    Clock clock) {
        return new BusinessProfileUseCases(profiles, tx, clock);
    }

    @Bean
    DeliveryFeeUseCases deliveryFeeUseCases(DeliveryFeeGateway fees, CatalogTransactionGateway tx) {
        return new DeliveryFeeUseCases(fees, tx);
    }

    @Bean
    MenuUseCases menuUseCases(MenuGateway menus, CatalogTransactionGateway tx, Clock clock) {
        return new MenuUseCases(menus, tx, clock);
    }

    @Bean
    MenuDraftUseCases menuDraftUseCases(MenuDraftGateway drafts, MenuGateway menus, CatalogTransactionGateway tx,
                                        Clock clock,
                                        @Value("${kenvia.catalog.menu-draft-ttl:2h}") Duration draftTtl) {
        return new MenuDraftUseCases(drafts, menus, tx, clock, draftTtl);
    }

    @Bean
    CartUseCases cartUseCases(CartGateway carts, CatalogTransactionGateway tx, Clock clock,
                              @Value("${kenvia.ordering.cart-ttl:12h}") Duration cartTtl) {
        return new CartUseCases(carts, tx, clock, cartTtl);
    }

    @Bean
    OrderUseCases orderUseCases(OrderGateway orders, CartGateway carts, CatalogTransactionGateway tx,
                                DomainEventPublisher events, Clock clock,
                                @Value("${kenvia.ordering.cart-ttl:12h}") Duration cartTtl) {
        return new OrderUseCases(orders, carts, tx, events, clock, cartTtl);
    }
}
