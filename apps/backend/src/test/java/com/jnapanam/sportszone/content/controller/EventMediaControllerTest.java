package com.jnapanam.sportszone.content.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.jnapanam.sportszone.common.exception.BadRequestException;
import com.jnapanam.sportszone.common.exception.NotFoundException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

class EventMediaControllerTest {
    private JdbcTemplate jdbc;
    private EventMediaController controller;

    @BeforeEach
    void setUp() {
        jdbc = mock(JdbcTemplate.class);
        controller = new EventMediaController(jdbc);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setScheme("https");
        request.setServerName("jnapanam.in");
        request.setServerPort(443);
        request.setContextPath("/app");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void uploadIsRestrictedToAdministrators() throws Exception {
        PreAuthorize authorization = EventMediaController.class.getDeclaredMethod("upload",
                org.springframework.web.multipart.MultipartFile.class).getAnnotation(PreAuthorize.class);
        assertNotNull(authorization);
        assertEquals("hasAnyRole('SUPER_ADMIN','ADMIN')", authorization.value());
    }

    @Test
    void uploadRejectsEmptyFile() {
        var file = new MockMultipartFile("file", "empty.png", "image/png", new byte[0]);
        assertThrows(BadRequestException.class, () -> controller.upload(file));
        verifyNoInteractions(jdbc);
    }

    @Test
    void uploadRejectsFilesLargerThanTwoMegabytes() {
        var file = new MockMultipartFile("file", "large.png", "image/png", new byte[2 * 1024 * 1024 + 1]);
        assertThrows(BadRequestException.class, () -> controller.upload(file));
        verifyNoInteractions(jdbc);
    }

    @Test
    void uploadRejectsUnknownSignatureEvenWhenContentTypeClaimsPng() {
        var file = new MockMultipartFile("file", "fake.png", "image/png", new byte[] {1, 2, 3, 4});
        assertThrows(BadRequestException.class, () -> controller.upload(file));
        verifyNoInteractions(jdbc);
    }

    @Test
    void uploadAcceptsPngBySignatureAndPersistsDetectedType() throws Exception {
        assertUpload(new byte[] {(byte) 137, 80, 78, 71, 13, 10, 26, 10, 1}, "image/png");
    }

    @Test
    void uploadAcceptsJpegBySignature() throws Exception {
        assertUpload(new byte[] {(byte) 255, (byte) 216, (byte) 255, 1}, "image/jpeg");
    }

    @Test
    void uploadAcceptsWebpBySignature() throws Exception {
        assertUpload(new byte[] {82, 73, 70, 70, 1, 2, 3, 4, 87, 69, 66, 80}, "image/webp");
    }

    @Test
    void imageReturnsNotFoundWhenIdDoesNotExist() {
        var id = java.util.UUID.randomUUID();
        when(jdbc.query(anyString(), any(org.springframework.jdbc.core.RowMapper.class), eq(id)))
                .thenReturn(List.of());

        assertThrows(NotFoundException.class, () -> controller.image(id));
    }

    @Test
    void imageReturnsStoredBytesWithDetectedTypeAndSafeCacheHeaders() {
        var id = java.util.UUID.randomUUID();
        byte[] bytes = new byte[] {(byte) 137, 80, 78, 71, 13, 10, 26, 10, 1};
        when(jdbc.query(anyString(), any(org.springframework.jdbc.core.RowMapper.class), eq(id)))
                .thenReturn(List.of(Map.of("content", bytes, "type", "image/png")));

        var response = controller.image(id);

        assertArrayEquals(bytes, response.getBody());
        assertEquals(org.springframework.http.MediaType.IMAGE_PNG, response.getHeaders().getContentType());
        assertEquals("nosniff", response.getHeaders().getFirst("X-Content-Type-Options"));
        assertTrue(response.getHeaders().getCacheControl().contains("public"));
        assertTrue(response.getHeaders().getCacheControl().contains("604800"));
    }

    private void assertUpload(byte[] bytes, String expectedType) throws Exception {
        var file = new MockMultipartFile("file", "upload.bin", "application/octet-stream", bytes);

        Map<String, String> result = controller.upload(file);

        assertNotNull(result.get("id"));
        assertTrue(result.get("url").startsWith("https://jnapanam.in/app/api/v1/public/content/media/images/"));
        verify(jdbc).update(contains("insert into event_media_images"), any(), eq(bytes), eq(expectedType), eq(bytes.length));
    }
}
