package com.jnapanam.sportszone.release1.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.jnapanam.sportszone.admin.service.OperatorAssignmentService;
import com.jnapanam.sportszone.booking.service.BookingService;
import com.jnapanam.sportszone.notification.service.NotificationService;
import com.jnapanam.sportszone.payment.service.PaymentService;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;

class FrontDeskControllerEmergencyClosureTest {
    private final BookingService bookings = mock(BookingService.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final NotificationService notifications = mock(NotificationService.class);
    private final PaymentService payments = mock(PaymentService.class);
    private final OperatorAssignmentService assignments = mock(OperatorAssignmentService.class);
    private final FrontDeskController controller =
            new FrontDeskController(bookings, jdbc, notifications, payments, assignments);

    @Test
    void closureCancelsOnceThenInitiatesRefundWithoutCallingCombinedCancelAgain() {
        UUID actor = UUID.randomUUID();
        UUID facility = UUID.randomUUID();
        UUID booking = UUID.randomUUID();
        UUID customer = UUID.randomUUID();
        LocalDate date = LocalDate.of(2026, 12, 5);
        Authentication auth = authentication(actor);
        when(jdbc.queryForList(anyString(), eq(facility), eq(date)))
                .thenReturn(List.of(Map.of("id", booking, "user_id", customer)));
        when(payments.refundCancelledBooking(booking, "Maintenance")).thenReturn(null);

        Map<String, Object> result = controller.close(auth, facility,
                Map.of("date", date.toString(), "reason", "Maintenance"));

        assertEquals(1, result.get("cancelled"));
        assertEquals(1, result.get("bookingsWithoutCapturedPayment"));
        verify(bookings, times(1)).adminCancel(booking, "Maintenance");
        verify(payments, times(1)).refundCancelledBooking(booking, "Maintenance");
        verify(payments, never()).cancelBookingAndRefund(any(), any());
        verify(notifications).notify(eq(customer), eq("FACILITY_CHANGE"),
                eq("Facility closure affects your booking"), contains("No captured payment"));
    }

    @Test
    void refundFailureKeepsCancellationAndReportsReviewRequired() {
        UUID actor = UUID.randomUUID();
        UUID facility = UUID.randomUUID();
        UUID booking = UUID.randomUUID();
        UUID customer = UUID.randomUUID();
        LocalDate date = LocalDate.of(2026, 12, 5);
        when(jdbc.queryForList(anyString(), eq(facility), eq(date)))
                .thenReturn(List.of(Map.of("id", booking, "user_id", customer)));
        when(payments.refundCancelledBooking(booking, "Maintenance"))
                .thenThrow(new IllegalStateException("Gateway unavailable"));

        Map<String, Object> result = controller.close(authentication(actor), facility,
                Map.of("date", date.toString(), "reason", "Maintenance"));

        assertEquals(1, result.get("cancelled"));
        assertEquals(1, result.get("refundsRequiringReview"));
        verify(bookings, times(1)).adminCancel(booking, "Maintenance");
        verify(notifications).notify(eq(customer), eq("FACILITY_CHANGE"),
                eq("Facility closure affects your booking"), contains("needs operations review"));
    }

    private static Authentication authentication(UUID actor) {
        Authentication auth = mock(Authentication.class);
        when(auth.getName()).thenReturn(actor.toString());
        return auth;
    }
}
