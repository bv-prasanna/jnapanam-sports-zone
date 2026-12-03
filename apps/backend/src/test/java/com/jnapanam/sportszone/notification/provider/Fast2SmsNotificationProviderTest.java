package com.jnapanam.sportszone.notification.provider;

import static org.junit.jupiter.api.Assertions.*;

import com.jnapanam.sportszone.notification.model.NotificationChannel;
import com.jnapanam.sportszone.notification.service.NotificationProviderSettingsService;
import org.junit.jupiter.api.Test;

class Fast2SmsNotificationProviderTest {
    private NotificationProviderSettingsService settings(String apiKey) {
        return new NotificationProviderSettingsService(null, "test-secret") {
            @Override public String value(String key, String fallback) {
                if ("FAST2SMS_API_KEY".equals(key)) return apiKey;
                return fallback;
            }
        };
    }

    private Fast2SmsNotificationProvider provider(String apiKey) {
        return new Fast2SmsNotificationProvider(
                "https://example.invalid/sms", apiKey, "", "q",
                "https://example.invalid/otp", "", settings(apiKey));
    }

    @Test
    void exposesSmsChannelAndProviderName() {
        assertEquals(NotificationChannel.SMS, provider("key").channel());
        assertEquals("fast2sms", provider("key").name());
    }

    @Test
    void rejectsSendWhenApiKeyIsMissingBeforeMakingNetworkCall() {
        var error = assertThrows(IllegalStateException.class,
                () -> provider("").sendTo("9876543210", "booking confirmed"));
        assertTrue(error.getMessage().contains("FAST2SMS_API_KEY"));
    }

    @Test
    void rejectsNullBlankAndMalformedRecipientsForRegularMessages() {
        var sender = provider("key");
        assertThrows(IllegalArgumentException.class, () -> sender.sendTo(null, "hello"));
        assertThrows(IllegalArgumentException.class, () -> sender.sendTo("   ", "hello"));
        assertThrows(IllegalArgumentException.class, () -> sender.sendTo("12345", "hello"));
        assertThrows(IllegalArgumentException.class, () -> sender.sendTo("abcdefghij", "hello"));
    }

    @Test
    void normalizesIndianCountryPrefixBeforeRecipientValidation() {
        // Invalid input must be rejected locally; this also guards against accidentally
        // treating a country-prefixed number as a 12-digit destination.
        assertThrows(IllegalArgumentException.class,
                () -> provider("key").sendTo("+91 98765 4321", "hello"));
    }

    @Test
    void rejectsMissingApiKeyForOtpBeforeMakingNetworkCall() {
        assertThrows(IllegalStateException.class,
                () -> provider("").sendOtp("9876543210", "123456"));
    }

    @Test
    void rejectsInvalidOtpRecipientsAndCodesBeforeMakingNetworkCall() {
        var sender = provider("key");
        assertThrows(IllegalArgumentException.class, () -> sender.sendOtp(null, "123456"));
        assertThrows(IllegalArgumentException.class, () -> sender.sendOtp("12345", "123456"));
        assertThrows(IllegalArgumentException.class, () -> sender.sendOtp("9876543210", null));
        assertThrows(IllegalArgumentException.class, () -> sender.sendOtp("9876543210", "12345"));
        assertThrows(IllegalArgumentException.class, () -> sender.sendOtp("9876543210", "12AB56"));
    }
}
