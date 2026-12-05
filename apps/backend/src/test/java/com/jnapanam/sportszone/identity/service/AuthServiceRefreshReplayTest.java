package com.jnapanam.sportszone.identity.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jnapanam.sportszone.common.exception.UnauthorizedException;
import com.jnapanam.sportszone.identity.dto.RefreshRequest;
import com.jnapanam.sportszone.identity.model.RefreshToken;
import com.jnapanam.sportszone.identity.model.User;
import com.jnapanam.sportszone.identity.repository.*;
import com.jnapanam.sportszone.notification.service.NotificationService;
import com.jnapanam.sportszone.security.TokenService;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.crypto.password.PasswordEncoder;

class AuthServiceRefreshReplayTest {
    @Test void reuseOfRotatedRefreshTokenRevokesEveryRemainingSessionAndAccessTokens() {
        UUID userId = UUID.randomUUID();
        User user = mock(User.class);
        when(user.getId()).thenReturn(userId);
        RefreshToken replayed = mock(RefreshToken.class);
        when(replayed.getRevokedAt()).thenReturn(Instant.now());
        when(replayed.getUser()).thenReturn(user);
        RefreshToken otherDevice = mock(RefreshToken.class);

        UserRepository users = mock(UserRepository.class);
        when(users.findById(userId)).thenReturn(Optional.of(user));
        RefreshTokenRepository refreshTokens = mock(RefreshTokenRepository.class);
        when(refreshTokens.findByTokenHash("token-hash")).thenReturn(Optional.of(replayed));
        when(refreshTokens.findByUserIdAndRevokedAtIsNull(userId)).thenReturn(List.of(otherDevice));
        TokenService tokenService = mock(TokenService.class);
        when(tokenService.hash("replayed-token")).thenReturn("token-hash");

        AuthService auth = new AuthService(users, mock(RoleRepository.class),
                refreshTokens, mock(PasswordEncoder.class), mock(AuthenticationManager.class),
                tokenService, mock(MfaService.class), mock(NotificationService.class));

        assertThrows(UnauthorizedException.class,
                () -> auth.refresh(new RefreshRequest("replayed-token", null)));
        verify(otherDevice).revoke();
        verify(user).revokeAllTokens();
    }

    @Test void logoutAllRevokesEveryUnrevokedRefreshSessionAndAccessTokens() {
        UUID userId = UUID.randomUUID();
        RefreshToken first = mock(RefreshToken.class);
        RefreshToken second = mock(RefreshToken.class);
        RefreshTokenRepository refreshTokens = mock(RefreshTokenRepository.class);
        when(refreshTokens.findByUserIdAndRevokedAtIsNull(userId)).thenReturn(List.of(first, second));
        UserRepository users = mock(UserRepository.class);
        User user = mock(User.class);
        when(users.findById(userId)).thenReturn(Optional.of(user));

        AuthService auth = new AuthService(users, mock(RoleRepository.class),
                refreshTokens, mock(PasswordEncoder.class), mock(AuthenticationManager.class),
                mock(TokenService.class), mock(MfaService.class), mock(NotificationService.class));

        auth.logoutAll(userId);
        verify(first).revoke();
        verify(second).revoke();
        verify(user).revokeAllTokens();
    }
}
