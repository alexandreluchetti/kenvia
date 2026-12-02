package com.kenvia.platform.core.usecase.payment;

import com.kenvia.api.event.DomainEvent;
import com.kenvia.api.event.PaymentStatusChanged;
import com.kenvia.api.payment.ChargeMethod;
import com.kenvia.api.payment.ChargeRequest;
import com.kenvia.api.payment.ChargeStatus;
import com.kenvia.api.payment.PaymentCharge;
import com.kenvia.api.payment.PaymentUnavailableException;
import com.kenvia.api.tenant.TenantContextHolder;
import com.kenvia.platform.core.domain.payment.Charge;
import com.kenvia.platform.core.domain.payment.ProviderCharge;
import com.kenvia.platform.core.domain.payment.ProviderPayment;
import com.kenvia.platform.core.gateway.ChargeGateway;
import com.kenvia.platform.core.gateway.PaymentProviderGateway;
import com.kenvia.platform.core.gateway.TransactionGateway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Charging customers and handling provider notifications (ADR 0008). */
class PaymentUseCasesTest {

    private static final Instant NOW = Instant.parse("2026-12-02T15:00:00Z");

    private final UUID tenantId = UUID.randomUUID();
    private final UUID orderId = UUID.randomUUID();
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final InMemoryCharges charges = new InMemoryCharges();
    private final FakeProvider provider = new FakeProvider();
    private final List<DomainEvent> published = new ArrayList<>();
    private final TransactionGateway tx = new TransactionGateway() {
        @Override
        public <T> T inTransaction(Supplier<T> action) {
            return action.get();
        }
    };
    private final ChargeCustomerUseCase chargeCustomer = new ChargeCustomerUseCase(charges, provider, tx, clock);
    private final ProcessPaymentNotificationUseCase notifications =
            new ProcessPaymentNotificationUseCase(provider, charges, tx, published::add, clock);

    @AfterEach
    void clear() {
        TenantContextHolder.clear();
    }

    @Test
    void createsTheChargeAtTheProviderAndReusesItWhileStillPayable() {
        PaymentCharge first = TenantContextHolder.callInTenant(tenantId, () -> chargeCustomer.charge(pix(4900)));
        PaymentCharge again = TenantContextHolder.callInTenant(tenantId, () -> chargeCustomer.charge(pix(4900)));

        assertThat(first.pixCopyPaste()).isEqualTo("PIX-CODE");
        assertThat(first.status()).isEqualTo(ChargeStatus.PENDING);
        assertThat(again.id()).isEqualTo(first.id());
        assertThat(provider.created).hasSize(1);
        assertThat(charges.rows.get(first.id()).tenantId()).isEqualTo(tenantId);
    }

    @Test
    void aDifferentAmountOrAnExpiredChargeCreatesANewOne() {
        PaymentCharge first = TenantContextHolder.callInTenant(tenantId, () -> chargeCustomer.charge(pix(4900)));
        PaymentCharge otherAmount = TenantContextHolder.callInTenant(tenantId, () -> chargeCustomer.charge(pix(5400)));
        provider.expiresIn = Duration.ofMinutes(-1);
        PaymentCharge expired = TenantContextHolder.callInTenant(tenantId, () -> chargeCustomer.charge(pix(7000)));
        PaymentCharge afterExpired = TenantContextHolder.callInTenant(tenantId, () -> chargeCustomer.charge(pix(7000)));

        assertThat(otherAmount.id()).isNotEqualTo(first.id());
        assertThat(afterExpired.id()).isNotEqualTo(expired.id());
        assertThat(provider.created).hasSize(4);
    }

    @Test
    void providerFailureMarksTheChargeFailedAndReportsUnavailable() {
        provider.fail = true;

        assertThatThrownBy(() -> TenantContextHolder.callInTenant(tenantId, () -> chargeCustomer.charge(pix(4900))))
                .isInstanceOf(PaymentUnavailableException.class);
        assertThat(charges.rows.values()).singleElement()
                .satisfies(c -> assertThat(c.status()).isEqualTo(ChargeStatus.FAILED));
    }

    @Test
    void chargingRequiresATenantScope() {
        assertThatThrownBy(() -> chargeCustomer.charge(pix(4900))).isInstanceOf(RuntimeException.class);
        assertThat(provider.created).isEmpty();
    }

    @Test
    void paidNotificationIsCheckedWithTheProviderAndPublishedOnce() {
        PaymentCharge charge = TenantContextHolder.callInTenant(tenantId, () -> chargeCustomer.charge(pix(4900)));
        provider.payments.put("123", new ProviderPayment("123", charge.id().toString(), ChargeStatus.PAID, 4900));

        assertThat(notifications.execute("123")).isEqualTo(ProcessPaymentNotificationUseCase.Result.UPDATED);
        assertThat(notifications.execute("123")).isEqualTo(ProcessPaymentNotificationUseCase.Result.UNCHANGED);

        assertThat(charges.rows.get(charge.id()).status()).isEqualTo(ChargeStatus.PAID);
        assertThat(published).singleElement().isInstanceOfSatisfying(PaymentStatusChanged.class, event -> {
            assertThat(event.tenantId()).isEqualTo(tenantId);
            assertThat(event.referenceId()).isEqualTo(orderId);
            assertThat(event.status()).isEqualTo(ChargeStatus.PAID);
            assertThat(event.amountCents()).isEqualTo(4900);
        });
        assertThat(TenantContextHolder.currentScope()).isEmpty();
    }

