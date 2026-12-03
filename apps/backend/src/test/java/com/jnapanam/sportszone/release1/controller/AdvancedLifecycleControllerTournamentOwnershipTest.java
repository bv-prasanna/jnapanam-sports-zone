package com.jnapanam.sportszone.release1.controller;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

import com.jnapanam.sportszone.admin.service.OperatorAssignmentService;
import com.jnapanam.sportszone.common.exception.NotFoundException;
import com.jnapanam.sportszone.release1.service.AdvancedLifecycleService;
import com.jnapanam.sportszone.tournament.service.TournamentService;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;

class AdvancedLifecycleControllerTournamentOwnershipTest {
    private final AdvancedLifecycleService service = mock(AdvancedLifecycleService.class);
    private final OperatorAssignmentService assignments = mock(OperatorAssignmentService.class);
    private final TournamentService tournaments = mock(TournamentService.class);
    private final AdvancedLifecycleController controller =
            new AdvancedLifecycleController(service, assignments, tournaments);

    @Test
    void organizerCannotAddOfficialToTournamentTheyDoNotManage() {
        UUID organizerId = UUID.randomUUID();
        UUID tournamentId = UUID.randomUUID();
        Authentication authentication = mock(Authentication.class);
        when(authentication.getName()).thenReturn(organizerId.toString());
        when(assignments.isAdministratorActor(organizerId)).thenReturn(false);
        when(tournaments.managedBy(organizerId)).thenReturn(List.of());

        assertThrows(NotFoundException.class,
                () -> controller.official(authentication, tournamentId,
                        Map.of("name", "Match official", "role", "REFEREE")));
        verify(service, never()).official(any(), any(), any());
    }

    @Test
    void organizerCannotSubmitResultForTournamentTheyDoNotManage() {
        UUID organizerId = UUID.randomUUID();
        UUID tournamentId = UUID.randomUUID();
        Authentication authentication = mock(Authentication.class);
        when(authentication.getName()).thenReturn(organizerId.toString());
        when(assignments.isAdministratorActor(organizerId)).thenReturn(false);
        when(tournaments.managedBy(organizerId)).thenReturn(List.of());

        assertThrows(NotFoundException.class,
                () -> controller.result(authentication, tournamentId,
                        Map.of("result", "HOME_WIN", "reason", "Final score")));
        verify(service, never()).result(any(), any(), any(), any(), any());
    }

    @Test
    void administratorCanAddOfficialWithoutOrganizerOwnershipLookup() {
        UUID adminId = UUID.randomUUID();
        Authentication authentication = mock(Authentication.class);
        when(authentication.getName()).thenReturn(adminId.toString());
        when(assignments.isAdministratorActor(adminId)).thenReturn(true);
        when(service.official(any(), any(), any())).thenReturn(Map.of("id", UUID.randomUUID()));

        controller.official(authentication, UUID.randomUUID(),
                Map.of("name", "Match official", "role", "REFEREE"));

        verify(tournaments, never()).managedBy(any());
    }
}
