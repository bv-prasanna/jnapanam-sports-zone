package com.jnapanam.sportszone.security;

import static org.junit.jupiter.api.Assertions.*;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class AuthRateLimitFilterCoverageTest {
    @Test void includesLoginRefreshOtpMfaAndPasswordRoutesButNeverBlocksLogout() throws Exception {
        AuthRateLimitFilter filter = new AuthRateLimitFilter(5);
        for (String path : new String[] {
                "/api/v1/auth/login", "/api/v1/auth/refresh",
                "/api/v1/auth/otp/registration/email/request",
                "/api/v1/auth/mfa/resend", "/api/v1/auth/password/reset"
        }) {
            MockHttpServletRequest request = request(path);
            assertFalse(filter.shouldNotFilter(request), path);
        }
        assertTrue(filter.shouldNotFilter(request("/api/v1/auth/logout")));
        assertTrue(filter.shouldNotFilter(request("/api/v1/auth/logout-all")));
        assertTrue(filter.shouldNotFilter(request("/api/v1/profile/me")));
    }

    @Test void endpointSwitchingDoesNotBypassPerAddressAuthenticationThrottle() throws Exception {
        AuthRateLimitFilter filter = new AuthRateLimitFilter(5);
        String[] paths = {
                "/api/v1/auth/login", "/api/v1/auth/refresh",
                "/api/v1/auth/otp/registration/email/request",
                "/api/v1/auth/mfa/resend", "/api/v1/auth/password/reset",
                "/api/v1/auth/login"
        };
        MockHttpServletResponse lastResponse = null;
        for (String path : paths) {
            MockHttpServletRequest request = request(path);
            MockHttpServletResponse response = new MockHttpServletResponse();
            FilterChain chain = new MockFilterChain();
            filter.doFilter(request, response, chain);
            lastResponse = response;
        }
        assertNotNull(lastResponse);
        assertEquals(429, lastResponse.getStatus());
        assertEquals("AUTH_RATE_LIMITED", lastResponse.getContentAsString().contains("AUTH_RATE_LIMITED")
                ? "AUTH_RATE_LIMITED" : "missing");
    }

    private MockHttpServletRequest request(String path) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
        request.setRemoteAddr("203.0.113.10");
        return request;
    }
}
