package com.kenvia.platform.core.gateway;

import com.kenvia.platform.core.domain.messaging.InboundMessageReceived;
import com.kenvia.platform.core.domain.messaging.OutboundMessageRequested;

/**
 * Publishes messaging events to the message bus (Kafka). Publishing is synchronous: when this returns,
 * the broker acknowledged the event; otherwise a {@link RuntimeException} is thrown.
 */
public interface MessageEventPublisherGateway {

    void publish(InboundMessageReceived event);

    void publish(OutboundMessageRequested event);
}
