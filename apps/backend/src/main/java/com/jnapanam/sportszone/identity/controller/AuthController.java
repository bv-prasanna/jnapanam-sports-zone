package com.jnapanam.sportszone.identity.controller;

import com.jnapanam.sportszone.identity.dto.*;
import com.jnapanam.sportszone.identity.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.web.server.ResponseStatusException;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/v1/auth") @SecurityRequirements
public class AuthController {
    private final AuthService auth;
    private final boolean legacyRegistrationAllowed;
    public AuthController(AuthService auth, Environment environment) {
        this.auth = auth;
        // Existing seed/test registration remains available to local and integration tests.
        // Production must never mint an active account without a consumed SMS OTP challenge.
        this.legacyRegistrationAllowed =
                environment.acceptsProfiles(Profiles.of("test", "dev", "local", "uat"))
                && !environment.acceptsProfiles(Profiles.of("prod", "production"));
    }
    @PostMapping("/register")
    ResponseEntity<TokenResponse> register(@Valid @RequestBody RegisterRequest request) {
        if (!legacyRegistrationAllowed) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Use verified mobile registration");
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(WebRefreshCookieSupport.forCurrentClient(auth.register(request)));
    }
    @PostMapping("/login") TokenResponse login(@Valid @RequestBody LoginRequest request) { return WebRefreshCookieSupport.forCurrentClient(auth.login(request)); }
    @PostMapping("/refresh") TokenResponse refresh(@RequestBody(required = false) RefreshRequest request) {
        String refreshToken = WebRefreshCookieSupport.refreshToken(request);
        if (refreshToken == null || refreshToken.isBlank()) {
            WebRefreshCookieSupport.clearForCurrentClient();
            throw new com.jnapanam.sportszone.common.exception.UnauthorizedException("Refresh token is missing");
        }
        String deviceSignature = request == null ? null : request.deviceSignature();
        try {
            return WebRefreshCookieSupport.forCurrentClient(auth.refresh(new RefreshRequest(refreshToken, deviceSignature)));
        } catch (com.jnapanam.sportszone.common.exception.UnauthorizedException invalidSession) {
            WebRefreshCookieSupport.clearForCurrentClient();
            throw invalidSession;
        }
    }
    @PostMapping("/logout") ResponseEntity<Void> logout(@RequestBody(required = false) RefreshRequest request) {
        String refreshToken = WebRefreshCookieSupport.refreshToken(request);
        if (refreshToken != null && !refreshToken.isBlank())
            auth.logout(new RefreshRequest(refreshToken, request == null ? null : request.deviceSignature()));
        WebRefreshCookieSupport.clearForCurrentClient();
        return ResponseEntity.noContent().build();
    }
    @PostMapping("/logout-all")
    ResponseEntity<Void> logoutAll(@AuthenticationPrincipal Jwt jwt) {
        auth.logoutAll(UUID.fromString(jwt.getSubject()));
        WebRefreshCookieSupport.clearForCurrentClient();
        return ResponseEntity.noContent().build();
    }
}
