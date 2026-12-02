package com.kenvia.platform.dataprovider.persistence.payment;

import com.kenvia.api.payment.ChargeMethod;
import com.kenvia.api.payment.ChargeStatus;
import com.kenvia.platform.core.domain.payment.Charge;
import com.kenvia.platform.core.gateway.ChargeGateway;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Component
public class JdbcChargeGateway implements ChargeGateway {

    private static final RowMapper<Charge> MAPPER = (rs, i) -> new Charge(rs.getObject("id", UUID.class),
            rs.getObject("tenant_id", UUID.class), rs.getObject("reference_id", UUID.class),
            ChargeMethod.valueOf(rs.getString("method")), ChargeStatus.valueOf(rs.getString("status")),
            rs.getLong("amount_cents"), rs.getString("description"), rs.getString("provider_payment_id"),
            rs.getString("pix_copy_paste"), rs.getString("pix_qr_code_base64"), rs.getString("checkout_url"),
            instant(rs, "expires_at"), instant(rs, "created_at"));

    private final JdbcClient jdbc;

    public JdbcChargeGateway(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void create(Charge charge) {
        jdbc.sql("""
                        insert into payment_charges (id, tenant_id, reference_id, method, status, amount_cents,
                                                     description, created_at, updated_at)
                        values (:id, :tenantId, :referenceId, :method, :status, :amount, :description, :at, :at)""")
                .param("id", charge.id()).param("tenantId", charge.tenantId())
                .param("referenceId", charge.referenceId()).param("method", charge.method().name())
                .param("status", charge.status().name()).param("amount", charge.amountCents())
                .param("description", charge.description()).param("at", ts(charge.createdAt()))
                .update();
    }

    @Override
    public void saveProviderData(Charge charge) {
        jdbc.sql("""
                        update payment_charges
                           set provider_payment_id = coalesce(:providerId, provider_payment_id),
                               pix_copy_paste = :copyPaste, pix_qr_code_base64 = :qr, checkout_url = :url,
                               expires_at = :expiresAt, updated_at = now()
                         where id = :id""")
                .param("providerId", charge.providerPaymentId()).param("copyPaste", charge.pixCopyPaste())
                .param("qr", charge.pixQrCodeBase64()).param("url", charge.checkoutUrl())
                .param("expiresAt", ts(charge.expiresAt())).param("id", charge.id())
                .update();
    }

    @Override
    public Optional<Charge> findById(UUID chargeId) {
        return jdbc.sql("select * from payment_charges where id = :id").param("id", chargeId).query(MAPPER).optional();
    }

    @Override
    public List<Charge> findByReference(UUID referenceId, ChargeMethod method) {
        return jdbc.sql("""
                        select * from payment_charges where reference_id = :referenceId and method = :method
                         order by created_at desc""")
                .param("referenceId", referenceId).param("method", method.name())
                .query(MAPPER).list();
    }

    @Override
    public boolean updateStatus(UUID chargeId, ChargeStatus from, ChargeStatus to, String providerPaymentId,
                                Instant at) {
        return jdbc.sql("""
                        update payment_charges
                           set status = :to, provider_payment_id = coalesce(:providerId, provider_payment_id),
                               updated_at = :at
                         where id = :id and status = :from""")
                .param("to", to.name()).param("providerId", providerPaymentId).param("at", ts(at))
                .param("id", chargeId).param("from", from.name())
                .update() == 1;
    }

    private static OffsetDateTime ts(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}
