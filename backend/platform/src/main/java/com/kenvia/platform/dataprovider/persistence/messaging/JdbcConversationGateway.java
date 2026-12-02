package com.kenvia.platform.dataprovider.persistence.messaging;

import com.kenvia.platform.core.domain.messaging.BotStatus;
import com.kenvia.platform.core.domain.messaging.Conversation;
import com.kenvia.platform.core.gateway.ConversationGateway;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.kenvia.platform.dataprovider.persistence.messaging.SqlTypes.instant;
import static com.kenvia.platform.dataprovider.persistence.messaging.SqlTypes.ts;
import static com.kenvia.platform.dataprovider.persistence.messaging.SqlTypes.uuid;

@Component
public class JdbcConversationGateway implements ConversationGateway {

    private static final RowMapper<Conversation> MAPPER = (rs, i) -> new Conversation(
            uuid(rs, "id"), uuid(rs, "tenant_id"), uuid(rs, "channel_id"), rs.getString("customer_phone"),
            rs.getString("customer_name"), BotStatus.valueOf(rs.getString("bot_status")),
            instant(rs, "pending_since"), instant(rs, "debounce_until"), instant(rs, "last_message_at"),
            instant(rs, "created_at"));

    private final JdbcClient jdbc;

    public JdbcConversationGateway(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Conversation findOrCreate(Conversation candidate) {
        jdbc.sql("""
                        insert into conversations (id, tenant_id, channel_id, customer_phone, customer_name, bot_status,
                                                   last_message_at, created_at)
                        values (:id, :tenantId, :channelId, :phone, :name, :botStatus, :lastMessageAt, :createdAt)
                        on conflict (tenant_id, customer_phone) do nothing""")
                .param("id", candidate.id())
                .param("tenantId", candidate.tenantId())
                .param("channelId", candidate.channelId())
                .param("phone", candidate.customerPhone())
                .param("name", candidate.customerName())
                .param("botStatus", candidate.botStatus().name())
                .param("lastMessageAt", ts(candidate.lastMessageAt()))
                .param("createdAt", ts(candidate.createdAt()))
                .update();
        return jdbc.sql("select * from conversations where tenant_id = :tenantId and customer_phone = :phone")
                .param("tenantId", candidate.tenantId())
                .param("phone", candidate.customerPhone())
                .query(MAPPER).single();
    }

    @Override
    public Optional<Conversation> findById(UUID id) {
        return jdbc.sql("select * from conversations where id = :id").param("id", id).query(MAPPER).optional();
    }

    @Override
    public void scheduleProcessing(UUID conversationId, Instant pendingSince, Instant debounceUntil,
                                   Instant lastMessageAt, String customerName) {
        jdbc.sql("""
                        update conversations
                           set pending_since = :pendingSince, debounce_until = :debounceUntil,
                               last_message_at = :lastMessageAt, customer_name = coalesce(:name, customer_name)
                         where id = :id""")
                .param("pendingSince", ts(pendingSince))
                .param("debounceUntil", ts(debounceUntil))
                .param("lastMessageAt", ts(lastMessageAt))
                .param("name", customerName)
                .param("id", conversationId)
                .update();
    }

    @Override
    public List<Conversation> lockDue(Instant now, int limit) {
        return jdbc.sql("""
                        select * from conversations
                         where debounce_until <= :now
                         order by debounce_until
                         limit :limit
                         for update skip locked""")
                .param("now", ts(now))
                .param("limit", limit)
                .query(MAPPER).list();
    }

    @Override
    public void clearPending(UUID conversationId) {
        jdbc.sql("update conversations set pending_since = null, debounce_until = null where id = :id")
                .param("id", conversationId).update();
    }

    @Override
    public void updateBotStatus(UUID conversationId, BotStatus status) {
        jdbc.sql("update conversations set bot_status = :status where id = :id")
                .param("status", status.name()).param("id", conversationId).update();
    }
}
