package com.jnapanam.sportszone.pricing;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.jnapanam.sportszone.booking.model.Booking;
import com.jnapanam.sportszone.booking.repository.BookingRepository;
import com.jnapanam.sportszone.common.exception.BadRequestException;
import com.jnapanam.sportszone.common.exception.ConflictException;
import com.jnapanam.sportszone.common.exception.NotFoundException;
import com.jnapanam.sportszone.payment.model.PaymentOrder;
import com.jnapanam.sportszone.payment.model.PaymentPurpose;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

class PaymentTaxSnapshotPolicyTest {
    private JdbcTemplate jdbc;
    private BookingRepository bookings;
    private PaymentTaxSnapshotService service;

    @BeforeEach void setUp() {
        jdbc = mock(JdbcTemplate.class);
        bookings = mock(BookingRepository.class);
        service = new PaymentTaxSnapshotService(jdbc, bookings);
    }

    @Test void rejectsUnsupportedBillingPurposeBeforePersistence() {
        assertThrows(BadRequestException.class,
                () -> service.configure("SHOP", new BigDecimal("18"), true, "29", false));
        verifyNoInteractions(jdbc);
    }

    @Test void rejectsInvalidRatesAndPlaceOfSupplyCodes() {
        assertThrows(BadRequestException.class,
                () -> service.configure("BOOKING", null, true, "29", false));
        assertThrows(BadRequestException.class,
                () -> service.configure("BOOKING", new BigDecimal("-0.01"), true, "29", false));
        assertThrows(BadRequestException.class,
                () -> service.configure("BOOKING", new BigDecimal("100.01"), true, "29", false));
        assertThrows(BadRequestException.class,
                () -> service.configure("BOOKING", new BigDecimal("18"), true, "KAR", false));
        verifyNoInteractions(jdbc);
    }

    @Test void autoIssueRequiresAnActivePolicyAndPlaceOfSupply() {
        assertThrows(BadRequestException.class,
                () -> service.configure("BOOKING", new BigDecimal("18"), false, "29", true));
        assertThrows(BadRequestException.class,
                () -> service.configure("BOOKING", new BigDecimal("18"), true, null, true));
        verifyNoInteractions(jdbc);
    }

    @Test void persistsValidBillingPolicyWithAutoIssueDisabledOrEnabled() {
        when(jdbc.update(anyString(), any(), any(), any(), any(), any())).thenReturn(1);
        service.configure("MEMBERSHIP", new BigDecimal("18.00"), true, "29", false);
        verify(jdbc).update(contains("insert into venue_billing_purpose_policies"),
                eq("MEMBERSHIP"), eq(new BigDecimal("18.00")), eq(true), eq("29"), eq(false));

        service.configure("TRAINING", new BigDecimal("5"), true, "06", true);
        verify(jdbc).update(contains("insert into venue_billing_purpose_policies"),
                eq("TRAINING"), eq(new BigDecimal("5")), eq(true), eq("06"), eq(true));
    }

    @Test void treatmentSettingsReturnEmptyWhenSupplierProfileIsNotConfigured() {
        when(jdbc.queryForList(contains("coupon_tax_treatment"))).thenReturn(List.of());
        assertEquals(Map.of(), service.treatmentSettings());
    }

    @Test void rejectsUnsupportedCouponAndLoyaltyTaxTreatments() {
        assertThrows(BadRequestException.class, () -> service.configureTreatments(
                new PaymentTaxSnapshotService.Treatments("PAYMENT_TENDER", "PAYMENT_TENDER", false, false)));
        assertThrows(BadRequestException.class, () -> service.configureTreatments(
                new PaymentTaxSnapshotService.Treatments("REVIEW_REQUIRED", "UNKNOWN", false, false)));
        verifyNoInteractions(jdbc);
    }

    @Test void treatmentChangesRequireExistingSupplierProfile() {
        when(jdbc.update(anyString(), any(), any(), any(), any())).thenReturn(0);
        assertThrows(ConflictException.class, () -> service.configureTreatments(
                new PaymentTaxSnapshotService.Treatments("INVOICE_DISCOUNT", "PAYMENT_TENDER", true, true)));
    }

    @Test void acceptedTreatmentChangesPersistExplicitMerchantChoices() {
        when(jdbc.update(anyString(), any(), any(), any(), any())).thenReturn(1);
        service.configureTreatments(new PaymentTaxSnapshotService.Treatments(
                "INVOICE_DISCOUNT", "PAYMENT_TENDER", true, false));
        verify(jdbc).update(contains("update venue_billing_profile"),
                eq("INVOICE_DISCOUNT"), eq("PAYMENT_TENDER"), eq(true), eq(false));
    }

    @Test void snapshotDoesNotInventTaxWhenPurposePolicyIsInactiveOrMissing() {
        when(jdbc.query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<BigDecimal>>any(), eq("MEMBERSHIP")))
                .thenReturn(List.of());
        PaymentOrder order = new PaymentOrder(null, PaymentPurpose.MEMBERSHIP, UUID.randomUUID(),
                10000, "INR", "MOCK", "receipt");
        service.snapshot(order);
        assertNull(order.getBillingGrossPaise());
        verify(jdbc, never()).queryForList(anyString());
    }

    @Test void bookingSnapshotUsesTaxRateStoredOnBooking() {
        UUID bookingId = UUID.randomUUID();
        Booking booking = mock(Booking.class);
        when(bookings.findById(bookingId)).thenReturn(Optional.of(booking));
        when(booking.getTaxRatePercent()).thenReturn(new BigDecimal("18"));
        when(jdbc.queryForList(contains("coupon_tax_treatment"))).thenReturn(List.of(Map.of(
                "couponTaxTreatment", "REVIEW_REQUIRED",
                "loyaltyTaxTreatment", "REVIEW_REQUIRED")));
        PaymentOrder order = new PaymentOrder(null, PaymentPurpose.BOOKING, bookingId,
                11800, "INR", "MOCK", "receipt");

        service.snapshot(order);

        assertEquals(11800L, order.getBillingGrossPaise());
        assertEquals(10000L, order.getBillingTaxablePaise());
        assertEquals(1800L, order.getBillingTaxPaise());
        verify(bookings).findById(bookingId);
    }

    @Test void missingBookingPreventsBillingSnapshot() {
        UUID bookingId = UUID.randomUUID();
        when(bookings.findById(bookingId)).thenReturn(Optional.empty());
        PaymentOrder order = new PaymentOrder(null, PaymentPurpose.BOOKING, bookingId,
                11800, "INR", "MOCK", "receipt");
        assertThrows(NotFoundException.class, () -> service.snapshot(order));
        assertNull(order.getBillingGrossPaise());
    }
}
