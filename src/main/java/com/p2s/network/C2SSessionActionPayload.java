package com.p2s.network;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

public final class C2SSessionActionPayload implements P2SPacket {
    static final int MAX_WIRE_PAYLOAD_CHARS = 32767;
    private static final String COMPRESSED_PREFIX = "@p2s-gzip@";

    private final String action;
    private final String payload;

    public C2SSessionActionPayload(String action, String payload) {
        this.action = action;
        this.payload = payload;
    }

    @Override
    public void write(P2SPacketBuf buf) {
        buf.writeUtf(PacketTextSafety.clampUtf(action, 32), 32);
        buf.writeUtf(encodePayload(payload), MAX_WIRE_PAYLOAD_CHARS);
    }

    public static C2SSessionActionPayload read(P2SPacketBuf buf) {
        return new C2SSessionActionPayload(buf.readUtf(32), decodePayload(buf.readUtf(MAX_WIRE_PAYLOAD_CHARS)));
    }

    private static String encodePayload(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        int maxBytes = MAX_WIRE_PAYLOAD_CHARS * 3;
        if (value.length() <= MAX_WIRE_PAYLOAD_CHARS && PacketTextSafety.utf8Length(value) <= maxBytes) {
            return value;
        }
        String compressed = compressToTaggedBase64(value);
        if (compressed != null && compressed.length() <= MAX_WIRE_PAYLOAD_CHARS) {
            return compressed;
        }
        return PacketTextSafety.clampUtf(value, MAX_WIRE_PAYLOAD_CHARS);
    }

    private static String decodePayload(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        if (!value.startsWith(COMPRESSED_PREFIX)) {
            return value;
        }
        try {
            byte[] compressed = Base64.getDecoder().decode(value.substring(COMPRESSED_PREFIX.length()));
            try (GZIPInputStream gzip = new GZIPInputStream(new ByteArrayInputStream(compressed))) {
                return new String(com.p2s.P2SBackport.readAllBytes(gzip), StandardCharsets.UTF_8);
            }
        } catch (Exception ignored) {
            return "";
        }
    }

    private static String compressToTaggedBase64(String value) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (GZIPOutputStream gzip = new GZIPOutputStream(bytes)) {
                gzip.write(value.getBytes(StandardCharsets.UTF_8));
            }
            return COMPRESSED_PREFIX + Base64.getEncoder().encodeToString(bytes.toByteArray());
        } catch (Exception ignored) {
            return null;
        }
    }

    public String action() {
        return action;
    }

    public String payload() {
        return payload;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof C2SSessionActionPayload)) return false;
        C2SSessionActionPayload other = (C2SSessionActionPayload) o;
        return java.util.Objects.equals(this.action, other.action) && java.util.Objects.equals(this.payload, other.payload);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(action, payload);
    }

    @Override
    public String toString() {
        return "C2SSessionActionPayload[action=" + this.action + ", payload=" + this.payload + "]";
    }
}
