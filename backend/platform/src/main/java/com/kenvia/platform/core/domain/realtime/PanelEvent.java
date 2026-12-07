package com.kenvia.platform.core.domain.realtime;

import java.util.Objects;
import java.util.UUID;

/**
 * Something the tenant's panel must refresh, pushed in real time. Deliberately small: the panel reloads the
 * affected data through the REST API, so the push never carries more than identifiers.
 *
 * @param conversationId MESSAGE and CONVERSATION events
 * @param messageId      MESSAGE events
 * @param name           DOMAIN_EVENT: the event's type (e.g. OrderPlaced, OrderStatusChanged)
 */
public record PanelEvent(Type type, UUID conversationId, UUID messageId, String name) {

    public enum Type {
        /** A message was received, written or changed its delivery status. */
        MESSAGE,
        /** The bot was paused or resumed, or the conversation changed hands. */
        CONVERSATION,
        /** A domain event (orders, payments): the panel reloads what depends on it. */
        DOMAIN_EVENT
    }

    public PanelEvent {
        Objects.requireNonNull(type, "type");
    }

    public static PanelEvent message(UUID conversationId, UUID messageId) {
        return new PanelEvent(Type.MESSAGE, conversationId, messageId, null);
    }

    public static PanelEvent conversation(UUID conversationId) {
        return new PanelEvent(Type.CONVERSATION, conversationId, null, null);
    }

    public static PanelEvent domain(String name) {
        return new PanelEvent(Type.DOMAIN_EVENT, null, null, name);
    }
}
