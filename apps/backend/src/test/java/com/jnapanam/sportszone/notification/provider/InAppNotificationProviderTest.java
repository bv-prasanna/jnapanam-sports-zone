package com.jnapanam.sportszone.notification.provider;

import static org.junit.jupiter.api.Assertions.*;

import com.jnapanam.sportszone.notification.model.NotificationChannel;
import org.junit.jupiter.api.Test;

class InAppNotificationProviderTest {
    private final InAppNotificationProvider provider = new InAppNotificationProvider();

    @Test
    void exposesInAppChannelAndStableProviderName() {
        assertEquals(NotificationChannel.IN_APP, provider.channel());
        assertEquals("in-app", provider.name());
    }

    @Test
    void createsUniqueProviderMessageIdentifiers() {
        String first = provider.send(null);
        String second = provider.send(null);

        assertTrue(first.startsWith("inapp-"));
        assertTrue(second.startsWith("inapp-"));
        assertNotEquals(first, second);
    }
}
