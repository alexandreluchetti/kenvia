package com.kenvia.platform.core.gateway;

import java.util.Set;

/** Knows which verticals are installed in this deployable (discovered as beans). */
public interface VerticalRegistryGateway {

    boolean exists(String verticalId);

    Set<String> availableIds();
}
