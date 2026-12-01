package com.kenvia.capabilities.core.gateway.catalog;

import com.kenvia.capabilities.core.domain.catalog.DeliveryFee;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DeliveryFeeGateway {

    List<DeliveryFee> list(UUID tenantId);

    void replaceAll(UUID tenantId, List<DeliveryFee> fees);

    Optional<DeliveryFee> findByKey(UUID tenantId, String neighborhoodKey);
}
