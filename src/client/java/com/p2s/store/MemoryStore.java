package com.p2s.store;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.p2s.P2SBackport;
import com.p2s.P2SJson;
import com.p2s.P2SMod;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

public final class MemoryStore {
    public static final int MAX_ENTRY_TEXT_LENGTH = 240;
    public static final int MAX_KEY_LENGTH = 64;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static volatile Path defaultRoot;

    private MemoryStore() {
    }

    public static final class MemoryEntry {
        private final String key;
        private final String text;
        private final long createdAt;
        private final long updatedAt;

        public MemoryEntry(String text, long createdAt, long updatedAt) {
            this("", text, createdAt, updatedAt);
        }

        public MemoryEntry(String key, String text, long createdAt, long updatedAt) {
            this.key = key == null ? "" : key;
            this.text = text;
            this.createdAt = createdAt;
            this.updatedAt = updatedAt;
        }

        public String key() { return key; }
        public String text() { return text; }
        public long createdAt() { return createdAt; }
        public long updatedAt() { return updatedAt; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof MemoryEntry)) return false;
            MemoryEntry other = (MemoryEntry) o;
            return createdAt == other.createdAt && updatedAt == other.updatedAt
                    && Objects.equals(key, other.key) && Objects.equals(text, other.text);
        }

        @Override
        public int hashCode() {
            return Objects.hash(key, text, createdAt, updatedAt);
        }
    }

    public static final class UpsertResult {
        private final boolean ok;
        private final String status; // applied | unchanged | error
        private final String scope;
        private final String key;
        private final String text;
        private final int totalEntries;
        private final String error;

        public UpsertResult(boolean ok, String status, String scope, String key, String text, int totalEntries, String error) {
            this.ok = ok;
            this.status = status == null ? "" : status;
            this.scope = scope == null ? "" : scope;
            this.key = key == null ? "" : key;
            this.text = text == null ? "" : text;
            this.totalEntries = Math.max(0, totalEntries);
            this.error = error == null ? "" : error;
        }

        public boolean ok() { return ok; }
        public String status() { return status; }
        public String scope() { return scope; }
        public String key() { return key; }
        public String text() { return text; }
        public int totalEntries() { return totalEntries; }
        public String error() { return error; }
    }

    public static final class MemorySnapshot {
        private final List<MemoryEntry> globalEntries;
        private final List<MemoryEntry> projectEntries;

        public MemorySnapshot(List<MemoryEntry> globalEntries, List<MemoryEntry> projectEntries) {
            this.globalEntries = globalEntries;
            this.projectEntries = projectEntries;
        }

        public List<MemoryEntry> globalEntries() { return globalEntries; }
        public List<MemoryEntry> projectEntries() { return projectEntries; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof MemorySnapshot)) return false;
            MemorySnapshot other = (MemorySnapshot) o;
            return Objects.equals(globalEntries, other.globalEntries) && Objects.equals(projectEntries, other.projectEntries);
        }

        @Override
        public int hashCode() {
            return Objects.hash(globalEntries, projectEntries);
        }
    }

    private static Path defaultRoot() {
        if (defaultRoot == null) {
            defaultRoot = FabricLoader.getInstance().getConfigDir().resolve("p2s_memories_v1");
        }
        return defaultRoot;
    }

    public static synchronized MemorySnapshot load(String projectId) {
        return load(defaultRoot(), projectId);
    }

    public static synchronized MemorySnapshot load(Path root, String projectId) {
        Path resolvedRoot = root == null ? defaultRoot() : root;
        ensureDirectories(resolvedRoot);
        return new MemorySnapshot(
                readBucket(resolvedRoot.resolve("global.json"), ""),
                projectId == null || P2SBackport.isBlank(projectId)
                        ? Collections.emptyList()
                        : readBucket(projectPath(resolvedRoot, projectId), projectId)
        );
    }

    public static synchronized boolean replaceGlobal(List<String> entries) {
        return replaceGlobal(defaultRoot(), entries);
    }

    public static synchronized boolean replaceGlobal(Path root, List<String> entries) {
        Path resolvedRoot = root == null ? defaultRoot() : root;
        return writeBucket(resolvedRoot, resolvedRoot.resolve("global.json"), "", entries);
    }

    public static synchronized boolean replaceProject(String projectId, List<String> entries) {
        return replaceProject(defaultRoot(), projectId, entries);
    }

    public static synchronized boolean replaceProject(Path root, String projectId, List<String> entries) {
        if (projectId == null || P2SBackport.isBlank(projectId)) {
            return false;
        }
        Path resolvedRoot = root == null ? defaultRoot() : root;
        return writeBucket(resolvedRoot, projectPath(resolvedRoot, projectId), projectId, entries);
    }

    public static synchronized UpsertResult upsertGlobal(Path root, String key, String value, int maxEntries) {
        Path resolvedRoot = root == null ? defaultRoot() : root;
        return upsertEntry(resolvedRoot, resolvedRoot.resolve("global.json"), "", "global", key, value, maxEntries);
    }

    public static synchronized UpsertResult upsertProject(Path root, String projectId, String key, String value, int maxEntries) {
        if (projectId == null || P2SBackport.isBlank(projectId)) {
            return new UpsertResult(false, "error", "project", "", "", 0, "No active project for project-scoped memory");
        }
        Path resolvedRoot = root == null ? defaultRoot() : root;
        return upsertEntry(resolvedRoot, projectPath(resolvedRoot, projectId), projectId, "project", key, value, maxEntries);
    }

    public static synchronized boolean removeGlobal(Path root, String keyOrText) {
        Path resolvedRoot = root == null ? defaultRoot() : root;
        return removeEntry(resolvedRoot, resolvedRoot.resolve("global.json"), "", keyOrText);
    }

    public static synchronized boolean removeProject(Path root, String projectId, String keyOrText) {
        if (projectId == null || P2SBackport.isBlank(projectId)) {
            return false;
        }
        Path resolvedRoot = root == null ? defaultRoot() : root;
        return removeEntry(resolvedRoot, projectPath(resolvedRoot, projectId), projectId, keyOrText);
    }

    private static UpsertResult upsertEntry(
            Path storeRoot, Path path, String projectId, String scope, String rawKey, String rawValue, int maxEntries
    ) {
        String text = clampEntryText(normalizeText(rawValue));
        if (P2SBackport.isBlank(text)) {
            return new UpsertResult(false, "error", scope, "", "", 0, "Memory value must not be empty");
        }
        String key = normalizeKey(rawKey);
        if (P2SBackport.isBlank(key)) {
            key = deriveKeyFromText(text);
        }
        int cap = Math.max(1, maxEntries);
        List<MemoryEntry> existing = readBucket(path, projectId);
        List<MemoryEntry> next = new ArrayList<>(existing.size() + 1);
        long now = System.currentTimeMillis();
        boolean matched = false;
        boolean changed = false;

        for (MemoryEntry e : existing) {
            if (e == null || P2SBackport.isBlank(e.text())) {
                continue;
            }
            boolean sameKey = !P2SBackport.isBlank(e.key()) && e.key().equalsIgnoreCase(key);
            boolean sameText = canonicalKey(e.text()).equals(canonicalKey(text));
            if (sameKey || sameText) {
                if (!matched) {
                    matched = true;
                    if (!e.text().equals(text) || !key.equals(e.key())) {
                        changed = true;
                        next.add(new MemoryEntry(key, text, e.createdAt() > 0 ? e.createdAt() : now, now));
                    } else {
                        next.add(e);
                    }
                } else {
                    changed = true;
                }
            } else {
                next.add(e);
            }
        }
        if (!matched) {
            changed = true;
            next.add(new MemoryEntry(key, text, now, now));
        }
        while (next.size() > cap) {
            next.remove(0);
            changed = true;
        }
        if (!changed) {
            return new UpsertResult(true, "unchanged", scope, key, text, next.size(), "");
        }
        if (!writeStructuredBucket(storeRoot, path, projectId, next, now)) {
            return new UpsertResult(false, "error", scope, key, text, existing.size(), "Failed saving memory file");
        }
        return new UpsertResult(true, "applied", scope, key, text, next.size(), "");
    }

    private static boolean removeEntry(Path storeRoot, Path path, String projectId, String keyOrText) {
        if (P2SBackport.isBlank(keyOrText)) {
            return false;
        }
        String targetKey = normalizeKey(keyOrText);
        String targetCanon = canonicalKey(keyOrText);
        List<MemoryEntry> existing = readBucket(path, projectId);
        List<MemoryEntry> kept = new ArrayList<>(existing.size());
        boolean removed = false;
        for (MemoryEntry e : existing) {
            if (e == null || P2SBackport.isBlank(e.text())) {
                continue;
            }
            boolean hit = (!P2SBackport.isBlank(targetKey) && !P2SBackport.isBlank(e.key()) && e.key().equalsIgnoreCase(targetKey))
                    || canonicalKey(e.text()).equals(targetCanon);
            if (hit) {
                removed = true;
            } else {
                kept.add(e);
            }
        }
        if (!removed) {
            return false;
        }
        return writeStructuredBucket(storeRoot, path, projectId, kept, System.currentTimeMillis());
    }

    private static List<MemoryEntry> readBucket(Path path, String expectedProjectId) {
        List<MemoryEntry> entries = new ArrayList<>();
        if (path == null || !Files.exists(path)) {
            return entries;
        }
        try {
            JsonObject root = P2SJson.parse(P2SBackport.readString(path)).getAsJsonObject();
            if (expectedProjectId != null && !P2SBackport.isBlank(expectedProjectId)) {
                String actualProjectId = getString(root, "projectId");
                if (!expectedProjectId.equals(actualProjectId)) {
                    return entries;
                }
            }
            if (!root.has("entries") || !root.get("entries").isJsonArray()) {
                return entries;
            }
            for (JsonElement element : root.getAsJsonArray("entries")) {
                if (element == null || !element.isJsonObject()) {
                    continue;
                }
                JsonObject obj = element.getAsJsonObject();
                String text = normalizeText(getString(obj, "text"));
                if (P2SBackport.isBlank(text)) {
                    continue;
                }
                entries.add(new MemoryEntry(
                        normalizeKey(getString(obj, "key")),
                        text,
                        getLong(obj, "createdAt"),
                        getLong(obj, "updatedAt")
                ));
            }
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed reading memory store {}: {}", path, e.getMessage());
        }
        return entries;
    }

    private static boolean writeBucket(Path storeRoot, Path path, String projectId, List<String> entries) {
        if (path == null) {
            return false;
        }
        ensureDirectories(storeRoot);
        List<String> normalized = normalizeEntries(entries);
        if (normalized.isEmpty()) {
            try {
                Files.deleteIfExists(path);
                return true;
            } catch (Exception e) {
                P2SMod.LOGGER.warn("Failed deleting empty memory store {}: {}", path, e.getMessage());
                return false;
            }
        }

        List<MemoryEntry> existing = readBucket(path, projectId);
        Map<String, MemoryEntry> existingByKey = new LinkedHashMap<>();
        for (MemoryEntry entry : existing) {
            if (entry == null || P2SBackport.isBlank(entry.text())) {
                continue;
            }
            existingByKey.put(canonicalKey(entry.text()), entry);
        }

        List<MemoryEntry> structured = new ArrayList<>(normalized.size());
        long now = System.currentTimeMillis();
        for (String text : normalized) {
            MemoryEntry previous = existingByKey.get(canonicalKey(text));
            structured.add(new MemoryEntry(
                    previous == null ? "" : previous.key(),
                    text,
                    previous == null || previous.createdAt() <= 0 ? now : previous.createdAt(),
                    now
            ));
        }
        return writeStructuredBucket(storeRoot, path, projectId, structured, now);
    }

    private static boolean writeStructuredBucket(
            Path storeRoot, Path path, String projectId, List<MemoryEntry> entries, long now
    ) {
        ensureDirectories(storeRoot);
        if (entries == null || entries.isEmpty()) {
            try {
                Files.deleteIfExists(path);
                return true;
            } catch (Exception e) {
                P2SMod.LOGGER.warn("Failed deleting empty memory store {}: {}", path, e.getMessage());
                return false;
            }
        }
        JsonObject root = new JsonObject();
        root.addProperty("updatedAt", now);
        if (projectId != null && !P2SBackport.isBlank(projectId)) {
            root.addProperty("projectId", projectId);
        }
        JsonArray array = new JsonArray();
        for (MemoryEntry e : entries) {
            if (e == null || P2SBackport.isBlank(e.text())) {
                continue;
            }
            JsonObject obj = new JsonObject();
            if (!P2SBackport.isBlank(e.key())) {
                obj.addProperty("key", e.key());
            }
            obj.addProperty("text", e.text());
            obj.addProperty("createdAt", e.createdAt() <= 0 ? now : e.createdAt());
            obj.addProperty("updatedAt", e.updatedAt() <= 0 ? now : e.updatedAt());
            array.add(obj);
        }
        root.add("entries", array);

        Path tmp = null;
        try {
            Path parent = path.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            tmp = path.resolveSibling(path.getFileName().toString() + ".tmp");
            P2SBackport.writeString(tmp, GSON.toJson(root));
            try {
                Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (Exception atomicFallback) {
                Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed writing memory store {}: {}", path, e.getMessage());
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (Exception ignored) {
                }
            }
            return false;
        }
    }

    private static String normalizeKey(String raw) {
        if (raw == null || P2SBackport.isBlank(raw)) {
            return "";
        }
        String k = raw.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_.:/-]+", "-");
        k = k.replaceAll("-{2,}", "-").replaceAll("^-+|-+$", "");
        if (k.length() > MAX_KEY_LENGTH) {
            k = k.substring(0, MAX_KEY_LENGTH);
        }
        return k;
    }

    private static String deriveKeyFromText(String text) {
        String slug = normalizeKey(text);
        if (!P2SBackport.isBlank(slug)) {
            return slug.length() > 36 ? slug.substring(0, 36) : slug;
        }
        return "mem-" + Integer.toHexString(canonicalKey(text).hashCode());
    }

    private static String clampEntryText(String text) {
        if (text == null) {
            return "";
        }
        if (text.length() <= MAX_ENTRY_TEXT_LENGTH) {
            return text;
        }
        return text.substring(0, MAX_ENTRY_TEXT_LENGTH - 3).trim() + "...";
    }

    private static void ensureDirectories(Path root) {
        try {
            Files.createDirectories(root.resolve("projects"));
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed creating memory directories: {}", e.getMessage());
        }
    }

    private static Path projectPath(Path root, String projectId) {
        return root.resolve("projects").resolve(projectFileName(projectId));
    }

    private static String projectFileName(String projectId) {
        String normalized = projectId == null ? "" : projectId.trim();
        String slug = normalized.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]+", "_");
        slug = slug.replaceAll("_{2,}", "_");
        slug = slug.replaceAll("^_+", "");
        slug = slug.replaceAll("_+$", "");
        if (P2SBackport.isBlank(slug)) {
            slug = "project";
        }
        if (slug.length() > 48) {
            slug = slug.substring(0, 48);
        }
        return slug + "-" + Integer.toHexString(normalized.hashCode()) + ".json";
    }

    private static List<String> normalizeEntries(List<String> entries) {
        List<String> normalized = new ArrayList<>();
        Map<String, String> seen = new LinkedHashMap<>();
        if (entries != null) {
            for (String entry : entries) {
                String text = normalizeText(entry);
                if (P2SBackport.isBlank(text)) {
                    continue;
                }
                String key = canonicalKey(text);
                if (!seen.containsKey(key)) {
                    seen.put(key, text);
                }
            }
        }
        normalized.addAll(seen.values());
        return normalized;
    }

    private static String normalizeText(String text) {
        if (text == null) {
            return "";
        }
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n').trim();
        normalized = normalized.replaceAll("[\\t\\n ]+", " ");
        normalized = normalized.replaceAll("^[\\-•*\\d.()\\s]+", "");
        return normalized.trim();
    }

    private static String canonicalKey(String text) {
        return normalizeText(text).toLowerCase(Locale.ROOT);
    }

    private static String getString(JsonObject obj, String key) {
        if (obj == null || key == null || !obj.has(key) || !obj.get(key).isJsonPrimitive()) {
            return "";
        }
        try {
            return obj.get(key).getAsString();
        } catch (Exception e) {
            return "";
        }
    }

    private static long getLong(JsonObject obj, String key) {
        if (obj == null || key == null || !obj.has(key) || !obj.get(key).isJsonPrimitive()) {
            return 0L;
        }
        try {
            return obj.get(key).getAsLong();
        } catch (Exception e) {
            return 0L;
        }
    }
}
