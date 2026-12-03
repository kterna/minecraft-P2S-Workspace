package com.p2s.store;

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
import java.util.List;
import java.util.Locale;
import java.util.Map;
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

    private static Path cachedRoot;
    private static boolean bootstrapped;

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

    public static synchronized void ensureBootstrap() {
        Path root = prefabsRoot();
        try {
            Files.createDirectories(root);
            if (bootstrapped) {
                return;
            }
            for (String rel : DEFAULT_PREFAB_RESOURCES) {
                Path target = root.resolve(rel);
                if (Files.exists(target)) {
                    continue;
                }
                String resPath = "/p2s_default_prefabs/" + rel;
                try (InputStream in = PrefabStore.class.getResourceAsStream(resPath)) {
                    if (in == null) {
                        continue;
                    }
                    Files.createDirectories(target.getParent());
                    byte[] bytes = readAllBytes(in);
                    Files.write(target, bytes);
                }
            }
            bootstrapped = true;
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed bootstrapping prefabs in {}: {}", root, e.getMessage());
        }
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

    public static synchronized PrefabEntry readPrefab(String rawId) {
        ensureBootstrap();
        if (rawId == null || P2SBackport.isBlank(rawId)) {
            return null;
        }
        Path root = prefabsRoot();
        Path file = resolvePrefabFile(root, rawId);
        if (file == null || !Files.exists(file) || !Files.isRegularFile(file)) {
            // Fallback search by exact meta id or basename
            for (PrefabSummary s : listPrefabs("", "")) {
                if (s.id().equalsIgnoreCase(rawId.trim())
                        || s.id().endsWith("/" + rawId.trim().toLowerCase(Locale.ROOT))) {
                    file = resolvePrefabFile(root, s.id());
                    break;
                }
            }
        }
        if (file == null || !Files.exists(file) || !Files.isRegularFile(file)) {
            return null;
        }
        return readEntryFromPath(root, file);
    }

    public static synchronized PrefabEntry savePrefab(String rawId, String rawToml) {
        ensureBootstrap();
        if (rawToml == null || P2SBackport.isBlank(rawToml)) {
            throw new IllegalArgumentException("Prefab TOML is empty");
        }
        PrefabEngine.PrefabDocument parsed = PrefabEngine.parsePrefabToml(rawToml);
        String effectiveId = !P2SBackport.isBlank(rawId)
                ? PrefabEngine.normalizePrefabId(rawId, parsed.meta.category)
                : PrefabEngine.normalizePrefabId(parsed.meta.id, parsed.meta.category);
        Path root = prefabsRoot();
        Path file = resolvePrefabFile(root, effectiveId);
        if (file == null) {
            throw new IllegalArgumentException("Invalid prefab id: " + rawId);
        }
        try {
            Files.createDirectories(file.getParent());
            P2SBackport.writeString(file, rawToml);
            return readEntryFromPath(root, file);
        } catch (Exception e) {
            throw new IllegalStateException("Failed saving prefab " + effectiveId + ": " + e.getMessage(), e);
        }
    }

    public static synchronized boolean deletePrefab(String rawId) {
        ensureBootstrap();
        Path root = prefabsRoot();
        Path file = resolvePrefabFile(root, rawId);
        if (file == null || !Files.exists(file) || !Files.isRegularFile(file)) {
            return false;
        }
        try {
            return Files.deleteIfExists(file);
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed deleting prefab {}: {}", rawId, e.getMessage());
            return false;
        }
    }

    private static PrefabEntry readEntryFromPath(Path root, Path file) {
        try {
            String raw = P2SBackport.readString(file);
            PrefabEngine.PrefabDocument doc = PrefabEngine.parsePrefabToml(raw);
            String rel = root.relativize(file).toString().replace('\\', '/');
            if (rel.endsWith(".toml")) {
                rel = rel.substring(0, rel.length() - 5);
            }
            String id = P2SBackport.isBlank(doc.meta.id) ? rel : doc.meta.id;
            String cat = doc.meta.category;
            if (P2SBackport.isBlank(cat) && rel.contains("/")) {
                cat = PrefabEngine.normalizeCategory(rel.substring(0, rel.indexOf('/')));
            }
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
