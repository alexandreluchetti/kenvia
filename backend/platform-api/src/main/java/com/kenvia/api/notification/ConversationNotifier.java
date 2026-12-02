package com.kenvia.api.notification;

import java.util.UUID;

/**
 * Sends messages outside an agent's turn, e.g. when an event arrives (payment confirmed, order out for delivery).
 * Implemented by the platform; must be called inside the tenant scope. Texts are built by code.
 */
public interface ConversationNotifier {

    /** Sends {@code text} to the customer of the conversation, as the bot. */
    void toCustomer(UUID conversationId, String text);

    /**
     * Sends {@code text} to the establishment's staff (its administrator numbers), about the given customer
     * conversation.
     */
    void toStaff(UUID conversationId, String text);
}
