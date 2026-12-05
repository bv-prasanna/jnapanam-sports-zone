package com.jnapanam.sportszone.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * SameSite=Lax cookies still travel between sibling subdomains. Require a
 * configured browser Origin on web-auth requests to prevent same-site CSRF.
 */
@Component
@Order(-102)
public final class WebAuthOriginFilter extends OncePerRequestFilter {
    private final List<String> allowedOrigins;

    public WebAuthOriginFilter(CorsProperties properties) {
        this.allowedOrigins = properties.allowedOrigins() == null
                ? List.of() : List.copyOf(properties.allowedOrigins());
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!"web".equalsIgnoreCase(request.getHeader("X-Jnapanam-Platform"))) return true;
        if (!request.getRequestURI().startsWith("/api/v1/auth/")) return true;
        return "OPTIONS".equalsIgnoreCase(request.getMethod());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String origin = request.getHeader("Origin");
        if (origin == null || origin.isBlank() || !allowedOrigins.contains(origin)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
            response.getWriter().write("{\\"type\\":\\"about:blank\\",\\"title\\":\\"Forbidden\\","
                    + "\\"status\\":403,\\"code\\":\\"WEB_AUTH_ORIGIN_REJECTED\\","
                    + "\\"detail\\":\\"This browser origin is not allowed to use authentication cookies.\\"}");
            return;
        }
        chain.doFilter(request, response);
    }
}
