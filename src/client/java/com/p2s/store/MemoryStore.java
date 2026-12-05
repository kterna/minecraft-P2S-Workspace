package com.p2s.store;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.p2s.P2SBackport;
import com.p2s.P2SHex;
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
import java.util.concurrent.atomic.AtomicLong;

public final class MemoryStore {
    public static final int MAX_ENTRY_TEXT_LENGTH = 240;
    public static final int MAX_KEY_LENGTH = 64;
    /** Hard upper bound applied to configured per-bucket caps; memories are injected into every system prompt. */
    public static final int MAX_ENTRIES_CAP = 64;
    private static final int DERIVED_SLUG_LENGTH = 24;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final AtomicLong REVISION = new AtomicLong();
    private static volatile Path defaultRoot;

    private MemoryStore() {
    }

    /**
     * Monotonic counter incremented after every successful write or delete of any memory bucket.
     * Cheap enough to poll every frame to detect when cached views must refresh.
     */
    public static long revision() {
        return REVISION.get();
    }

    /** Clamps a configured per-bucket cap to {@code [1, MAX_ENTRIES_CAP]}. */
    public static int clampCap(int configured) {
        return Math.max(1, Math.min(MAX_ENTRIES_CAP, configured));
    }

    /** Who last wrote an entry: the main agent tool, the player (Knowledge Hub / slash command) or legacy auto-extraction. */
    public static final String SOURCE_AGENT = "agent";
    public static final String SOURCE_USER = "user";
    public static final String SOURCE_AUTO = "auto";

    public static final class MemoryEntry {
        private final String key;
        private final String text;
        private final long createdAt;
        private final long updatedAt;
        private final String source;

        public MemoryEntry(String text, long createdAt, long updatedAt) {
            this("", text, createdAt, updatedAt);
        }

        public MemoryEntry(String key, String text, long createdAt, long updatedAt) {
            this(key, text, createdAt, updatedAt, "");
        }

        public MemoryEntry(String key, String text, long createdAt, long updatedAt, String source) {
            this.key = key == null ? "" : key;
            this.text = text;
            this.createdAt = createdAt;
            this.updatedAt = updatedAt;
            this.source = normalizeSource(source);
        }