    @Test
    void wrongAmountIsNeverMarkedAsPaid() {
        PaymentCharge charge = TenantContextHolder.callInTenant(tenantId, () -> chargeCustomer.charge(pix(4900)));
        provider.payments.put("9", new ProviderPayment("9", charge.id().toString(), ChargeStatus.PAID, 100));

        assertThat(notifications.execute("9")).isEqualTo(ProcessPaymentNotificationUseCase.Result.AMOUNT_MISMATCH);
        assertThat(charges.rows.get(charge.id()).status()).isEqualTo(ChargeStatus.PENDING);
        assertThat(published).isEmpty();
    }

    @Test
    void unknownPaymentsAndForeignReferencesAreIgnored() {
        provider.payments.put("7", new ProviderPayment("7", "pedido-da-loja-fisica", ChargeStatus.PAID, 100));
        provider.payments.put("8", new ProviderPayment("8", UUID.randomUUID().toString(), ChargeStatus.PAID, 100));

        assertThat(notifications.execute("404")).isEqualTo(ProcessPaymentNotificationUseCase.Result.IGNORED);
        assertThat(notifications.execute("7")).isEqualTo(ProcessPaymentNotificationUseCase.Result.IGNORED);
        assertThat(notifications.execute("8")).isEqualTo(ProcessPaymentNotificationUseCase.Result.IGNORED);
        assertThat(notifications.execute(null)).isEqualTo(ProcessPaymentNotificationUseCase.Result.IGNORED);
        assertThat(published).isEmpty();
    }

    @Test
    void lateStatusesNeverUndoAPayment() {
        PaymentCharge charge = TenantContextHolder.callInTenant(tenantId, () -> chargeCustomer.charge(pix(4900)));
        provider.payments.put("1", new ProviderPayment("1", charge.id().toString(), ChargeStatus.PAID, 4900));
        notifications.execute("1");
        provider.payments.put("1", new ProviderPayment("1", charge.id().toString(), ChargeStatus.FAILED, 4900));

        assertThat(notifications.execute("1")).isEqualTo(ProcessPaymentNotificationUseCase.Result.UNCHANGED);
        assertThat(charges.rows.get(charge.id()).status()).isEqualTo(ChargeStatus.PAID);
    }

    private ChargeRequest pix(long cents) {
        return new ChargeRequest(orderId, ChargeMethod.PIX, cents, "Pedido nº 1", "5521900000001", "Ana");
    }

    private final class FakeProvider implements PaymentProviderGateway {

        final List<Charge> created = new ArrayList<>();
        final Map<String, ProviderPayment> payments = new HashMap<>();
        boolean fail;
        Duration expiresIn = Duration.ofMinutes(30);

        @Override
        public ProviderCharge create(Charge charge, String payerPhone, String payerName) {
            if (fail) {
                throw new IllegalStateException("HTTP 500");
            }
            created.add(charge);
            return new ProviderCharge("mp-" + created.size(), "PIX-CODE", "QR==", null, NOW.plus(expiresIn));
        }

        @Override
        public Optional<ProviderPayment> findPayment(String providerPaymentId) {
            return Optional.ofNullable(payments.get(providerPaymentId));
        }
    }

    private static final class InMemoryCharges implements ChargeGateway {

        final Map<UUID, Charge> rows = new HashMap<>();

        @Override
        public void create(Charge charge) {
            rows.put(charge.id(), charge);
        }

        @Override
        public void saveProviderData(Charge charge) {
            rows.put(charge.id(), charge);
        }

        @Override
        public Optional<Charge> findById(UUID chargeId) {
            return Optional.ofNullable(rows.get(chargeId));
        }

        @Override
        public List<Charge> findByReference(UUID referenceId, ChargeMethod method) {
            return rows.values().stream().filter(c -> c.referenceId().equals(referenceId) && c.method() == method)
                    .sorted(Comparator.comparing(Charge::createdAt).reversed()).toList();
        }

        @Override
        public boolean updateStatus(UUID chargeId, ChargeStatus from, ChargeStatus to, String providerPaymentId,
                                    Instant at) {
            Charge c = rows.get(chargeId);
            if (c == null || c.status() != from) {
                return false;
            }
            rows.put(chargeId, new Charge(c.id(), c.tenantId(), c.referenceId(), c.method(), to, c.amountCents(),
                    c.description(), providerPaymentId == null ? c.providerPaymentId() : providerPaymentId,
                    c.pixCopyPaste(), c.pixQrCodeBase64(), c.checkoutUrl(), c.expiresAt(), c.createdAt()));
            return true;
        }
    }
}
