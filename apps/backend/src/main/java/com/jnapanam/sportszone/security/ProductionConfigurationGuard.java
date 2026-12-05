package com.jnapanam.sportszone.security;

import com.jnapanam.sportszone.payment.config.PaymentProperties;
import java.util.List;
import java.util.Locale;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Fail-fast production configuration gate. This intentionally checks resolved
 * Spring properties so environment-variable fallbacks cannot silently enable
 * development credentials, mock payments, or insecure browser origins.
 */
@Component
@Profile({"prod", "production"})
public final class ProductionConfigurationGuard implements ApplicationRunner {
    private final SecurityProperties security;
    private final PaymentProperties payment;
    private final CorsProperties cors;
    private final Environment environment;

    public ProductionConfigurationGuard(SecurityProperties security, PaymentProperties payment,
            CorsProperties cors, Environment environment) {
        this.security = security;
        this.payment = payment;
        this.cors = cors;
        this.environment = environment;
    }

    @Override
    public void run(ApplicationArguments args) {
        validate();
    }

    void validate() {
        if (security.jwtSecret() == null
                || SecurityConfig.DEVELOPMENT_JWT_SECRET.equals(security.jwtSecret())) {
            throw new IllegalStateException("Production requires a unique managed JWT_SECRET");
        }
        if (security.accessTokenMinutes() < 1 || security.accessTokenMinutes() > 15) {
            throw new IllegalStateException("Production JWT access-token lifetime must be between 1 and 15 minutes");
        }
        if (security.refreshTokenDays() < 1 || security.refreshTokenDays() > 30) {
            throw new IllegalStateException("Production refresh-token lifetime must be between 1 and 30 days");
        }
        if (!"razorpay".equalsIgnoreCase(payment.provider())
                || blank(payment.keyId()) || blank(payment.keySecret()) || blank(payment.webhookSecret())) {
            throw new IllegalStateException("Production requires Razorpay and all payment/webhook secrets");
        }
        if (Boolean.parseBoolean(environment.getProperty("app.security.test-otp-enabled", "false"))) {
            throw new IllegalStateException("Fixed test OTP must be disabled in production");
        }
        if (Boolean.parseBoolean(environment.getProperty("app.security.expose-development-reset-token", "false"))) {
            throw new IllegalStateException("Development password-reset token exposure must be disabled in production");
        }
        String databasePassword = environment.getProperty("spring.datasource.password", "");
        if (blank(databasePassword) || "jnapanam_dev".equals(databasePassword)) {
            throw new IllegalStateException("Production database password must be supplied through managed secrets");
        }
        String trustedProxyCidrs = environment.getProperty("app.security.trusted-proxy-cidrs", "");
        if (blank(trustedProxyCidrs)) {
            throw new IllegalStateException("Production must configure trusted ingress proxy CIDRs for safe client IP resolution");
        }
        List<String> origins = cors.allowedOrigins();
        if (origins == null || origins.isEmpty() || origins.stream().anyMatch(origin ->
                blank(origin) || origin.contains("*") || !origin.toLowerCase(Locale.ROOT).startsWith("https://"))) {
            throw new IllegalStateException("Production CORS must contain only explicit HTTPS origins");
        }
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
