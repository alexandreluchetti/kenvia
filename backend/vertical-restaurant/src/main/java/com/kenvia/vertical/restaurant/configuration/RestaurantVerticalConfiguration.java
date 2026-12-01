package com.kenvia.vertical.restaurant.configuration;

import com.kenvia.api.vertical.Vertical;
import com.kenvia.capabilities.core.usecase.catalog.BusinessProfileUseCases;
import com.kenvia.capabilities.core.usecase.catalog.MenuDraftUseCases;
import com.kenvia.capabilities.core.usecase.catalog.MenuUseCases;
import com.kenvia.vertical.restaurant.entrypoint.vertical.RestaurantVertical;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class RestaurantVerticalConfiguration {

    @Bean
    Vertical restaurantVertical(MenuUseCases menus, MenuDraftUseCases drafts, BusinessProfileUseCases profiles) {
        return new RestaurantVertical(menus, drafts, profiles);
    }
}
