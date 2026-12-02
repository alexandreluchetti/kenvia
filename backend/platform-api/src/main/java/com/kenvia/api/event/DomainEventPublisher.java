package com.kenvia.api.event;

/**
 * Publishes a {@link DomainEvent} to whoever reacts to it. The platform delivers each event to the vertical of the
 * event's tenant ({@code Vertical#onEvent}), inside that tenant's scope, right away. Publish only after the
 * transaction that produced the event has committed; a failing handler never fails the publisher.
 */
public interface DomainEventPublisher {

    void publish(DomainEvent event);
}
