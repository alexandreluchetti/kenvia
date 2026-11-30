package com.kenvia.vertical.restaurant.entrypoint.vertical;

import com.kenvia.api.tenant.TenantContext;
import com.kenvia.vertical.restaurant.core.domain.RestaurantConfig;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class RestaurantVerticalTest {

    private final RestaurantVertical vertical = new RestaurantVertical();

    @Test
    void exposesStableIdAndConfigType() {
        assertThat(vertical.id()).isEqualTo("restaurant");
        assertThat(vertical.configType()).isEqualTo(RestaurantConfig.class);
    }

    @Test
    void promptMentionsTenantName() {
        TenantContext ctx = new TenantContext(UUID.randomUUID(), "Marmitaria da Ana", "restaurant", Map.of());

        assertThat(vertical.systemPrompt(ctx)).contains("Marmitaria da Ana");
    }
}
