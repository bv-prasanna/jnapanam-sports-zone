package com.jnapanam.sportszone.release1.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.jnapanam.sportszone.release1.dto.ConsentRequest;
import com.jnapanam.sportszone.release1.dto.DependentRequest;
import com.jnapanam.sportszone.release1.dto.EquipmentRequest;
import com.jnapanam.sportszone.release1.dto.HandoverRequest;
import com.jnapanam.sportszone.release1.dto.IncidentRequest;
import com.jnapanam.sportszone.release1.dto.SupportTicketRequest;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class Release1ServiceTest {
    private JdbcTemplate jdbc;
    private Release1Service service;

    @BeforeEach
    void setUp() {
        jdbc = mock(JdbcTemplate.class);
        service = new Release1Service(jdbc);
    }

    @Test
    void addDependentTrimsPersonalDetailsAndPersistsGuardianConsent() {
        UUID user = UUID.randomUUID();
        Map<String, Object> expected = Map.of("user_id", user, "full_name", "Asha Kumar");
        when(jdbc.queryForMap(anyString(), any(Object[].class))).thenReturn(expected);

        assertEquals(expected, service.addDependent(user,
                new DependentRequest(" Asha Kumar ", LocalDate.of(2012, 5, 10),
                        " Child ", true, "waiver-v1")));

        verify(jdbc).update(contains("insert into customer_dependents"), any(UUID.class),
                eq(user), eq("Asha Kumar"), eq(LocalDate.of(2012, 5, 10)), eq("Child"),
                eq(true), eq("waiver-v1"), any(Instant.class));
    }

    @Test
    void dependentAndConsentReadsRemainScopedToTheCurrentUser() {
        UUID user = UUID.randomUUID();
        List<Map<String, Object>> rows = List.of(Map.of("user_id", user));
        when(jdbc.queryForList(contains("customer_dependents"), eq(user))).thenReturn(rows);
        when(jdbc.queryForList(contains("user_consents"), eq(user))).thenReturn(rows);

        assertEquals(rows, service.dependents(user));
        assertEquals(rows, service.consents(user));

        verify(jdbc).queryForList(contains("user_id=? and active=true"), eq(user));
        verify(jdbc).queryForList(contains("user_id=? order by accepted_at desc"), eq(user));
    }

    @Test
    void consentUpsertsAcceptedOrDeclinedStateAndReadsItBack() {
        UUID user = UUID.randomUUID();
        var request = new ConsentRequest("TERMS", "2026-12", true);
        Map<String, Object> expected = Map.of("accepted", true);
        when(jdbc.queryForMap(anyString(), any(Object[].class))).thenReturn(expected);

        assertEquals(expected, service.consent(user, request));

        verify(jdbc).update(contains("on conflict(user_id,consent_type,document_version)"),
                any(UUID.class), eq(user), eq("TERMS"), eq("2026-12"), eq(true));
    }

    @Test
    void supportTicketDefaultsBlankPriorityToNormal() {
        UUID user = UUID.randomUUID();
        Map<String, Object> expected = Map.of("category", "BOOKING");
        when(jdbc.queryForMap(anyString(), any(Object[].class))).thenReturn(expected);

        assertEquals(expected, service.ticket(user,
                new SupportTicketRequest("BOOKING", "Booking help", "Please help", "  ")));

        verify(jdbc).update(contains("insert into support_tickets"), any(UUID.class),
                argThat(value -> value.toString().startsWith("JNZ-SUP-")), eq(user),
                eq("BOOKING"), eq("Booking help"), eq("Please help"), eq("NORMAL"));
    }

    @Test
    void supportTicketNormalizesExplicitPriority() {
        UUID user = UUID.randomUUID();
        when(jdbc.queryForMap(anyString(), any(Object[].class))).thenReturn(Map.of("id", "ticket"));

        service.ticket(user, new SupportTicketRequest("PAYMENT", "Refund", "Need help", "urgent"));

        verify(jdbc).update(contains("insert into support_tickets"), any(UUID.class),
                anyString(), eq(user), eq("PAYMENT"), eq("Refund"), eq("Need help"), eq("URGENT"));
    }

    @Test
    void customerAndAdminTicketListsUseTheirExpectedQueries() {
        UUID user = UUID.randomUUID();
        List<Map<String, Object>> rows = List.of(Map.of("id", UUID.randomUUID()));
        when(jdbc.queryForList(contains("where user_id=?"), eq(user))).thenReturn(rows);
        when(jdbc.queryForList(contains("left join users"), any(Object[].class))).thenReturn(rows);
        when(jdbc.queryForList(contains("left join users"))).thenReturn(rows);

        assertEquals(rows, service.myTickets(user));
        assertEquals(rows, service.tickets());
    }

    @Test
    void incidentAndHandoverCreationPersistActorAndDetails() {
        UUID staff = UUID.randomUUID(), facility = UUID.randomUUID(), booking = UUID.randomUUID();
        Map<String, Object> incident = Map.of("incident_type", "INJURY");
        Map<String, Object> handover = Map.of("notes", "Shift complete");
        when(jdbc.queryForMap(anyString(), any(Object[].class))).thenReturn(incident, handover);

        assertEquals(incident, service.incident(staff,
                new IncidentRequest(facility, booking, "INJURY", "HIGH", "Player injured")));
        assertEquals(handover, service.handover(staff,
                new HandoverRequest(LocalDate.of(2026, 12, 4), "Shift complete")));

        verify(jdbc).update(contains("insert into operations_incidents"), any(UUID.class),
                eq(facility), eq(booking), eq(staff), eq("INJURY"), eq("HIGH"), eq("Player injured"));
        verify(jdbc).update(contains("insert into operations_handover"), any(UUID.class),
                eq(staff), eq(LocalDate.of(2026, 12, 4)), eq("Shift complete"));
    }

    @Test
    void issueRejectsEquipmentNotPresentInInventory() {
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());

        assertThrows(IllegalStateException.class, () -> service.issue(UUID.randomUUID(),
                new EquipmentRequest(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                        "Racket", 1, "GOOD")));
        verify(jdbc, never()).update(contains("set available_quantity=available_quantity-?"), any(Object[].class));
    }

    @Test
    void issueRejectsQuantityAboveAvailableStock() {
        UUID inventory = UUID.randomUUID();
        Map<String, Object> row = Map.of("id", inventory, "available_quantity", 1, "deposit_paise", 500L);
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(row));

        assertThrows(IllegalStateException.class, () -> service.issue(UUID.randomUUID(),
                new EquipmentRequest(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                        "Racket", 2, "GOOD")));
        verify(jdbc, never()).update(contains("set available_quantity=available_quantity-?"), any(Object[].class));
    }

    @Test
    void issueDeductsStockAndRecordsDepositForAvailableEquipment() {
        UUID inventory = UUID.randomUUID(), staff = UUID.randomUUID(), booking = UUID.randomUUID();
        UUID facility = UUID.randomUUID(), customer = UUID.randomUUID();
        Map<String, Object> stock = Map.of("id", inventory, "available_quantity", 4, "deposit_paise", 250L);
        Map<String, Object> expected = Map.of("equipment_name", "Racket", "deposit_paise", 500L);
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(stock));
        when(jdbc.queryForMap(anyString(), any(Object[].class))).thenReturn(expected);

        assertEquals(expected, service.issue(staff,
                new EquipmentRequest(booking, facility, customer, "Racket", 2, "GOOD")));

        verify(jdbc).update(contains("set available_quantity=available_quantity-?"), eq(2), eq(inventory));
        verify(jdbc).update(contains("insert into equipment_transactions"), any(UUID.class),
                eq(booking), eq(facility), eq(customer), eq("Racket"), eq(2), eq(staff),
                eq("GOOD"), eq(inventory), eq(500L), eq("COLLECTED"));
    }

    @Test
    void returnEquipmentIsIdempotentWhenAlreadyReturned() {
        UUID id = UUID.randomUUID();
        Map<String, Object> transaction = new HashMap<>();
        transaction.put("returned_at", Instant.parse("2026-12-03T10:00:00Z"));
        when(jdbc.queryForMap(anyString(), any(Object[].class))).thenReturn(transaction);

        assertSame(transaction, service.returnEquipment(UUID.randomUUID(), id, "GOOD", null));
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void returnEquipmentRestoresStockAndHoldsDepositWhenDamageIsReported() {
        UUID transactionId = UUID.randomUUID(), inventory = UUID.randomUUID(), staff = UUID.randomUUID();
        Map<String, Object> transaction = new HashMap<>();
        transaction.put("returned_at", null);
        transaction.put("inventory_id", inventory);
        transaction.put("quantity", 2);
        Map<String, Object> expected = Map.of("deposit_status", "HELD_FOR_DAMAGE");
        when(jdbc.queryForMap(anyString(), any(Object[].class))).thenReturn(transaction, expected);

        assertEquals(expected, service.returnEquipment(staff, transactionId, "DAMAGED", "Cracked handle"));

        verify(jdbc).update(contains("set available_quantity=least(total_quantity,available_quantity+?)"),
                eq(2), eq(inventory));
        verify(jdbc).update(contains("set returned_by=?"), eq(staff), eq("DAMAGED"),
                eq("Cracked handle"), eq("DAMAGED"), eq("Cracked handle"),
                eq("HELD_FOR_DAMAGE"), eq(transactionId));
    }

    @Test
    void returnEquipmentWithoutInventoryStillRecordsReturnAndRefundDue() {
        UUID transactionId = UUID.randomUUID(), staff = UUID.randomUUID();
        Map<String, Object> transaction = new HashMap<>();
        transaction.put("returned_at", null);
        transaction.put("inventory_id", null);
        transaction.put("quantity", 1);
        Map<String, Object> expected = Map.of("deposit_status", "REFUND_DUE");
        when(jdbc.queryForMap(anyString(), any(Object[].class))).thenReturn(transaction, expected);

        assertEquals(expected, service.returnEquipment(staff, transactionId, "GOOD", "  "));

        verify(jdbc, never()).update(contains("set available_quantity=least(total_quantity,available_quantity+?)"),
                any(Object[].class));
        verify(jdbc).update(contains("set returned_by=?"), eq(staff), eq("GOOD"),
                eq("  "), eq("GOOD"), eq("  "), eq("REFUND_DUE"), eq(transactionId));
    }

    @Test
    void equipmentListUsesRecentTransactionOrdering() {
        List<Map<String, Object>> rows = List.of(Map.of("equipment_name", "Racket"));
        when(jdbc.queryForList(anyString())).thenReturn(rows);

        assertEquals(rows, service.equipment());
        verify(jdbc).queryForList(contains("order by issued_at desc limit 200"));
    }
}
