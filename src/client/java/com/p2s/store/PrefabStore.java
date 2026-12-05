package com.p2s.store;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.p2s.P2SBackport;
import com.p2s.P2SMod;
import com.p2s.PrefabEngine;
import net.fabricmc.loader.api.FabricLoader;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Persistent client-side storage for reusable building prefabs under {@code config/p2s_prefabs/}.
 * Lazily bootstraps curated golden examples on first access without ever overwriting player edits.
 */
public final class PrefabStore {
    private static final List<String> DEFAULT_PREFAB_RESOURCES = P2SBackport.listOf(
            "windows/medieval-bay-window.toml",
            "doors/arch-oak-entry.toml",
            "roofs/gable-truss-7w.toml",
            "lamps/street-lamp-post.toml",
            "fences/stone-pillar-wall.toml",
            "furniture/fireplace-hearth.toml",
            "gates/japanese-torii-gate.toml"
    );

    private static final String HIDDEN_DEFAULTS_FILE = "hidden_defaults.json";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static Path cachedRoot;
    private static boolean bootstrapped;
    private static long revision;

    private PrefabStore() {
    }

    public static final class PrefabSummary {
        private final String id;
        private final String name;
        private final String category;
        private final List<String> tags;
        private final String description;
        private final int[] size;
        private final int[] anchor;
        private final List<String> paletteKeys;
        private final long updatedAt;

        public PrefabSummary(String id, String name, String category, List<String> tags, String description,
                             int[] size, int[] anchor, List<String> paletteKeys, long updatedAt) {
            this.id = id;
            this.name = name;
            this.category = category;
            this.tags = tags;
            this.description = description;
            this.size = size;
            this.anchor = anchor;
            this.paletteKeys = paletteKeys;
            this.updatedAt = updatedAt;
        }

        public String id() { return id; }
        public String name() { return name; }
        public String category() { return category; }
        public List<String> tags() { return tags; }
        public String description() { return description; }
        public int[] size() { return size; }
        public int[] anchor() { return anchor; }
        public List<String> paletteKeys() { return paletteKeys; }
        public long updatedAt() { return updatedAt; }
        public String sizeLabel() {
            return size != null && size.length == 3 ? (size[0] + "x" + size[1] + "x" + size[2]) : "?";
        }
    }

    public static final class PrefabEntry {
        private final PrefabSummary summary;
        private final String rawToml;

        public PrefabEntry(PrefabSummary summary, String rawToml) {
            this.summary = summary;
            this.rawToml = rawToml;
        }

        public PrefabSummary summary() { return summary; }
        public String rawToml() { return rawToml; }
    }

    public static synchronized void setRootForTest(Path root) {
        cachedRoot = root;
        bootstrapped = false;
    }

    public static synchronized Path prefabsRoot() {
        if (cachedRoot == null) {
            cachedRoot = FabricLoader.getInstance().getConfigDir().resolve("p2s_prefabs");
        }
        return cachedRoot;
    }

    /** Monotonic counter bumped on every save / delete / restore; UIs compare it to decide when to reload. */
    public static synchronized long revision() {
        return revision;
    }

    /** True when {@code id} names one of the bundled default prefabs (even if currently hidden or edited). */
    public static boolean isBuiltin(String id) {
        String canon = canonicalId(id);
        if (canon.isEmpty()) {
            return false;
        }
        for (String rel : DEFAULT_PREFAB_RESOURCES) {
            if (stripToml(rel).equalsIgnoreCase(canon)) {
                return true;
            }
        }
        return false;
    }

    private static final Map<String, PrefabEngine.PrefabMeta> BUNDLED_META = new java.util.HashMap<>();

    /**
     * Metadata of the bundled (shipped) version of a built-in prefab, or null for custom ids. Lets the UI tell
     * whether the player renamed a built-in prefab before swapping in a translated name.
     */
    public static synchronized PrefabEngine.PrefabMeta bundledMeta(String id) {
        if (!isBuiltin(id)) {
            return null;
        }
        String canon = canonicalId(id).toLowerCase(Locale.ROOT);
        if (BUNDLED_META.containsKey(canon)) {
            return BUNDLED_META.get(canon);
        }
        PrefabEngine.PrefabMeta meta = null;
        try (InputStream in = PrefabStore.class.getResourceAsStream("/p2s_default_prefabs/" + canon + ".toml")) {
            if (in != null) {
                meta = PrefabEngine.parsePrefabToml(new String(readAllBytes(in), StandardCharsets.UTF_8)).meta;
            }
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed reading bundled prefab {}: {}", canon, e.getMessage());
        }
        BUNDLED_META.put(canon, meta);
        return meta;
    }

