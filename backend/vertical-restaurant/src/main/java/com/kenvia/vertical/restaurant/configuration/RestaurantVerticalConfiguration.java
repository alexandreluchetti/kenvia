package com.kenvia.vertical.restaurant.configuration;

import com.kenvia.api.vertical.Vertical;
import com.kenvia.vertical.restaurant.entrypoint.vertical.RestaurantVertical;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class RestaurantVerticalConfiguration {

    @Bean
    Vertical restaurantVertical() {
        return new RestaurantVertical();
    }
}
