package com.kenvia.platform.core.gateway;

import com.kenvia.platform.core.domain.messaging.ChannelConnection;

/**
 * WhatsApp provider (Evolution API now, official WhatsApp Cloud API later). Implementations live in
 * dataprovider and are selected by {@code kenvia.messaging.provider}. Failures raise
 * {@link com.kenvia.platform.core.exception.MessagingProviderException}.
 */
public interface MessagingGateway {

    /**
     * Makes sure the provider-side instance exists and delivers its messages to {@code webhookUrl}
     * (idempotent), then returns its connection state, with a QR code when the phone is not linked yet.
     */
    ChannelConnection provision(String instanceName, String webhookUrl);

    /** Sends a text message, showing the "typing" indicator before it. Returns the provider message id. */
    String sendText(String instanceName, String customerPhone, String text);
}
