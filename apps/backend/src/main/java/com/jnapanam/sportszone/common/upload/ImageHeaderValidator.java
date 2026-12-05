package com.jnapanam.sportszone.common.upload;

/**
 * Bounded header-level image validation performed before storing user-supplied
 * raster images. It rejects malformed containers, oversized pixel dimensions
 * and animated WebP payloads that can amplify decoder resource use.
 */
public final class ImageHeaderValidator {
    public static final int MAX_DIMENSION = 4096;
    public static final long MAX_PIXELS = 16_777_216L;

    private ImageHeaderValidator() {}

    public static boolean isSafeImage(byte[] bytes, String mediaType) {
        if (bytes == null || bytes.length < 12) return false;
        Dimensions dimensions = switch (mediaType) {
            case "image/jpeg" -> jpeg(bytes);
            case "image/png" -> png(bytes);
            case "image/webp" -> webp(bytes);
            default -> null;
        };
        return dimensions != null && dimensions.safe();
    }

    private static Dimensions png(byte[] b) {
        byte[] signature = {(byte) 137, 80, 78, 71, 13, 10, 26, 10};
        if (b.length < 33 || u32be(b, 8) != 13) return null;
        for (int i = 0; i < signature.length; i++) if (b[i] != signature[i]) return null;
        if (ascii(b, 12, "IHDR") == false) return null;
        return new Dimensions(u32be(b, 16), u32be(b, 20));
    }

    private static Dimensions jpeg(byte[] b) {
        if (u8(b, 0) != 0xff || u8(b, 1) != 0xd8) return null;
        int offset = 2;
        while (offset < b.length) {
            if (u8(b, offset) != 0xff) { offset++; continue; }
            while (offset < b.length && u8(b, offset) == 0xff) offset++;
            if (offset >= b.length) return null;
            int marker = u8(b, offset++);
            if (marker == 0xd8 || marker == 0x01 || (marker >= 0xd0 && marker <= 0xd7)) continue;
            if (marker == 0xd9 || marker == 0xda || offset + 2 > b.length) return null;
            int segmentLength = u16be(b, offset);
            if (segmentLength < 2 || offset + segmentLength > b.length) return null;
            if (isStartOfFrame(marker)) {
                if (segmentLength < 7) return null;
                return new Dimensions(u16be(b, offset + 5), u16be(b, offset + 3));
            }
            offset += segmentLength;
        }
        return null;
    }

    private static Dimensions webp(byte[] b) {
        if (!ascii(b, 0, "RIFF") || !ascii(b, 8, "WEBP") || u32le(b, 4) + 8L != b.length) return null;
        int offset = 12;
        Dimensions canvas = null;
        Dimensions frame = null;
        while (offset + 8 <= b.length) {
            String chunk = new String(b, offset, 4, java.nio.charset.StandardCharsets.US_ASCII);
            long size = u32le(b, offset + 4);
            long dataStart = offset + 8L;
            long dataEnd = dataStart + size;
            if (dataEnd > b.length || size > Integer.MAX_VALUE) return null;
            int data = (int) dataStart;
            if ("ANIM".equals(chunk) || "ANMF".equals(chunk)) return null;
            if ("VP8X".equals(chunk)) {
                if (size < 10 || (u8(b, data) & 0x02) != 0) return null;
                canvas = new Dimensions(1L + u24le(b, data + 4), 1L + u24le(b, data + 7));
            } else if ("VP8 ".equals(chunk)) {
                if (size < 10 || u8(b, data + 3) != 0x9d || u8(b, data + 4) != 0x01
                        || u8(b, data + 5) != 0x2a) return null;
                frame = new Dimensions(u16le(b, data + 6) & 0x3fff, u16le(b, data + 8) & 0x3fff);
            } else if ("VP8L".equals(chunk)) {
                if (size < 5 || u8(b, data) != 0x2f) return null;
                long width = 1L + (u8(b, data + 1) & 0x3f) + ((u8(b, data + 2) & 0x3f) << 6);
                long height = 1L + ((u8(b, data + 2) >>> 6) & 0x03)
                        + (u8(b, data + 3) << 2) + ((u8(b, data + 4) & 0x0f) << 10);
                frame = new Dimensions(width, height);
            }
            long next = dataEnd + (size & 1);
            if (next > b.length) return null;
            offset = (int) next;
        }
        if (offset != b.length) return null;
        if (canvas != null) {
            if (frame == null || !frame.safe() || frame.width() > canvas.width() || frame.height() > canvas.height()) return null;
            return canvas;
        }
        return frame;
    }

    private static boolean isStartOfFrame(int marker) {
        return marker == 0xc0 || marker == 0xc1 || marker == 0xc2 || marker == 0xc3
                || marker == 0xc5 || marker == 0xc6 || marker == 0xc7
                || marker == 0xc9 || marker == 0xca || marker == 0xcb
                || marker == 0xcd || marker == 0xce || marker == 0xcf;
    }

    private static boolean ascii(byte[] b, int offset, String value) {
        if (offset < 0 || offset + value.length() > b.length) return false;
        for (int i = 0; i < value.length(); i++) if (u8(b, offset + i) != value.charAt(i)) return false;
        return true;
    }
    private static int u8(byte[] b, int i) { return b[i] & 0xff; }
    private static int u16be(byte[] b, int i) { return (u8(b, i) << 8) | u8(b, i + 1); }
    private static int u16le(byte[] b, int i) { return u8(b, i) | (u8(b, i + 1) << 8); }
    private static long u24le(byte[] b, int i) { return u8(b, i) | ((long) u8(b, i + 1) << 8) | ((long) u8(b, i + 2) << 16); }
    private static long u32be(byte[] b, int i) {
        return ((long) u8(b, i) << 24) | ((long) u8(b, i + 1) << 16)
                | ((long) u8(b, i + 2) << 8) | u8(b, i + 3);
    }
    private static long u32le(byte[] b, int i) {
        return u8(b, i) | ((long) u8(b, i + 1) << 8)
                | ((long) u8(b, i + 2) << 16) | ((long) u8(b, i + 3) << 24);
    }

    private record Dimensions(long width, long height) {
        boolean safe() {
            return width > 0 && height > 0 && width <= MAX_DIMENSION && height <= MAX_DIMENSION
                    && width * height <= MAX_PIXELS;
        }
    }
}
