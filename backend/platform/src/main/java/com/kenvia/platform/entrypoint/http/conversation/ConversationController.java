package com.kenvia.platform.entrypoint.http.conversation;

import com.kenvia.platform.core.domain.messaging.ConversationView;
import com.kenvia.platform.core.domain.messaging.Message;
import com.kenvia.platform.core.domain.messaging.MessageView;
import com.kenvia.platform.core.usecase.messaging.ConversationPanelUseCases;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Conversations in the panel (ADR 0009): list, history, take over, answer and hand back to the bot.
 * Owners and attendants of the tenant; changes are pushed to the panels over WebSocket.
 */
@RestController
@RequestMapping("/api/conversations")
@PreAuthorize("hasAnyRole('TENANT_OWNER','TENANT_ATTENDANT')")
public class ConversationController {

    public record LastMessageDto(String senderType, String content, Instant at) {
    }

    /**
     * @param admin true for the tenant's administrator numbers (staff talking to the admin agent), not customers
     */
    public record ConversationDto(UUID id, String customerPhone, String customerName, String botStatus,
                                  UUID assignedUserId, String assignedUserName, Instant botStatusChangedAt,
                                  boolean admin, Instant lastMessageAt, LastMessageDto lastMessage) {

        static ConversationDto from(ConversationPanelUseCases.Item item) {
            ConversationView v = item.view();
            ConversationView.LastMessage last = v.lastMessage();
            return new ConversationDto(v.conversation().id(), v.conversation().customerPhone(),
                    v.conversation().customerName(), v.conversation().botStatus().name(), v.assignedUserId(),
                    v.assignedUserName(), v.botStatusChangedAt(), item.admin(), v.conversation().lastMessageAt(),
                    last == null ? null : new LastMessageDto(last.senderType().name(), last.content(), last.at()));
        }
    }

    public record MessageDto(UUID id, String direction, String senderType, String content, String status,
                             String authorName, Instant createdAt, Instant sentAt) {

        static MessageDto from(MessageView view) {
            Message m = view.message();
            return new MessageDto(m.id(), m.direction().name(), m.senderType().name(), m.content(),
                    m.status().name(), view.authorName(), m.createdAt(), m.sentAt());
        }

        static MessageDto from(Message m) {
            return from(new MessageView(m, null));
        }
    }

    public record ReplyRequest(String text) {
    }

    private final ConversationPanelUseCases conversations;

    public ConversationController(ConversationPanelUseCases conversations) {
        this.conversations = conversations;
    }

    @GetMapping
    public List<ConversationDto> list(@RequestParam(defaultValue = "100") int limit) {
        return conversations.list(limit).stream().map(ConversationDto::from).toList();
    }

    @GetMapping("/{id}")
    public ConversationDto get(@PathVariable UUID id) {
        return ConversationDto.from(conversations.get(id));
    }

    /** @param before page backwards: messages created before this instant (default: the latest) */
    @GetMapping("/{id}/messages")
    public List<MessageDto> messages(@PathVariable UUID id,
                                     @RequestParam(required = false)
                                     @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant before,
                                     @RequestParam(defaultValue = "50") int limit) {
        return conversations.messages(id, before, limit).stream().map(MessageDto::from).toList();
    }

    /** "Assumir conversa": pauses the bot here; the attendant answers from the panel. */
    @PostMapping("/{id}/take-over")
    public ConversationDto takeOver(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return ConversationDto.from(conversations.takeOver(id, userId(jwt)));
    }

    /** "Devolver ao bot": the bot answers the customer's next messages again. */
    @PostMapping("/{id}/hand-back")
    public ConversationDto handBack(@PathVariable UUID id) {
        return ConversationDto.from(conversations.handBack(id));
    }

    /** Message written by the attendant; requires the conversation to be taken over (409 otherwise). */
    @PostMapping("/{id}/messages")
    public MessageDto reply(@PathVariable UUID id, @RequestBody ReplyRequest request, @AuthenticationPrincipal Jwt jwt) {
        return MessageDto.from(conversations.reply(id, userId(jwt), request == null ? null : request.text()));
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
