package com.jnapanam.sportszone.security;

import static org.junit.jupiter.api.Assertions.*;

import com.jnapanam.sportszone.payment.config.PaymentProperties;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class ProductionConfigurationGuardTest {
    private ProductionConfigurationGuard guard(String provider, String keyId, String keySecret,
            String webhookSecret, long accessMinutes, boolean testOtp, String dbPassword,
            List<String> origins) {
        var env = new MockEnvironment()
                .withProperty("app.security.test-otp-enabled", Boolean.toString(testOtp))
                .withProperty("app.security.expose-development-reset-token", "false")
                .withProperty("spring.datasource.password", dbPassword);
        return new ProductionConfigurationGuard(
                new SecurityProperties("VGhpcy1pcy1hLXN0cm9uZy1ub24tZGV2ZWxvcG1lbnQtc2VjcmV0LTAxMjM0NTY=", accessMinutes, 30),
                new PaymentProperties(provider, keyId, keySecret, webhookSecret, "INR"),
                new CorsProperties(origins), env);
    }

    @Test void acceptsProductionConfigurationWhenAllRequiredControlsArePresent() {
        assertDoesNotThrow(() -> guard("razorpay", "key_live", "secret", "webhook", 10,
                false, "managed-db-secret", List.of("https://jnapanam.in")).validate());
    }

    @Test void rejectsMockPaymentProviderOrMissingWebhookSecret() {
        assertThrows(IllegalStateException.class, () -> guard("mock", "key", "secret", "webhook",
                10, false, "managed-db-secret", List.of("https://jnapanam.in")).validate());
        assertThrows(IllegalStateException.class, () -> guard("razorpay", "key", "secret", "",
                10, false, "managed-db-secret", List.of("https://jnapanam.in")).validate());
    }

    @Test void rejectsLongLivedAccessTokensAndFixedTestOtp() {
        assertThrows(IllegalStateException.class, () -> guard("razorpay", "key", "secret", "webhook",
                60, false, "managed-db-secret", List.of("https://jnapanam.in")).validate());
        assertThrows(IllegalStateException.class, () -> guard("razorpay", "key", "secret", "webhook",
                10, true, "managed-db-secret", List.of("https://jnapanam.in")).validate());
    }

    @Test void rejectsDevelopmentDatabasePasswordAndWildcardOrHttpCors() {
        assertThrows(IllegalStateException.class, () -> guard("razorpay", "key", "secret", "webhook",
                10, false, "jnapanam_dev", List.of("https://jnapanam.in")).validate());
        assertThrows(IllegalStateException.class, () -> guard("razorpay", "key", "secret", "webhook",
                10, false, "managed-db-secret", List.of("*")).validate());
        assertThrows(IllegalStateException.class, () -> guard("razorpay", "key", "secret", "webhook",
                10, false, "managed-db-secret", List.of("http://jnapanam.in")).validate());
    }
}
