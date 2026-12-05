package com.jnapanam.sportszone.identity.controller;

import static org.junit.jupiter.api.Assertions.*;

import com.jnapanam.sportszone.identity.dto.RefreshRequest;
import com.jnapanam.sportszone.identity.dto.TokenResponse;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

class WebRefreshCookieSupportTest {
    @AfterEach void clearRequestContext() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test void browserRefreshTokenIsReturnedOnlyAsSecureHttpOnlyCookie() {
        var request = new MockHttpServletRequest("POST", "/api/v1/auth/login");
        request.setServerName("api.jnapanam.in");
        request.addHeader("X-Jnapanam-Platform", "web");
        var response = new MockHttpServletResponse();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request, response));

        TokenResponse result = WebRefreshCookieSupport.forCurrentClient(
                new TokenResponse("Bearer", "access", Instant.now().plusSeconds(600), "refresh-secret"));

        assertNull(result.refreshToken());
        String cookie = response.getHeader("Set-Cookie");
        assertNotNull(cookie);
        assertTrue(cookie.contains("HttpOnly"));
        assertTrue(cookie.contains("Secure"));
        assertTrue(cookie.contains("SameSite=Lax"));
        assertTrue(cookie.contains("Path=/api/v1/auth"));
    }

    @Test void nativeClientsKeepJsonRefreshTokenAndNoBrowserCookie() {
        var request = new MockHttpServletRequest("POST", "/api/v1/auth/login");
        request.addHeader("X-Jnapanam-Platform", "mobile");
        var response = new MockHttpServletResponse();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request, response));

        TokenResponse result = WebRefreshCookieSupport.forCurrentClient(
                new TokenResponse("Bearer", "access", Instant.now().plusSeconds(600), "native-refresh"));

        assertEquals("native-refresh", result.refreshToken());
        assertNull(response.getHeader("Set-Cookie"));
    }

    @Test void browserRefreshReadsCookieAndLogoutClearsIt() {
        var request = new MockHttpServletRequest("POST", "/api/v1/auth/refresh");
        request.setServerName("api.jnapanam.in");
        request.addHeader("X-Jnapanam-Platform", "web");
        request.setCookies(new jakarta.servlet.http.Cookie(
                WebRefreshCookieSupport.COOKIE_NAME, "cookie-refresh"));
        var response = new MockHttpServletResponse();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request, response));

        assertEquals("cookie-refresh", WebRefreshCookieSupport.refreshToken(null));
        assertEquals("cookie-refresh", WebRefreshCookieSupport.refreshToken(
                new RefreshRequest("body-refresh", null)));
        WebRefreshCookieSupport.clearForCurrentClient();
        assertTrue(response.getHeader("Set-Cookie").contains("Max-Age=0"));

        var legacyRequest = new MockHttpServletRequest("POST", "/api/v1/auth/refresh");
        legacyRequest.setServerName("api.jnapanam.in");
        legacyRequest.addHeader("X-Jnapanam-Platform", "web");
        RequestContextHolder.setRequestAttributes(
                new ServletRequestAttributes(legacyRequest, new MockHttpServletResponse()));
        assertEquals("body-refresh", WebRefreshCookieSupport.refreshToken(
                new RefreshRequest("body-refresh", null)));
    }
}