    /** True when a prefab file exists for the canonical (path-based) id. */
    public static synchronized boolean exists(String id) {
        ensureBootstrap();
        Path file = resolvePrefabFile(prefabsRoot(), canonicalId(id));
        return file != null && Files.isRegularFile(file);
    }

    public static synchronized void ensureBootstrap() {
        Path root = prefabsRoot();
        try {
            Files.createDirectories(root);
            if (bootstrapped) {
                return;
            }
            Set<String> hidden = readHiddenDefaults(root);
            for (String rel : DEFAULT_PREFAB_RESOURCES) {
                if (hidden.contains(stripToml(rel))) {
                    continue;
                }
                copyDefault(root, rel);
            }
            bootstrapped = true;
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed bootstrapping prefabs in {}: {}", root, e.getMessage());
        }
    }

    /**
     * Un-hides every deleted built-in prefab and re-copies any missing built-in file. Existing (possibly edited)
     * files are never overwritten. Returns the number of built-in files restored.
     */
    public static synchronized int restoreDefaults() {
        Path root = prefabsRoot();
        int restored = 0;
        try {
            Files.createDirectories(root);
            writeHiddenDefaults(root, new LinkedHashSet<String>());
            for (String rel : DEFAULT_PREFAB_RESOURCES) {
                if (copyDefault(root, rel)) {
                    restored++;
                }
            }
            bootstrapped = true;
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed restoring default prefabs in {}: {}", root, e.getMessage());
        }
        revision++;
        return restored;
    }

