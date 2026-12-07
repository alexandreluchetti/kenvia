package com.kenvia.platform.core.domain.messaging;

/** A message as the panel shows it, with the name of the attendant who wrote it (HUMAN messages). */
public record MessageView(Message message, String authorName) {
}
