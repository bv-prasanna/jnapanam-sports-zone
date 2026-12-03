package com.jnapanam.sportszone.booking.service;

import com.jnapanam.sportszone.booking.dto.BookingResponse;
import com.jnapanam.sportszone.booking.model.*;
import com.jnapanam.sportszone.booking.repository.*;
import com.jnapanam.sportszone.common.exception.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BookingRescheduleService {
    private com.jnapanam.sportszone.pricing.VenuePricingService pricingService;

    @Autowired(required = false)
    public void setVenuePricingService(com.jnapanam.sportszone.pricing.VenuePricingService service) {
        this.pricingService = service;
    }

    private final BookingRepository bookings;
    private final BookingSlotRepository slots;
    private final JdbcTemplate jdbc;

    public BookingRescheduleService(BookingRepository bookings, BookingSlotRepository slots, JdbcTemplate jdbc) {
        this.bookings = bookings;
        this.slots = slots;
        this.jdbc = jdbc;
    }

    /**
     * Rescheduling currently has no payment collection/refund settlement flow.
     * Fail closed when the target slot changes the payable amount so a booking
     * cannot be moved while leaving an uncollected balance or an unissued refund.
     */
    static long requireNoUnsettledPriceAdjustment(BigDecimal oldPrice, BigDecimal newPrice) {
        final long differencePaise;
        try {
            differencePaise = newPrice.subtract(oldPrice).movePointRight(2).longValueExact();
        } catch (ArithmeticException ex) {
            throw new ConflictException("Reschedule price must be an exact amount in paise. Cancel and rebook to see the correct total.");
        }
        if (differencePaise != 0) {
            throw new ConflictException("The target slot has a different price. Rescheduling with a payment or refund adjustment is not available yet; cancel and rebook to see the correct total and refund policy.");
        }
        return differencePaise;
    }

    @Transactional
    public Map<String, Object> reschedule(UUID actor, UUID bookingId, UUID newSlotId, boolean staff) {
        Booking booking = bookings.findById(bookingId)
                .orElseThrow(() -> new NotFoundException("Booking not found"));
        if (!staff && !booking.getUser().getId().equals(actor)) {
            throw new NotFoundException("Booking not found");
        }
        if (booking.getStatus() != BookingStatus.CONFIRMED
                && booking.getStatus() != BookingStatus.PENDING_PAYMENT) {
            throw new ConflictException("Booking cannot be rescheduled");
        }
        if (booking.getCheckedInAt() != null) {
            throw new ConflictException("Checked-in bookings cannot be rescheduled");
        }
        if (booking.getSlot().getId().equals(newSlotId)) {
            throw new ConflictException("Choose a different slot");
        }

        BookingSlot oldSlot = slots.findLocked(booking.getSlot().getId()).orElseThrow();
        BookingSlot targetSlot = slots.findLocked(newSlotId)
                .orElseThrow(() -> new NotFoundException("New slot not found"));
        if (!targetSlot.getFacility().isAvailableOn(targetSlot.getDate())) {
            throw new ConflictException("Target facility is unavailable on that date");
        }
        if (!LocalDateTime.of(targetSlot.getDate(), targetSlot.getStartTime()).isAfter(LocalDateTime.now())) {
            throw new ConflictException("New slot must be in the future");
        }
        if (!targetSlot.getFacility().getSport().getId().equals(oldSlot.getFacility().getSport().getId())) {
            throw new ConflictException("Reschedule must remain within the same sport");
        }
        if (targetSlot.available() < booking.getQuantity()) {
            throw new ConflictException("Requested capacity is no longer available");
        }

        BigDecimal oldPrice = booking.getPriceTotalPaise() == null
                ? oldSlot.getFacility().getBookingPrice().multiply(BigDecimal.valueOf(booking.getQuantity()))
                : BigDecimal.valueOf(booking.getPriceTotalPaise(), 2);
        BigDecimal newPrice = targetSlot.getFacility().getBookingPrice()
                .multiply(BigDecimal.valueOf(booking.getQuantity()));
        if (pricingService != null) {
            var newQuote = pricingService.quote(targetSlot, booking.getQuantity());
            newPrice = newQuote.total();
            if (booking.getPriceTotalPaise() != null
                    && (newPrice.compareTo(oldPrice) != 0
                    || newQuote.tax().movePointRight(2).longValueExact() != booking.getPriceTaxPaise())) {
                throw new ConflictException("New slot has a different price or tax. Cancel and rebook to see the updated total and refund policy.");
            }
        }

        long differencePaise = requireNoUnsettledPriceAdjustment(oldPrice, newPrice);
        oldSlot.cancel(booking.getQuantity());
        targetSlot.hold(booking.getQuantity());
        targetSlot.confirm(booking.getQuantity());
        booking.reschedule(targetSlot);
        jdbc.update(
                "insert into booking_reschedules(id,booking_id,old_slot_id,new_slot_id,changed_by,price_difference_paise,adjustment_status) values(?,?,?,?,?,?,?)",
                UUID.randomUUID(), booking.getId(), oldSlot.getId(), targetSlot.getId(), actor,
                differencePaise, "NOT_REQUIRED");
        return Map.of("booking", BookingResponse.from(booking), "oldPrice", oldPrice, "newPrice", newPrice,
                "priceDifference", BigDecimal.ZERO, "adjustmentStatus", "NOT_REQUIRED");
    }
}
