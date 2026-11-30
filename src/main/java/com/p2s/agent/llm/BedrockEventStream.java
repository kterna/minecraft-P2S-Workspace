package com.p2s.agent.llm;

import com.google.gson.JsonObject;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.CRC32;

/** Amazon event stream frames: length, headers length, prelude CRC32, headers, payload, CRC32. */
final class BedrockEventStream {
    private static final int MAX_FRAME = 16 * 1024 * 1024;

    static final class Event {
        private final String type;
        private final JsonObject payload;
        private final boolean error;

        public Event(String type, JsonObject payload, boolean error) {
            this.type = type;
            this.payload = payload;
            this.error = error;
        }

        public String type() {
            return type;
        }

        public JsonObject payload() {
            return payload;
        }

        public boolean error() {
            return error;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Event)) return false;
            Event other = (Event) o;
            return java.util.Objects.equals(this.type, other.type) && java.util.Objects.equals(this.payload, other.payload) && this.error == other.error;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(type, payload, error);
        }

        @Override
        public String toString() {
            return "Event[type=" + this.type + ", payload=" + this.payload + ", error=" + this.error + "]";
        }
    }

    static Event read(InputStream stream) throws IOException {
        DataInputStream input = new DataInputStream(stream);
        byte[] prelude = readUpTo(input, 12);
        if (prelude.length == 0) return null;
        if (prelude.length != 12) throw new EOFException("Truncated AWS event prelude");
        ByteBuffer lengths = ByteBuffer.wrap(prelude);
        int length = lengths.getInt();
        int headerBytes = lengths.getInt();
        CRC32 crc = new CRC32();
        crc.update(prelude, 0, 8);
        if (lengths.getInt() != (int) crc.getValue() || length < 16 || length > MAX_FRAME
                || headerBytes < 0 || headerBytes > Math.min(length - 16, 128 * 1024)) {
            throw new IOException("Invalid AWS event prelude");
        }
        byte[] content = readUpTo(input, length - 16);
        if (content.length != length - 16) throw new EOFException("Truncated AWS event");
        crc.update(prelude, 8, 4);
        crc.update(content);
        if (input.readInt() != (int) crc.getValue()) throw new IOException("AWS event checksum mismatch");

        ByteBuffer headers = ByteBuffer.wrap(content, 0, headerBytes);
        Map<String, String> fields = new HashMap<>();
        while (headers.hasRemaining()) {
            String name = string(headers, Byte.toUnsignedInt(headers.get()));
            int type = Byte.toUnsignedInt(headers.get());
            if (type == 7) {
                fields.put(name, string(headers, Short.toUnsignedInt(headers.getShort())));
            } else {
                int bytes;
                switch (type) {
                    case 0:
                    case 1:
                        bytes = 0;
                        break;
                    case 2:
                        bytes = 1;
                        break;
                    case 3:
                        bytes = 2;
                        break;
                    case 4:
                        bytes = 4;
                        break;
                    case 5:
                    case 8:
                        bytes = 8;
                        break;
                    case 6:
                        bytes = Short.toUnsignedInt(headers.getShort());
                        break;
                    case 9:
                        bytes = 16;
                        break;
                    default:
                        throw new IOException("Unknown AWS event header type " + type);
                }
                if (bytes > headers.remaining()) throw new IOException("Truncated AWS event header");
                headers.position(headers.position() + bytes);
            }
        }
        String type = fields.getOrDefault(":event-type", fields.getOrDefault(":exception-type", fields.getOrDefault(":error-code", "")));
        boolean error = !"event".equals(fields.get(":message-type")) || type.endsWith("Exception");
        String text = new String(content, headerBytes, content.length - headerBytes, StandardCharsets.UTF_8);
        JsonObject payload = Json.parseObject(text);
        if (payload == null) throw new IOException("Invalid AWS event JSON: " + type);
        return new Event(type, payload, error);
    }

    private static String string(ByteBuffer buffer, int length) throws IOException {
        if (length > buffer.remaining()) throw new IOException("Truncated AWS event header");
        byte[] bytes = new byte[length];
        buffer.get(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static byte[] readUpTo(InputStream input, int max) throws IOException {
        byte[] buf = new byte[max];
        int offset = 0;
        while (offset < max) {
            int n = input.read(buf, offset, max - offset);
            if (n < 0) {
                return offset == 0 ? new byte[0] : java.util.Arrays.copyOf(buf, offset);
            }
            offset += n;
        }
        return buf;
    }
}
