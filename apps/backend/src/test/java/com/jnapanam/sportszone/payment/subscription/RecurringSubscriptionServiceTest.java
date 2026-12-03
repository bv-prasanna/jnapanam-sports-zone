package com.jnapanam.sportszone.payment.subscription;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.jnapanam.sportszone.common.exception.BadRequestException;
import com.jnapanam.sportszone.common.exception.ConflictException;
import com.jnapanam.sportszone.common.exception.NotFoundException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class RecurringSubscriptionServiceTest {
    private JdbcTemplate db;
    private RazorpaySubscriptionsClient gateway;

    private RecurringSubscriptionService service(boolean enabled) {
        return new RecurringSubscriptionService(db, gateway, enabled);
    }

    @BeforeEach
    void setUp() {
        db = mock(JdbcTemplate.class);
        gateway = mock(RazorpaySubscriptionsClient.class);
    }

    @Test
    void configurationReportsFeatureAndProviderState() {
        when(gateway.configured()).thenReturn(true);

        assertEquals(Map.of("enabled", true, "providerConfigured", true), service(true).configuration());
        assertEquals(Map.of("enabled", false, "providerConfigured", true), service(false).configuration());
    }

    @Test
    void offeringsExposeEnabledOnlyToCustomersAndAllToAdmins() {
        List<Map<String, Object>> rows = List.of(Map.of("title", "Monthly"));
        when(db.queryForList(anyString())).thenReturn(rows);

        assertEquals(rows, service(true).offerings(true));
        assertEquals(rows, service(true).offerings(false));

        verify(db, times(2)).queryForList(contains("order by title"));
        verify(db).queryForList(contains("where enabled=true"));
    }

    @Test
    void rejectsInvalidOfferingRequestsBeforeCallingProvider() {
        when(gateway.configured()).thenReturn(true);
        var service = service(true);

        assertThrows(BadRequestException.class, () -> service.configure(null));
        assertThrows(BadRequestException.class, () -> service.configure(
                new RecurringSubscriptionService.OfferingRequest("MEMBERSHIP", UUID.randomUUID(),
                        " ", 50000, "monthly", 1, 12)));
        assertThrows(BadRequestException.class, () -> service.configure(
                new RecurringSubscriptionService.OfferingRequest("MEMBERSHIP", UUID.randomUUID(),
                        "Plan", 99, "monthly", 1, 12)));
        assertThrows(BadRequestException.class, () -> service.configure(
                new RecurringSubscriptionService.OfferingRequest("MEMBERSHIP", UUID.randomUUID(),
                        "Plan", 50000, "daily", 1, 12)));
        assertThrows(BadRequestException.class, () -> service.configure(
                new RecurringSubscriptionService.OfferingRequest("UNKNOWN", UUID.randomUUID(),
                        "Plan", 50000, "monthly", 1, 12)));

        verifyNoInteractions(db, gateway);
    }

    @Test
    void refusesOfferingConfigurationWhenProviderIsNotReady() {
        when(gateway.configured()).thenReturn(false);

        assertThrows(ConflictException.class, () -> service(true).configure(
                new RecurringSubscriptionService.OfferingRequest("MEMBERSHIP", UUID.randomUUID(),
                        "Monthly", 50000, "monthly", 1, 12)));
        verifyNoInteractions(db);
    }

    @Test
    void createsMembershipOfferingOnlyWhenPlanPriceAndDurationMatch() {
        UUID planId = UUID.randomUUID();
        var request = new RecurringSubscriptionService.OfferingRequest(
                "MEMBERSHIP", planId, "Monthly membership", 50000, "monthly", 1, 12);
        Map<String, Object> plan = Map.of("code", "BASIC", "status", "ACTIVE",
                "duration_days", 30, "price", new BigDecimal("500.00"));
        Map<String, Object> expected = Map.of("title", "Monthly membership");

        when(gateway.configured()).thenReturn(true);
        when(db.queryForList(contains("membership_plans"), eq(planId))).thenReturn(List.of(plan));
        when(db.queryForObject(contains("recurring_offerings"), eq(Integer.class), any(Object[].class))).thenReturn(0);
        when(gateway.plan("Monthly membership", 50000, "monthly", 1)).thenReturn("plan_123");
        when(db.queryForMap(anyString(), any(Object[].class))).thenReturn(expected);

        assertEquals(expected, service(true).configure(request));

        verify(gateway).plan("Monthly membership", 50000, "monthly", 1);
        verify(db).update(contains("insert into recurring_offerings"), any(UUID.class),
                eq("MEMBERSHIP"), eq(planId), eq("Monthly membership"), eq(50000L),
                eq("monthly"), eq(1), eq(12), eq("plan_123"));
    }

    @Test
    void rejectsInactiveOrMissingMembershipPlans() {
        UUID planId = UUID.randomUUID();
        when(gateway.configured()).thenReturn(true);
        when(db.queryForList(contains("membership_plans"), eq(planId))).thenReturn(List.of());

        var missing = new RecurringSubscriptionService.OfferingRequest(
                "MEMBERSHIP", planId, "Monthly", 50000, "monthly", 1, 12);
        assertThrows(NotFoundException.class, () -> service(true).configure(missing));

        when(db.queryForList(contains("membership_plans"), eq(planId))).thenReturn(
                List.of(Map.of("code", "BASIC", "status", "DRAFT",
                        "duration_days", 30, "price", new BigDecimal("500.00"))));
        var inactive = new RecurringSubscriptionService.OfferingRequest(
                "MEMBERSHIP", planId, "Monthly", 50000, "monthly", 1, 12);
        assertThrows(ConflictException.class, () -> service(true).configure(inactive));
        verify(gateway, never()).plan(anyString(), anyLong(), anyString(), anyInt());
    }

    @Test
    void rejectsMembershipOfferingWithMismatchedPriceOrDuration() {
        UUID planId = UUID.randomUUID();
        when(gateway.configured()).thenReturn(true);
        when(db.queryForList(contains("membership_plans"), eq(planId))).thenReturn(
                List.of(Map.of("code", "BASIC", "status", "ACTIVE",
                        "duration_days", 90, "price", new BigDecimal("500.00"))));
        var request = new RecurringSubscriptionService.OfferingRequest(
                "MEMBERSHIP", planId, "Monthly", 40000, "monthly", 1, 12);

        assertThrows(BadRequestException.class, () -> service(true).configure(request));
        verify(gateway, never()).plan(anyString(), anyLong(), anyString(), anyInt());
    }

    @Test
    void enablingAndDisablingOfferingRequiresAnExistingRecord() {
        UUID id = UUID.randomUUID();
        when(db.update(anyString(), eq(true), eq(id))).thenReturn(1);
        when(db.update(anyString(), eq(false), eq(id))).thenReturn(0);

        assertDoesNotThrow(() -> service(true).setEnabled(id, true));
        assertThrows(NotFoundException.class, () -> service(true).setEnabled(id, false));
    }

    @Test
    void startRejectsDisabledFeatureAndMissingProviderBeforeDatabaseAccess() {
        when(gateway.configured()).thenReturn(true);
        assertThrows(ConflictException.class, () -> service(false).start(
                UUID.randomUUID(), null, "https://example.test"));

        when(gateway.configured()).thenReturn(false);
        assertThrows(ConflictException.class, () -> service(true).start(
                UUID.randomUUID(), null, "https://example.test"));
        verifyNoInteractions(db);
    }

    @Test
    void startRequiresExplicitConsentAndBothReferences() {
        when(gateway.configured()).thenReturn(true);
        var service = service(true);

        assertThrows(BadRequestException.class, () -> service.start(UUID.randomUUID(), null, "https://example.test"));
        assertThrows(BadRequestException.class, () -> service.start(UUID.randomUUID(),
                new RecurringSubscriptionService.StartRequest(UUID.randomUUID(), UUID.randomUUID(), false),
                "https://example.test"));
        assertThrows(BadRequestException.class, () -> service.start(UUID.randomUUID(),
                new RecurringSubscriptionService.StartRequest(null, UUID.randomUUID(), true),
                "https://example.test"));
        verifyNoInteractions(db);
    }

    @Test
    void missingOfferingCannotBeStarted() {
        when(gateway.configured()).thenReturn(true);
        when(db.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());

        assertThrows(NotFoundException.class, () -> service(true).start(UUID.randomUUID(),
                new RecurringSubscriptionService.StartRequest(UUID.randomUUID(), UUID.randomUUID(), true),
                "https://example.test"));
    }

    @Test
    void missingOrMalformedAuthorizationTokenIsNotFound() {
        when(db.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());

        assertThrows(NotFoundException.class, () -> service(true).checkout(null));
        assertThrows(NotFoundException.class, () -> service(true).checkout("bad-token"));
        verifyNoInteractions(gateway);
    }

    @Test
    void ownerAndAdminChargeQueriesUseDifferentScopes() {
        UUID owner = UUID.randomUUID();
        List<Map<String, Object>> rows = List.of(Map.of("amountPaise", 50000L));
        when(db.queryForList(anyString())).thenReturn(rows);
        when(db.queryForList(anyString(), eq(owner))).thenReturn(rows);

        assertEquals(rows, service(true).charges(owner, false));
        assertEquals(rows, service(true).charges(null, true));
    }

    @Test
    void adminAndCustomerAgreementListsUseTheirOwnQueries() {
        UUID owner = UUID.randomUUID();
        List<Map<String, Object>> rows = List.of(Map.of("id", UUID.randomUUID()));
        when(db.queryForList(anyString())).thenReturn(rows);
        when(db.queryForList(anyString(), eq(owner))).thenReturn(rows);

        assertEquals(rows, service(true).all());
        assertEquals(rows, service(true).mine(owner));
    }

    @Test
    void missingAgreementCannotBeCancelled() {
        when(db.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());

        assertThrows(NotFoundException.class, () -> service(true).cancel(UUID.randomUUID(), UUID.randomUUID(), false));
        verify(gateway, never()).cancel(anyString());
    }

    @Test
    void terminalAgreementCancellationIsIdempotent() {
        UUID id = UUID.randomUUID();
        when(db.queryForList(anyString(), any(Object[].class))).thenReturn(
                List.of(Map.of("id", id, "status", "COMPLETED", "provider_subscription_id", "sub_123")));

        assertDoesNotThrow(() -> service(true).cancel(UUID.randomUUID(), id, false));
        verify(gateway, never()).cancel(anyString());
        verify(db, never()).update(contains("set status='CANCELLED'"), any(Object[].class));
    }

    @Test
    void activeAgreementCancellationCallsProviderAndPersistsCancelledState() {
        UUID id = UUID.randomUUID();
        when(db.queryForList(anyString(), any(Object[].class))).thenReturn(
                List.of(Map.of("id", id, "status", "AUTHENTICATED", "provider_subscription_id", "sub_123")));

        service(true).cancel(UUID.randomUUID(), id, true);

        verify(gateway).cancel("sub_123");
        verify(db).update(contains("set status='CANCELLED'"), eq(id));
    }
}
