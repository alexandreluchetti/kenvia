package com.kenvia.platform.core.gateway;

public interface PasswordHasherGateway {

    String hash(String rawPassword);

    boolean matches(String rawPassword, String hash);
}
