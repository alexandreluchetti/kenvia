package com.kenvia.platform.configuration.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * @param secret HMAC secret (env {@code KENVIA_JWT_SECRET}); at least 32 bytes
 * @param issuer value of the {@code iss} claim
 * @param ttl    access token lifetime
 */
@ConfigurationProperties("kenvia.security.jwt")
public record JwtProperties(String secret, @DefaultValue("kenvia") String issuer, @DefaultValue("8h") Duration ttl) {

    public JwtProperties {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException(
                    "kenvia.security.jwt.secret (KENVIA_JWT_SECRET) must be set and have at least 32 bytes");
        }
    }
}
