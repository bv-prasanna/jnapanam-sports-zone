package com.jnapanam.sportszone.security;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** Regression coverage for browser cookie-origin CSRF enforcement. */
class WebAuthOriginFilterTest {
    private final WebAuthOriginFilter filter = new WebAuthOriginFilter(
            new CorsProperties(List.of("https://jnapanam.in")));

    @Test void rejectsMissingOrUntrustedOriginForBrowserAuthRequests() throws Exception {
        for (String origin : new String[]{null, "https://evil.jnapanam.in"}) {
            var request = new MockHttpServletRequest("POST", "/api/v1/auth/refresh");
            request.addHeader("X-Jnapanam-Platform", "web");
            if (origin != null) request.addHeader("Origin", origin);
            var response = new MockHttpServletResponse();
            filter.doFilter(request, response, (req, res) -> fail("untrusted origin must not reach auth handler"));
            assertEquals(403, response.getStatus());
            assertTrue(response.getContentAsString().contains("WEB_AUTH_ORIGIN_REJECTED"));
        }
    }

    @Test void allowsConfiguredBrowserOrigin() throws Exception {
        var request = new MockHttpServletRequest("POST", "/api/v1/auth/refresh");
        request.addHeader("X-Jnapanam-Platform", "web");
        request.addHeader("Origin", "https://jnapanam.in");
        var response = new MockHttpServletResponse();
        var reached = new boolean[1];
        filter.doFilter(request, response, (req, res) -> reached[0] = true);
        assertTrue(reached[0]);
    }

    @Test void doesNotApplyBrowserCookieOriginRuleToNativeClientsOrPreflight() throws Exception {
        var nativeRequest = new MockHttpServletRequest("POST", "/api/v1/auth/login");
        nativeRequest.addHeader("X-Jnapanam-Platform", "mobile");
        var nativeReached = new boolean[1];
        filter.doFilter(nativeRequest, new MockHttpServletResponse(), (req, res) -> nativeReached[0] = true);
        assertTrue(nativeReached[0]);

        var preflight = new MockHttpServletRequest("OPTIONS", "/api/v1/auth/refresh");
        preflight.addHeader("X-Jnapanam-Platform", "web");
        var preflightReached = new boolean[1];
        filter.doFilter(preflight, new MockHttpServletResponse(), (req, res) -> preflightReached[0] = true);
        assertTrue(preflightReached[0]);
    }

    @Test void rejectsUnmarkedBrowserRequestsAndCookieRequestsWithoutOrigin() throws Exception {
        var unmarkedBrowser = new MockHttpServletRequest("POST", "/api/v1/auth/login");
        unmarkedBrowser.addHeader("Origin", "https://evil.jnapanam.in");
        var unmarkedResponse = new MockHttpServletResponse();
        filter.doFilter(unmarkedBrowser, unmarkedResponse,
                (req, res) -> fail("browser Origin must be validated even without platform marker"));
        assertEquals(403, unmarkedResponse.getStatus());

        var cookieWithoutOrigin = new MockHttpServletRequest("POST", "/api/v1/auth/refresh");
        cookieWithoutOrigin.setCookies(new jakarta.servlet.http.Cookie("jnapanam_refresh", "stolen-or-forged"));
        var cookieResponse = new MockHttpServletResponse();
        filter.doFilter(cookieWithoutOrigin, cookieResponse,
                (req, res) -> fail("refresh cookie without Origin must be rejected"));
        assertEquals(403, cookieResponse.getStatus());
    }

    @Test void doesNotApplyBrowserOriginRuleOutsideAuthRoutes() throws Exception {
        var request = new MockHttpServletRequest("POST", "/api/v1/profile");
        request.addHeader("X-Jnapanam-Platform", "web");
        var reached = new boolean[1];
        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> reached[0] = true);
        assertTrue(reached[0]);
    }

}