        public String key() { return key; }
        public String text() { return text; }
        public long createdAt() { return createdAt; }
        public long updatedAt() { return updatedAt; }
        /** {@link #SOURCE_AGENT}, {@link #SOURCE_USER}, {@link #SOURCE_AUTO}, or "" when unknown (older files). */
        public String source() { return source; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof MemoryEntry)) return false;
            MemoryEntry other = (MemoryEntry) o;
            return createdAt == other.createdAt && updatedAt == other.updatedAt
                    && Objects.equals(key, other.key) && Objects.equals(text, other.text)
                    && Objects.equals(source, other.source);
        }

        @Override
        public int hashCode() {
            return Objects.hash(key, text, createdAt, updatedAt, source);
        }
    }

    private static String normalizeSource(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.trim().toLowerCase(Locale.ROOT);
        return SOURCE_AGENT.equals(s) || SOURCE_USER.equals(s) || SOURCE_AUTO.equals(s) ? s : "";
    }

    public static final class UpsertResult {
        private final boolean ok;
        private final String status; // applied | unchanged | error
        private final String scope;
        private final String key;
        private final String text;
        private final int totalEntries;
        private final String error;
        private final List<MemoryEntry> evicted;

        public UpsertResult(boolean ok, String status, String scope, String key, String text, int totalEntries, String error) {
            this(ok, status, scope, key, text, totalEntries, error, null);
        }

        public UpsertResult(boolean ok, String status, String scope, String key, String text, int totalEntries, String error,
                            List<MemoryEntry> evicted) {
            this.ok = ok;
            this.status = status == null ? "" : status;
            this.scope = scope == null ? "" : scope;
            this.key = key == null ? "" : key;
            this.text = text == null ? "" : text;
            this.totalEntries = Math.max(0, totalEntries);
            this.error = error == null ? "" : error;
            this.evicted = evicted == null || evicted.isEmpty()
                    ? Collections.<MemoryEntry>emptyList()
                    : Collections.unmodifiableList(new ArrayList<>(evicted));
        }

        public boolean ok() { return ok; }
        public String status() { return status; }
        public String scope() { return scope; }
        public String key() { return key; }
        public String text() { return text; }
        public int totalEntries() { return totalEntries; }
        public String error() { return error; }
        /** Entries dropped (least recently updated first) because the bucket exceeded its cap. */
        public List<MemoryEntry> evicted() { return evicted; }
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

    /** Internal read result: {@code entries == null} means the bucket could not be read safely and must not be rewritten. */
    private static final class BucketRead {
        final List<MemoryEntry> entries;

        BucketRead(List<MemoryEntry> entries) {
            this.entries = entries;
        }

        boolean readable() {
            return entries != null;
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
        return upsertGlobal(root, key, value, maxEntries, "");
    }

    public static synchronized UpsertResult upsertGlobal(Path root, String key, String value, int maxEntries, String source) {
        Path resolvedRoot = root == null ? defaultRoot() : root;
        return upsertEntry(resolvedRoot, resolvedRoot.resolve("global.json"), "", "global", key, value, maxEntries, source);
    }

    public static synchronized UpsertResult upsertProject(Path root, String projectId, String key, String value, int maxEntries) {
        return upsertProject(root, projectId, key, value, maxEntries, "");
    }

    public static synchronized UpsertResult upsertProject(Path root, String projectId, String key, String value, int maxEntries,
                                                          String source) {
        if (projectId == null || P2SBackport.isBlank(projectId)) {
            return new UpsertResult(false, "error", "project", "", "", 0, "No active project for project-scoped memory");
        }
        Path resolvedRoot = root == null ? defaultRoot() : root;
        return upsertEntry(resolvedRoot, projectPath(resolvedRoot, projectId), projectId, "project", key, value, maxEntries, source);
    }

    /**
     * Edits one existing entry in place, or moves it to the other scope, under the store lock.
     * {@code original} identifies the entry (by key when it has one, else by canonical text). Fails with a clear error
     * when the entry no longer exists, the new key or identical text is already used by another entry, or a bucket is
     * unreadable. The edited entry keeps createdAt; updatedAt becomes now; source becomes {@code source}.
     */
    public static synchronized UpsertResult editEntry(
            Path root, boolean fromGlobal, String fromProjectId, MemoryEntry original,
            boolean toGlobal, String toProjectId, String newKey, String newText, int maxEntries, String source
    ) {
        Path resolvedRoot = root == null ? defaultRoot() : root;
        String toScope = toGlobal ? "global" : "project";
        if (original == null) {
            return new UpsertResult(false, "error", toScope, "", "", 0, "Nothing to edit");
        }
        if ((!fromGlobal && P2SBackport.isBlank(fromProjectId)) || (!toGlobal && P2SBackport.isBlank(toProjectId))) {
            return new UpsertResult(false, "error", toScope, "", "", 0, "No active project for project-scoped memory");
        }
        String text = clampEntryText(normalizeText(newText));
        if (P2SBackport.isBlank(text)) {
            return new UpsertResult(false, "error", toScope, "", "", 0, "Memory value must not be empty");
        }
        Path fromPath = fromGlobal ? resolvedRoot.resolve("global.json") : projectPath(resolvedRoot, fromProjectId);
        String fromPid = fromGlobal ? "" : fromProjectId;
        Path toPath = toGlobal ? resolvedRoot.resolve("global.json") : projectPath(resolvedRoot, toProjectId);
        String toPid = toGlobal ? "" : toProjectId;
        boolean sameBucket = fromPath.equals(toPath);

        BucketRead fromRead = readBucketChecked(fromPath, fromPid);
        if (!fromRead.readable()) {
            return new UpsertResult(false, "error", toScope, "", text, 0, "Memory file could not be read; refusing to overwrite it");
        }
        List<MemoryEntry> fromEntries = new ArrayList<>(fromRead.entries);
        int idx = indexOfEntry(fromEntries, original);
        if (idx < 0) {
            return new UpsertResult(false, "error", toScope, "", text, 0, "The memory was changed or removed meanwhile; reload and retry");
        }
        MemoryEntry old = fromEntries.get(idx);
        List<MemoryEntry> toEntries;
        if (sameBucket) {
            toEntries = fromEntries;
        } else {
            BucketRead toRead = readBucketChecked(toPath, toPid);
            if (!toRead.readable()) {
                return new UpsertResult(false, "error", toScope, "", text, 0, "Memory file could not be read; refusing to overwrite it");
            }
            toEntries = new ArrayList<>(toRead.entries);
        }
        String key = normalizeKey(newKey);
        String canon = canonicalKey(text);
        for (int i = 0; i < toEntries.size(); i++) {
            if (sameBucket && i == idx) {
                continue;
            }
            MemoryEntry e = toEntries.get(i);
            if (!P2SBackport.isBlank(key) && key.equalsIgnoreCase(e.key())) {
                return new UpsertResult(false, "error", toScope, key, text, toEntries.size(),
                        "Key '" + key + "' is already used by another memory");
            }
            if (canonicalKey(e.text()).equals(canon)) {
                return new UpsertResult(false, "error", toScope, key, text, toEntries.size(), "An identical memory already exists");
            }
        }
        if (P2SBackport.isBlank(key)) {
            key = uniqueDerivedKey(deriveKeyFromText(text), toEntries, sameBucket ? idx : -1);
        }
        if (sameBucket && old.text().equals(text) && old.key().equals(key)) {
            return new UpsertResult(true, "unchanged", toScope, key, text, toEntries.size(), "");
        }
        long now = System.currentTimeMillis();
        MemoryEntry written = new MemoryEntry(key, text, old.createdAt() > 0 ? old.createdAt() : now, now, source);
        List<MemoryEntry> evicted = Collections.emptyList();
        if (sameBucket) {
            fromEntries.set(idx, written);
            if (!writeStructuredBucket(resolvedRoot, fromPath, fromPid, fromEntries, now)) {
                return new UpsertResult(false, "error", toScope, key, text, fromEntries.size(), "Failed saving memory file");
            }
        } else {
            toEntries.add(written);
            evicted = evictLeastRecentlyUpdated(toEntries, clampCap(maxEntries), Collections.singletonList(written));
            if (!writeStructuredBucket(resolvedRoot, toPath, toPid, toEntries, now)) {
                return new UpsertResult(false, "error", toScope, key, text, toEntries.size(), "Failed saving memory file");
            }
            fromEntries.remove(idx);
            if (!writeStructuredBucket(resolvedRoot, fromPath, fromPid, fromEntries, now)) {
                P2SMod.LOGGER.warn("Moved memory '{}' but failed removing it from the source bucket {}", key, fromPath);
            }
        }
        return new UpsertResult(true, "applied", toScope, key, text, toEntries.size(), "", evicted);
    }

    private static int indexOfEntry(List<MemoryEntry> entries, MemoryEntry target) {
        String tk = normalizeKey(target.key());
        String tc = canonicalKey(target.text());
        for (int i = 0; i < entries.size(); i++) {
            MemoryEntry e = entries.get(i);
            if (!P2SBackport.isBlank(tk)) {
                if (tk.equalsIgnoreCase(e.key())) {
                    return i;
                }
            } else if (canonicalKey(e.text()).equals(tc)) {
                return i;
            }
        }
        return -1;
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

    /**
     * Applies an incremental change computed against an earlier snapshot, re-reading the bucket under the store lock
     * so concurrent edits made after the snapshot are preserved. A removal only drops an entry that still has the same
     * canonical text (and key, if the removal carries one). An upsert with a key updates that key's entry; without a key
     * it is added unless identical canonical text already exists. Returns true when the bucket changed.
     */
    public static synchronized boolean applyGlobalDelta(
            Path root, List<MemoryEntry> removals, List<MemoryEntry> upserts, int maxEntries
    ) {
        Path resolvedRoot = root == null ? defaultRoot() : root;
        return applyDelta(resolvedRoot, resolvedRoot.resolve("global.json"), "", removals, upserts, maxEntries);
    }

    public static synchronized boolean applyProjectDelta(
            Path root, String projectId, List<MemoryEntry> removals, List<MemoryEntry> upserts, int maxEntries
    ) {
        if (projectId == null || P2SBackport.isBlank(projectId)) {
            return false;
        }
        Path resolvedRoot = root == null ? defaultRoot() : root;
        return applyDelta(resolvedRoot, projectPath(resolvedRoot, projectId), projectId, removals, upserts, maxEntries);
    }

    private static boolean applyDelta(
            Path storeRoot, Path path, String projectId,
            List<MemoryEntry> removals, List<MemoryEntry> upserts, int maxEntries
    ) {
        BucketRead read = readBucketChecked(path, projectId);
        if (!read.readable()) {
            return false;
        }
        List<MemoryEntry> next = new ArrayList<>(read.entries);
        long now = System.currentTimeMillis();
        boolean changed = false;
        if (removals != null) {
            for (MemoryEntry removal : removals) {
                if (removal == null || P2SBackport.isBlank(removal.text())) {
                    continue;
                }
                String canon = canonicalKey(removal.text());
                String rk = normalizeKey(removal.key());
                for (int i = 0; i < next.size(); i++) {
                    MemoryEntry e = next.get(i);
                    boolean sameText = canonicalKey(e.text()).equals(canon);
                    boolean keyOk = P2SBackport.isBlank(rk) || rk.equalsIgnoreCase(e.key());
                    if (sameText && keyOk) {
                        next.remove(i);
                        changed = true;
                        break;
                    }
                }
            }
        }
        List<MemoryEntry> touched = new ArrayList<>();
        if (upserts != null) {
            for (MemoryEntry upsert : upserts) {
                if (upsert == null) {
                    continue;
                }
                String text = clampEntryText(normalizeText(upsert.text()));
                if (P2SBackport.isBlank(text)) {
                    continue;
                }
                String key = normalizeKey(upsert.key());
                String canon = canonicalKey(text);
                int keyIdx = -1;
                int textIdx = -1;
                for (int i = 0; i < next.size(); i++) {
                    MemoryEntry e = next.get(i);
                    if (keyIdx < 0 && !P2SBackport.isBlank(key) && key.equalsIgnoreCase(e.key())) {
                        keyIdx = i;
                    }
                    if (textIdx < 0 && canonicalKey(e.text()).equals(canon)) {
                        textIdx = i;
                    }
                }
                if (keyIdx >= 0) {
                    MemoryEntry e = next.get(keyIdx);
                    if (!e.text().equals(text)) {
                        MemoryEntry updated = new MemoryEntry(e.key(), text, e.createdAt() > 0 ? e.createdAt() : now, now, SOURCE_AUTO);
                        next.set(keyIdx, updated);
                        touched.add(updated);
                        changed = true;
                    }
                } else if (textIdx < 0) {
                    MemoryEntry added = new MemoryEntry(key, text, now, now, SOURCE_AUTO);
                    next.add(added);
                    touched.add(added);
                    changed = true;
                }
            }
        }
        List<MemoryEntry> evicted = evictLeastRecentlyUpdated(next, clampCap(maxEntries), touched);
        if (!evicted.isEmpty()) {
            changed = true;
        }
        if (!changed) {
            return false;
        }
        return writeStructuredBucket(storeRoot, path, projectId, next, now);
    }

    private static UpsertResult upsertEntry(
            Path storeRoot, Path path, String projectId, String scope, String rawKey, String rawValue, int maxEntries,
            String source
    ) {
        String text = clampEntryText(normalizeText(rawValue));
        if (P2SBackport.isBlank(text)) {
            return new UpsertResult(false, "error", scope, "", "", 0, "Memory value must not be empty");
        }
        String explicitKey = normalizeKey(rawKey);
        boolean hasExplicitKey = !P2SBackport.isBlank(explicitKey);
        int cap = clampCap(maxEntries);
        BucketRead read = readBucketChecked(path, projectId);
        if (!read.readable()) {
            return new UpsertResult(false, "error", scope, explicitKey, text, 0,
                    "Memory file could not be read; refusing to overwrite it");
        }
        List<MemoryEntry> existing = read.entries;
        String canon = canonicalKey(text);
        long now = System.currentTimeMillis();

        // With an explicit key, match that key (falling back to an un-keyed entry with identical text).
        // Without a key, only identical canonical text matches; derived keys never match other entries.
        int keyIdx = -1;
        int textIdx = -1;
        for (int i = 0; i < existing.size(); i++) {
            MemoryEntry e = existing.get(i);
            boolean sameText = canonicalKey(e.text()).equals(canon);
            if (hasExplicitKey) {
                if (keyIdx < 0 && !P2SBackport.isBlank(e.key()) && e.key().equalsIgnoreCase(explicitKey)) {
                    keyIdx = i;
                }
                if (textIdx < 0 && sameText && P2SBackport.isBlank(e.key())) {
                    textIdx = i;
                }
            } else if (textIdx < 0 && sameText) {
                textIdx = i;
            }
        }
        int target = hasExplicitKey ? (keyIdx >= 0 ? keyIdx : textIdx) : textIdx;

        String key;
        if (hasExplicitKey) {
            key = explicitKey;
        } else if (target >= 0 && !P2SBackport.isBlank(existing.get(target).key())) {
            key = existing.get(target).key();
        } else {
            key = uniqueDerivedKey(deriveKeyFromText(text), existing, target);
        }

        List<MemoryEntry> next = new ArrayList<>(existing.size() + 1);
        MemoryEntry written = null;
        boolean changed = false;
        for (int i = 0; i < existing.size(); i++) {
            MemoryEntry e = existing.get(i);
            if (i == target) {
                if (e.text().equals(text) && key.equals(e.key())) {
                    written = e;
                } else {
                    written = new MemoryEntry(key, text, e.createdAt() > 0 ? e.createdAt() : now, now, source);
                    changed = true;
                }
                next.add(written);
                continue;
            }
            if (hasExplicitKey) {
                boolean duplicateKey = !P2SBackport.isBlank(e.key()) && e.key().equalsIgnoreCase(explicitKey);
                boolean duplicateUnkeyedText = P2SBackport.isBlank(e.key()) && canonicalKey(e.text()).equals(canon);
                if (duplicateKey || duplicateUnkeyedText) {
                    changed = true;
                    continue;
                }
            }
            next.add(e);
        }
        if (written == null) {
            written = new MemoryEntry(key, text, now, now, source);
            next.add(written);
            changed = true;
        }
        List<MemoryEntry> evicted = evictLeastRecentlyUpdated(next, cap, Collections.singletonList(written));
        if (!evicted.isEmpty()) {
            changed = true;
        }
        if (!changed) {
            return new UpsertResult(true, "unchanged", scope, key, text, next.size(), "");
        }
        if (!writeStructuredBucket(storeRoot, path, projectId, next, now)) {
            return new UpsertResult(false, "error", scope, key, text, existing.size(), "Failed saving memory file");
        }
        return new UpsertResult(true, "applied", scope, key, text, next.size(), "", evicted);
    }

    /** Removes least-recently-updated entries (never one of {@code keep}) until {@code entries.size() <= cap}. */
    private static List<MemoryEntry> evictLeastRecentlyUpdated(List<MemoryEntry> entries, int cap, List<MemoryEntry> keep) {
        List<MemoryEntry> evicted = new ArrayList<>();
        while (entries.size() > cap) {
            int victim = -1;
            for (int i = 0; i < entries.size(); i++) {
                MemoryEntry e = entries.get(i);
                if (containsIdentity(keep, e)) {
                    continue;
                }
                if (victim < 0 || recency(e) < recency(entries.get(victim))) {
                    victim = i;
                }
            }
            if (victim < 0) {
                victim = 0;
            }
            evicted.add(entries.remove(victim));
        }
        return evicted;
    }

    private static boolean containsIdentity(List<MemoryEntry> list, MemoryEntry entry) {
        if (list == null) {
            return false;
        }
        for (MemoryEntry e : list) {
            if (e == entry) {
                return true;
            }
        }
        return false;
    }

    private static long recency(MemoryEntry e) {
        return e.updatedAt() > 0 ? e.updatedAt() : e.createdAt();
    }

    private static boolean removeEntry(Path storeRoot, Path path, String projectId, String keyOrText) {
        if (P2SBackport.isBlank(keyOrText)) {
            return false;
        }
        String targetKey = normalizeKey(keyOrText);
        String targetCanon = canonicalKey(keyOrText);
        BucketRead read = readBucketChecked(path, projectId);
        if (!read.readable()) {
            return false;
        }
        List<MemoryEntry> existing = read.entries;
        List<MemoryEntry> kept = new ArrayList<>(existing.size());
        boolean removed = false;
        // Key match first; text match only when the argument is not any entry's key.
        if (!P2SBackport.isBlank(targetKey)) {
            for (MemoryEntry e : existing) {
                if (!P2SBackport.isBlank(e.key()) && e.key().equalsIgnoreCase(targetKey)) {
                    removed = true;
                } else {
                    kept.add(e);
                }
            }
        }
        if (!removed) {
            kept.clear();
            for (MemoryEntry e : existing) {
                if (canonicalKey(e.text()).equals(targetCanon)) {
                    removed = true;
                } else {
                    kept.add(e);
                }
            }
        }
        if (!removed) {
            return false;
        }
        return writeStructuredBucket(storeRoot, path, projectId, kept, System.currentTimeMillis());
    }

    private static List<MemoryEntry> readBucket(Path path, String expectedProjectId) {
        BucketRead read = readBucketChecked(path, expectedProjectId);
        return read.readable() ? read.entries : new ArrayList<>();
    }

    private static BucketRead readBucketChecked(Path path, String expectedProjectId) {
        List<MemoryEntry> entries = new ArrayList<>();
        if (path == null || !Files.exists(path)) {
            return new BucketRead(entries);
        }
        String raw;
        try {
            raw = P2SBackport.readString(path);
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed reading memory store {}: {}", path, e.getMessage());
            return new BucketRead(null);
        }
        JsonObject root;
        try {
            root = P2SJson.parse(raw).getAsJsonObject();
        } catch (Exception e) {
            // Corrupt file: move it aside so the next write cannot silently truncate the player's data.
            Path backup = backupCorruptFile(path);
            P2SMod.LOGGER.warn("Corrupt memory store {} ({}); backed up to {}", path, e.getMessage(), backup);
            return backup == null ? new BucketRead(null) : new BucketRead(entries);
        }
        try {
            if (expectedProjectId != null && !P2SBackport.isBlank(expectedProjectId)) {
                String actualProjectId = getString(root, "projectId");
                if (!expectedProjectId.equals(actualProjectId)) {
                    return new BucketRead(entries);
                }
            }
            if (!root.has("entries") || !root.get("entries").isJsonArray()) {
                return new BucketRead(entries);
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
                        getLong(obj, "updatedAt"),
                        getString(obj, "source")
                ));
            }
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed reading memory store {}: {}", path, e.getMessage());
        }
        return new BucketRead(entries);
    }

    /** Moves {@code path} to {@code <name>.corrupt-<timestamp>.json}; returns the backup path or null on failure. */
    private static Path backupCorruptFile(Path path) {
        try {
            String fileName = path.getFileName().toString();
            String base = fileName.toLowerCase(Locale.ROOT).endsWith(".json")
                    ? fileName.substring(0, fileName.length() - ".json".length())
                    : fileName;
            long stamp = System.currentTimeMillis();
            Path backup = path.resolveSibling(base + ".corrupt-" + stamp + ".json");
            int suffix = 1;
            while (Files.exists(backup)) {
                backup = path.resolveSibling(base + ".corrupt-" + stamp + "-" + suffix + ".json");
                suffix++;
            }
            Files.move(path, backup);
            return backup;
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed backing up corrupt memory store {}: {}", path, e.getMessage());
            return null;
        }
    }

    private static boolean writeBucket(Path storeRoot, Path path, String projectId, List<String> entries) {
        if (path == null) {
            return false;
        }
        ensureDirectories(storeRoot);
        List<String> normalized = normalizeEntries(entries);
        if (normalized.isEmpty()) {
            try {
                boolean existed = Files.deleteIfExists(path);
                if (existed) {
                    REVISION.incrementAndGet();
                }
                return true;
            } catch (Exception e) {
                P2SMod.LOGGER.warn("Failed deleting empty memory store {}: {}", path, e.getMessage());
                return false;
            }
        }

        BucketRead read = readBucketChecked(path, projectId);
        if (!read.readable()) {
            return false;
        }
        Map<String, MemoryEntry> existingByKey = new LinkedHashMap<>();
        for (MemoryEntry entry : read.entries) {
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
                    now,
                    previous == null ? SOURCE_AUTO : previous.source()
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
                REVISION.incrementAndGet();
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
            if (!P2SBackport.isBlank(e.source())) {
                obj.addProperty("source", e.source());
            }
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
            REVISION.incrementAndGet();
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

    /**
     * Collision-safe key for entries saved without an explicit key: an optional ASCII slug prefix plus 8 hex chars
     * of a stable hash of the canonical text, so texts differing only in non-ASCII content get different keys.
     */
    static String deriveKeyFromText(String text) {
        String hash = P2SHex.sha256(canonicalKey(text)).substring(0, 8);
        String slug = normalizeKey(text).replaceAll("[.:/]+", "-").replaceAll("-{2,}", "-").replaceAll("^-+|-+$", "");
        if (slug.length() > DERIVED_SLUG_LENGTH) {
            slug = slug.substring(0, DERIVED_SLUG_LENGTH).replaceAll("-+$", "");
        }
        if (P2SBackport.isBlank(slug)) {
            return "mem-" + hash;
        }
        return slug + "-" + hash;
    }

    private static String uniqueDerivedKey(String base, List<MemoryEntry> existing, int ignoreIndex) {
        String candidate = base;
        int suffix = 2;
        while (keyUsed(candidate, existing, ignoreIndex)) {
            candidate = base + "-" + suffix;
            suffix++;
        }
        return candidate;
    }

    private static boolean keyUsed(String key, List<MemoryEntry> existing, int ignoreIndex) {
        for (int i = 0; i < existing.size(); i++) {
            if (i != ignoreIndex && key.equalsIgnoreCase(existing.get(i).key())) {
                return true;
            }
        }
        return false;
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

    /** Collapses whitespace and strips a genuine leading list marker ("- ", "• ", "* ", "1. ", "2) "). */
    static String normalizeText(String text) {
        if (text == null) {
            return "";
        }
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n').trim();
        normalized = normalized.replaceAll("[\\t\\n ]+", " ");
        normalized = normalized.replaceFirst("^(?:[-•*]\\s+|\\d+[.)]\\s+)", "");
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
