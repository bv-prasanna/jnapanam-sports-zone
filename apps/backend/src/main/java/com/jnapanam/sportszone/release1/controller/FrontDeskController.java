package com.jnapanam.sportszone.release1.controller;

import com.jnapanam.sportszone.admin.service.OperatorAssignmentService;
import com.jnapanam.sportszone.booking.dto.BookingResponse;
import com.jnapanam.sportszone.booking.dto.ConfirmRequest;
import com.jnapanam.sportszone.booking.dto.HoldRequest;
import com.jnapanam.sportszone.booking.dto.HoldResponse;
import com.jnapanam.sportszone.booking.service.BookingService;
import com.jnapanam.sportszone.booking.model.PaymentOption;
import com.jnapanam.sportszone.notification.service.NotificationService;
import com.jnapanam.sportszone.payment.service.PaymentService;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/frontdesk")
@PreAuthorize("hasAnyRole('SUPER_ADMIN','ADMIN','OPERATIONS')")
public class FrontDeskController {
    private final BookingService bookings;
    private final JdbcTemplate jdbc;
    private final NotificationService notifications;
    private final PaymentService payments;
    private final OperatorAssignmentService assignments;

    public FrontDeskController(BookingService bookings, JdbcTemplate jdbc, NotificationService notifications,
            PaymentService payments, OperatorAssignmentService assignments) {
        this.bookings = bookings;
        this.jdbc = jdbc;
        this.notifications = notifications;
        this.payments = payments;
        this.assignments = assignments;
    }

    @PostMapping("/walk-in")
    public BookingResponse walkIn(Authentication authentication, @RequestBody Map<String, Object> body) {
        UUID actorId = UUID.fromString(authentication.getName());
        UUID customerId = UUID.fromString(body.get("customerUserId").toString());
        UUID slotId = UUID.fromString(body.get("slotId").toString());
        int quantity = Integer.parseInt(String.valueOf(body.getOrDefault("quantity", 1)));
        assignments.assertSlotAllowed(actorId, slotId);
        HoldResponse hold = bookings.hold(customerId, new HoldRequest(slotId, quantity));
        return bookings.confirm(customerId, new ConfirmRequest(hold.id(), PaymentOption.PAY_AT_VENUE));
    }

    @PostMapping("/facilities/{facilityId}/emergency-close")
    public Map<String, Object> close(Authentication authentication, @PathVariable UUID facilityId,
            @RequestBody Map<String, Object> body) {
        UUID actorId = UUID.fromString(authentication.getName());
        assignments.assertFacilityAllowed(actorId, facilityId);
        LocalDate date = LocalDate.parse(body.get("date").toString());
        String reason = String.valueOf(body.getOrDefault("reason", "Emergency facility closure"));
        List<Map<String, Object>> affected = jdbc.queryForList(
                "select b.id,b.user_id from bookings b join booking_slots s on s.id=b.slot_id "
                        + "where s.facility_id=? and s.slot_date=? and b.status in ('CONFIRMED','PENDING_PAYMENT')",
                facilityId, date);
        int cancelled = 0;
        int refundsInitiated = 0;
        int refundsRequiringReview = 0;
        int bookingsWithoutCapturedPayment = 0;
        int notificationFailures = 0;
        for (Map<String, Object> booking : affected) {
            UUID bookingId = (UUID) booking.get("id");
            UUID customerId = (UUID) booking.get("user_id");
            try {
                // Commit cancellation first. Refund gateway failures must never
                // leave a customer with an active booking during a facility closure.
                bookings.adminCancel(bookingId, reason);
                cancelled++;
            } catch (Exception ignored) {
                continue;
            }

            boolean refundNeedsReview = false;
            boolean noCapturedPayment = false;
            try {
                var refund = payments.refundCancelledBooking(bookingId, reason);
                if (refund == null) {
                    bookingsWithoutCapturedPayment++;
                    noCapturedPayment = true;
                } else {
                    refundsInitiated++;
                }
            } catch (Exception ignored) {
                // Preserve the cancellation and make the unresolved refund visible
                // in the action result so operations can reconcile it.
                refundsRequiringReview++;
                refundNeedsReview = true;
            }

            try {
                String message = refundNeedsReview
                        ? reason + ". Your booking was cancelled. The payment refund needs operations review; please contact the venue if you need an update."
                        : noCapturedPayment
                                ? reason + ". Your booking was cancelled. No captured payment was found for this booking."
                                : reason + ". Your booking was cancelled. The eligible payment refund has been initiated; processing time depends on the payment provider.";
                notifications.notify(customerId, "FACILITY_CHANGE", "Facility closure affects your booking", message);
            } catch (Exception ignored) {
                notificationFailures++;
            }
        }
        jdbc.update("insert into facility_emergency_actions(id,facility_id,closure_date,reason,action,affected_bookings,created_by) "
                        + "values(?,?,?,?,?,?,?)",
                UUID.randomUUID(), facilityId, date, reason, "CANCEL_NOTIFY", cancelled, actorId);
        return Map.of("affectedBookings", affected.size(), "cancelled", cancelled,
                "refundsInitiated", refundsInitiated, "refundsRequiringReview", refundsRequiringReview,
                "bookingsWithoutCapturedPayment", bookingsWithoutCapturedPayment,
                "notificationFailures", notificationFailures, "date", date, "reason", reason);
    }
}
