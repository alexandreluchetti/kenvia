package com.kenvia.capabilities.dataprovider.catalog;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kenvia.capabilities.core.domain.catalog.MenuItem;

import java.util.List;
import java.util.UUID;

/** (De)serializes menu items to the JSONB column, decoupled from the domain records. */
final class MenuItemsJson {

    record OptionJson(String label, long priceCents) {
    }

    record ItemJson(UUID id, String name, String description, List<OptionJson> options) {
    }

    private static final TypeReference<List<ItemJson>> LIST = new TypeReference<>() {
    };

    private final ObjectMapper json;

    MenuItemsJson(ObjectMapper json) {
        this.json = json;
    }

    String write(List<MenuItem> items) {
        try {
            return json.writeValueAsString(items.stream()
                    .map(i -> new ItemJson(i.id(), i.name(), i.description(), i.options().stream()
                            .map(o -> new OptionJson(o.label(), o.priceCents())).toList()))
                    .toList());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialize menu items", e);
        }
    }

    List<MenuItem> read(String value) {
        try {
            return json.readValue(value, LIST).stream()
                    .map(i -> new MenuItem(i.id(), i.name(), i.description(), i.options().stream()
                            .map(o -> new MenuItem.Option(o.label(), o.priceCents())).toList()))
                    .toList();
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not read menu items", e);
        }
    }
}
