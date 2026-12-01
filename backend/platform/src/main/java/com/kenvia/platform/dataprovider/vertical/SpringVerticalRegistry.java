package com.kenvia.platform.dataprovider.vertical;

import com.kenvia.api.vertical.Vertical;
import com.kenvia.platform.core.gateway.VerticalRegistryGateway;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Collects every {@link Vertical} bean on the classpath. Adding a vertical = adding its module to the app. */
@Component
public class SpringVerticalRegistry implements VerticalRegistryGateway {

    private final Map<String, Vertical> verticals;

    public SpringVerticalRegistry(List<Vertical> verticals) {
        this.verticals = verticals.stream().collect(Collectors.toUnmodifiableMap(Vertical::id, Function.identity(),
                (a, b) -> {
                    throw new IllegalStateException("Duplicated vertical id: " + a.id());
                }));
    }

    @Override
    public boolean exists(String verticalId) {
        return verticalId != null && verticals.containsKey(verticalId);
    }

    @Override
    public Set<String> availableIds() {
        return new TreeSet<>(verticals.keySet());
    }

    @Override
    public Optional<Vertical> find(String verticalId) {
        return Optional.ofNullable(verticals.get(verticalId));
    }
}
