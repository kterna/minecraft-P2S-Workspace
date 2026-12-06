package com.p2s.structure;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * Minimal, version-independent reader for Minecraft's NBT format (gzip or uncompressed). Tags map to
 * plain Java values: compound → {@code Map<String,Object>}, list → {@code List<Object>}, byte/short/int/long/
 * float/double → boxed numbers, string → String, byte/int/long arrays → {@code byte[]}/{@code int[]}/{@code long[]}.
 */
public final class NbtReader {
    /** Upper bound for any array or list length, so a corrupt or hostile file cannot exhaust memory. */
    static final int MAX_ELEMENTS = 64 * 1024 * 1024;
    private static final int MAX_DEPTH = 512;

    private NbtReader() {
    }

    /** Root compound; the root tag's own name is dropped. */
    public static Map<String, Object> read(InputStream raw) throws IOException {
        BufferedInputStream buffered = new BufferedInputStream(raw);
        buffered.mark(2);
        int b0 = buffered.read();
        int b1 = buffered.read();
        buffered.reset();
        InputStream in = b0 == 0x1f && b1 == 0x8b ? new GZIPInputStream(buffered, 65536) : buffered;
        DataInputStream data = new DataInputStream(in);
        int type = data.readUnsignedByte();
        if (type != 10) {
            throw new IOException("Not an NBT file: root tag type " + type + " (expected a compound)");
        }
        data.readUTF();
        @SuppressWarnings("unchecked")
        Map<String, Object> root = (Map<String, Object>) readPayload(data, 10, 0);
        return root;
    }

    private static Object readPayload(DataInputStream in, int type, int depth) throws IOException {
        if (depth > MAX_DEPTH) {
            throw new IOException("NBT nesting too deep");
        }
        switch (type) {
            case 1:
                return in.readByte();
            case 2:
                return in.readShort();
            case 3:
                return in.readInt();
            case 4:
                return in.readLong();
            case 5:
                return in.readFloat();
            case 6:
                return in.readDouble();
            case 7: {
                byte[] out = new byte[length(in)];
                in.readFully(out);
                return out;
            }
            case 8:
                return in.readUTF();
            case 9: {
                int elementType = in.readUnsignedByte();
                int n = length(in);
                List<Object> list = new ArrayList<>(Math.min(n, 4096));
                for (int i = 0; i < n; i++) {
                    list.add(readPayload(in, elementType, depth + 1));
                }
                return list;
            }
            case 10: {
                Map<String, Object> map = new LinkedHashMap<>();
                while (true) {
                    int childType = in.readUnsignedByte();
                    if (childType == 0) {
                        return map;
                    }
                    String name = in.readUTF();
                    map.put(name, readPayload(in, childType, depth + 1));
                }
            }
            case 11: {
                int[] out = new int[length(in)];
                for (int i = 0; i < out.length; i++) {
                    out[i] = in.readInt();
                }
                return out;
            }
            case 12: {
                long[] out = new long[length(in)];
                for (int i = 0; i < out.length; i++) {
                    out[i] = in.readLong();
                }
                return out;
            }
            case 0:
                return null;
            default:
                throw new IOException("Unknown NBT tag type " + type);
        }
    }

    private static int length(DataInputStream in) throws IOException {
        int n = in.readInt();
        if (n < 0 || n > MAX_ELEMENTS) {
            throw new IOException("NBT array/list length out of range: " + n);
        }
        return n;
    }
}
