package com.jnapanam.sportszone.security;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AuthRateLimitFilterTest {
    private JdbcTemplate jdbcWithCounts(Integer... counts) {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class)))
                .thenReturn(counts[0], java.util.Arrays.copyOfRange(counts, 1, counts.length));
        return jdbc;
    }

    @Test
    void forgedForwardedForCannotBypassLoginRateLimit() throws Exception {
        AuthRateLimitFilter filter = new AuthRateLimitFilter(jdbcWithCounts(1, 2, 3, 4, 5, 6), new TrustedClientAddressResolver(""), 5);
        AtomicInteger passed = new AtomicInteger();
        for (int i = 0; i < 6; i++) {
            var request = new MockHttpServletRequest("POST", "/api/v1/auth/login");
            request.setRemoteAddr("192.0.2.15");
            request.addHeader("X-Forwarded-For", "198.51.100." + (10 + i));
            request.setAttribute("jnapanam.correlationId", "support-ref-123456");
            var response = new MockHttpServletResponse();
            filter.doFilterInternal(request, response, (req, res) -> passed.incrementAndGet());
            if (i < 5) {
                assertEquals(200, response.getStatus());
            } else {
                assertEquals(429, response.getStatus());
                assertEquals("AUTH_RATE_LIMITED", request.getAttribute("jnapanam.errorCode"));
                assertEquals("application/problem+json", response.getContentType());
                var body = new com.fasterxml.jackson.databind.ObjectMapper()
                        .readTree(response.getContentAsString());
                assertEquals("AUTH_RATE_LIMITED", body.path("code").asText());
                assertEquals("support-ref-123456", body.path("requestId").asText());
                assertNotNull(response.getHeader("Retry-After"));
            }
        }
        assertEquals(5, passed.get());
    }

    @Test
    void rateLimiterCoversSensitiveAuthRoutesAndExcludesLogoutAndUnrelatedRoutes() {
        var filter = new AuthRateLimitFilter(mock(JdbcTemplate.class), new TrustedClientAddressResolver(""), 5);
        assertFalse(filter.shouldNotFilter(new MockHttpServletRequest("POST", "/api/v1/auth/login")));
        assertFalse(filter.shouldNotFilter(new MockHttpServletRequest("POST", "/api/v1/auth/refresh")));
        assertFalse(filter.shouldNotFilter(new MockHttpServletRequest("POST", "/api/v1/auth/otp/verify")));
        assertFalse(filter.shouldNotFilter(new MockHttpServletRequest("POST", "/api/v1/auth/password/reset")));
        assertTrue(filter.shouldNotFilter(new MockHttpServletRequest("POST", "/api/v1/auth/logout")));
        assertTrue(filter.shouldNotFilter(new MockHttpServletRequest("GET", "/api/v1/auth/login")));
        assertTrue(filter.shouldNotFilter(new MockHttpServletRequest("POST", "/api/v1/bookings")));
    }

    @Test
    void databaseLimiterFailureFailsClosed() throws Exception {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class)))
                .thenThrow(new org.springframework.dao.DataAccessResourceFailureException("database unavailable"));
        AuthRateLimitFilter filter = new AuthRateLimitFilter(jdbc, new TrustedClientAddressResolver(""), 5);
        var request = new MockHttpServletRequest("POST", "/api/v1/auth/login");
        request.setRemoteAddr("192.0.2.15");
        var response = new MockHttpServletResponse();
        AtomicInteger passed = new AtomicInteger();
        filter.doFilterInternal(request, response, (req, res) -> passed.incrementAndGet());
        assertEquals(503, response.getStatus());
        assertEquals(0, passed.get());
        assertTrue(response.getContentAsString().contains("AUTH_LIMITER_UNAVAILABLE"));
    }

    @Test
    void limiterIsInsideCorrelationTelemetry() {
        assertEquals(-101, AuthRateLimitFilter.class.getAnnotation(Order.class).value());
    }
}
