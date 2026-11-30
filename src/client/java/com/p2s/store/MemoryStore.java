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
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

public final class MemoryStore {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static volatile Path defaultRoot;

    private MemoryStore() {
    }

    public static final class MemoryEntry {
        private final String text;
        private final long createdAt;
        private final long updatedAt;

        public MemoryEntry(String text, long createdAt, long updatedAt) {
            this.text = text;
            this.createdAt = createdAt;
            this.updatedAt = updatedAt;
        }

        public String text() { return text; }
        public long createdAt() { return createdAt; }
        public long updatedAt() { return updatedAt; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof MemoryEntry)) return false;
            MemoryEntry other = (MemoryEntry) o;
            return createdAt == other.createdAt && updatedAt == other.updatedAt && Objects.equals(text, other.text);
        }

        @Override
        public int hashCode() {
            return Objects.hash(text, createdAt, updatedAt);
        }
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

        long now = System.currentTimeMillis();
        JsonObject root = new JsonObject();
        root.addProperty("updatedAt", now);
        if (projectId != null && !P2SBackport.isBlank(projectId)) {
            root.addProperty("projectId", projectId);
        }

        JsonArray array = new JsonArray();
        for (String text : normalized) {
            MemoryEntry previous = existingByKey.get(canonicalKey(text));
            JsonObject entry = new JsonObject();
            entry.addProperty("text", text);
            entry.addProperty("createdAt", previous == null || previous.createdAt() <= 0 ? now : previous.createdAt());
            entry.addProperty("updatedAt", now);
            array.add(entry);
        }
        root.add("entries", array);

        try {
            Path parent = path.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            P2SBackport.writeString(path, GSON.toJson(root));
            return true;
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed writing memory store {}: {}", path, e.getMessage());
            return false;
        }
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
