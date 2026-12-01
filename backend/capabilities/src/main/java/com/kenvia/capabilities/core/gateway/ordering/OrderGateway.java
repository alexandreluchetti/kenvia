package com.kenvia.capabilities.core.gateway.ordering;

import com.kenvia.capabilities.core.domain.ordering.Order;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OrderGateway {

    /**
     * Next order number of the tenant. Serialized per tenant until the end of the current transaction, so two
     * concurrent orders never get the same number. Must run inside a transaction.
     */
    int nextNumber(UUID tenantId);

    void create(Order order);

    Optional<Order> findLatestByConversation(UUID conversationId);

    /** Orders created in [from, to), oldest first. */
    List<Order> listCreatedBetween(UUID tenantId, Instant from, Instant to);
}
