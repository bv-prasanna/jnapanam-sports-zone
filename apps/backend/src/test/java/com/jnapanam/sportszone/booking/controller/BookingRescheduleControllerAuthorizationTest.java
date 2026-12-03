package com.jnapanam.sportszone.booking.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

import com.jnapanam.sportszone.admin.service.OperatorAssignmentService;
import com.jnapanam.sportszone.booking.service.BookingRescheduleService;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;

class BookingRescheduleControllerAuthorizationTest {
    private final BookingRescheduleService service = mock(BookingRescheduleService.class);
    private final OperatorAssignmentService assignments = mock(OperatorAssignmentService.class);
    private final BookingRescheduleController controller = new BookingRescheduleController(service, assignments);
    private final UUID actor = UUID.randomUUID();
    private final UUID booking = UUID.randomUUID();
    private final UUID slot = UUID.randomUUID();
    private final Authentication authentication = mock(Authentication.class);

    @Test
    void staffRescheduleChecksBothBookingAndTargetSlotAssignments() {
        when(authentication.getName()).thenReturn(actor.toString());
        when(service.reschedule(actor, booking, slot, true)).thenReturn(Map.of("result", "ok"));

        assertEquals(Map.of("result", "ok"),
                controller.staff(authentication, booking, Map.of("newSlotId", slot.toString())));

        verify(assignments).assertBookingAllowed(actor, booking);
        verify(assignments).assertSlotAllowed(actor, slot);
        verify(service).reschedule(actor, booking, slot, true);
    }

    @Test
    void staffRescheduleStopsBeforeMutationWhenBookingIsOutsideAssignment() {
        when(authentication.getName()).thenReturn(actor.toString());
        doThrow(new RuntimeException("not assigned")).when(assignments).assertBookingAllowed(actor, booking);

        assertThrows(RuntimeException.class,
                () -> controller.staff(authentication, booking, Map.of("newSlotId", slot.toString())));

        verify(assignments).assertBookingAllowed(actor, booking);
        verify(assignments, never()).assertSlotAllowed(any(), any());
        verifyNoInteractions(service);
    }

    @Test
    void staffRescheduleStopsBeforeMutationWhenTargetSlotIsOutsideAssignment() {
        when(authentication.getName()).thenReturn(actor.toString());
        doThrow(new RuntimeException("not assigned")).when(assignments).assertSlotAllowed(actor, slot);

        assertThrows(RuntimeException.class,
                () -> controller.staff(authentication, booking, Map.of("newSlotId", slot.toString())));

        verify(assignments).assertBookingAllowed(actor, booking);
        verify(assignments).assertSlotAllowed(actor, slot);
        verifyNoInteractions(service);
    }
}
