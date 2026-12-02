package com.kenvia.platform.entrypoint.webhook.mercadopago;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MercadoPagoSignatureTest {

    private static final String SECRET = "webhook-secret";

    @Test
    void manifestFollowsMercadoPagoTemplate() {
        assertThat(MercadoPagoSignature.manifest("123456", "req-1", "1704908010"))
                .isEqualTo("id:123456;request-id:req-1;ts:1704908010;");
        assertThat(MercadoPagoSignature.manifest("ABC1", null, "1")).isEqualTo("id:abc1;ts:1;");
    }

    @Test
    void acceptsTheRightSignatureAndRejectsTampering() {
        String v1 = MercadoPagoSignature.hmac(SECRET, "id:123456;request-id:req-1;ts:1704908010;");
        String header = "ts=1704908010,v1=" + v1;

        assertThat(MercadoPagoSignature.isValid(SECRET, header, "req-1", "123456")).isTrue();
        assertThat(MercadoPagoSignature.isValid(SECRET, header, "req-1", "999999")).isFalse(); // other payment
        assertThat(MercadoPagoSignature.isValid(SECRET, header, "req-2", "123456")).isFalse();
        assertThat(MercadoPagoSignature.isValid("other-secret", header, "req-1", "123456")).isFalse();
        assertThat(MercadoPagoSignature.isValid(SECRET, null, "req-1", "123456")).isFalse();
        assertThat(MercadoPagoSignature.isValid(SECRET, "ts=1704908010", "req-1", "123456")).isFalse();
    }
}
