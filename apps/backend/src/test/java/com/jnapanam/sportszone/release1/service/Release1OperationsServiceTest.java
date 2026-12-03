package com.jnapanam.sportszone.release1.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class Release1OperationsServiceTest {
    private JdbcTemplate jdbc;
    private Release1OperationsService service;

    @BeforeEach
    void setUp() {
        jdbc = mock(JdbcTemplate.class);
        service = new Release1OperationsService(jdbc);
    }

    @Test
    void supportAssignUpdatesAssigneeAndWritesHistory() {
        UUID actor = UUID.randomUUID(), ticket = UUID.randomUUID(), assignee = UUID.randomUUID();
        Map<String, Object> row = Map.of("id", ticket);
        when(jdbc.queryForMap("select * from support_tickets where id=?", ticket)).thenReturn(row);

        assertEquals(row, service.support(actor, ticket, "assign", "Assigned to staff", assignee));
        verify(jdbc).update(contains("assigned_to=?"), eq(assignee), eq(ticket));
        verify(jdbc).update(contains("support_ticket_history"), any(UUID.class), eq(ticket),
                eq("ASSIGN"), eq("Assigned to staff"), eq(actor));
    }

    @Test
    void supportEscalateMarksTicketUrgent() {
        UUID actor = UUID.randomUUID(), ticket = UUID.randomUUID();
        when(jdbc.queryForMap(anyString(), eq(ticket))).thenReturn(Map.of("id", ticket));

        service.support(actor, ticket, "escalate", "Customer blocked", null);

        verify(jdbc).update(contains("priority='URGENT'"), eq(ticket));
        verify(jdbc).update(contains("support_ticket_history"), any(UUID.class), eq(ticket),
                eq("ESCALATE"), eq("Customer blocked"), eq(actor));
    }

    @Test
    void supportResolveStoresResolution() {
        UUID actor = UUID.randomUUID(), ticket = UUID.randomUUID();
        when(jdbc.queryForMap(anyString(), eq(ticket))).thenReturn(Map.of("id", ticket));

        service.support(actor, ticket, "resolve", "Issue fixed", null);

        verify(jdbc).update(contains("status='RESOLVED'"), eq("Issue fixed"), eq(ticket));
    }

    @Test
    void inventoryCreatesNewFacilityEquipment() {
        UUID facility = UUID.randomUUID();
        when(jdbc.queryForList(anyString(), eq(facility), eq("Racket"))).thenReturn(List.of());
        when(jdbc.queryForMap(anyString(), any(UUID.class))).thenReturn(Map.of("equipment_name", "Racket"));

        assertEquals("Racket", service.inventory(facility, "Racket", 8, 25000L).get("equipment_name"));
        verify(jdbc).update(contains("insert into equipment_inventory"), any(UUID.class),
                eq(facility), eq("Racket"), eq(8), eq(8), eq(25000L));
    }

    @Test
    void inventoryPreservesIssuedQuantityWhenStockTotalChanges() {
        UUID facility = UUID.randomUUID(), item = UUID.randomUUID();
        when(jdbc.queryForList(anyString(), eq(facility), eq("Racket")))
                .thenReturn(List.of(Map.of("id", item)));
        when(jdbc.queryForMap(contains("total_quantity,available_quantity"), eq(item)))
                .thenReturn(Map.of("total_quantity", 10, "available_quantity", 6));
        when(jdbc.queryForMap(contains("select * from equipment_inventory"), eq(item)))
                .thenReturn(Map.of("total_quantity", 12, "available_quantity", 8));

        Map<String, Object> result = service.inventory(facility, "Racket", 12, 30000L);

        assertEquals(12, result.get("total_quantity"));
        assertEquals(8, result.get("available_quantity"));
        verify(jdbc).update(contains("set total_quantity=?"), eq(12), eq(8), eq(30000L), eq(item));
    }

    @Test
    void inventoryCannotReduceTotalBelowIssuedQuantity() {
        UUID facility = UUID.randomUUID(), item = UUID.randomUUID();
        when(jdbc.queryForList(anyString(), eq(facility), eq("Racket")))
                .thenReturn(List.of(Map.of("id", item)));
        when(jdbc.queryForMap(contains("total_quantity,available_quantity"), eq(item)))
                .thenReturn(Map.of("total_quantity", 10, "available_quantity", 4));

        assertThrows(IllegalArgumentException.class,
                () -> service.inventory(facility, "Racket", 5, 25000L));
        verify(jdbc, never()).update(contains("set total_quantity=?"), any(), any(), any(), any());
    }

    @Test
    void inventoryForFacilitiesReturnsNothingForEmptyScope() {
        assertTrue(service.inventoryForFacilities(List.of()).isEmpty());
        assertTrue(service.inventoryForFacilities(null).isEmpty());
        verifyNoInteractions(jdbc);
    }

    @Test
    void inventoryForFacilitiesUsesOnlyProvidedFacilityIds() {
        UUID first = UUID.randomUUID(), second = UUID.randomUUID();
        List<Map<String, Object>> expected = List.of(Map.of("facility_id", first), Map.of("facility_id", second));
        when(jdbc.queryForList(contains("facility_id in (?,?)"), any(Object[].class))).thenReturn(expected);

        assertEquals(expected, service.inventoryForFacilities(List.of(first, second)));
        ArgumentCaptor<Object[]> arguments = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).queryForList(contains("facility_id in (?,?)"), arguments.capture());
        assertArrayEquals(new Object[] {first, second}, arguments.getValue());
    }

    @Test
    void familyMembershipIsIdempotentlyInsertedAndReadBack() {
        UUID membership = UUID.randomUUID(), dependent = UUID.randomUUID();
        Map<String, Object> expected = Map.of("membership_id", membership, "dependent_id", dependent);
        when(jdbc.queryForMap(anyString(), eq(membership), eq(dependent))).thenReturn(expected);

        assertEquals(expected, service.family(membership, dependent));
        verify(jdbc).update(contains("on conflict(membership_id,dependent_id) do nothing"),
                any(UUID.class), eq(membership), eq(dependent));
    }

    @Test
    void installmentStoresAmountAndDueDate() {
        UUID enrollment = UUID.randomUUID();
        when(jdbc.queryForMap(anyString(), any(UUID.class))).thenReturn(Map.of("amount_paise", 12500L));

        assertEquals(12500L, service.installment(enrollment, 2, 12500L, "2026-12-15").get("amount_paise"));
        verify(jdbc).update(contains("training_installments"), any(UUID.class), eq(enrollment),
                eq(2), eq(12500L), eq("2026-12-15"));
    }

    @Test
    void standingsUpsertAndListAreScopedToTournament() {
        UUID tournament = UUID.randomUUID(), team = UUID.randomUUID();
        when(jdbc.queryForMap(anyString(), eq(tournament), eq(team))).thenReturn(Map.of("team_id", team));
        assertEquals(team, service.standing(tournament, team, 3, 2, 0, 1, 6, 8, 4, 2.0).get("team_id"));
        verify(jdbc).update(contains("on conflict(tournament_id,team_id) do update"), any(UUID.class),
                eq(tournament), eq(team), eq(3), eq(2), eq(0), eq(1), eq(6), eq(8), eq(4), eq(2.0));
        when(jdbc.queryForList(contains("where tournament_id=?"), eq(tournament))).thenReturn(List.of(Map.of("team_id", team)));
        assertEquals(1, service.standings(tournament).size());
    }
}
