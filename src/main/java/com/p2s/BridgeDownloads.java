package com.p2s;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reassembles server-to-client tool bridge responses larger than one safe custom payload packet.
 * Mirrors {@link BridgeUploads}: the server sends chunk envelopes and finishes with
 * {@code {"__p2s_download": id}} on the real {@code requestId}.
 */
public final class BridgeDownloads {
    public static final String CHUNK_KEY = "__p2s_download_chunk";
    public static final String REFERENCE_KEY = "__p2s_download";
    public static final int CHUNK_RAW_CHARS = 6_000;
    public static final int CHUNK_RAW_BYTES = 12_000;
    public static final int MAX_TOTAL_CHARS = 4_194_304;
    public static final int MAX_CHUNKS = 1024;
    private static final int MAX_PENDING_DOWNLOADS = 16;
    private static final long EXPIRY_MS = 60_000L;
    private static final Map<String, Download> DOWNLOADS = new ConcurrentHashMap<>();

    private BridgeDownloads() {
    }

    private static final class Download {
        final String[] parts;
        final long createdAt = System.currentTimeMillis();
        int received;
        int chars;

        Download(int total) {
            this.parts = new String[total];
        }
    }

    public static JsonObject buildChunkEnvelope(String downloadId, int index, int total, String data) {
        JsonObject obj = new JsonObject();
        obj.addProperty(CHUNK_KEY, true);
        obj.addProperty("download_id", downloadId == null ? "" : downloadId);
        obj.addProperty("index", index);
        obj.addProperty("total", total);
        obj.addProperty("data", data == null ? "" : data);
        return obj;
    }

    public static JsonObject buildReference(String downloadId) {
        JsonObject obj = new JsonObject();
        obj.addProperty(REFERENCE_KEY, downloadId == null ? "" : downloadId);
        return obj;
    }

    public static boolean isChunk(String responseJson) {
        if (responseJson == null || !responseJson.contains(CHUNK_KEY)) {
            return false;
        }
        try {
            JsonElement parsed = P2SJson.parse(responseJson);
            return parsed != null && parsed.isJsonObject()
                    && parsed.getAsJsonObject().has(CHUNK_KEY);
        } catch (RuntimeException ex) {
            return false;
        }
    }

    public static void accept(String chunkJson) {
        JsonObject chunk;
        try {
            JsonElement parsed = P2SJson.parse(chunkJson == null ? "" : chunkJson);
            if (parsed == null || !parsed.isJsonObject()) {
                return;
            }
            chunk = parsed.getAsJsonObject();
        } catch (RuntimeException ex) {
            return;
        }
        if (!chunk.has(CHUNK_KEY)) {
            return;
        }
        String id = chunk.has("download_id") && chunk.get("download_id").isJsonPrimitive() ? chunk.get("download_id").getAsString() : "";
        int index = chunk.has("index") && chunk.get("index").isJsonPrimitive() ? chunk.get("index").getAsInt() : -1;
        int total = chunk.has("total") && chunk.get("total").isJsonPrimitive() ? chunk.get("total").getAsInt() : 0;
        String data = chunk.has("data") && chunk.get("data").isJsonPrimitive() ? chunk.get("data").getAsString() : "";
        if (P2SBackport.isBlank(id) || total <= 0 || total > MAX_CHUNKS || index < 0 || index >= total) {
            return;
        }
        purge();
        if (!DOWNLOADS.containsKey(id) && DOWNLOADS.size() >= MAX_PENDING_DOWNLOADS) {
            return;
        }
        Download download = DOWNLOADS.computeIfAbsent(id, ignored -> new Download(total));
        synchronized (download) {
            if (download.parts.length != total || download.parts[index] != null) {
                return;
            }
            if (download.chars + data.length() > MAX_TOTAL_CHARS) {
                DOWNLOADS.remove(id);
                return;
            }
            download.parts[index] = data;
            download.received++;
            download.chars += data.length();
        }
    }

    public static String reference(JsonElement response) {
        if (response == null || !response.isJsonObject()) {
            return null;
        }
        JsonObject obj = response.getAsJsonObject();
        if (obj.size() != 1 || !obj.has(REFERENCE_KEY)) {
            return null;
        }
        JsonElement ref = obj.get(REFERENCE_KEY);
        return ref != null && ref.isJsonPrimitive() && ref.getAsJsonPrimitive().isString()
                ? ref.getAsString()
                : null;
    }

    public static String take(String downloadId) {
        if (downloadId == null || P2SBackport.isBlank(downloadId)) {
            return null;
        }
        Download download = DOWNLOADS.remove(downloadId);
        if (download == null) {
            return null;
        }
        synchronized (download) {
            if (download.received != download.parts.length) {
                return null;
            }
            StringBuilder out = new StringBuilder(download.chars);
            for (String part : download.parts) {
                out.append(part);
            }
            return out.toString();
        }
    }

    public static void clear() {
        DOWNLOADS.clear();
    }

    private static void purge() {
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<String, Download>> it = DOWNLOADS.entrySet().iterator();
        while (it.hasNext()) {
            if (now - it.next().getValue().createdAt > EXPIRY_MS) {
                it.remove();
            }
        }
    }
}
