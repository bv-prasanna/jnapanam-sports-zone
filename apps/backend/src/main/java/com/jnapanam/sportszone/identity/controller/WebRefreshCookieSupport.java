package com.jnapanam.sportszone.identity.controller;

import com.jnapanam.sportszone.common.exception.UnauthorizedException;
import com.jnapanam.sportszone.identity.dto.RefreshRequest;
import com.jnapanam.sportszone.identity.dto.TokenResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import org.springframework.http.ResponseCookie;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Browser refresh tokens are kept in an HttpOnly cookie; native clients continue
 * receiving the refresh token in the JSON response and use platform secure storage.
 */
final class WebRefreshCookieSupport {
    static final String COOKIE_NAME = "jnapanam_refresh";
    private static final Duration MAX_AGE = Duration.ofDays(30);

    private WebRefreshCookieSupport() {}

    static TokenResponse forCurrentClient(TokenResponse tokens) {
        ServletRequestAttributes attributes = currentAttributes();
        if (attributes == null || !isWeb(attributes.getRequest())) return tokens;
        HttpServletRequest request = attributes.getRequest();
        HttpServletResponse response = attributes.getResponse();
        if (response == null) return tokens;
        if (tokens.refreshToken() != null) {
            response.addHeader("Set-Cookie", cookie(request, tokens.refreshToken(), MAX_AGE).toString());
        }
        return new TokenResponse(tokens.tokenType(), tokens.accessToken(), tokens.accessTokenExpiresAt(), null);
    }

    static String refreshToken(RefreshRequest body) {
        ServletRequestAttributes attributes = currentAttributes();
        if (attributes != null && isWeb(attributes.getRequest())) {
            jakarta.servlet.http.Cookie[] cookies = attributes.getRequest().getCookies();
            if (cookies != null) {
                for (var cookie : cookies) {
                    if (COOKIE_NAME.equals(cookie.getName()) && cookie.getValue() != null
                            && !cookie.getValue().isBlank()) return cookie.getValue();
                }
            }
        }
        // One-time compatibility path for a legacy browser localStorage token
        // and the unchanged native-client JSON refresh-token contract.
        return body == null ? null : body.refreshToken();
    }

    static void clearForCurrentClient() {
        ServletRequestAttributes attributes = currentAttributes();
        if (attributes == null || !isWeb(attributes.getRequest()) || attributes.getResponse() == null) return;
        attributes.getResponse().addHeader("Set-Cookie",
                cookie(attributes.getRequest(), "", Duration.ZERO).toString());
    }

    static boolean isWeb(HttpServletRequest request) {
        return "web".equalsIgnoreCase(request.getHeader("X-Jnapanam-Platform"));
    }

    private static ResponseCookie cookie(HttpServletRequest request, String value, Duration age) {
        String host = request.getServerName();
        boolean local = "localhost".equalsIgnoreCase(host) || "127.0.0.1".equals(host) || "::1".equals(host);
        return ResponseCookie.from(COOKIE_NAME, value)
                .httpOnly(true)
                .secure(!local)
                .sameSite("Lax")
                .path("/api/v1/auth")
                .maxAge(age)
                .build();
    }

    private static ServletRequestAttributes currentAttributes() {
        var attributes = RequestContextHolder.getRequestAttributes();
        return attributes instanceof ServletRequestAttributes servlet ? servlet : null;
    }
}
