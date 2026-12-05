package com.jnapanam.sportszone.security;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class AuthRateLimitFilterCoverageTest {
    @Test void includesLoginRefreshOtpMfaAndPasswordRoutesButNeverBlocksLogout() {
        AuthRateLimitFilter filter = new AuthRateLimitFilter(mock(JdbcTemplate.class), new TrustedClientAddressResolver(""), 5);
        for (String path : new String[] {
                "/api/v1/auth/login", "/api/v1/auth/refresh",
                "/api/v1/auth/otp/registration/email/request",
                "/api/v1/auth/mfa/resend", "/api/v1/auth/password/reset"
        }) {
            assertFalse(filter.shouldNotFilter(request(path)), path);
        }
        assertTrue(filter.shouldNotFilter(request("/api/v1/auth/logout")));
        assertFalse(filter.shouldNotFilter(request("/api/v1/auth/logout-all")));
        assertTrue(filter.shouldNotFilter(request("/api/v1/profile/me")));
    }

    @Test void endpointSwitchingDoesNotBypassPerAddressAuthenticationThrottle() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class)))
                .thenReturn(1, 2, 3, 4, 5, 6);
        AuthRateLimitFilter filter = new AuthRateLimitFilter(jdbc, new TrustedClientAddressResolver(""), 5);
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
        assertTrue(lastResponse.getContentAsString().contains("AUTH_RATE_LIMITED"));
        verify(jdbc, times(6)).queryForObject(anyString(), eq(Integer.class), any(Object[].class));
    }

    private MockHttpServletRequest request(String path) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
        request.setRemoteAddr("203.0.113.10");
        return request;
    }
}
