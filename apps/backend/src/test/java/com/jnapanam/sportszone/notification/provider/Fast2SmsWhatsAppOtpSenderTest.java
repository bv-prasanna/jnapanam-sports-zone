package com.jnapanam.sportszone.notification.provider;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class Fast2SmsWhatsAppOtpSenderTest {
    @Test
    void rejectsMissingProviderConfigurationWithoutNetworkCall() {
        var sender = new Fast2SmsWhatsAppOtpSender("", "", "", "en_US", "v26.0");
        assertThrows(IllegalStateException.class, () -> sender.send("9876543210", "123456"));
    }

    @Test
    void rejectsUnsafeTemplateAndSenderConfiguration() {
        var invalidPhoneId = new Fast2SmsWhatsAppOtpSender("key", "phone-1", "otp_template", "en_US", "v26.0");
        var invalidTemplate = new Fast2SmsWhatsAppOtpSender("key", "12345", "otp template", "en_US", "v26.0");
        var invalidLanguage = new Fast2SmsWhatsAppOtpSender("key", "12345", "otp_template", "en-US", "v26.0");
        var invalidVersion = new Fast2SmsWhatsAppOtpSender("key", "12345", "otp_template", "en_US", "latest");

        assertThrows(IllegalStateException.class, () -> invalidPhoneId.send("9876543210", "123456"));
        assertThrows(IllegalStateException.class, () -> invalidTemplate.send("9876543210", "123456"));
        assertThrows(IllegalStateException.class, () -> invalidLanguage.send("9876543210", "123456"));
        assertThrows(IllegalStateException.class, () -> invalidVersion.send("9876543210", "123456"));
    }

    @Test
    void rejectsInvalidMobileAndOtpBeforeNetworkCall() {
        var sender = new Fast2SmsWhatsAppOtpSender("key", "12345", "otp_template", "en_US", "v26.0");
        assertThrows(IllegalArgumentException.class, () -> sender.send(null, "123456"));
        assertThrows(IllegalArgumentException.class, () -> sender.send("987654321", "123456"));
        assertThrows(IllegalArgumentException.class, () -> sender.send("9876543210", null));
        assertThrows(IllegalArgumentException.class, () -> sender.send("9876543210", "12345"));
    }
}
