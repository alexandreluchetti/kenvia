package com.kenvia.platform.dataprovider.persistence.messaging;

import com.kenvia.platform.core.domain.messaging.BotStatus;
import com.kenvia.platform.core.domain.messaging.Conversation;
import com.kenvia.platform.core.domain.messaging.ConversationView;
import com.kenvia.platform.core.domain.messaging.SenderType;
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
    public void touch(UUID conversationId, Instant lastMessageAt) {
        jdbc.sql("update conversations set last_message_at = greatest(last_message_at, :at) where id = :id")
                .param("at", ts(lastMessageAt)).param("id", conversationId).update();
    }

    @Override
    public void updateBotStatus(UUID conversationId, BotStatus status, UUID assignedUserId, Instant at) {
        jdbc.sql("""
                        update conversations
                           set bot_status = :status, assigned_user_id = :userId, bot_status_changed_at = :at
                         where id = :id""")
                .param("status", status.name())
                .param("userId", assignedUserId)
                .param("at", ts(at))
                .param("id", conversationId)
                .update();
    }

    private static final String VIEW_SELECT = """
            select c.*, u.name as assigned_user_name,
                   last.sender_type as last_sender_type, last.content as last_content, last.created_at as last_at
              from conversations c
              left join users u on u.id = c.assigned_user_id
              left join lateral (
                  select m.sender_type, m.content, m.created_at from messages m
                   where m.conversation_id = c.id order by m.created_at desc, m.id desc limit 1
              ) last on true""";

    private static final RowMapper<ConversationView> VIEW_MAPPER = (rs, i) -> new ConversationView(
            MAPPER.mapRow(rs, i), uuid(rs, "assigned_user_id"), rs.getString("assigned_user_name"),
            instant(rs, "bot_status_changed_at"),
            rs.getString("last_sender_type") == null ? null : new ConversationView.LastMessage(
                    SenderType.valueOf(rs.getString("last_sender_type")), rs.getString("last_content"),
                    instant(rs, "last_at")));

    @Override
    public List<ConversationView> listViews(int limit) {
        return jdbc.sql(VIEW_SELECT + " order by c.last_message_at desc, c.id limit :limit")
                .param("limit", limit).query(VIEW_MAPPER).list();
    }

    @Override
    public Optional<ConversationView> findView(UUID conversationId) {
        return jdbc.sql(VIEW_SELECT + " where c.id = :id").param("id", conversationId).query(VIEW_MAPPER).optional();
    }
}
