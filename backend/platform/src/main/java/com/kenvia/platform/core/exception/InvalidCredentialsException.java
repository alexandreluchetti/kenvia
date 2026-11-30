package com.kenvia.platform.core.exception;

public class InvalidCredentialsException extends BusinessException {

    public InvalidCredentialsException() {
        super("E-mail ou senha inválidos.");
    }
}
