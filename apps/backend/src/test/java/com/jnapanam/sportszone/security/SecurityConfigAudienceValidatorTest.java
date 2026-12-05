package com.jnapanam.sportszone.security;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

class SecurityConfigAudienceValidatorTest {
    @Test
    void acceptsOnlyTokensWithTheExpectedAudience() {
        assertTrue(SecurityConfig.hasRequiredAudience(jwt(List.of(SecurityConfig.JWT_AUDIENCE))));
        assertFalse(SecurityConfig.hasRequiredAudience(jwt(List.of("another-api"))));
    }

    @Test
    void safelyRejectsTokensWithMissingAudienceClaim() {
        assertFalse(SecurityConfig.hasRequiredAudience(jwt(null)));
    }

    private Jwt jwt(List<String> audience) {
        var builder = Jwt.withTokenValue("test").header("alg", "HS256")
                .subject("00000000-0000-0000-0000-000000000001")
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60));
        if (audience != null) builder.audience(audience);
        return builder.build();
    }
}
