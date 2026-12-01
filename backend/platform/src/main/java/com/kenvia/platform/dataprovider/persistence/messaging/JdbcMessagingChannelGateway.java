package com.kenvia.platform.dataprovider.persistence.messaging;

import com.kenvia.platform.core.domain.messaging.ChannelStatus;
import com.kenvia.platform.core.domain.messaging.MessagingChannel;
import com.kenvia.platform.core.domain.messaging.MessagingProvider;
import com.kenvia.platform.core.gateway.MessagingChannelGateway;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

import static com.kenvia.platform.dataprovider.persistence.messaging.SqlTypes.instant;
import static com.kenvia.platform.dataprovider.persistence.messaging.SqlTypes.ts;
import static com.kenvia.platform.dataprovider.persistence.messaging.SqlTypes.uuid;

@Component
public class JdbcMessagingChannelGateway implements MessagingChannelGateway {

    private static final RowMapper<MessagingChannel> MAPPER = (rs, i) -> new MessagingChannel(
            uuid(rs, "id"), uuid(rs, "tenant_id"), MessagingProvider.valueOf(rs.getString("provider")),
            rs.getString("instance_name"), ChannelStatus.valueOf(rs.getString("status")), instant(rs, "created_at"));

    private final JdbcClient jdbc;

    public JdbcMessagingChannelGateway(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public MessagingChannel create(MessagingChannel channel) {
        jdbc.sql("""
                        insert into messaging_channels (id, tenant_id, provider, instance_name, status, created_at)
                        values (:id, :tenantId, :provider, :instanceName, :status, :createdAt)""")
                .param("id", channel.id())
                .param("tenantId", channel.tenantId())
                .param("provider", channel.provider().name())
                .param("instanceName", channel.instanceName())
                .param("status", channel.status().name())
                .param("createdAt", ts(channel.createdAt()))
                .update();
        return channel;
    }

    @Override
    public Optional<MessagingChannel> findByInstanceName(String instanceName) {
        return jdbc.sql("select * from messaging_channels where instance_name = :name")
                .param("name", instanceName).query(MAPPER).optional();
    }

    @Override
    public Optional<MessagingChannel> findByTenantId(UUID tenantId) {
        return jdbc.sql("select * from messaging_channels where tenant_id = :tenantId")
                .param("tenantId", tenantId).query(MAPPER).optional();
    }

    @Override
    public Optional<MessagingChannel> findById(UUID id) {
        return jdbc.sql("select * from messaging_channels where id = :id").param("id", id).query(MAPPER).optional();
    }

    @Override
    public void updateStatus(UUID id, ChannelStatus status) {
        jdbc.sql("update messaging_channels set status = :status where id = :id")
                .param("status", status.name()).param("id", id).update();
    }
}
