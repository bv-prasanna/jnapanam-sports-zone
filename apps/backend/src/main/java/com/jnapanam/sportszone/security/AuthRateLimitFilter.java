package com.jnapanam.sportszone.security;

import com.jnapanam.sportszone.admin.web.ApiRequestTelemetryFilter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Shared, atomic authentication throttling. The database bucket is common to all
 * application replicas; caller-supplied forwarding headers are deliberately ignored.
 * If the limiter store is unavailable, authentication endpoints fail closed.
 */
@Component
@Order(-101)
public class AuthRateLimitFilter extends OncePerRequestFilter {
    private static final String INCREMENT_BUCKET = """
        INSERT INTO auth_rate_limit_buckets(bucket_key, window_start, request_count)
        VALUES (?, date_trunc('minute', CURRENT_TIMESTAMP), 1)
        ON CONFLICT (bucket_key) DO UPDATE SET
          request_count = CASE
            WHEN auth_rate_limit_buckets.window_start < date_trunc('minute', CURRENT_TIMESTAMP) THEN 1
            ELSE auth_rate_limit_buckets.request_count + 1
          END,
          window_start = date_trunc('minute', CURRENT_TIMESTAMP)
        RETURNING request_count
        """;

    private final JdbcTemplate jdbc;
    private final TrustedClientAddressResolver clientAddresses;
    private final int limit;
    private final AtomicLong cleanupCounter = new AtomicLong();

    public AuthRateLimitFilter(JdbcTemplate jdbc, TrustedClientAddressResolver clientAddresses,
            @Value("${app.security.auth-rate-limit-per-minute:60}") int limit) {
        this.jdbc = jdbc;
        this.clientAddresses = clientAddresses;
        this.limit = Math.max(5, limit);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!"POST".equals(request.getMethod())) return true;
        String path = request.getRequestURI();
        // Cover login, refresh, registration and every MFA/OTP/password flow.
        // Logout is intentionally excluded so a throttled client can always revoke a session.
        return !path.startsWith("/api/v1/auth/") || path.equals("/api/v1/auth/logout")
                || path.equals("/api/v1/auth/logout-all");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String address = clientAddresses.resolve(request);
        String bucketKey = sha256(address + ":auth");
        final int count;
        try {
            Integer updated = jdbc.queryForObject(INCREMENT_BUCKET, Integer.class, bucketKey);
            if (updated == null) throw new DataAccessException("Rate-limit store returned no bucket count") {};
            count = updated;
            if (cleanupCounter.incrementAndGet() % 1000 == 0) {
                jdbc.update("delete from auth_rate_limit_buckets where window_start < CURRENT_TIMESTAMP - interval '1 day'");
            }
        } catch (DataAccessException unavailable) {
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
            response.setHeader("Retry-After", "30");
            response.getWriter().write("{\"type\":\"about:blank\",\"title\":\"Authentication temporarily unavailable\","
                    + "\"status\":503,\"code\":\"AUTH_LIMITER_UNAVAILABLE\","
                    + "\"detail\":\"Please retry shortly.\"}");
            return;
        }

        if (count > limit) {
            response.setStatus(HttpServletResponse.SC_TOO_MANY_REQUESTS);
            response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
            response.setHeader("Retry-After", "60");
            request.setAttribute("jnapanam.errorCode", "AUTH_RATE_LIMITED");
            Object candidate = request.getAttribute(ApiRequestTelemetryFilter.CORRELATION_ATTRIBUTE);
            String reference = candidate instanceof String id && id.matches("[A-Za-z0-9_-]{8,80}")
                    ? ",\"requestId\":\"" + id + "\"" : "";
            response.getWriter().write("{\"type\":\"about:blank\",\"title\":\"Too Many Requests\","
                    + "\"status\":429,\"code\":\"AUTH_RATE_LIMITED\","
                    + "\"detail\":\"Too many authentication attempts. Please try again shortly.\"" + reference + "}");
            return;
        }
        chain.doFilter(request, response);
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception failure) {
            throw new IllegalStateException("SHA-256 is unavailable", failure);
        }
    }
}
