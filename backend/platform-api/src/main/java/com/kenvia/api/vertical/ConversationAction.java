package com.kenvia.api.vertical;

import java.util.Objects;

/**
 * Side effect on the conversation that a tool asks the platform to perform. Verticals do not know how conversations
 * or notifications are implemented; they only describe what must happen and the platform executes it after the
 * agent's turn.
 */
public sealed interface ConversationAction {

    /**
     * Hands the conversation over to a person: the bot stops answering this customer (bot paused) and the
     * establishment's staff is notified.
     *
     * @param reason short description shown to the staff, e.g. "Cliente pediu para falar com um atendente"
     */
    record HandOffToHuman(String reason) implements ConversationAction {

        public HandOffToHuman {
            Objects.requireNonNull(reason, "reason");
        }
    }

    /**
     * Notifies the establishment's staff without pausing the bot, e.g. "bairro fora da tabela de taxas".
     *
     * @param message text sent to the staff (built by code)
     */
    record NotifyStaff(String message) implements ConversationAction {

        public NotifyStaff {
            Objects.requireNonNull(message, "message");
        }
    }

    /**
     * Sends {@code text} to the customer as a separate message, right after the turn's reply and verbatim (the LLM
     * never sees or rewrites it), e.g. a Pix "copia e cola" code the customer must copy exactly.
     */
    record SendToCustomer(String text) implements ConversationAction {

        public SendToCustomer {
            Objects.requireNonNull(text, "text");
        }
    }
}
