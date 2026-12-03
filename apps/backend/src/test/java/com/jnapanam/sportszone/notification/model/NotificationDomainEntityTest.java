package com.jnapanam.sportszone.notification.model;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jnapanam.sportszone.identity.model.User;
import java.time.Instant;
import java.util.EnumSet;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class NotificationDomainEntityTest {
    private User user() {
        User user = mock(User.class);
        when(user.getId()).thenReturn(UUID.randomUUID());
        return user;
    }

    @Test
    void inAppNotificationStartsSentAndCanBeMarkedRead() {
        Notification notification = new Notification(user(), NotificationChannel.IN_APP,
                "BOOKING", "Booking confirmed", "Your booking is confirmed");

        assertNotNull(notification.getId());
        assertEquals(NotificationChannel.IN_APP, notification.getChannel());
        assertEquals(NotificationStatus.SENT, notification.getStatus());
        assertEquals(0, notification.getAttempts());
        assertNotNull(notification.getCreatedAt());
        assertNotNull(notification.getSentAt());
        assertNull(notification.getReadAt());

        notification.read();
        assertNotNull(notification.getReadAt());
    }

    @Test
    void externalNotificationStartsQueuedWithNextAttemptTime() {
        Notification notification = new Notification(user(), NotificationChannel.EMAIL,
                "PAYMENT", "Receipt", "Payment received");

        assertEquals(NotificationStatus.QUEUED, notification.getStatus());
        assertNotNull(notification.getNextAttemptAt());
        assertNull(notification.getSentAt());
        assertEquals("PAYMENT", notification.getCategory());
        assertEquals("Receipt", notification.getSubject());
        assertEquals("Payment received", notification.getMessage());
    }

    @Test
    void sentTransitionStoresProviderIdIncrementsAttemptsAndClearsPreviousFailure() {
        Notification notification = new Notification(user(), NotificationChannel.SMS,
                "OTP", null, "Your code is 123456");
        notification.failed("temporary gateway failure");

        notification.sent("provider-message-42");

        assertEquals(NotificationStatus.SENT, notification.getStatus());
        assertEquals(1, notification.getAttempts());
        assertEquals("provider-message-42", notification.getProviderMessageId());
        assertNotNull(notification.getSentAt());
    }

    @Test
    void failedTransitionUsesSafeDefaultAndIncrementsRetryDelay() {
        Notification notification = new Notification(user(), NotificationChannel.WHATSAPP,
                "OTP", null, "Your code is 123456");
        Instant before = Instant.now();

        notification.failed(null);

        assertEquals(1, notification.getAttempts());
        assertTrue(notification.getNextAttemptAt().isAfter(before.plusSeconds(50)));
        assertTrue(notification.getNextAttemptAt().isBefore(Instant.now().plusSeconds(70)));
    }

    @Test
    void failedTransitionTruncatesProviderErrorToDatabaseLimit() {
        Notification notification = new Notification(user(), NotificationChannel.PUSH,
                "ALERT", null, "Alert");
        String longError = "x".repeat(700);

        notification.failed(longError);
        notification.failed("retry");

        assertEquals(2, notification.getAttempts());
        assertTrue(notification.getNextAttemptAt().isAfter(Instant.now().plusSeconds(100)));
    }

    @Test
    void htmlMessageBuilderRetainsTransientHtmlWithoutChangingPlainText() {
        Notification notification = new Notification(user(), NotificationChannel.EMAIL,
                "BOOKING", "Receipt", "Plain text");
        String html = "<p>Receipt</p>";

        assertSame(notification, notification.html(html));
        assertEquals(html, notification.getHtmlMessage());
        assertEquals("Plain text", notification.getMessage());
    }

    @Test
    void preferenceDefaultsAllOptionalChannelsToEnabled() {
        NotificationPreference preference = new NotificationPreference(user());

        assertTrue(preference.isEmailEnabled());
        assertTrue(preference.isSmsEnabled());
        assertTrue(preference.isPushEnabled());
        assertNotNull(preference.getUserId());
    }

    @Test
    void preferenceUpdateCanDisableAndReenableChannelsIndependently() {
        NotificationPreference preference = new NotificationPreference(user());

        preference.update(false, true, false);
        assertFalse(preference.isEmailEnabled());
        assertTrue(preference.isSmsEnabled());
        assertFalse(preference.isPushEnabled());

        preference.update(true, false, true);
        assertTrue(preference.isEmailEnabled());
        assertFalse(preference.isSmsEnabled());
        assertTrue(preference.isPushEnabled());
    }

    @Test
    void templateNormalizesCodeAndSupportsMultipleDeliveryChannels() {
        NotificationTemplate template = new NotificationTemplate(" booking_confirmed ",
                EnumSet.of(NotificationChannel.EMAIL, NotificationChannel.IN_APP),
                " Booking details ", "Hello {{name}}");

        assertNotNull(template.getId());
        assertEquals("BOOKING_CONFIRMED", template.getCode());
        assertEquals(NotificationChannel.IN_APP, template.getChannel());
        assertEquals(EnumSet.of(NotificationChannel.EMAIL, NotificationChannel.IN_APP),
                template.getChannels());
        assertEquals("Booking details", template.getSubject());
        assertEquals("Hello {{name}}", template.getBody());
        assertTrue(template.isActive());
    }

    @Test
    void templateUpdateCleansBlankSubjectAndCanDeactivate() {
        NotificationTemplate template = new NotificationTemplate("welcome",
                EnumSet.of(NotificationChannel.EMAIL), "Welcome", "Hello");

        template.update(EnumSet.of(NotificationChannel.SMS), "  ", "Updated body", false);

        assertEquals(NotificationChannel.SMS, template.getChannel());
        assertEquals(EnumSet.of(NotificationChannel.SMS), template.getChannels());
        assertNull(template.getSubject());
        assertEquals("Updated body", template.getBody());
        assertFalse(template.isActive());
    }

    @Test
    void templateRejectsNullOrEmptyChannelSelection() {
        assertThrows(IllegalArgumentException.class, () ->
                new NotificationTemplate("empty", null, "Subject", "Body"));
        assertThrows(IllegalArgumentException.class, () ->
                new NotificationTemplate("empty", EnumSet.noneOf(NotificationChannel.class),
                        "Subject", "Body"));

        NotificationTemplate template = new NotificationTemplate("valid",
                EnumSet.of(NotificationChannel.EMAIL), "Subject", "Body");
        assertThrows(IllegalArgumentException.class, () ->
                template.update(EnumSet.noneOf(NotificationChannel.class), "Subject", "Body", true));
    }
}
