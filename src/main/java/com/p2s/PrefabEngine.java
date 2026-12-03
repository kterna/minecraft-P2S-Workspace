package com.p2s;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.p2s.compat.P2SGameCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Shared Prefab codec, semantic palette inferrer, world extractor, and 16-version BlockState
 * rotation/mirror transformer for the Reusable Building Component Library.
 */
public final class PrefabEngine {
    public static final int MAX_EXTRACT_VOLUME = 32_768;

    private PrefabEngine() {
    }

    public static final class PrefabMeta {
        public String id = "";
        public String name = "";
        public String category = "custom";
        public List<String> tags = new ArrayList<>();
        public String description = "";
        public int[] size = new int[]{1, 1, 1};
        public int[] anchor = new int[]{0, 0, 0};
        public String frontFacing = "south";
    }

    public static final class PrefabDocument {
        public PrefabMeta meta = new PrefabMeta();
        public Map<String, String> palette = new LinkedHashMap<>();
        public List<WorkspaceTomlCodec.WorkspacePart> parts = new ArrayList<>();
    }

    // ---------------------------------------------------------------- Prefab TOML Parse / Write

    public static PrefabDocument parsePrefabToml(String rawToml) {
        String text = rawToml == null ? "" : rawToml.replace("\r\n", "\n").replace('\r', '\n');
        PrefabDocument doc = new PrefabDocument();
        StringBuilder body = new StringBuilder();
        body.append("format_version = 1\n[workspace]\nname = \"prefab\"\n\n");

        boolean inPrefab = false;
        String[] lines = text.split("\n", -1);
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.equals("[prefab]")) {
                inPrefab = true;
                continue;
            }
            if (trimmed.startsWith("[")) {
                inPrefab = false;
                // Skip duplicate [workspace] header if present; keep [palette] and [[part]]
                if (trimmed.equals("[workspace]")) {
                    continue;
                }
                body.append(line).append('\n');
                continue;
            }
            if (inPrefab) {
                if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                    continue;
                }
                int eq = trimmed.indexOf('=');
                if (eq <= 0) {
                    continue;
                }
                String key = trimmed.substring(0, eq).trim().toLowerCase(Locale.ROOT);
                String val = stripInlineComment(trimmed.substring(eq + 1).trim());
                if ("id".equals(key)) {
                    doc.meta.id = unquote(val);
                } else if ("name".equals(key)) {
                    doc.meta.name = unquote(val);
                } else if ("category".equals(key)) {
                    doc.meta.category = normalizeCategory(unquote(val));
                } else if ("description".equals(key)) {
                    doc.meta.description = unquote(val);
                } else if ("front_facing".equals(key)) {
                    doc.meta.frontFacing = unquote(val);
                } else if ("tags".equals(key)) {
                    doc.meta.tags = parseStringArray(val);
                } else if ("size".equals(key)) {
                    int[] arr = parseIntTriple(val);
                    if (arr != null) doc.meta.size = arr;
                } else if ("anchor".equals(key)) {
                    int[] arr = parseIntTriple(val);
                    if (arr != null) doc.meta.anchor = arr;
                }
            } else {
                if (!trimmed.startsWith("format_version")) {
                    body.append(line).append('\n');
                }
            }
        }

        WorkspaceTomlCodec.WorkspaceTomlDocument parsed = WorkspaceTomlCodec.parse(body.toString());
        if (parsed != null) {
            if (parsed.palette != null) {
                doc.palette.putAll(parsed.palette);
            }
            if (parsed.parts != null) {
                doc.parts.addAll(parsed.parts);
            }
        }
        if (P2SBackport.isBlank(doc.meta.name) && !P2SBackport.isBlank(doc.meta.id)) {
            int slash = doc.meta.id.lastIndexOf('/');
            doc.meta.name = slash >= 0 ? doc.meta.id.substring(slash + 1) : doc.meta.id;
        }
        return doc;
    }

    public static String writePrefabToml(PrefabDocument doc) {
        PrefabDocument d = doc == null ? new PrefabDocument() : doc;
        PrefabMeta m = d.meta == null ? new PrefabMeta() : d.meta;
        StringBuilder sb = new StringBuilder();
        sb.append("[prefab]\n");
        sb.append("id = ").append(tomlString(m.id)).append('\n');
        sb.append("name = ").append(tomlString(m.name)).append('\n');
        sb.append("category = ").append(tomlString(normalizeCategory(m.category))).append('\n');
        sb.append("tags = ").append(tomlStringArray(m.tags)).append('\n');
        sb.append("size = ").append(tomlIntTriple(m.size)).append('\n');
        sb.append("anchor = ").append(tomlIntTriple(m.anchor)).append('\n');
        if (!P2SBackport.isBlank(m.frontFacing)) {
            sb.append("front_facing = ").append(tomlString(m.frontFacing)).append('\n');
        }
        if (!P2SBackport.isBlank(m.description)) {
            sb.append("description = ").append(tomlString(m.description)).append('\n');
        }
        sb.append('\n');

        WorkspaceTomlCodec.WorkspaceTomlDocument ws = new WorkspaceTomlCodec.WorkspaceTomlDocument();
        ws.formatVersion = WorkspaceTomlCodec.FORMAT_VERSION;
        ws.workspace = new WorkspaceTomlCodec.WorkspaceHeader();
        ws.palette = d.palette == null ? new LinkedHashMap<String, String>() : new LinkedHashMap<>(d.palette);
        ws.parts = d.parts == null ? new ArrayList<WorkspaceTomlCodec.WorkspacePart>() : d.parts;
        String body = WorkspaceTomlCodec.write(ws);
        int palIdx = body.indexOf("[palette]");
        if (palIdx >= 0) {
            sb.append(body.substring(palIdx));
        } else {
            sb.append("[palette]\n");
        }
        return sb.toString();
    }

    // ---------------------------------------------------------------- Palette Resolution & Semantic Inference

    /**
     * Resolves a block expression supporting:
     * <ul>
     *   <li>direct block IDs: {@code minecraft:oak_stairs[facing=north]}</li>
     *   <li>palette keys: {@code wall}</li>
     *   <li>palette keys with property overrides: {@code stairs[facing=north,half=top]}</li>
     * </ul>
     */
    public static String resolveBlockExpression(String rawBlock, Map<String, String> palette) {
        if (rawBlock == null) {
            return "";
        }
        String trimmed = rawBlock.trim();
        if (trimmed.isEmpty() || palette == null || palette.isEmpty()) {
            return trimmed;
        }
        if (palette.containsKey(trimmed)) {
            return palette.get(trimmed);
        }
        int bracket = trimmed.indexOf('[');
        if (bracket > 0 && trimmed.endsWith("]")) {
            String key = trimmed.substring(0, bracket).trim();
            String suffix = trimmed.substring(bracket);
            if (palette.containsKey(key)) {
                String base = palette.get(key);
                if (base == null) {
                    return trimmed;
                }
                base = base.trim();
                int baseBracket = base.indexOf('[');
                if (baseBracket < 0) {
                    return base + suffix;
                }
                // Merge base properties + suffix overrides
                String baseId = base.substring(0, baseBracket);
                Map<String, String> props = parseStateProps(base.substring(baseBracket));
                props.putAll(parseStateProps(suffix));
                return formatStateProps(baseId, props);
            }
        }
        return trimmed;
    }

    /** Infers readable semantic palette keys (pillar, wall, roof, glass, door, light, trim, stairs, etc.). */
    public static Map<String, String> inferSemanticPaletteKeys(Map<String, Integer> blockIdCounts) {
        List<Map.Entry<String, Integer>> sorted = new ArrayList<>(blockIdCounts.entrySet());
        Collections.sort(sorted, new Comparator<Map.Entry<String, Integer>>() {
            @Override
            public int compare(Map.Entry<String, Integer> a, Map.Entry<String, Integer> b) {
                int cmp = Integer.compare(b.getValue(), a.getValue());
                return cmp != 0 ? cmp : a.getKey().compareTo(b.getKey());
            }
        });
        Map<String, String> blockIdToKey = new LinkedHashMap<>();
        Set<String> usedKeys = new HashSet<>();
        for (Map.Entry<String, Integer> entry : sorted) {
            String id = entry.getKey();
            String base = suggestSemanticKey(id, usedKeys);
            String key = uniqueKey(base, usedKeys);
            usedKeys.add(key);
            blockIdToKey.put(id, key);
        }
        return blockIdToKey;
    }

    private static String suggestSemanticKey(String fullId, Set<String> usedKeys) {
        String name = fullId == null ? "" : fullId.toLowerCase(Locale.ROOT);
        int colon = name.indexOf(':');
        if (colon >= 0) {
            name = name.substring(colon + 1);
        }
        if (name.contains("glass")) return "glass";
        if (name.endsWith("_door")) return "door";
        if (name.endsWith("_trapdoor")) return "shutter";
        if (name.contains("lantern") || name.contains("torch") || name.contains("glowstone")
                || name.contains("sea_lantern") || name.contains("redstone_lamp") || name.contains("shroomlight")) {
            return "light";
        }
        if (name.endsWith("_log") || name.endsWith("_wood") || name.endsWith("_stem") || name.endsWith("_pillar")) {
            return "frame";
        }
        if (name.endsWith("_stairs")) return "stairs";
        if (name.endsWith("_slab")) return "slab";
        if (name.endsWith("_fence") || name.endsWith("_fence_gate") || name.endsWith("_wall") || name.equals("iron_bars") || name.equals("chain")) {
            return "trim";
        }
        if (name.endsWith("_leaves") || name.contains("flower") || name.contains("moss") || name.contains("vine")
                || name.contains("azalea") || name.contains("fern") || name.contains("grass")) {
            return "foliage";
        }
        if (name.contains("bed") || name.contains("bookshelf") || name.contains("barrel") || name.contains("chest")
                || name.contains("furnace") || name.contains("crafting_table") || name.contains("campfire")) {
            return "fixture";
        }
        if (!usedKeys.contains("wall")) return "wall";
        if (!usedKeys.contains("accent")) return "accent";
        if (!usedKeys.contains("base")) return "base";
        String clean = name.replaceAll("[^a-z0-9_]", "_");
        return clean.isEmpty() ? "mat" : clean;
    }

    private static String uniqueKey(String base, Set<String> used) {
        if (!used.contains(base)) {
            return base;
        }
        int n = 2;
        while (used.contains(base + "_" + n)) {
            n++;
        }
        return base + "_" + n;
    }

    // ---------------------------------------------------------------- Pure 3D Point & Axis Transform

    public static int normalizeQuarterTurns(int rotateDegrees) {
        int norm = ((rotateDegrees % 360) + 360) % 360;
        if (norm == 90) return 1;
        if (norm == 180) return 2;
        if (norm == 270) return 3;
        return 0;
    }

    public static String normalizeMirror(String rawMirror) {
        if (rawMirror == null) return "none";
        String m = rawMirror.trim().toLowerCase(Locale.ROOT);
        if ("x".equals(m) || "z".equals(m)) return m;
        return "none";
    }

    /**
     * Applies mirror (around component bbox) followed by clockwise Y rotation (matching MC Rotation.CLOCKWISE_90),
     * then shifts so {@code anchor} lands exactly on {@code at}.
     */
    public static int[] transformPoint(int[] p, int[] size, int[] anchor, int[] at, int quarterTurns, String mirror) {
        int[] tp = applyLinear(p, size, quarterTurns, mirror);
        int[] ta = applyLinear(anchor == null ? new int[]{0, 0, 0} : anchor, size, quarterTurns, mirror);
        return new int[]{
                tp[0] - ta[0] + at[0],
                tp[1] - ta[1] + at[1],
                tp[2] - ta[2] + at[2]
        };
    }

    private static int[] applyLinear(int[] p, int[] size, int quarterTurns, String mirror) {
        int sx = size != null && size.length == 3 ? Math.max(1, size[0]) : 1;
        int sz = size != null && size.length == 3 ? Math.max(1, size[2]) : 1;
        int x = p[0];
        int y = p[1];
        int z = p[2];
        if ("x".equals(mirror)) {
            x = (sx - 1) - x;
        } else if ("z".equals(mirror)) {
            z = (sz - 1) - z;
        }
        int rx;
        int rz;
        switch (quarterTurns & 3) {
            case 1: // 90 deg CW: (x, z) -> (-z, x)
                rx = -z;
                rz = x;
                break;
            case 2: // 180 deg: (x, z) -> (-x, -z)
                rx = -x;
                rz = -z;
                break;
            case 3: // 270 deg CW: (x, z) -> (z, -x)
                rx = z;
                rz = -x;
                break;
            default:
                rx = x;
                rz = z;
                break;
        }
        return new int[]{rx, y, rz};
    }

    public static String transformPlaneAxis(String axis, int quarterTurns) {
        if (axis == null) return "";
        String norm = axis.trim().toLowerCase(Locale.ROOT);
        if ((quarterTurns & 1) == 1) {
            if ("x".equals(norm)) return "z";
            if ("z".equals(norm)) return "x";
        }
        return norm;
    }

    // ---------------------------------------------------------------- Server Bridge Handlers

    /**
     * Server-side handler for {@code extract_prefab}: reads non-air world blocks in a box,
     * normalizes to (0,0,0), infers semantic palette keys, runs greedy 3D merging, and returns
     * ready-to-save Prefab TOML.
     */
    static JsonObject handleExtractPrefab(ServerPlayer player, ProjectPersistence.ProjectRecord project, JsonObject args) {
        ServerLevel level = P2SGameCompat.serverLevel(player);
        if (level == null) {
            return error("extract_prefab", "Server world is unavailable");
        }
        int[] from;
        int[] to;
        try {
            if (args != null && args.has("from") && args.has("to")) {
                from = vec(args, "from");
                to = vec(args, "to");
            } else {
                SelectionManager.Selection sel = SelectionManager.get(player.getUUID());
                if (sel != null && sel.isComplete()) {
                    BlockPos p1 = sel.pos1();
                    BlockPos p2 = sel.pos2();
                    from = new int[]{Math.min(p1.getX(), p2.getX()), Math.min(p1.getY(), p2.getY()), Math.min(p1.getZ(), p2.getZ())};
                    to = new int[]{Math.max(p1.getX(), p2.getX()), Math.max(p1.getY(), p2.getY()), Math.max(p1.getZ(), p2.getZ())};
                } else if (project != null && project.boundsOrigin != null && project.boundsSize != null) {
                    from = new int[]{project.boundsOrigin.x, project.boundsOrigin.y, project.boundsOrigin.z};
                    to = new int[]{project.boundsOrigin.x + project.boundsSize.x - 1,
                            project.boundsOrigin.y + project.boundsSize.y - 1,
                            project.boundsOrigin.z + project.boundsSize.z - 1};
                } else {
                    return error("extract_prefab", "No selection, project bounds, or from/to coordinates provided");
                }
            }
        } catch (RuntimeException ex) {
            return error("extract_prefab", "Invalid extraction region: " + ex.getMessage());
        }

        int minX = Math.min(from[0], to[0]);
        int minY = Math.min(from[1], to[1]);
        int minZ = Math.min(from[2], to[2]);
        int maxX = Math.max(from[0], to[0]);
        int maxY = Math.max(from[1], to[1]);
        int maxZ = Math.max(from[2], to[2]);

        long dxL = (long) maxX - (long) minX + 1L;
        long dyL = (long) maxY - (long) minY + 1L;
        long dzL = (long) maxZ - (long) minZ + 1L;
        if (dxL <= 0 || dyL <= 0 || dzL <= 0 || dxL * dyL > MAX_EXTRACT_VOLUME || dxL * dyL * dzL > MAX_EXTRACT_VOLUME) {
            return error("extract_prefab", "Prefab extraction region exceeds max volume " + MAX_EXTRACT_VOLUME);
        }

        List<WorldCaptureEngine.VoxelEntry> rawVoxels = new ArrayList<>();
        Map<String, Integer> blockIdCounts = new LinkedHashMap<>();
        int tightMinX = Integer.MAX_VALUE, tightMinY = Integer.MAX_VALUE, tightMinZ = Integer.MAX_VALUE;
        int tightMaxX = Integer.MIN_VALUE, tightMaxY = Integer.MIN_VALUE, tightMaxZ = Integer.MIN_VALUE;
        int unloaded = 0;

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int wy = minY; wy <= maxY; wy++) {
            for (int wz = minZ; wz <= maxZ; wz++) {
                for (int wx = minX; wx <= maxX; wx++) {
                    cursor.set(wx, wy, wz);
                    if (!level.isLoaded(cursor)) {
                        unloaded++;
                        continue;
                    }
                    BlockState state = level.getBlockState(cursor);
                    if (state == null || state.isAir()) {
                        continue;
                    }
                    String blockId = P2SGameCompat.blockId(state);
                    Map<String, String> allProps = P2SGameCompat.statePropertyValues(state);
                    Map<String, String> defProps = P2SGameCompat.statePropertyValues(state.getBlock().defaultBlockState());
                    String compact = formatCompactCommonProps(blockId, allProps, defProps);
                    String canonical = BlockStateSupport.formatCanonical(state);

                    rawVoxels.add(new WorldCaptureEngine.VoxelEntry(wx, wy, wz, blockId, allProps, compact, canonical));
                    blockIdCounts.merge(blockId, 1, Integer::sum);
                    if (wx < tightMinX) tightMinX = wx;
                    if (wy < tightMinY) tightMinY = wy;
                    if (wz < tightMinZ) tightMinZ = wz;
                    if (wx > tightMaxX) tightMaxX = wx;
                    if (wy > tightMaxY) tightMaxY = wy;
                    if (wz > tightMaxZ) tightMaxZ = wz;
                }
            }
        }
        if (unloaded > 0) {
            return error("extract_prefab", "Region contains " + unloaded + " unloaded blocks");
        }
        if (rawVoxels.isEmpty()) {
            return error("extract_prefab", "No non-air blocks found in the extraction region");
        }

        int sx = tightMaxX - tightMinX + 1;
        int sy = tightMaxY - tightMinY + 1;
        int sz = tightMaxZ - tightMinZ + 1;

        List<WorldCaptureEngine.VoxelEntry> normVoxels = new ArrayList<>(rawVoxels.size());
        for (WorldCaptureEngine.VoxelEntry v : rawVoxels) {
            normVoxels.add(new WorldCaptureEngine.VoxelEntry(
                    v.x - tightMinX, v.y - tightMinY, v.z - tightMinZ,
                    v.blockId, v.properties, v.compactSpec, v.fullSpec));
        }

        // Reuse WorldCaptureEngine greedy 3D merger
        WorldCaptureEngine.CaptureResult captured = WorldCaptureEngine.buildCaptureScriptAndToml(
                0, 0, 0, sx, sy, sz, normVoxels);

        // Map raw blockIds -> readable semantic palette keys and rewrite actions to use semanticKey[props]
        Map<String, String> blockIdToSemKey = inferSemanticPaletteKeys(blockIdCounts);
        Map<String, String> semanticPalette = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : blockIdToSemKey.entrySet()) {
            semanticPalette.put(e.getValue(), e.getKey());
        }

        WorkspaceTomlCodec.WorkspaceTomlDocument parsedCap = WorkspaceTomlCodec.parse(captured.toml);
        List<WorkspaceTomlCodec.WorkspacePart> rewrittenParts = new ArrayList<>();
        if (parsedCap != null && parsedCap.parts != null) {
            for (WorkspaceTomlCodec.WorkspacePart part : parsedCap.parts) {
                if (part == null || part.actions == null || part.actions.isEmpty()) continue;
                WorkspaceTomlCodec.WorkspacePart outPart = new WorkspaceTomlCodec.WorkspacePart();
                outPart.name = P2SBackport.isBlank(part.name) ? "structure" : part.name;
                outPart.priority = part.priority;
                outPart.actions = new ArrayList<>();
                for (WorkspaceTomlCodec.WorkspaceAction a : part.actions) {
                    if (a == null) continue;
                    WorkspaceTomlCodec.WorkspaceAction copy = copyAction(a);
                    String spec = resolveBlockExpression(a.block, parsedCap.palette);
                    copy.block = rewriteToSemanticBlockExpr(spec, blockIdToSemKey);
                    outPart.actions.add(copy);
                }
                rewrittenParts.add(outPart);
            }
        }

        String rawId = args != null && args.has("id") && !args.get("id").isJsonNull() ? args.get("id").getAsString() : "";
        String category = args != null && args.has("category") && !args.get("category").isJsonNull()
                ? normalizeCategory(args.get("category").getAsString()) : "custom";
        String id = normalizePrefabId(rawId, category);
        String name = args != null && args.has("name") && !args.get("name").isJsonNull()
                && !P2SBackport.isBlank(args.get("name").getAsString())
                ? args.get("name").getAsString().trim()
                : prettifyName(id);
        String description = args != null && args.has("description") && !args.get("description").isJsonNull()
                ? args.get("description").getAsString().trim()
                : "Extracted from world (" + sx + "x" + sy + "x" + sz + ", " + rawVoxels.size() + " blocks)";
        List<String> tags = new ArrayList<>();
        if (args != null && args.has("tags") && args.get("tags").isJsonArray()) {
            for (JsonElement el : args.getAsJsonArray("tags")) {
                if (el != null && el.isJsonPrimitive()) {
                    String t = el.getAsString().trim();
                    if (!t.isEmpty() && !tags.contains(t)) tags.add(t);
                }
            }
        }
        if (tags.isEmpty()) {
            tags.add(category);
            tags.add("extracted");
        }

        PrefabDocument prefab = new PrefabDocument();
        prefab.meta.id = id;
        prefab.meta.name = name;
        prefab.meta.category = category;
        prefab.meta.tags = tags;
        prefab.meta.size = new int[]{sx, sy, sz};
        prefab.meta.anchor = new int[]{sx / 2, 0, sz / 2};
        prefab.meta.frontFacing = "south";
        prefab.meta.description = description;
        prefab.palette = semanticPalette;
        prefab.parts = rewrittenParts;

        String prefabToml = writePrefabToml(prefab);

        JsonObject out = new JsonObject();
        out.addProperty("ok", true);
        out.addProperty("tool", "extract_prefab");
        out.addProperty("id", id);
        out.addProperty("name", name);
        out.addProperty("category", category);
        out.add("size", arr(sx, sy, sz));
        out.add("anchor", arr(prefab.meta.anchor[0], prefab.meta.anchor[1], prefab.meta.anchor[2]));
        out.addProperty("non_air", rawVoxels.size());
        out.addProperty("action_count", captured.actionCount);
        JsonObject palJson = new JsonObject();
        for (Map.Entry<String, String> e : semanticPalette.entrySet()) {
            palJson.addProperty(e.getKey(), e.getValue());
        }
        out.add("palette", palJson);
        out.addProperty("toml", prefabToml);
        return out;
    }

    /**
     * Server-side handler for {@code transform_prefab}: parses prefab TOML, applies palette overrides,
     * validates and transforms every BlockState via MC's native {@code mirrorBlockState} / {@code rotateBlockState},
     * transforms coordinates to workspace-relative positions, and returns a merged {@code WorkspacePart} TOML snippet.
     */
    static JsonObject handleTransformPrefab(JsonObject args) {
        if (args == null || !args.has("toml") || args.get("toml").isJsonNull()) {
            return error("transform_prefab", "Missing prefab TOML");
        }
        String rawToml = args.get("toml").getAsString();
        PrefabDocument doc;
        try {
            doc = parsePrefabToml(rawToml);
        } catch (RuntimeException ex) {
            return error("transform_prefab", "Failed to parse prefab TOML: " + ex.getMessage());
        }
        if (doc.parts == null || doc.parts.isEmpty()) {
            return error("transform_prefab", "Prefab has no [[part]] actions");
        }

        int[] at;
        try {
            at = args.has("at") ? vec(args, "at") : new int[]{0, 0, 0};
        } catch (RuntimeException ex) {
            return error("transform_prefab", ex.getMessage());
        }
        int rotateDeg = args.has("rotate") && !args.get("rotate").isJsonNull() ? args.get("rotate").getAsInt() : 0;
        int turns = normalizeQuarterTurns(rotateDeg);
        String mirror = normalizeMirror(args.has("mirror") && !args.get("mirror").isJsonNull() ? args.get("mirror").getAsString() : "none");
        String partName = args.has("part_name") && !args.get("part_name").isJsonNull()
                && !P2SBackport.isBlank(args.get("part_name").getAsString())
                ? args.get("part_name").getAsString().trim()
                : ("prefab_" + slugify(doc.meta.id));
        int priority = args.has("priority") && !args.get("priority").isJsonNull() ? args.get("priority").getAsInt() : 20;

        Map<String, String> mergedPalette = new LinkedHashMap<>(doc.palette);
        if (args.has("palette_override") && args.get("palette_override").isJsonObject()) {
            for (Map.Entry<String, JsonElement> e : args.getAsJsonObject("palette_override").entrySet()) {
                if (e.getKey() != null && !P2SBackport.isBlank(e.getKey()) && e.getValue() != null && e.getValue().isJsonPrimitive()) {
                    mergedPalette.put(e.getKey().trim(), e.getValue().getAsString().trim());
                }
            }
        }

        List<WorkspaceTomlCodec.WorkspacePart> sortedParts = new ArrayList<>(doc.parts);
        Collections.sort(sortedParts, new Comparator<WorkspaceTomlCodec.WorkspacePart>() {
            @Override
            public int compare(WorkspaceTomlCodec.WorkspacePart a, WorkspaceTomlCodec.WorkspacePart b) {
                return Integer.compare(a == null ? 0 : a.priority, b == null ? 0 : b.priority);
            }
        });

        WorkspaceTomlCodec.WorkspacePart outPart = new WorkspaceTomlCodec.WorkspacePart();
        outPart.name = partName;
        outPart.priority = priority;
        outPart.actions = new ArrayList<>();

        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;

        for (WorkspaceTomlCodec.WorkspacePart srcPart : sortedParts) {
            if (srcPart == null || srcPart.actions == null) continue;
            for (WorkspaceTomlCodec.WorkspaceAction srcAction : srcPart.actions) {
                if (srcAction == null) continue;
                String resolvedSpec = resolveBlockExpression(srcAction.block, mergedPalette);
                BlockStateSupport.RawParseResult parsedState = P2SGameCompat.parseBlockStateRaw(resolvedSpec);
                if (parsedState == null || parsedState.state() == null) {
                    return error("transform_prefab", "Invalid block '" + resolvedSpec + "' in prefab '"
                            + doc.meta.id + "': " + (parsedState == null ? "parse failed" : parsedState.error()));
                }
                BlockState state = parsedState.state();
                if (!P2SBackport.isBlank(srcAction.facing)) {
                    BlockStateSupport.FacingResult fr = P2SGameCompat.applyFacingStrict(state, srcAction.facing);
                    if (fr == null || !fr.ok() || fr.state() == null) {
                        return error("transform_prefab", "Invalid facing '" + srcAction.facing + "' for '" + resolvedSpec + "'");
                    }
                    state = fr.state();
                }
                if (!"none".equals(mirror)) {
                    state = P2SGameCompat.mirrorBlockState(state, mirror);
                }
                if (turns != 0) {
                    state = P2SGameCompat.rotateBlockState(state, turns);
                }
                String finalBlock = compactTransformedState(state);

                WorkspaceTomlCodec.WorkspaceAction outAct = new WorkspaceTomlCodec.WorkspaceAction();
                outAct.type = srcAction.type;
                outAct.block = finalBlock;
                outAct.mode = srcAction.mode;
                outAct.axis = "plane".equalsIgnoreCase(srcAction.type) ? transformPlaneAxis(srcAction.axis, turns) : srcAction.axis;
                outAct.facing = null;

                if (srcAction.from != null && srcAction.to != null && srcAction.from.size() == 3 && srcAction.to.size() == 3) {
                    int[] tf = transformPoint(toIntArray(srcAction.from), doc.meta.size, doc.meta.anchor, at, turns, mirror);
                    int[] tt = transformPoint(toIntArray(srcAction.to), doc.meta.size, doc.meta.anchor, at, turns, mirror);
                    if ("line".equalsIgnoreCase(srcAction.type)) {
                        outAct.from = toIntList(tf);
                        outAct.to = toIntList(tt);
                    } else {
                        outAct.from = toIntList(new int[]{Math.min(tf[0], tt[0]), Math.min(tf[1], tt[1]), Math.min(tf[2], tt[2])});
                        outAct.to = toIntList(new int[]{Math.max(tf[0], tt[0]), Math.max(tf[1], tt[1]), Math.max(tf[2], tt[2])});
                    }
                    minX = Math.min(minX, Math.min(tf[0], tt[0]));
                    minY = Math.min(minY, Math.min(tf[1], tt[1]));
                    minZ = Math.min(minZ, Math.min(tf[2], tt[2]));
                    maxX = Math.max(maxX, Math.max(tf[0], tt[0]));
                    maxY = Math.max(maxY, Math.max(tf[1], tt[1]));
                    maxZ = Math.max(maxZ, Math.max(tf[2], tt[2]));
                }
                if (srcAction.at != null && !srcAction.at.isEmpty()) {
                    outAct.at = new ArrayList<>(srcAction.at.size());
                    for (List<Integer> pt : srcAction.at) {
                        if (pt == null || pt.size() != 3) continue;
                        int[] tp = transformPoint(toIntArray(pt), doc.meta.size, doc.meta.anchor, at, turns, mirror);
                        outAct.at.add(toIntList(tp));
                        minX = Math.min(minX, tp[0]);
                        minY = Math.min(minY, tp[1]);
                        minZ = Math.min(minZ, tp[2]);
                        maxX = Math.max(maxX, tp[0]);
                        maxY = Math.max(maxY, tp[1]);
                        maxZ = Math.max(maxZ, tp[2]);
                    }
                }
                outPart.actions.add(outAct);
            }
        }

        // Emit clean [[part]] TOML via WorkspaceTomlCodec
        WorkspaceTomlCodec.WorkspaceTomlDocument snippetDoc = new WorkspaceTomlCodec.WorkspaceTomlDocument();
        snippetDoc.workspace = new WorkspaceTomlCodec.WorkspaceHeader();
        snippetDoc.palette = new LinkedHashMap<>();
        snippetDoc.parts = Collections.singletonList(outPart);
        String fullWritten = WorkspaceTomlCodec.write(snippetDoc);
        int partIdx = fullWritten.indexOf("[[part]]");
        String partToml = partIdx >= 0 ? fullWritten.substring(partIdx) : "";

        JsonObject res = new JsonObject();
        res.addProperty("ok", true);
        res.addProperty("tool", "transform_prefab");
        res.addProperty("part_name", partName);
        res.addProperty("action_count", outPart.actions.size());
        res.addProperty("part_toml", partToml);
        if (minX <= maxX) {
            res.add("bounds_min", arr(minX, minY, minZ));
            res.add("bounds_max", arr(maxX, maxY, maxZ));
        }
        return res;
    }

    // ---------------------------------------------------------------- Helpers

    private static String compactTransformedState(BlockState state) {
        String id = P2SGameCompat.blockId(state);
        Map<String, String> all = P2SGameCompat.statePropertyValues(state);
        Map<String, String> def = P2SGameCompat.statePropertyValues(state.getBlock().defaultBlockState());
        Map<String, String> diff = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : all.entrySet()) {
            String d = def.get(e.getKey());
            if (d == null || !d.equals(e.getValue())) {
                diff.put(e.getKey(), e.getValue());
            }
        }
        return diff.isEmpty() ? id : formatStateProps(id, diff);
    }

    private static String formatCompactCommonProps(String blockId, Map<String, String> allProps, Map<String, String> defProps) {
        Map<String, String> kept = new LinkedHashMap<>();
        for (String key : WorldCaptureEngine.COMMON_STATE_KEYS) {
            String val = allProps.get(key);
            if (val == null) continue;
            String defVal = defProps.get(key);
            if (defVal == null || !defVal.equals(val)) {
                kept.put(key, val);
            }
        }
        return kept.isEmpty() ? blockId : formatStateProps(blockId, kept);
    }

    private static String rewriteToSemanticBlockExpr(String spec, Map<String, String> blockIdToSemKey) {
        if (spec == null) return "";
        int br = spec.indexOf('[');
        String id = br >= 0 ? spec.substring(0, br) : spec;
        String suffix = br >= 0 ? spec.substring(br) : "";
        String key = blockIdToSemKey.get(id);
        return key == null ? spec : (key + suffix);
    }

    private static WorkspaceTomlCodec.WorkspaceAction copyAction(WorkspaceTomlCodec.WorkspaceAction src) {
        WorkspaceTomlCodec.WorkspaceAction dst = new WorkspaceTomlCodec.WorkspaceAction();
        dst.type = src.type;
        dst.block = src.block;
        dst.from = src.from == null ? null : new ArrayList<>(src.from);
        dst.to = src.to == null ? null : new ArrayList<>(src.to);
        if (src.at != null) {
            dst.at = new ArrayList<>(src.at.size());
            for (List<Integer> p : src.at) {
                dst.at.add(new ArrayList<>(p));
            }
        }
        dst.mode = src.mode;
        dst.axis = src.axis;
        dst.facing = src.facing;
        return dst;
    }

    private static int[] toIntArray(List<Integer> list) {
        return new int[]{list.get(0), list.get(1), list.get(2)};
    }

    private static List<Integer> toIntList(int[] a) {
        List<Integer> list = new ArrayList<>(3);
        list.add(a[0]);
        list.add(a[1]);
        list.add(a[2]);
        return list;
    }

    private static Map<String, String> parseStateProps(String bracketed) {
        Map<String, String> out = new LinkedHashMap<>();
        if (bracketed == null || bracketed.length() < 2) return out;
        String inner = bracketed.substring(1, bracketed.length() - 1).trim();
        if (inner.isEmpty()) return out;
        for (String part : inner.split(",")) {
            int eq = part.indexOf('=');
            if (eq > 0) {
                out.put(part.substring(0, eq).trim(), part.substring(eq + 1).trim());
            }
        }
        return out;
    }

    private static String formatStateProps(String baseId, Map<String, String> props) {
        if (props == null || props.isEmpty()) return baseId;
        StringBuilder sb = new StringBuilder(baseId).append('[');
        boolean first = true;
        for (Map.Entry<String, String> e : props.entrySet()) {
            if (!first) sb.append(',');
            first = false;
            sb.append(e.getKey()).append('=').append(e.getValue());
        }
        sb.append(']');
        return sb.toString();
    }

    public static String normalizeCategory(String raw) {
        if (raw == null || P2SBackport.isBlank(raw)) return "custom";
        String c = raw.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "");
        return c.isEmpty() ? "custom" : c;
    }

    public static String normalizePrefabId(String rawId, String fallbackCategory) {
        String cat = normalizeCategory(fallbackCategory);
        if (rawId == null || P2SBackport.isBlank(rawId)) {
            return cat + "/prefab-" + (System.currentTimeMillis() % 100000L);
        }
        String clean = rawId.trim().replace('\\', '/');
        while (clean.startsWith("/")) clean = clean.substring(1);
        if (clean.endsWith(".toml")) clean = clean.substring(0, clean.length() - 5);
        String[] segs = clean.split("/");
        if (segs.length >= 2) {
            String c = normalizeCategory(segs[0]);
            String slug = slugify(segs[segs.length - 1]);
            return c + "/" + (slug.isEmpty() ? "prefab" : slug);
        }
        String slug = slugify(clean);
        return cat + "/" + (slug.isEmpty() ? "prefab" : slug);
    }

    public static String slugify(String raw) {
        if (raw == null) return "";
        String s = raw.trim().toLowerCase(Locale.ROOT).replace('/', '_').replaceAll("[^a-z0-9_-]", "-");
        s = s.replaceAll("-+", "-");
        while (s.startsWith("-")) s = s.substring(1);
        while (s.endsWith("-")) s = s.substring(0, s.length() - 1);
        return s;
    }

    private static String prettifyName(String id) {
        if (id == null) return "Prefab";
        int sl = id.lastIndexOf('/');
        String tail = sl >= 0 ? id.substring(sl + 1) : id;
        String[] parts = tail.split("[-_]+");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
        }
        return sb.length() == 0 ? "Prefab" : sb.toString();
    }

    private static String stripInlineComment(String val) {
        boolean inQuotes = false;
        boolean escaped = false;
        for (int i = 0; i < val.length(); i++) {
            char c = val.charAt(i);
            if (escaped) {
                escaped = false;
                continue;
            }
            if (c == '\\' && inQuotes) {
                escaped = true;
                continue;
            }
            if (c == '"') {
                inQuotes = !inQuotes;
            } else if (c == '#' && !inQuotes) {
                return val.substring(0, i).trim();
            }
        }
        return val;
    }

    private static String unquote(String val) {
        if (val == null) return "";
        String v = val.trim();
        if (v.length() >= 2 && ((v.startsWith("\"") && v.endsWith("\"")) || (v.startsWith("'") && v.endsWith("'")))) {
            v = v.substring(1, v.length() - 1);
        }
        return v.replace("\\\"", "\"").replace("\\\\", "\\");
    }

    private static List<String> parseStringArray(String val) {
        List<String> out = new ArrayList<>();
        if (val == null) return out;
        String v = val.trim();
        if (v.startsWith("[") && v.endsWith("]")) {
            v = v.substring(1, v.length() - 1).trim();
        }
        if (v.isEmpty()) return out;
        for (String item : v.split(",")) {
            String s = unquote(item).trim();
            if (!s.isEmpty()) out.add(s);
        }
        return out;
    }

    private static int[] parseIntTriple(String val) {
        if (val == null) return null;
        String v = val.trim();
        if (v.startsWith("[") && v.endsWith("]")) {
            v = v.substring(1, v.length() - 1).trim();
        }
        String[] parts = v.split(",");
        if (parts.length != 3) return null;
        try {
            return new int[]{
                    Integer.parseInt(parts[0].trim()),
                    Integer.parseInt(parts[1].trim()),
                    Integer.parseInt(parts[2].trim())
            };
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String tomlString(String s) {
        String safe = s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ");
        return "\"" + safe + "\"";
    }

    private static String tomlStringArray(List<String> list) {
        StringBuilder sb = new StringBuilder("[");
        if (list != null) {
            for (int i = 0; i < list.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(tomlString(list.get(i)));
            }
        }
        sb.append(']');
        return sb.toString();
    }

    private static String tomlIntTriple(int[] a) {
        int x = a != null && a.length == 3 ? a[0] : 0;
        int y = a != null && a.length == 3 ? a[1] : 0;
        int z = a != null && a.length == 3 ? a[2] : 0;
        return "[" + x + ", " + y + ", " + z + "]";
    }

    private static int[] vec(JsonObject args, String key) {
        JsonArray a = args.getAsJsonArray(key);
        if (a == null || a.size() != 3) {
            throw new IllegalArgumentException(key + " must be [x, y, z]");
        }
        return new int[]{a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()};
    }

    private static JsonArray arr(int x, int y, int z) {
        JsonArray a = new JsonArray();
        a.add(x);
        a.add(y);
        a.add(z);
        return a;
    }

    private static JsonObject error(String tool, String message) {
        JsonObject payload = new JsonObject();
        payload.addProperty("ok", false);
        payload.addProperty("tool", tool);
        payload.addProperty("error", message);
        return payload;
    }
}
