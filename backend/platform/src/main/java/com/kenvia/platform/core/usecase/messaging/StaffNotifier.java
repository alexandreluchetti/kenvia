package com.kenvia.platform.core.usecase.messaging;

import com.kenvia.platform.core.domain.messaging.AdminPhone;
import com.kenvia.platform.core.domain.messaging.Conversation;
import com.kenvia.platform.core.gateway.AdminPhoneGateway;
import com.kenvia.platform.core.gateway.ConversationGateway;
import com.kenvia.platform.core.gateway.TransactionGateway;

import java.time.Clock;
import java.util.List;

/**
 * Warns the establishment's staff over WhatsApp, on the administrator numbers registered by the owner (e.g. "a
 * customer asked for a person"). The message goes out on the same channel as the customer's conversation.
 * Real-time panel notifications arrive in Phase 5.
 */
public class StaffNotifier {

    private static final System.Logger LOG = System.getLogger(StaffNotifier.class.getName());

    private final AdminPhoneGateway adminPhones;
    private final ConversationGateway conversations;
    private final OutboundMessageSender sender;
    private final TransactionGateway transactions;
    private final Clock clock;

    public StaffNotifier(AdminPhoneGateway adminPhones, ConversationGateway conversations,
                         OutboundMessageSender sender, TransactionGateway transactions, Clock clock) {
        this.adminPhones = adminPhones;
        this.conversations = conversations;
        this.sender = sender;
        this.transactions = transactions;
        this.clock = clock;
    }

    /**
     * Sends {@code text} to every administrator number of the customer conversation's tenant. Must run inside the
     * tenant scope.
     *
     * @return how many numbers were notified (0 when the owner has not registered any)
     */
    public int notify(Conversation customerConversation, String text) {
        List<AdminPhone> phones = adminPhones.list(customerConversation.tenantId());
        if (phones.isEmpty()) {
            LOG.log(System.Logger.Level.WARNING, "Tenant {0} has no administrator number to notify",
                    customerConversation.tenantId());
            return 0;
        }
        int sent = 0;
        for (AdminPhone phone : phones) {
            try {
                Conversation staff = transactions.inTransaction(() -> conversations.findOrCreate(
                        Conversation.start(customerConversation.tenantId(), customerConversation.channelId(),
                                phone.phone(), phone.name(), clock.instant())));
                sender.sendBotMessage(staff, text);
                sent++;
            } catch (RuntimeException e) {
                // one unreachable number must not prevent warning the others
                LOG.log(System.Logger.Level.ERROR, "Could not notify administrator number of tenant "
                        + customerConversation.tenantId(), e);
            }
        }
        return sent;
    }
}
