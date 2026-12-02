package com.kenvia.api.payment;

/** How a charge is paid online: Pix (QR code / copy-and-paste) or a card checkout link. */
public enum ChargeMethod {
    PIX, CARD_LINK
}
