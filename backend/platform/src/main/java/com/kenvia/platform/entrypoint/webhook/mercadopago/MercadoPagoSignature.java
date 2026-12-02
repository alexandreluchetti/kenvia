package com.kenvia.platform.entrypoint.webhook.mercadopago;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Checks Mercado Pago's {@code x-signature} header ({@code ts=<unix>,v1=<hex hmac>}): HMAC-SHA256, with the
 * webhook secret of the application, of the manifest {@code id:<data.id>;request-id:<x-request-id>;ts:<ts>;}
 * (parts whose value is missing are left out).
 */
final class MercadoPagoSignature {

    private MercadoPagoSignature() {
    }

    static boolean isValid(String secret, String signatureHeader, String requestId, String dataId) {
        if (signatureHeader == null || signatureHeader.isBlank()) {
            return false;
        }
        String ts = null;
        String v1 = null;
        for (String part : signatureHeader.split(",")) {
            String[] kv = part.split("=", 2);
            if (kv.length == 2) {
                switch (kv[0].strip()) {
                    case "ts" -> ts = kv[1].strip();
                    case "v1" -> v1 = kv[1].strip();
                    default -> {
                    }
                }
            }
        }
        if (ts == null || v1 == null) {
            return false;
        }
        String expected = hmac(secret, manifest(dataId, requestId, ts));
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                v1.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8));
    }

    static String manifest(String dataId, String requestId, String ts) {
        StringBuilder manifest = new StringBuilder();
        if (dataId != null && !dataId.isBlank()) {
            // alphanumeric ids are signed in lower case
            manifest.append("id:").append(dataId.matches("[A-Za-z0-9]+") ? dataId.toLowerCase(Locale.ROOT) : dataId)
                    .append(';');
        }
        if (requestId != null && !requestId.isBlank()) {
            manifest.append("request-id:").append(requestId).append(';');
        }
        return manifest.append("ts:").append(ts).append(';').toString();
    }

    static String hmac(String secret, String message) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(message.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 unavailable", e);
        }
    }
}
