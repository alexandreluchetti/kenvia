package com.kenvia.platform.dataprovider.security;

import com.kenvia.platform.core.domain.AccessToken;
import com.kenvia.platform.core.domain.User;
import com.kenvia.platform.core.gateway.TokenGateway;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import javax.crypto.SecretKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/** Issues HS256 JWTs. Claims: sub (user id), tid (tenant id, absent for platform admins), roles, email. */
public class JwtTokenProvider implements TokenGateway {

    public static final String CLAIM_TENANT_ID = "tid";
    public static final String CLAIM_ROLES = "roles";
    public static final String CLAIM_EMAIL = "email";

    private final JwtEncoder encoder;
    private final String issuer;
    private final Duration ttl;
    private final Clock clock;

    public JwtTokenProvider(SecretKey secretKey, String issuer, Duration ttl, Clock clock) {
        this.encoder = new NimbusJwtEncoder(new ImmutableSecret<>(secretKey));
        this.issuer = issuer;
        this.ttl = ttl;
        this.clock = clock;
    }

    @Override
    public AccessToken issue(User user) {
        Instant now = clock.instant();
        Instant expiresAt = now.plus(ttl);
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject(user.id().toString())
                .issuedAt(now)
                .expiresAt(expiresAt)
                .claim(CLAIM_EMAIL, user.email())
                .claim(CLAIM_ROLES, List.of(user.role().name()));
        if (user.tenantId() != null) {
            claims.claim(CLAIM_TENANT_ID, user.tenantId().toString());
        }
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        String value = encoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
        return new AccessToken(value, expiresAt);
    }
}
