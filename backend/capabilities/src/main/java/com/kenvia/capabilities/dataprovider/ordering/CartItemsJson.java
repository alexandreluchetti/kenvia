package com.kenvia.capabilities.dataprovider.ordering;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kenvia.capabilities.core.domain.ordering.CartItem;

import java.util.List;
import java.util.UUID;

/** (De)serializes cart/order lines to the JSONB column, decoupled from the domain records. */
final class CartItemsJson {

    record LineJson(UUID id, UUID menuItemId, String name, String option, long unitPriceCents, int quantity,
                    String notes) {
    }

    private static final TypeReference<List<LineJson>> LIST = new TypeReference<>() {
    };

    private final ObjectMapper json;

    CartItemsJson(ObjectMapper json) {
        this.json = json;
    }

    String write(List<CartItem> items) {
        try {
            return json.writeValueAsString(items.stream()
                    .map(i -> new LineJson(i.id(), i.menuItemId(), i.name(), i.option(), i.unitPriceCents(),
                            i.quantity(), i.notes()))
                    .toList());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialize cart items", e);
        }
    }

    List<CartItem> read(String value) {
        try {
            return json.readValue(value, LIST).stream()
                    .map(l -> new CartItem(l.id(), l.menuItemId(), l.name(), l.option(), l.unitPriceCents(),
                            l.quantity(), l.notes()))
                    .toList();
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not read cart items", e);
        }
    }
}
