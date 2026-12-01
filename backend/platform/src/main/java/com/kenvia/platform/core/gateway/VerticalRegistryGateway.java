package com.kenvia.platform.core.gateway;

import com.kenvia.api.vertical.Vertical;

import java.util.Optional;
import java.util.Set;

/** Knows which verticals are installed in this deployable (discovered as beans). */
public interface VerticalRegistryGateway {

    boolean exists(String verticalId);

    Set<String> availableIds();

    Optional<Vertical> find(String verticalId);
}
