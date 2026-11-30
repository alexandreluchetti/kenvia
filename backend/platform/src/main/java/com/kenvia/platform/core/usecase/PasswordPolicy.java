package com.kenvia.platform.core.usecase;

import com.kenvia.platform.core.exception.ValidationException;

final class PasswordPolicy {

    static final int MIN_LENGTH = 8;

    private PasswordPolicy() {
    }

    static void validate(String rawPassword) {
        if (rawPassword == null || rawPassword.length() < MIN_LENGTH) {
            throw new ValidationException("A senha deve ter pelo menos " + MIN_LENGTH + " caracteres.");
        }
    }
}
