package com.jnapanam.sportszone.release1.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class AdvancedLifecycleServiceTest {
    private JdbcTemplate jdbc;
    private AdvancedLifecycleService service;

    @BeforeEach
    void setUp() {
        jdbc = mock(JdbcTemplate.class);
        service = new AdvancedLifecycleService(jdbc);
        when(jdbc.queryForMap(anyString(), any(Object[].class))).thenReturn(Map.of("id", UUID.randomUUID()));
    }

    @Test
    void membershipFreezeExtendsFrozenWindowAndWritesAuditEvent() {
        UUID actor = UUID.randomUUID(), membership = UUID.randomUUID();
        service.membership(actor, membership, "freeze", "Medical break");
        verify(jdbc).update(contains("frozen_until=current_date+interval '30 day'"), eq(membership));
        verify(jdbc).update(contains("membership_lifecycle_events"), any(UUID.class),
                eq(membership), eq("FREEZE"), eq("Medical break"), eq(actor));
    }

    @Test
    void membershipResumeClearsFrozenWindow() {
        UUID actor = UUID.randomUUID(), membership = UUID.randomUUID();
        service.membership(actor, membership, "resume", "Ready to play");
        verify(jdbc).update(contains("set frozen_until=null"), eq(membership));
        verify(jdbc).update(contains("membership_lifecycle_events"), any(UUID.class),
                eq(membership), eq("RESUME"), eq("Ready to play"), eq(actor));
    }

    @Test
    void membershipExtendAddsThirtyDays() {
        UUID actor = UUID.randomUUID(), membership = UUID.randomUUID();
        service.membership(actor, membership, "extend", "Service recovery");
        verify(jdbc).update(contains("set end_date=end_date+30"), eq(membership));
    }

    @Test
    void unknownMembershipActionDoesNotMutateMembershipButIsAudited() {
        UUID actor = UUID.randomUUID(), membership = UUID.randomUUID();
        service.membership(actor, membership, "review", "Manual review");
        verify(jdbc, never()).update(contains("update customer_memberships"), any(Object[].class));
        verify(jdbc).update(contains("membership_lifecycle_events"), any(UUID.class),
                eq(membership), eq("REVIEW"), eq("Manual review"), eq(actor));
    }

    @Test
    void entitlementWritesLedgerEntryAndReadsItBack() {
        UUID actor = UUID.randomUUID(), membership = UUID.randomUUID();
        service.entitlement(actor, membership, "GUEST_PASS", 2, "campaign-1");
        verify(jdbc).update(contains("membership_entitlement_ledger"), any(UUID.class),
                eq(membership), eq("GUEST_PASS"), eq(2), eq("campaign-1"));
    }

    @Test
    void membershipHistoryIsScopedToMembership() {
        UUID membership = UUID.randomUUID();
        List<Map<String, Object>> expected = List.of(Map.of("action", "FREEZE"));
        when(jdbc.queryForList(anyString(), eq(membership))).thenReturn(expected);

        assertEquals(expected, service.membershipHistory(membership));
        verify(jdbc).queryForList(contains("where membership_id=? order by created_at desc"), eq(membership));
    }

    @Test
    void trainingLifecycleNormalizesActionAndPersistsActor() {
        UUID actor = UUID.randomUUID(), enrollment = UUID.randomUUID();
        service.training(actor, enrollment, "completed", "Assessment passed");
        verify(jdbc).update(contains("training_lifecycle_events"), any(UUID.class),
                eq(enrollment), eq("COMPLETED"), eq("Assessment passed"), eq(actor));
    }

    @Test
    void waitlistAssignsNextPositionForBatch() {
        UUID user = UUID.randomUUID(), batch = UUID.randomUUID();
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(batch))).thenReturn(3);

        service.waitlist(user, batch, "Participant");

        verify(jdbc).queryForObject(contains("max(position)"), eq(Integer.class), eq(batch));
        verify(jdbc).update(contains("insert into training_waitlist"), any(UUID.class),
                eq(batch), eq(user), eq("Participant"), eq(3));
    }

    @Test
    void progressNoteRecordsCoachAndEnrollment() {
        UUID coach = UUID.randomUUID(), enrollment = UUID.randomUUID();
        service.progress(coach, enrollment, "Improved footwork");
        verify(jdbc).update(contains("training_progress_notes"), any(UUID.class),
                eq(enrollment), eq(coach), eq("Improved footwork"));
    }

    @Test
    void certificateCreationIsIdempotentPerEnrollment() {
        UUID enrollment = UUID.randomUUID();
        service.certificate(enrollment);
        verify(jdbc).update(contains("on conflict(enrollment_id) do nothing"),
                any(UUID.class), eq(enrollment), argThat(value -> value.toString().startsWith("JNZ-CERT-")));
    }

    @Test
    void tournamentOfficialIsPersistedWithRole() {
        UUID tournament = UUID.randomUUID();
        service.official(tournament, "Ravi Kumar", "REFEREE");
        verify(jdbc).update(contains("insert into tournament_officials"), any(UUID.class),
                eq(tournament), eq("Ravi Kumar"), eq("REFEREE"));
    }

    @Test
    void resultSubmissionStoresReasonAndSubmittingActor() {
        UUID actor = UUID.randomUUID(), tournament = UUID.randomUUID(), fixture = UUID.randomUUID();
        service.result(actor, tournament, fixture, "2-1", "Final score");
        verify(jdbc).update(contains("tournament_result_history"), any(UUID.class),
                eq(tournament), eq(fixture), eq("2-1"), eq("Final score"), eq(actor));
    }

    @Test
    void resultApprovalRecordsApprover() {
        UUID actor = UUID.randomUUID(), result = UUID.randomUUID();
        service.approveResult(actor, result);
        verify(jdbc).update(contains("status='APPROVED'"), eq(actor), eq(result));
    }

    @Test
    void tournamentFinancialClosureUpsertsAmountsAndNotes() {
        UUID actor = UUID.randomUUID(), tournament = UUID.randomUUID();
        service.closeTournament(actor, tournament, 150000L, 45000L, "Season closure");
        verify(jdbc).update(contains("on conflict(tournament_id) do update"), any(UUID.class),
                eq(tournament), eq(150000L), eq(45000L), eq("Season closure"), eq(actor));
    }

    @Test
    void dataRequestNormalizesRequestType() {
        UUID user = UUID.randomUUID();
        service.dataRequest(user, "export", "Send a copy");
        verify(jdbc).update(contains("account_data_requests"), any(UUID.class),
                eq(user), eq("EXPORT"), eq("Send a copy"));
    }

    @Test
    void accountMergeRequestRecordsVerificationState() {
        UUID actor = UUID.randomUUID(), source = UUID.randomUUID(), target = UUID.randomUUID();
        service.mergeRequest(actor, source, target, true);
        verify(jdbc).update(contains("account_merge_requests"), any(UUID.class),
                eq(source), eq(target), eq(true), eq(actor));
    }

    @Test
    void reminderSchedulePersistsReferenceAndInstant() {
        UUID user = UUID.randomUUID(), reference = UUID.randomUUID();
        Instant scheduledAt = Instant.parse("2026-12-10T09:00:00Z");
        service.schedule(user, "BOOKING", "FACILITY", reference, scheduledAt);
        verify(jdbc).update(contains("reminder_schedule"), any(UUID.class),
                eq(user), eq("BOOKING"), eq("FACILITY"), eq(reference), eq(scheduledAt));
    }

    @Test
    void operationalReportsReturnAggregatedCounts() {
        List<Map<String, Object>> expected = List.of(Map.of("metric", "OPEN_SUPPORT", "value", 2L));
        when(jdbc.queryForList(anyString())).thenReturn(expected);

        assertEquals(expected, service.reports());
        verify(jdbc).queryForList(contains("PENDING_REMINDERS"));
    }
}
