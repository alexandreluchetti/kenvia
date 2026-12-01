package com.kenvia.platform.dataprovider.persistence.messaging;

import com.kenvia.platform.core.domain.messaging.AdminPhone;
import com.kenvia.platform.core.gateway.AdminPhoneGateway;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

@Component
public class JdbcAdminPhoneGateway implements AdminPhoneGateway {

    private final JdbcClient jdbc;

    public JdbcAdminPhoneGateway(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean isAdmin(UUID tenantId, String phoneKey) {
        return jdbc.sql("select count(*) from tenant_admin_phones where tenant_id = :tenantId and phone_key = :key")
                .param("tenantId", tenantId).param("key", phoneKey)
                .query(Integer.class).single() > 0;
    }

    @Override
    public List<AdminPhone> list(UUID tenantId) {
        return jdbc.sql("select phone, name from tenant_admin_phones where tenant_id = :tenantId order by name, phone")
                .param("tenantId", tenantId)
                .query((rs, i) -> new AdminPhone(tenantId, rs.getString("phone"), rs.getString("name")))
                .list();
    }

    @Override
    public void replaceAll(UUID tenantId, List<AdminPhone> phones) {
        jdbc.sql("delete from tenant_admin_phones where tenant_id = :tenantId").param("tenantId", tenantId).update();
        for (AdminPhone phone : phones) {
            jdbc.sql("""
                            insert into tenant_admin_phones (tenant_id, phone_key, phone, name)
                            values (:tenantId, :key, :phone, :name)""")
                    .param("tenantId", tenantId)
                    .param("key", phone.key())
                    .param("phone", phone.phone())
                    .param("name", phone.name())
                    .update();
        }
    }
}
