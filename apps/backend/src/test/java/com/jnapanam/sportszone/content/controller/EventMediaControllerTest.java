package com.jnapanam.sportszone.content.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.jnapanam.sportszone.common.exception.BadRequestException;
import com.jnapanam.sportszone.common.exception.NotFoundException;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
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
    void uploadRejectsPngWithInvalidIhdrLengthEvenWhenMagicBytesMatch() {
        byte[] malformed = new byte[33];
        malformed[0]=(byte)137; malformed[1]=80; malformed[2]=78; malformed[3]=71;
        malformed[4]=13; malformed[5]=10; malformed[6]=26; malformed[7]=10;
        malformed[11]=1;
        putAscii(malformed, 12, "IHDR");
        var file = new MockMultipartFile("file", "bad.png", "image/png", malformed);
        assertThrows(BadRequestException.class, () -> controller.upload(file));
        verifyNoInteractions(jdbc);
    }

    @Test
    void uploadAcceptsPngBySignatureAndPersistsDetectedType() throws Exception {
        assertUpload(image("png"), "image/png");
    }

    @Test
    void uploadAcceptsJpegBySignature() throws Exception {
        assertUpload(image("jpg"), "image/jpeg");
    }

    @Test
    void uploadAcceptsWebpBySignature() throws Exception {
        assertUpload(webpHeader(), "image/webp");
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


    private static byte[] image(String format) throws Exception {
        var output = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB), format, output));
        return output.toByteArray();
    }

    private static byte[] webpHeader() {
        byte[] b = new byte[48];
        putAscii(b, 0, "RIFF"); put32le(b, 4, 40); putAscii(b, 8, "WEBP");
        putAscii(b, 12, "VP8X"); put32le(b, 16, 10);
        put24le(b, 24, 319); put24le(b, 27, 239);
        putAscii(b, 30, "VP8 "); put32le(b, 34, 10);
        b[41]=(byte)0x9d; b[42]=1; b[43]=0x2a;
        put16le(b, 44, 320); put16le(b, 46, 240);
        return b;
    }

    private static void putAscii(byte[] b, int offset, String value) {
        System.arraycopy(value.getBytes(java.nio.charset.StandardCharsets.US_ASCII), 0, b, offset, value.length());
    }
    private static void put32le(byte[] b, int offset, int value) {
        b[offset]=(byte)value; b[offset+1]=(byte)(value>>>8);
        b[offset+2]=(byte)(value>>>16); b[offset+3]=(byte)(value>>>24);
    }
    private static void put24le(byte[] b, int offset, int value) {
        b[offset]=(byte)value; b[offset+1]=(byte)(value>>>8); b[offset+2]=(byte)(value>>>16);
    }
    private static void put16le(byte[] b, int offset, int value) {
        b[offset]=(byte)value; b[offset+1]=(byte)(value>>>8);
    }

    private void assertUpload(byte[] bytes, String expectedType) throws Exception {
        var file = new MockMultipartFile("file", "upload.bin", "application/octet-stream", bytes);

        Map<String, String> result = controller.upload(file);

        assertNotNull(result.get("id"));
        assertTrue(result.get("url").startsWith("https://jnapanam.in/app/api/v1/public/content/media/images/"));
        verify(jdbc).update(contains("insert into event_media_images"), any(), eq(bytes), eq(expectedType), eq(bytes.length));
    }
}
