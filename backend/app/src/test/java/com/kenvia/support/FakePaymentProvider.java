package com.kenvia.support;

import com.kenvia.api.payment.ChargeStatus;
import com.kenvia.platform.core.domain.payment.Charge;
import com.kenvia.platform.core.domain.payment.ProviderCharge;
import com.kenvia.platform.core.domain.payment.ProviderPayment;
import com.kenvia.platform.core.gateway.PaymentProviderGateway;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Fake Mercado Pago for integration tests: "creates" Pix charges in memory and lets the test decide what the
 * provider's API answers when the webhook asks about a payment ({@link #settle}).
 */
public class FakePaymentProvider implements PaymentProviderGateway {

    private final AtomicLong ids = new AtomicLong(1_000);
    private final List<Charge> created = new CopyOnWriteArrayList<>();
    private final Map<String, Charge> byPaymentId = new ConcurrentHashMap<>();
    private final Map<String, ProviderPayment> payments = new ConcurrentHashMap<>();

    @Override
    public ProviderCharge create(Charge charge, String payerPhone, String payerName) {
        String paymentId = String.valueOf(ids.incrementAndGet());
        created.add(charge);
        byPaymentId.put(paymentId, charge);
        payments.put(paymentId, new ProviderPayment(paymentId, charge.id().toString(), ChargeStatus.PENDING,
                charge.amountCents()));
        return new ProviderCharge(paymentId, "00020126PIX-" + paymentId, "QR==", null,
                Instant.now().plus(Duration.ofMinutes(30)));
    }

    @Override
    public Optional<ProviderPayment> findPayment(String providerPaymentId) {
        return Optional.ofNullable(payments.get(providerPaymentId));
    }

    /** What the provider's API will answer for this payment from now on (e.g. the customer paid). */
    public void settle(String paymentId, ChargeStatus status, long amountCents) {
        Charge charge = byPaymentId.get(paymentId);
        payments.put(paymentId, new ProviderPayment(paymentId, charge.id().toString(), status, amountCents));
    }

    public List<Charge> created() {
        return List.copyOf(created);
    }

    /** Provider id of the latest charge created for an amount. */
    public String paymentIdOf(Charge charge) {
        return byPaymentId.entrySet().stream().filter(e -> e.getValue().id().equals(charge.id()))
                .map(Map.Entry::getKey).findFirst().orElseThrow();
    }

    @TestConfiguration(proxyBeanMethods = false)
    public static class Config {

        @Bean
        @Primary
        FakePaymentProvider fakePaymentProvider() {
            return new FakePaymentProvider();
        }
    }
}
