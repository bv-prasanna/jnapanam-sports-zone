package com.jnapanam.sportszone.booking.controller;

import com.jnapanam.sportszone.admin.service.OperatorAssignmentService;
import com.jnapanam.sportszone.booking.service.BookingRescheduleService;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/booking-reschedules")
public class BookingRescheduleController {
    private final BookingRescheduleService service;
    private final OperatorAssignmentService assignments;

    public BookingRescheduleController(BookingRescheduleService service, OperatorAssignmentService assignments) {
        this.service = service;
        this.assignments = assignments;
    }

    @PostMapping("/{bookingId}")
    public Map<String, Object> mine(Authentication authentication, @PathVariable UUID bookingId,
            @RequestBody Map<String, String> body) {
        UUID actorId = UUID.fromString(authentication.getName());
        return service.reschedule(actorId, bookingId, UUID.fromString(body.get("newSlotId")), false);
    }

    @PostMapping("/staff/{bookingId}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','ADMIN','OPERATIONS')")
    public Map<String, Object> staff(Authentication authentication, @PathVariable UUID bookingId,
            @RequestBody Map<String, String> body) {
        UUID actorId = UUID.fromString(authentication.getName());
        UUID newSlotId = UUID.fromString(body.get("newSlotId"));
        // Operators may only reschedule bookings and target slots within their assigned facilities.
        // Administrators pass these checks with global access.
        assignments.assertBookingAllowed(actorId, bookingId);
        assignments.assertSlotAllowed(actorId, newSlotId);
        return service.reschedule(actorId, bookingId, newSlotId, true);
    }
}
