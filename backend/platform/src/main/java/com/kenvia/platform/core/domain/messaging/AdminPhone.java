package com.kenvia.platform.core.domain.messaging;

import com.kenvia.platform.core.exception.ValidationException;

import java.util.Objects;
import java.util.UUID;

/** A WhatsApp number allowed to manage the store by message (routed to the admin agent). */
public record AdminPhone(UUID tenantId, String phone, String name) {

    public AdminPhone {
        Objects.requireNonNull(tenantId, "tenantId");
        if (!PhoneNumbers.isPlausible(phone)) {
            throw new ValidationException("Telefone inválido: " + phone
                    + ". Use DDI + DDD + número, ex.: 5511999990000.");
        }
        phone = PhoneNumbers.digits(phone);
        name = name == null || name.isBlank() ? null : name.strip();
    }

    public String key() {
        return PhoneNumbers.canonical(phone);
    }
}
