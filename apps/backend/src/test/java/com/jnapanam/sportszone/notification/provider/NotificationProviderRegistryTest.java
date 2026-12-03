package com.jnapanam.sportszone.notification.provider;

import static org.junit.jupiter.api.Assertions.*;

import com.jnapanam.sportszone.notification.model.NotificationChannel;
import java.util.List;
import org.junit.jupiter.api.Test;

class NotificationProviderRegistryTest {
    static class P implements NotificationProvider {
        private final NotificationChannel channel;
        private final String providerName;

        P(NotificationChannel channel, String providerName) {
            this.channel = channel;
            this.providerName = providerName;
        }

        @Override public NotificationChannel channel() { return channel; }
        @Override public String name() { return providerName; }
        @Override public String send(com.jnapanam.sportszone.notification.model.Notification notification) {
            return providerName;
        }
    }

    static final class SmsP extends P implements SmsNotificationProvider {
        SmsP() { super(NotificationChannel.SMS, "fast2sms"); }
        @Override public String sendTo(String mobile, String message) { return mobile + ":" + message; }
    }

    @Test
    void selectsConfiguredProvidersCaseInsensitively() {
        var registry = new NotificationProviderRegistry(
                List.of(new P(NotificationChannel.EMAIL, "smtp"),
                        new P(NotificationChannel.EMAIL, "ses"),
                        new P(NotificationChannel.SMS, "fast2sms"),
                        new P(NotificationChannel.SMS, "other")),
                "SES", "OTHER");

        assertEquals("ses", registry.provider(NotificationChannel.EMAIL).name());
        assertEquals("other", registry.provider(NotificationChannel.SMS).name());
    }

    @Test
    void usesFirstProviderWhenChannelHasNoConfiguredPreference() {
        var registry = new NotificationProviderRegistry(
                List.of(new P(NotificationChannel.WHATSAPP, "generic-http"),
                        new P(NotificationChannel.IN_APP, "in-app")),
                "smtp", "fast2sms");

        assertEquals("generic-http", registry.provider(NotificationChannel.WHATSAPP).name());
        assertEquals("in-app", registry.provider(NotificationChannel.IN_APP).name());
    }

    @Test
    void rejectsMissingConfiguredEmailProvider() {
        var registry = new NotificationProviderRegistry(
                List.of(new P(NotificationChannel.EMAIL, "smtp")), "ses", "fast2sms");

        var error = assertThrows(IllegalStateException.class,
                () -> registry.provider(NotificationChannel.EMAIL));
        assertTrue(error.getMessage().contains("ses"));
        assertTrue(error.getMessage().contains("EMAIL"));
    }

    @Test
    void rejectsChannelWithoutAnyProvider() {
        var registry = new NotificationProviderRegistry(List.of(), "smtp", "fast2sms");

        assertTrue(assertThrows(IllegalStateException.class,
                () -> registry.provider(NotificationChannel.PUSH))
                .getMessage().contains("PUSH"));
    }

    @Test
    void smsAccessorRejectsProviderWithoutDirectSmsCapability() {
        var registry = new NotificationProviderRegistry(
                List.of(new P(NotificationChannel.SMS, "fast2sms")), "smtp", "fast2sms");

        assertTrue(assertThrows(IllegalStateException.class, registry::sms)
                .getMessage().contains("cannot send direct messages"));
    }

    @Test
    void smsAccessorReturnsConfiguredDirectSmsProvider() {
        var sms = new SmsP();
        var registry = new NotificationProviderRegistry(
                List.of(sms), "smtp", "fast2sms");

        assertSame(sms, registry.sms());
        assertEquals("9876543210:hello", registry.sms().sendTo("9876543210", "hello"));
    }
}
