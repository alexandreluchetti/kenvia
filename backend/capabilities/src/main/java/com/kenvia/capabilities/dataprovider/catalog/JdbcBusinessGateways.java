package com.kenvia.capabilities.dataprovider.catalog;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kenvia.capabilities.core.domain.catalog.BusinessProfile;
import com.kenvia.capabilities.core.domain.catalog.DeliveryFee;
import com.kenvia.capabilities.core.domain.catalog.OpeningHours;
import com.kenvia.capabilities.core.domain.catalog.PaymentMethod;
import com.kenvia.capabilities.core.gateway.catalog.BusinessProfileGateway;
import com.kenvia.capabilities.core.gateway.catalog.DeliveryFeeGateway;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static com.kenvia.capabilities.dataprovider.catalog.CatalogSql.instant;
import static com.kenvia.capabilities.dataprovider.catalog.CatalogSql.ts;

/** Establishment profile, opening hours and delivery fees. */
@Component
public class JdbcBusinessGateways implements BusinessProfileGateway, DeliveryFeeGateway {

    private static final TypeReference<List<PaymentMethod>> METHODS = new TypeReference<>() {
    };

    private final JdbcClient jdbc;
    private final ObjectMapper json;

    public JdbcBusinessGateways(JdbcClient jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Override
    public Optional<BusinessProfile> find(UUID tenantId) {
        List<OpeningHours> hours = jdbc.sql("""
                        select day_of_week, opens_at, closes_at from business_hours
                         where tenant_id = :tenantId order by day_of_week, opens_at""")
                .param("tenantId", tenantId)
                .query((rs, i) -> new OpeningHours(DayOfWeek.of(rs.getInt("day_of_week")),
                        rs.getObject("opens_at", LocalTime.class), rs.getObject("closes_at", LocalTime.class)))
                .list();
        return jdbc.sql("select * from business_profiles where tenant_id = :tenantId")
                .param("tenantId", tenantId)
                .query((rs, i) -> new BusinessProfile(tenantId, rs.getString("display_name"), rs.getString("phone"),
                        rs.getString("address"), ZoneId.of(rs.getString("timezone")),
                        readMethods(rs.getString("payment_methods")), hours, instant(rs, "updated_at")))
                .optional();
    }

    @Override
    public BusinessProfile save(BusinessProfile p) {
        jdbc.sql("""
                        insert into business_profiles (tenant_id, display_name, phone, address, timezone, payment_methods,
                                                       updated_at)
                        values (:tenantId, :name, :phone, :address, :timezone, cast(:methods as jsonb), :updatedAt)
                        on conflict (tenant_id) do update
                           set display_name = excluded.display_name, phone = excluded.phone,
                               address = excluded.address, timezone = excluded.timezone,
                               payment_methods = excluded.payment_methods, updated_at = excluded.updated_at""")
                .param("tenantId", p.tenantId())
                .param("name", p.displayName())
                .param("phone", p.phone())
                .param("address", p.address())
                .param("timezone", p.timezone().getId())
                .param("methods", writeMethods(p.paymentMethods()))
                .param("updatedAt", ts(p.updatedAt()))
                .update();
        jdbc.sql("delete from business_hours where tenant_id = :tenantId").param("tenantId", p.tenantId()).update();
        for (OpeningHours h : p.openingHours()) {
            jdbc.sql("""
                            insert into business_hours (tenant_id, day_of_week, opens_at, closes_at)
                            values (:tenantId, :day, :opensAt, :closesAt)""")
                    .param("tenantId", p.tenantId())
                    .param("day", h.day().getValue())
                    .param("opensAt", h.opensAt())
                    .param("closesAt", h.closesAt())
                    .update();
        }
        return find(p.tenantId()).orElseThrow();
    }

    @Override
    public List<DeliveryFee> list(UUID tenantId) {
        return jdbc.sql("select neighborhood, fee_cents from delivery_fees where tenant_id = :tenantId")
                .param("tenantId", tenantId)
                .query((rs, i) -> new DeliveryFee(rs.getString("neighborhood"), rs.getLong("fee_cents")))
                .list();
    }

    @Override
    public void replaceAll(UUID tenantId, List<DeliveryFee> fees) {
        jdbc.sql("delete from delivery_fees where tenant_id = :tenantId").param("tenantId", tenantId).update();
        for (DeliveryFee fee : fees) {
            jdbc.sql("""
                            insert into delivery_fees (tenant_id, neighborhood_key, neighborhood, fee_cents)
                            values (:tenantId, :key, :neighborhood, :fee)""")
                    .param("tenantId", tenantId)
                    .param("key", fee.key())
                    .param("neighborhood", fee.neighborhood())
                    .param("fee", fee.feeCents())
                    .update();
        }
    }

    @Override
    public Optional<DeliveryFee> findByKey(UUID tenantId, String neighborhoodKey) {
        return jdbc.sql("""
                        select neighborhood, fee_cents from delivery_fees
                         where tenant_id = :tenantId and neighborhood_key = :key""")
                .param("tenantId", tenantId)
                .param("key", neighborhoodKey)
                .query((rs, i) -> new DeliveryFee(rs.getString("neighborhood"), rs.getLong("fee_cents")))
                .optional();
    }

    private Set<PaymentMethod> readMethods(String value) {
        try {
            List<PaymentMethod> methods = json.readValue(value, METHODS);
            return methods.isEmpty() ? Set.of() : EnumSet.copyOf(methods);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not read payment methods", e);
        }
    }

    private String writeMethods(Set<PaymentMethod> methods) {
        try {
            return json.writeValueAsString(methods.stream().sorted().toList());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not write payment methods", e);
        }
    }
}
