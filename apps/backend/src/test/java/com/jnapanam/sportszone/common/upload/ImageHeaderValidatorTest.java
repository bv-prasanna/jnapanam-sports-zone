package com.jnapanam.sportszone.common.upload;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class ImageHeaderValidatorTest {
    @Test void acceptsValidJpegAndPngHeaders() throws Exception {
        assertTrue(ImageHeaderValidator.isSafeImage(image("jpg"), "image/jpeg"));
        assertTrue(ImageHeaderValidator.isSafeImage(image("png"), "image/png"));
    }

    @Test void rejectsMalformedAndUnsupportedImages() {
        assertFalse(ImageHeaderValidator.isSafeImage(new byte[]{1, 2, 3}, "image/png"));
        assertFalse(ImageHeaderValidator.isSafeImage(new byte[32], "image/gif"));
        assertFalse(ImageHeaderValidator.isSafeImage(null, "image/jpeg"));
    }

    @Test void rejectsPngWithExcessivePixelDimensionsBeforeDecode() {
        byte[] png = new byte[33];
        byte[] signature = {(byte) 137, 80, 78, 71, 13, 10, 26, 10};
        System.arraycopy(signature, 0, png, 0, signature.length);
        System.arraycopy("IHDR".getBytes(java.nio.charset.StandardCharsets.US_ASCII), 0, png, 12, 4);
        put32be(png, 8, 13);
        put32be(png, 16, 100_000);
        put32be(png, 20, 100_000);
        assertFalse(ImageHeaderValidator.isSafeImage(png, "image/png"));
    }

    @Test void rejectsAnimatedAndOversizedWebpHeaders() {
        assertFalse(ImageHeaderValidator.isSafeImage(webp(100, 100, true), "image/webp"));
        assertFalse(ImageHeaderValidator.isSafeImage(webp(5000, 5000, false), "image/webp"));
        assertTrue(ImageHeaderValidator.isSafeImage(webp(320, 240, false), "image/webp"));
        byte[] mismatchedFrame = webp(100, 100, false);
        put16le(mismatchedFrame, 44, 200);
        assertFalse(ImageHeaderValidator.isSafeImage(mismatchedFrame, "image/webp"));
    }

    private static byte[] image(String format) throws Exception {
        var output = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(new BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB), format, output));
        return output.toByteArray();
    }

    private static byte[] webp(int width, int height, boolean animated) {
        byte[] b = new byte[48];
        putAscii(b, 0, "RIFF"); put32le(b, 4, 40); putAscii(b, 8, "WEBP");
        putAscii(b, 12, "VP8X"); put32le(b, 16, 10);
        b[20] = (byte) (animated ? 0x02 : 0);
        put24le(b, 24, width - 1); put24le(b, 27, height - 1);
        putAscii(b, 30, "VP8 "); put32le(b, 34, 10);
        b[41]=(byte)0x9d; b[42]=1; b[43]=0x2a;
        put16le(b, 44, Math.min(width, 4096)); put16le(b, 46, Math.min(height, 4096));
        return b;
    }
    private static void putAscii(byte[] b, int offset, String s) {
        System.arraycopy(s.getBytes(java.nio.charset.StandardCharsets.US_ASCII), 0, b, offset, s.length());
    }
    private static void put32be(byte[] b, int offset, int value) {
        b[offset]=(byte)(value>>>24); b[offset+1]=(byte)(value>>>16);
        b[offset+2]=(byte)(value>>>8); b[offset+3]=(byte)value;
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
}
