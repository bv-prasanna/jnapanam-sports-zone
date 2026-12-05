package com.jnapanam.sportszone.security;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Instant;
import java.util.Base64;
import java.util.List;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.jwt.JwtException;

class JwtAudienceValidationTest {
    private final SecretKey key = TokenService.secretKey(
            Base64.getEncoder().encodeToString(new byte[32]));

    @Test void acceptsOnlyTokensForTheJnapanamApiAudience() {
        var decoder = new SecurityConfig().jwtDecoder(key);
        assertDoesNotThrow(() -> decoder.decode(token(List.of(SecurityConfig.JWT_AUDIENCE))));
        assertThrows(JwtException.class, () -> decoder.decode(token(List.of("another-api"))));
        assertThrows(JwtException.class, () -> decoder.decode(token(List.of())));
        assertThrows(JwtException.class, () -> decoder.decode(tokenWithoutAudience()));
    }

    private String tokenWithoutAudience() {
        Instant now = Instant.now();
        var claims = JwtClaimsSet.builder().issuer(SecurityConfig.JWT_ISSUER)
                .subject("d6f5f0b2-1d6b-4bca-a76f-55ac4a4cbf0a")
                .issuedAt(now).expiresAt(now.plusSeconds(60)).build();
        var encoder = NimbusJwtEncoder.withSecretKey(key).build();
        return encoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }

    private String token(List<String> audience) {
        Instant now = Instant.now();
        var claims = JwtClaimsSet.builder().issuer(SecurityConfig.JWT_ISSUER)
                .audience(audience).subject("d6f5f0b2-1d6b-4bca-a76f-55ac4a4cbf0a")
                .issuedAt(now).expiresAt(now.plusSeconds(60)).build();
        var encoder = NimbusJwtEncoder.withSecretKey(key).build();
        return encoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }
}
