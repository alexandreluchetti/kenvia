package com.kenvia.capabilities.core.gateway.ordering;

import com.kenvia.capabilities.core.domain.ordering.Cart;

import java.util.Optional;
import java.util.UUID;

public interface CartGateway {

    Optional<Cart> findCart(UUID conversationId);

    /** Inserts or replaces the cart of the conversation. */
    void saveCart(Cart cart);

    void deleteCart(UUID conversationId);
}
