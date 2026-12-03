package com.jnapanam.sportszone.admin.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.jnapanam.sportszone.common.exception.BadRequestException;
import com.jnapanam.sportszone.common.exception.ConflictException;
import com.jnapanam.sportszone.common.exception.NotFoundException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.jwt.Jwt;

class AdminVerificationControllerTest {
    private JdbcTemplate jdbc;
    private AdminVerificationController controller;

    @BeforeEach
    void setUp() {
        jdbc = mock(JdbcTemplate.class);
        controller = new AdminVerificationController(jdbc);
    }

    @Test
    void verificationEndpointsAreAdministratorOnly() {
        PreAuthorize authorization = AdminVerificationController.class.getAnnotation(PreAuthorize.class);
        assertNotNull(authorization);
        assertEquals("hasAnyRole('ADMIN','SUPER_ADMIN')", authorization.value());
    }

    @Test
    void summaryReturnsZeroWhenNoPendingDocumentsExist() {
        when(jdbc.queryForObject(anyString(), eq(Long.class))).thenReturn(null);

        assertEquals(0L, controller.summary().get("pendingDocuments"));
    }

    @Test
    void summaryReturnsPendingDocumentCount() {
        when(jdbc.queryForObject(anyString(), eq(Long.class))).thenReturn(7L);

        assertEquals(7L, controller.summary().get("pendingDocuments"));
    }

    @Test
    void documentsRejectsUnsupportedStatusBeforeQuery() {
        assertThrows(BadRequestException.class, () -> controller.documents("ARCHIVED"));
        verifyNoInteractions(jdbc);
    }

    @Test
    void documentFileReturnsNotFoundWhenMissing() {
        UUID id = UUID.randomUUID();
        when(jdbc.queryForList(anyString(), eq(id))).thenReturn(List.of());

        assertThrows(NotFoundException.class, () -> controller.file(id));
    }

    @Test
    void documentFileRejectsUnsupportedMimeType() {
        UUID id = UUID.randomUUID();
        when(jdbc.queryForList(anyString(), eq(id))).thenReturn(List.of(Map.of(
                "content_type", "text/html", "document_bytes", new byte[] {1, 2, 3})));

        assertThrows(BadRequestException.class, () -> controller.file(id));
    }

    @Test
    void documentFileDisablesCachingAndPreventsMimeSniffing() {
        UUID id = UUID.randomUUID();
        byte[] bytes = new byte[] {1, 2, 3};
        when(jdbc.queryForList(anyString(), eq(id))).thenReturn(List.of(Map.of(
                "content_type", "application/pdf", "document_bytes", bytes)));

        var response = controller.file(id);

        assertEquals(MediaType.APPLICATION_PDF, response.getHeaders().getContentType());
        assertEquals("no-store", response.getHeaders().getFirst(HttpHeaders.CACHE_CONTROL));
        assertEquals("nosniff", response.getHeaders().getFirst("X-Content-Type-Options"));
        assertArrayEquals(bytes, response.getBody());
    }

    @Test
    void decisionRejectsMissingOrUnsupportedRequest() {
        UUID id = UUID.randomUUID();
        Jwt reviewer = reviewer(UUID.randomUUID());

        assertThrows(BadRequestException.class, () -> controller.decide(id, null, reviewer));
        assertThrows(BadRequestException.class,
                () -> controller.decide(id, new AdminVerificationController.Decision("PENDING", null), reviewer));
        verifyNoInteractions(jdbc);
    }

    @Test
    void rejectionRequiresReasonAndReasonIsBounded() {
        UUID id = UUID.randomUUID();
        Jwt reviewer = reviewer(UUID.randomUUID());

        assertThrows(BadRequestException.class,
                () -> controller.decide(id, new AdminVerificationController.Decision("REJECTED", "  "), reviewer));
        assertThrows(BadRequestException.class,
                () -> controller.decide(id, new AdminVerificationController.Decision("APPROVED", "x".repeat(1001)), reviewer));
        verifyNoInteractions(jdbc);
    }

    @Test
    void decisionRequiresAuthenticatedReviewer() {
        UUID id = UUID.randomUUID();
        var request = new AdminVerificationController.Decision("APPROVED", null);

        assertThrows(AccessDeniedException.class, () -> controller.decide(id, request, null));
        assertThrows(AccessDeniedException.class, () -> controller.decide(id, request, reviewerWithoutSubject()));
        verifyNoInteractions(jdbc);
    }

    @Test
    void decisionConflictsWhenDocumentIsNoLongerPending() {
        UUID id = UUID.randomUUID();
        when(jdbc.update(anyString(), any(), any(), any(), any())).thenReturn(0);

        assertThrows(ConflictException.class,
                () -> controller.decide(id, new AdminVerificationController.Decision("APPROVED", null),
                        reviewer(UUID.randomUUID())));
    }

    @Test
    void decisionTrimsNoteAndReturnsPersistedStatus() {
        UUID id = UUID.randomUUID();
        UUID reviewerId = UUID.randomUUID();
        when(jdbc.update(anyString(), any(), any(), any(), any())).thenReturn(1);

        assertEquals(Map.of("status", "REJECTED"),
                controller.decide(id, new AdminVerificationController.Decision("REJECTED", "  blurry image  "),
                        reviewer(reviewerId)));
        verify(jdbc).update(contains("status='PENDING'"), eq("REJECTED"), any(), eq("blurry image"), eq(id));
    }

    private static Jwt reviewer(UUID id) {
        return Jwt.withTokenValue("test-token").header("alg", "none").subject(id.toString()).build();
    }

    private static Jwt reviewerWithoutSubject() {
        return Jwt.withTokenValue("test-token").header("alg", "none").claim("iss", "jnapanam-test").build();
    }
}
