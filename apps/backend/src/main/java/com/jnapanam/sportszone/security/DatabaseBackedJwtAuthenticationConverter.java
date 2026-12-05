package com.jnapanam.sportszone.security;

import com.jnapanam.sportszone.identity.model.User;
import com.jnapanam.sportszone.identity.repository.UserRepository;
import java.util.UUID;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

/**
 * Uses current database account state and roles instead of trusting role claims
 * that may have become stale after an administrator changes permissions.
 */
@Component
public final class DatabaseBackedJwtAuthenticationConverter
        implements Converter<Jwt, JwtAuthenticationToken> {
    private final UserRepository users;

    public DatabaseBackedJwtAuthenticationConverter(UserRepository users) {
        this.users = users;
    }

    @Override
    public JwtAuthenticationToken convert(Jwt jwt) {
        final UUID userId;
        try {
            userId = UUID.fromString(jwt.getSubject());
        } catch (RuntimeException invalidSubject) {
            throw new BadCredentialsException("Invalid access token subject");
        }

        User user = users.findById(userId)
                .filter(User::isActive)
                .orElseThrow(() -> new BadCredentialsException("Account is inactive or no longer exists"));

        Object tokenVersionClaim = jwt.getClaims().get("tokenVersion");
        if (!(tokenVersionClaim instanceof Number tokenVersion)
                || tokenVersion.longValue() != user.getTokenVersion()) {
            throw new BadCredentialsException("Access token has been revoked");
        }

        var authorities = user.getRoles().stream()
                .map(role -> new SimpleGrantedAuthority("ROLE_" + role.getName().name()))
                .toList();
        if (authorities.isEmpty()) {
            throw new BadCredentialsException("Account has no assigned permissions");
        }
        // Preserve the established principal-name contract: controllers use the UUID subject.
        return new JwtAuthenticationToken(jwt, authorities, userId.toString());
    }
}