    public static synchronized List<PrefabSummary> listPrefabs(String categoryFilter, String query) {
        ensureBootstrap();
        Path root = prefabsRoot();
        String cat = categoryFilter == null ? "" : categoryFilter.trim().toLowerCase(Locale.ROOT);
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        List<PrefabSummary> out = new ArrayList<>();
        if (!Files.exists(root)) {
            return out;
        }
        try (Stream<Path> stream = Files.walk(root, 3)) {
            List<Path> files = stream
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".toml"))
                    .collect(Collectors.toList());
            for (Path file : files) {
                PrefabEntry entry = readEntryFromPath(root, file);
                if (entry == null) continue;
                PrefabSummary s = entry.summary();
                if (!cat.isEmpty() && !"all".equals(cat) && !cat.equals(s.category().toLowerCase(Locale.ROOT))) {
                    continue;
                }
                if (!q.isEmpty() && !matchesQuery(s, q)) {
                    continue;
                }
                out.add(s);
            }
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed listing prefabs: {}", e.getMessage());
        }
        out.sort(Comparator.comparing(PrefabSummary::category).thenComparing(PrefabSummary::id));
        return out;
    }

    /** Reads a prefab by its canonical path id ({@code category/name}); a bare unique name is also accepted. */
    public static synchronized PrefabEntry readPrefab(String rawId) {
        ensureBootstrap();
        String canon = canonicalId(rawId);
        if (canon.isEmpty()) {
            return null;
        }
        Path root = prefabsRoot();
        Path file = resolvePrefabFile(root, canon);
        if (file == null || !Files.isRegularFile(file)) {
            file = null;
            if (!canon.contains("/")) {
                // Convenience: bare name -> unique category/name match
                String suffix = "/" + canon.toLowerCase(Locale.ROOT);
                for (PrefabSummary s : listPrefabs("", "")) {
                    if (s.id().toLowerCase(Locale.ROOT).endsWith(suffix)) {
                        if (file != null) {
                            return null; // ambiguous
                        }
                        file = resolvePrefabFile(root, s.id());
                    }
                }
            }
        }
        if (file == null || !Files.isRegularFile(file)) {
            return null;
        }
        return readEntryFromPath(root, file);
    }

    /**
     * User-driven save (Knowledge Hub editor): overwrites existing files, including edited built-ins.
     * Equivalent to {@code savePrefab(rawId, rawToml, true, true)}.
     */
    public static synchronized PrefabEntry savePrefab(String rawId, String rawToml) {
        return savePrefab(rawId, rawToml, true, true);
    }

    /**
     * Saves a prefab under its canonical path id; the {@code [prefab]} header's {@code id}/{@code category} are
     * rewritten to match the path.
     *
     * @param overwrite             when false, an existing id is rejected with an "already exists" error
     * @param allowBuiltinOverwrite when false (agent saves), built-in ids are always rejected
     * @throws IllegalArgumentException for empty TOML, invalid ids, or protected built-in ids
     * @throws IllegalStateException    when the id already exists and {@code overwrite} is false, or on I/O failure
     */
    public static synchronized PrefabEntry savePrefab(String rawId, String rawToml, boolean overwrite,
                                                      boolean allowBuiltinOverwrite) {
        ensureBootstrap();
        if (rawToml == null || P2SBackport.isBlank(rawToml)) {
            throw new IllegalArgumentException("Prefab TOML is empty");
        }
        PrefabEngine.PrefabDocument parsed = PrefabEngine.parsePrefabToml(rawToml);
        String effectiveId = PrefabEngine.normalizePrefabId(
                !P2SBackport.isBlank(rawId) ? rawId : parsed.meta.id, parsed.meta.category);
        if (!allowBuiltinOverwrite && isBuiltin(effectiveId)) {
            String slash = effectiveId.substring(effectiveId.indexOf('/') + 1);
            throw new IllegalArgumentException("Prefab '" + effectiveId + "' is a built-in prefab and cannot be "
                    + "overwritten; save it under a custom id instead, e.g. custom/" + slash);
        }
        Path root = prefabsRoot();
        Path file = resolvePrefabFile(root, effectiveId);
        if (file == null) {
            throw new IllegalArgumentException("Invalid prefab id: " + rawId);
        }
        if (!overwrite && Files.exists(file)) {
            throw new IllegalStateException("Prefab '" + effectiveId + "' already exists; pass overwrite=true to "
                    + "replace it or choose another id");
        }
        String category = effectiveId.substring(0, effectiveId.indexOf('/'));
        String normalizedToml = PrefabEngine.rewritePrefabIdentity(rawToml, effectiveId, category);
        try {
            Files.createDirectories(file.getParent());
            P2SBackport.writeString(file, normalizedToml);
            Set<String> hidden = readHiddenDefaults(root);
            if (hidden.remove(effectiveId)) {
                writeHiddenDefaults(root, hidden);
            }
            revision++;
            return readEntryFromPath(root, file);
        } catch (Exception e) {
            throw new IllegalStateException("Failed saving prefab " + effectiveId + ": " + e.getMessage(), e);
        }
    }

    /** Deletes a prefab by canonical path id. Deleting a built-in records a tombstone so it is not re-bootstrapped. */
    public static synchronized boolean deletePrefab(String rawId) {
        ensureBootstrap();
        Path root = prefabsRoot();
        String canon = canonicalId(rawId);
        Path file = resolvePrefabFile(root, canon);
        if (file == null || !Files.exists(file) || !Files.isRegularFile(file)) {
            return false;
        }
        try {
            boolean deleted = Files.deleteIfExists(file);
            if (deleted) {
                if (isBuiltin(canon)) {
                    Set<String> hidden = readHiddenDefaults(root);
                    hidden.add(canon.toLowerCase(Locale.ROOT));
                    writeHiddenDefaults(root, hidden);
                }
                revision++;
            }
            return deleted;
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed deleting prefab {}: {}", rawId, e.getMessage());
            return false;
        }
    }

    /** Canonical id = relative path without {@code .toml}, forward slashes, no leading slash. */
    static String canonicalId(String rawId) {
        if (rawId == null) {
            return "";
        }
        String norm = rawId.trim().replace('\\', '/');
        while (norm.startsWith("/")) norm = norm.substring(1);
        while (norm.endsWith("/")) norm = norm.substring(0, norm.length() - 1);
        return stripToml(norm);
    }

    private static String stripToml(String rel) {
        return rel.toLowerCase(Locale.ROOT).endsWith(".toml") ? rel.substring(0, rel.length() - 5) : rel;
    }

    private static boolean copyDefault(Path root, String rel) throws Exception {
        Path target = root.resolve(rel);
        if (Files.exists(target)) {
            return false;
        }
        String resPath = "/p2s_default_prefabs/" + rel;
        try (InputStream in = PrefabStore.class.getResourceAsStream(resPath)) {
            if (in == null) {
                return false;
            }
            Files.createDirectories(target.getParent());
            Files.write(target, readAllBytes(in));
            return true;
        }
    }

    private static Set<String> readHiddenDefaults(Path root) {
        Set<String> out = new LinkedHashSet<>();
        Path file = root.resolve(HIDDEN_DEFAULTS_FILE);
        if (!Files.isRegularFile(file)) {
            return out;
        }
        try {
            String[] ids = GSON.fromJson(P2SBackport.readString(file), String[].class);
            if (ids != null) {
                for (String id : ids) {
                    String canon = canonicalId(id).toLowerCase(Locale.ROOT);
                    if (!canon.isEmpty()) out.add(canon);
                }
            }
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed reading {}: {}", file, e.getMessage());
        }
        return out;
    }

    private static void writeHiddenDefaults(Path root, Set<String> hidden) throws Exception {
        Path file = root.resolve(HIDDEN_DEFAULTS_FILE);
        if (hidden == null || hidden.isEmpty()) {
            Files.deleteIfExists(file);
            return;
        }
        P2SBackport.writeString(file, GSON.toJson(hidden.toArray(new String[0])));
    }

    private static PrefabEntry readEntryFromPath(Path root, Path file) {
        try {
            String raw = P2SBackport.readString(file);
            PrefabEngine.PrefabDocument doc = PrefabEngine.parsePrefabToml(raw);
            String rel = root.relativize(file).toString().replace('\\', '/');
            rel = stripToml(rel);
            // Canonical id is always the path (never meta.id) so list/read/delete agree.
            // Category is the first path segment (save rewrites [prefab] category to match), so grouping,
            // filtering and the id prefix never disagree for hand-copied files.
            String id = rel;
            String cat = rel.contains("/") ? rel.substring(0, rel.indexOf('/'))
                    : PrefabEngine.normalizeCategory(doc.meta.category);
            List<String> paletteKeys = new ArrayList<>();
            if (doc.palette != null) {
                for (Map.Entry<String, String> e : doc.palette.entrySet()) {
                    paletteKeys.add(e.getKey() + "=" + shortBlockName(e.getValue()));
                }
            }
            long updated = Files.getLastModifiedTime(file).toMillis();
            PrefabSummary summary = new PrefabSummary(
                    id,
                    P2SBackport.isBlank(doc.meta.name) ? id : doc.meta.name,
                    cat,
                    doc.meta.tags == null ? P2SBackport.listOf() : new ArrayList<>(doc.meta.tags),
                    doc.meta.description == null ? "" : doc.meta.description,
                    doc.meta.size == null ? new int[]{1, 1, 1} : doc.meta.size,
                    doc.meta.anchor == null ? new int[]{0, 0, 0} : doc.meta.anchor,
                    paletteKeys,
                    updated
            );
            return new PrefabEntry(summary, raw);
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed reading prefab {}: {}", file, e.getMessage());
            return null;
        }
    }

    private static Path resolvePrefabFile(Path root, String rawId) {
        if (root == null || rawId == null || P2SBackport.isBlank(rawId)) {
            return null;
        }
        String norm = rawId.trim().replace('\\', '/');
        while (norm.startsWith("/")) norm = norm.substring(1);
        if (norm.contains("..")) {
            return null;
        }
        if (!norm.endsWith(".toml")) {
            norm = norm + ".toml";
        }
        Path candidate = root.resolve(norm).normalize();
        if (!candidate.startsWith(root.normalize())) {
            return null;
        }
        return candidate;
    }

    private static boolean matchesQuery(PrefabSummary s, String q) {
        if (s.id().toLowerCase(Locale.ROOT).contains(q)) return true;
        if (s.name().toLowerCase(Locale.ROOT).contains(q)) return true;
        if (s.category().toLowerCase(Locale.ROOT).contains(q)) return true;
        if (s.description().toLowerCase(Locale.ROOT).contains(q)) return true;
        for (String tag : s.tags()) {
            if (tag != null && tag.toLowerCase(Locale.ROOT).contains(q)) return true;
        }
        return false;
    }

    private static String shortBlockName(String spec) {
        if (spec == null) return "";
        String s = spec.trim();
        if (s.startsWith("minecraft:")) s = s.substring("minecraft:".length());
        int br = s.indexOf('[');
        return br >= 0 ? s.substring(0, br) : s;
    }

    private static byte[] readAllBytes(InputStream in) throws Exception {
        java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
        byte[] tmp = new byte[4096];
        int n;
        while ((n = in.read(tmp)) != -1) {
            buf.write(tmp, 0, n);
        }
        return buf.toByteArray();
    }
}
