package com.kenvia.platform.dataprovider.persistence.messaging;

import com.kenvia.platform.core.domain.messaging.Message;
import com.kenvia.platform.core.domain.messaging.MessageDirection;
import com.kenvia.platform.core.domain.messaging.MessageStatus;
import com.kenvia.platform.core.domain.messaging.SenderType;
import com.kenvia.platform.core.gateway.MessageGateway;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.kenvia.platform.dataprovider.persistence.messaging.SqlTypes.instant;
import static com.kenvia.platform.dataprovider.persistence.messaging.SqlTypes.ts;
import static com.kenvia.platform.dataprovider.persistence.messaging.SqlTypes.uuid;

@Component
public class JdbcMessageGateway implements MessageGateway {

    private static final RowMapper<Message> MAPPER = (rs, i) -> new Message(
            uuid(rs, "id"), uuid(rs, "tenant_id"), uuid(rs, "conversation_id"),
            MessageDirection.valueOf(rs.getString("direction")), SenderType.valueOf(rs.getString("sender_type")),
            rs.getString("content"), rs.getString("external_id"), MessageStatus.valueOf(rs.getString("status")),
            rs.getString("error"), instant(rs, "created_at"), instant(rs, "processed_at"), instant(rs, "sent_at"));

    private static final String INSERT = """
            insert into messages (id, tenant_id, conversation_id, direction, sender_type, content, external_id, status,
                                  created_at)
            values (:id, :tenantId, :conversationId, :direction, :senderType, :content, :externalId, :status,
                    :createdAt)""";

    private final JdbcClient jdbc;

    public JdbcMessageGateway(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean createIfAbsent(Message message) {
        return insert(INSERT + " on conflict (tenant_id, external_id) do nothing", message) == 1;
    }

    @Override
    public Message create(Message message) {
        insert(INSERT, message);
        return message;
    }

    private int insert(String sql, Message m) {
        return jdbc.sql(sql)
                .param("id", m.id())
                .param("tenantId", m.tenantId())
                .param("conversationId", m.conversationId())
                .param("direction", m.direction().name())
                .param("senderType", m.senderType().name())
                .param("content", m.content())
                .param("externalId", m.externalId())
                .param("status", m.status().name())
                .param("createdAt", ts(m.createdAt()))
                .update();
    }

    @Override
    public Optional<Message> findById(UUID id) {
        return jdbc.sql("select * from messages where id = :id").param("id", id).query(MAPPER).optional();
    }

    @Override
    public List<Message> findRecent(UUID conversationId, int limit) {
        return jdbc.sql("""
                        select * from (
                            select * from messages where conversation_id = :conversationId
                             order by created_at desc, id desc limit :limit
                        ) recent order by created_at, id""")
                .param("conversationId", conversationId)
                .param("limit", limit)
                .query(MAPPER).list();
    }

    @Override
    public List<Message> claimUnprocessedInbound(UUID conversationId, Instant processedAt) {
        return jdbc.sql("""
                        update messages set processed_at = :processedAt
                         where conversation_id = :conversationId and direction = 'INBOUND' and processed_at is null
                        returning *""")
                .param("processedAt", ts(processedAt))
                .param("conversationId", conversationId)
                .query(MAPPER).list().stream()
                .sorted(Comparator.comparing(Message::createdAt).thenComparing(m -> m.id().toString()))
                .toList();
    }

    @Override
    public void releaseClaim(List<UUID> messageIds) {
        if (messageIds.isEmpty()) {
            return;
        }
        jdbc.sql("update messages set processed_at = null where id in (:ids)").param("ids", messageIds).update();
    }

    @Override
    public void markSent(UUID messageId, String externalId, Instant sentAt) {
        jdbc.sql("""
                        update messages set status = 'SENT', external_id = :externalId, sent_at = :sentAt, error = null
                         where id = :id""")
                .param("externalId", externalId)
                .param("sentAt", ts(sentAt))
                .param("id", messageId)
                .update();
    }

    @Override
    public void markFailed(UUID messageId, String error) {
        jdbc.sql("update messages set status = 'FAILED', error = :error where id = :id")
                .param("error", error).param("id", messageId).update();
    }
}
