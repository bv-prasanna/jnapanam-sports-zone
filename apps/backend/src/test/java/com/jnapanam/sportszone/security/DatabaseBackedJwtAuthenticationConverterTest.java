package com.jnapanam.sportszone.security;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jnapanam.sportszone.identity.model.Role;
import com.jnapanam.sportszone.identity.model.RoleName;
import com.jnapanam.sportszone.identity.model.User;
import com.jnapanam.sportszone.identity.repository.UserRepository;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.oauth2.jwt.Jwt;

class DatabaseBackedJwtAuthenticationConverterTest {
    private final UserRepository users = mock(UserRepository.class);
    private final DatabaseBackedJwtAuthenticationConverter converter =
            new DatabaseBackedJwtAuthenticationConverter(users);

    @Test void usesCurrentDatabaseRolesRatherThanStaleTokenClaims() {
        UUID id = UUID.randomUUID();
        User user = mock(User.class);
        Role role = mock(Role.class);
        when(role.getName()).thenReturn(RoleName.CUSTOMER);
        when(user.isActive()).thenReturn(true);
        when(user.getEmail()).thenReturn("customer@example.test");
        when(user.getTokenVersion()).thenReturn(0L);
        when(user.getRoles()).thenReturn(Set.of(role));
        when(users.findById(id)).thenReturn(Optional.of(user));

        var authentication = converter.convert(jwt(id));
        assertEquals("customer@example.test", authentication.getName());
        assertTrue(authentication.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_CUSTOMER")));
        verify(users).findById(id);
    }

    @Test void rejectsInactiveOrMissingAccountsEvenWhenJwtIsOtherwiseValid() {
        UUID id = UUID.randomUUID();
        User inactive = mock(User.class);
        when(inactive.isActive()).thenReturn(false);
        when(users.findById(id)).thenReturn(Optional.of(inactive));
        assertThrows(BadCredentialsException.class, () -> converter.convert(jwt(id)));
    }

    @Test void rejectsTokensIssuedBeforePasswordOrSessionRevocation() {
        UUID id = UUID.randomUUID();
        User user = mock(User.class);
        when(user.isActive()).thenReturn(true);
        when(user.getTokenVersion()).thenReturn(2L);
        when(user.getRoles()).thenReturn(Set.of(mock(Role.class)));
        when(users.findById(id)).thenReturn(Optional.of(user));
        assertThrows(BadCredentialsException.class, () -> converter.convert(jwt(id, 1L)));
    }

    @Test void rejectsTokensWithoutValidUuidSubject() {
        Jwt malformed = Jwt.withTokenValue("test").header("alg", "none")
                .subject("not-a-uuid").issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60)).build();
        assertThrows(BadCredentialsException.class, () -> converter.convert(malformed));
    }

    private Jwt jwt(UUID id) {
        return jwt(id, 0L);
    }

    private Jwt jwt(UUID id, long tokenVersion) {
        return Jwt.withTokenValue("test").header("alg", "none")
                .subject(id.toString()).claim("tokenVersion", tokenVersion)
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).build();
    }
}
