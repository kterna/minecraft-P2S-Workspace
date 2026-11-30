package com.p2s.network;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * UTF-8 and UTF-16 bounded string helpers for Minecraft custom payload encoding.
 * Prevents EncoderException when strings contain multi-byte UTF-8 characters,
 * surrogate pairs, or exceed per-packet transfer budgets.
 */
public final class PacketTextSafety {
    private PacketTextSafety() {
    }

    /** Exact UTF-8 encoded byte length of {@code text}. */
    public static int utf8Length(CharSequence text) {
        if (text == null || text.length() == 0) {
            return 0;
        }
        int bytes = 0;
        int len = text.length();
        for (int i = 0; i < len; i++) {
            char c = text.charAt(i);
            if (c < 0x80) {
                bytes += 1;
            } else if (c < 0x800) {
                bytes += 2;
            } else if (Character.isHighSurrogate(c) && i + 1 < len && Character.isLowSurrogate(text.charAt(i + 1))) {
                bytes += 4;
                i++;
            } else {
                bytes += 3;
            }
        }
        return bytes;
    }

    /**
     * Clamps {@code value} so both {@code result.length() <= maxChars} and
     * {@code utf8Length(result) <= maxChars * 3}, never splitting a surrogate pair.
     */
    public static String clampUtf(String value, int maxChars) {
        if (value == null || value.isEmpty() || maxChars <= 0) {
            return "";
        }
        int maxBytes = maxChars > Integer.MAX_VALUE / 3 ? Integer.MAX_VALUE : maxChars * 3;
        if (value.length() <= maxChars && utf8Length(value) <= maxBytes) {
            return value;
        }
        return prefixWithin(value, 0, maxChars, maxBytes);
    }

    /**
     * Splits {@code text} into chunks where each chunk has {@code chunk.length() <= maxCharsPerChunk}
     * and {@code utf8Length(chunk) <= maxBytesPerChunk}, preserving surrogate pairs.
     */
    public static List<String> splitUtfChunks(String text, int maxCharsPerChunk, int maxBytesPerChunk) {
        List<String> chunks = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return chunks;
        }
        int charLimit = Math.max(1, maxCharsPerChunk);
        int byteLimit = Math.max(4, maxBytesPerChunk);
        int index = 0;
        int len = text.length();
        while (index < len) {
            String next = prefixWithin(text, index, charLimit, byteLimit);
            if (next.isEmpty()) {
                // Degenerate single character fallback: emit at least one char/pair to guarantee forward progress.
                int step = Character.isHighSurrogate(text.charAt(index)) && index + 1 < len
                        && Character.isLowSurrogate(text.charAt(index + 1)) ? 2 : 1;
                next = text.substring(index, index + step);
            }
            chunks.add(next);
            index += next.length();
        }
        return chunks;
    }

    /** Exact UTF-8 bytes encoded in Java standard library (test cross-check / fallback). */
    public static int exactBytes(String value) {
        return value == null ? 0 : value.getBytes(StandardCharsets.UTF_8).length;
    }

    private static String prefixWithin(String value, int start, int maxChars, int maxBytes) {
        int len = value.length();
        int charsUsed = 0;
        int bytesUsed = 0;
        int i = start;
        while (i < len) {
            char c = value.charAt(i);
            int charStep = 1;
            int byteStep;
            if (c < 0x80) {
                byteStep = 1;
            } else if (c < 0x800) {
                byteStep = 2;
            } else if (Character.isHighSurrogate(c) && i + 1 < len && Character.isLowSurrogate(value.charAt(i + 1))) {
                charStep = 2;
                byteStep = 4;
            } else {
                byteStep = 3;
            }
            if (charsUsed + charStep > maxChars || bytesUsed + byteStep > maxBytes) {
                break;
            }
            charsUsed += charStep;
            bytesUsed += byteStep;
            i += charStep;
        }
        return value.substring(start, i);
    }
}
