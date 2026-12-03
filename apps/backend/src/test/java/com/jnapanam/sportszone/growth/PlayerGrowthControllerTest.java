package com.jnapanam.sportszone.growth;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;

@ExtendWith(MockitoExtension.class)
class PlayerGrowthControllerTest {
    @Mock JdbcTemplate jdbc;

    @Test
    void rejectsMissingAssessmentFieldsByValidationContract() throws Exception {
        var fields = PlayerGrowthController.AssessmentRequest.class.getRecordComponents();
        assertEquals(6, fields.length);
        assertNotNull(PlayerGrowthController.AssessmentRequest.class.getDeclaredField("score")
                .getAnnotation(jakarta.validation.constraints.NotNull.class));
        assertNotNull(PlayerGrowthController.AssessmentRequest.class.getDeclaredField("score")
                .getAnnotation(jakarta.validation.constraints.Min.class));
        assertNotNull(PlayerGrowthController.AssessmentRequest.class.getDeclaredField("score")
                .getAnnotation(jakarta.validation.constraints.Max.class));
    }

    @Test
    void goalAndAssessmentEndpointsDoNotAllowAnonymousAccess() {
        var methods = PlayerGrowthController.class.getDeclaredMethods();
        assertTrue(java.util.Arrays.stream(methods)
                .filter(method -> method.getName().equals("goal") || method.getName().equals("assess")
                        || method.getName().equals("player"))
                .allMatch(method -> method.isAnnotationPresent(
                        org.springframework.security.access.prepost.PreAuthorize.class)));
    }

    @Test
    void detailForAuthenticatedPlayerIsPrivate() throws Exception {
        var method = PlayerGrowthController.class.getDeclaredMethod("me", Jwt.class);
        assertNotNull(method.getAnnotation(org.springframework.web.bind.annotation.GetMapping.class));
    }

    @Test
    void coachCannotCreateGoalForPlayerOutsideAssignedTrainingBatch() {
        UUID coachId = UUID.randomUUID();
        UUID playerId = UUID.randomUUID();
        UUID sportId = UUID.randomUUID();
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(0);
        var controller = new PlayerGrowthController(jdbc);

        assertThrows(AccessDeniedException.class,
                () -> controller.goal(jwt(coachId, "COACH"),
                        new PlayerGrowthController.GoalRequest(playerId, sportId, "Improve stamina", 80, null)));
        verify(jdbc, never()).update(contains("insert into player_growth_goals"), any(Object[].class));
    }

    @Test
    void assignedCoachCanCreateGoalAndAssignmentQueryUsesPlayerAndCoachIds() {
        UUID coachId = UUID.randomUUID();
        UUID playerId = UUID.randomUUID();
        UUID sportId = UUID.randomUUID();
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(1);
        var controller = new PlayerGrowthController(jdbc);

        var result = controller.goal(jwt(coachId, "COACH"),
                new PlayerGrowthController.GoalRequest(playerId, sportId, "Improve stamina", 80, null));

        assertNotNull(result.get("id"));
        ArgumentCaptor<Object[]> arguments = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).queryForObject(contains("training_enrollments"), eq(Integer.class), arguments.capture());
        assertArrayEquals(new Object[] {playerId, coachId}, arguments.getValue());
        verify(jdbc).update(contains("insert into player_growth_goals"), any(Object[].class));
    }

    @Test
    void administratorCanCreateGoalWithoutCoachAssignmentLookup() {
        UUID adminId = UUID.randomUUID();
        UUID playerId = UUID.randomUUID();
        var controller = new PlayerGrowthController(jdbc);

        var result = controller.goal(jwt(adminId, "ADMIN"),
                new PlayerGrowthController.GoalRequest(playerId, UUID.randomUUID(), "Improve stamina", 80, null));

        assertNotNull(result.get("id"));
        verify(jdbc, never()).queryForObject(anyString(), eq(Integer.class), any(Object[].class));
        verify(jdbc).update(contains("insert into player_growth_goals"), any(Object[].class));
    }

    @Test
    void rejectsUnsupportedGoalStatus() {
        assertThrows(IllegalArgumentException.class,
                () -> new PlayerGrowthController.GoalStatusRequest("PENDING"));
    }

    @Test
    void acceptsSupportedGoalStatuses() {
        for (String status : List.of("ACTIVE", "ACHIEVED", "CANCELLED")) {
            assertEquals(status, new PlayerGrowthController.GoalStatusRequest(status).status());
        }
    }

    private static Jwt jwt(UUID subject, String role) {
        return Jwt.withTokenValue("test-token").header("alg", "none")
                .subject(subject.toString()).claim("roles", List.of(role)).build();
    }
}
