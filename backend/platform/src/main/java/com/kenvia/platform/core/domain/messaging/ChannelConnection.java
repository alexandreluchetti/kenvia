package com.kenvia.platform.core.domain.messaging;

/**
 * Connection state of a channel as reported by the provider. When not connected yet, the provider may
 * return a QR code (PNG as a data URI / base64) and/or a pairing code for the owner to link the phone.
 */
public record ChannelConnection(String instanceName, ChannelStatus status, String qrCodeBase64, String pairingCode) {

    public static ChannelConnection connected(String instanceName) {
        return new ChannelConnection(instanceName, ChannelStatus.CONNECTED, null, null);
    }
}
