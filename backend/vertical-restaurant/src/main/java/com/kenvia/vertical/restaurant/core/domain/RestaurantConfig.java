package com.kenvia.vertical.restaurant.core.domain;

import java.util.List;

/**
 * Restaurant specific configuration, stored as JSONB in {@code tenants.vertical_config}.
 * Fields will grow from Phase 2 on.
 *
 * @param mealSizes                 available sizes of marmita, e.g. P, M, G
 * @param averageDeliveryTimeMinutes average delivery time informed to customers
 * @param askForChangeOnCash        whether the bot asks if the customer needs change when paying in cash
 */
public record RestaurantConfig(List<String> mealSizes, int averageDeliveryTimeMinutes, boolean askForChangeOnCash) {

    public static RestaurantConfig defaults() {
        return new RestaurantConfig(List.of("P", "M", "G"), 45, true);
    }
}
