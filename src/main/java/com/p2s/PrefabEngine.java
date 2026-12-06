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
        /** Author-declared front direction; empty when unknown (e.g. freshly extracted prefabs). */
        public String frontFacing = "";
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

        // 0 = body ([palette] / [[part]] / root), 1 = [prefab] header, 2 = skipped duplicate [workspace]
        int section = 0;
        String pendingKey = null;
        StringBuilder pendingValue = null;
        String[] lines = text.split("\n", -1);
        for (String line : lines) {
            if (pendingValue != null) {
                // Continuation of a multi-line [prefab] array value (e.g. tags = [ ... ])
                pendingValue.append('\n').append(WorkspaceTomlCodec.stripTomlComment(line));
                if (bracketDepth(pendingValue) <= 0) {
                    applyMetaValue(doc.meta, pendingKey, pendingValue.toString().trim());
                    pendingKey = null;
                    pendingValue = null;
                }
                continue;
            }
            String code = WorkspaceTomlCodec.stripTomlComment(line).trim();
            if (code.equals("[prefab]")) {
                section = 1;
                continue;
            }
            if (code.startsWith("[")) {
                // Skip duplicate [workspace] header (and its keys) if present; keep [palette] and [[part]]
                if (code.equals("[workspace]")) {
                    section = 2;
                    continue;
                }
                section = 0;
                body.append(line).append('\n');
                continue;
            }
            if (section == 1) {
                if (code.isEmpty()) {
                    continue;
                }
                int eq = WorkspaceTomlCodec.findTomlAssignment(code);
                if (eq <= 0) {
                    continue;
                }
                String key = unquote(code.substring(0, eq).trim()).toLowerCase(Locale.ROOT);
                String val = code.substring(eq + 1).trim();
                if (bracketDepth(val) > 0) {
                    pendingKey = key;
                    pendingValue = new StringBuilder(val);
                    continue;
                }
                applyMetaValue(doc.meta, key, val);
            } else if (section == 0) {
                if (!code.startsWith("format_version")) {
                    body.append(line).append('\n');
                }
            }
        }
        if (pendingValue != null) {
            throw new IllegalArgumentException("Unterminated array for [prefab] key '" + pendingKey + "'");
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

    /**
     * Rewrites (or inserts) the {@code id} and {@code category} keys of the {@code [prefab]} header while preserving
     * every other line, comment, and formatting of the raw TOML.
     */
    public static String rewritePrefabIdentity(String rawToml, String id, String category) {
        String text = rawToml == null ? "" : rawToml.replace("\r\n", "\n").replace('\r', '\n');
        String idLine = "id = " + tomlString(id);
        String catLine = "category = " + tomlString(normalizeCategory(category));
        String[] lines = text.split("\n", -1);
        StringBuilder out = new StringBuilder();
        boolean sawHeader = false;
        boolean inPrefab = false;
        boolean wroteId = false;
        boolean wroteCat = false;
        int headerInsertAt = -1;
        for (String line : lines) {
            String code = WorkspaceTomlCodec.stripTomlComment(line).trim();
            if (code.startsWith("[")) {
                if (inPrefab && bracketDepth(code) == 0 && code.endsWith("]")) {
                    inPrefab = false;
                }
                if (code.equals("[prefab]") && !sawHeader) {
                    sawHeader = true;
                    inPrefab = true;
                    out.append(line).append('\n');
                    headerInsertAt = out.length();
                    continue;
                }
            }
            if (inPrefab) {
                int eq = WorkspaceTomlCodec.findTomlAssignment(code);
                if (eq > 0) {
                    String key = unquote(code.substring(0, eq).trim()).toLowerCase(Locale.ROOT);
                    if ("id".equals(key)) {
                        if (!wroteId) out.append(idLine).append('\n');
                        wroteId = true;
                        continue;
                    }
                    if ("category".equals(key)) {
                        if (!wroteCat) out.append(catLine).append('\n');
                        wroteCat = true;
                        continue;
                    }
                }
            }
            out.append(line).append('\n');
        }
        String missing = (wroteId ? "" : idLine + "\n") + (wroteCat ? "" : catLine + "\n");
        if (sawHeader && !missing.isEmpty()) {
            out.insert(headerInsertAt, missing);
        }
        // Every split element got a '\n'; the last element is the text after the final newline, so drop one.
        if (out.length() > 0) {
            out.setLength(out.length() - 1);
        }
        if (!sawHeader) {
            return "[prefab]\n" + missing + "\n" + out;
        }
        return out.toString();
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
        // Resolve id/category first so bad ids fail fast before any world scan.
        IdResolution idRes;
        try {
            idRes = resolveExtractId(jsonString(args, "id"), jsonString(args, "category"));
        } catch (IllegalArgumentException ex) {
            return error("extract_prefab", ex.getMessage());
        }

        SelectionManager.Selection sel = SelectionManager.get(player.getUUID());
        int[] selMin = null;
        int[] selMax = null;
        if (sel != null && sel.isComplete()) {
            BlockPos sMin = sel.min();
            BlockPos sMax = sel.max();
            selMin = new int[]{sMin.getX(), sMin.getY(), sMin.getZ()};
            selMax = new int[]{sMax.getX(), sMax.getY(), sMax.getZ()};
        }
        int[] projMin = null;
        int[] projMax = null;
        boolean projectDimOk = true;
        if (project != null && project.boundsOrigin != null && project.boundsSize != null) {
            String playerDim = P2SGameCompat.dimensionId(player);
            projectDimOk = P2SBackport.isBlank(project.dimension) || P2SBackport.isBlank(playerDim)
                    || project.dimension.equals(playerDim);
            projMin = new int[]{project.boundsOrigin.x, project.boundsOrigin.y, project.boundsOrigin.z};
            projMax = new int[]{
                    clampToInt((long) project.boundsOrigin.x + project.boundsSize.x - 1L),
                    clampToInt((long) project.boundsOrigin.y + project.boundsSize.y - 1L),
                    clampToInt((long) project.boundsOrigin.z + project.boundsSize.z - 1L)};
        }

        int[] from;
        int[] to;
        try {
            if (args != null && (args.has("from") || args.has("to"))) {
                from = vec(args, "from");
                to = vec(args, "to");
            } else if (selMin != null) {
                from = selMin;
                to = selMax;
            } else if (projMin != null && projectDimOk) {
                from = projMin;
                to = projMax;
            } else {
                return error("extract_prefab", "No selection, project bounds, or from/to coordinates provided");
            }
        } catch (RuntimeException ex) {
            return error("extract_prefab", "Invalid extraction region: " + ex.getMessage());
        }

        int[] regionMin = new int[]{Math.min(from[0], to[0]), Math.min(from[1], to[1]), Math.min(from[2], to[2])};
        int[] regionMax = new int[]{Math.max(from[0], to[0]), Math.max(from[1], to[1]), Math.max(from[2], to[2])};
        String regionError = validateExtractRegion(regionMin, regionMax);
        if (regionError != null) {
            return error("extract_prefab", regionError);
        }
        String boundsError = checkExtractAllowed(regionMin, regionMax,
                projectDimOk ? projMin : null, projectDimOk ? projMax : null, selMin, selMax);
        if (boundsError != null) {
            if (projMin != null && !projectDimOk) {
                boundsError += " (the active project belongs to dimension '" + project.dimension
                        + "', not the one you are in)";
            }
            return error("extract_prefab", boundsError);
        }
        int minX = regionMin[0];
        int minY = regionMin[1];
        int minZ = regionMin[2];
        // validateExtractRegion guarantees every axis <= MAX_EXTRACT_VOLUME and coordinates far from int overflow.
        int dx = regionMax[0] - minX + 1;
        int dy = regionMax[1] - minY + 1;
        int dz = regionMax[2] - minZ + 1;

        List<WorldCaptureEngine.VoxelEntry> rawVoxels = new ArrayList<>();
        Map<String, Integer> blockIdCounts = new LinkedHashMap<>();
        int tightMinX = Integer.MAX_VALUE, tightMinY = Integer.MAX_VALUE, tightMinZ = Integer.MAX_VALUE;
        int tightMaxX = Integer.MIN_VALUE, tightMaxY = Integer.MIN_VALUE, tightMaxZ = Integer.MIN_VALUE;
        int unloaded = 0;

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int ly = 0; ly < dy; ly++) {
            int wy = minY + ly;
            for (int lz = 0; lz < dz; lz++) {
                int wz = minZ + lz;
                for (int lx = 0; lx < dx; lx++) {
                    int wx = minX + lx;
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
                    // Keep every non-default property (rotation, persistent, connections, waterlogged, delay, mode, ...)
                    String compact = formatNonDefaultProps(blockId, allProps, defProps);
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

        String id = idRes.id;
        String category = idRes.category;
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
        if (args != null && args.has("anchor") && args.get("anchor").isJsonArray()) {
            JsonArray anchor = args.getAsJsonArray("anchor");
            if (anchor.size() != 3) {
                return error("extract_prefab", "anchor must be [x, y, z] relative to the box minimum corner");
            }
            int ax = anchor.get(0).getAsInt();
            int ay = anchor.get(1).getAsInt();
            int az = anchor.get(2).getAsInt();
            if (ax < 0 || ay < 0 || az < 0 || ax >= sx || ay >= sy || az >= sz) {
                return error("extract_prefab", "anchor [" + ax + ", " + ay + ", " + az + "] lies outside the "
                        + sx + "x" + sy + "x" + sz + " box; use coordinates relative to its minimum corner");
            }
            prefab.meta.anchor = new int[]{ax, ay, az};
        }
        // front_facing cannot be inferred from the world; it is written only when the caller declares it.
        prefab.meta.frontFacing = "";
        String facing = args != null && args.has("front_facing") && !args.get("front_facing").isJsonNull()
                ? args.get("front_facing").getAsString().trim().toLowerCase(java.util.Locale.ROOT) : "";
        if (!facing.isEmpty()) {
            if (!facing.equals("north") && !facing.equals("south") && !facing.equals("east") && !facing.equals("west")) {
                return error("extract_prefab", "front_facing must be north, south, east or west");
            }
            prefab.meta.frontFacing = facing;
        }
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
        if (!P2SBackport.isBlank(idRes.note)) {
            out.addProperty("id_note", idRes.note);
        }
        if (prefab.meta.frontFacing.isEmpty()) {
            out.addProperty("front_facing_note",
                    "front_facing was not given and is not inferred; pass front_facing if the module has a front side.");
        } else {
            out.addProperty("front_facing", prefab.meta.frontFacing);
        }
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
                // The client (place_prefab) resolves a unique name against the target file before calling us.
                : uniqueDefaultPartName(doc.meta.id, null);
        int priority = args.has("priority") && !args.get("priority").isJsonNull() ? args.get("priority").getAsInt() : 20;

        Map<String, String> mergedPalette = new LinkedHashMap<>(doc.palette);
        Set<String> overriddenKeys = new HashSet<>();
        List<String> warnings = new ArrayList<>();
        if (args.has("palette_override") && !args.get("palette_override").isJsonNull()) {
            if (!args.get("palette_override").isJsonObject()) {
                return error("transform_prefab", "palette_override must be an object mapping palette keys to block ids");
            }
            JsonObject overrides = args.getAsJsonObject("palette_override");
            List<String> keys = new ArrayList<>();
            for (Map.Entry<String, JsonElement> e : overrides.entrySet()) {
                keys.add(e.getKey() == null ? "" : e.getKey().trim());
            }
            String keyError = validatePaletteOverrideKeys(doc.palette, keys);
            if (keyError != null) {
                return error("transform_prefab", keyError);
            }
            for (Map.Entry<String, JsonElement> e : overrides.entrySet()) {
                String key = e.getKey().trim();
                JsonElement v = e.getValue();
                if (v == null || !v.isJsonPrimitive() || P2SBackport.isBlank(v.getAsString())) {
                    return error("transform_prefab", "palette_override '" + key + "' must be a non-empty block id string");
                }
                String overrideSpec = v.getAsString().trim();
                String[] overrideParts = splitBlockSpec(overrideSpec);
                BlockStateSupport.RawParseResult probe = P2SGameCompat.parseBlockStateRaw(overrideParts[0]);
                if (probe == null || probe.state() == null) {
                    return error("transform_prefab", "palette_override '" + key + "': unknown block '" + overrideParts[0]
                            + "'" + (probe == null || P2SBackport.isBlank(probe.error()) ? "" : " (" + probe.error() + ")"));
                }
                String original = doc.palette.get(key);
                String[] originalParts = splitBlockSpec(original);
                String merged = overrideSpec;
                if (overrideParts[1].isEmpty() && !originalParts[1].isEmpty()) {
                    // Bare override id: carry over the original block's properties that the new block also has.
                    Map<String, String> carried = parseStateProps(originalParts[1]);
                    merged = formatStateProps(overrideParts[0], carried);
                }
                mergedPalette.put(key, merged);
                overriddenKeys.add(key);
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
                String actionKey = splitBlockSpec(srcAction.block)[0];
                boolean overridden = overriddenKeys.contains(actionKey);
                if (overridden) {
                    resolvedSpec = dropUnsupportedProps(resolvedSpec, actionKey, warnings);
                }
                BlockStateSupport.RawParseResult parsedState = P2SGameCompat.parseBlockStateRaw(resolvedSpec);
                if (parsedState == null || parsedState.state() == null) {
                    String why = parsedState == null ? "parse failed" : parsedState.error();
                    if (overridden) {
                        return error("transform_prefab", "palette_override '" + actionKey + "' produced invalid block state '"
                                + resolvedSpec + "' (" + why + "); choose a block with compatible properties or include "
                                + "explicit properties in the override, e.g. minecraft:oak_stairs[half=top]");
                    }
                    return error("transform_prefab", "Invalid block '" + resolvedSpec + "' in prefab '"
                            + doc.meta.id + "': " + why);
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
        if (!warnings.isEmpty()) {
            JsonArray warn = new JsonArray();
            for (String w : warnings) warn.add(w);
            res.add("warnings", warn);
        }
        if (minX <= maxX) {
            res.add("bounds_min", arr(minX, minY, minZ));
            res.add("bounds_max", arr(maxX, maxY, maxZ));
        }
        return res;
    }

    // ---------------------------------------------------------------- Helpers

    /**
     * Drops properties the (overridden) block does not have, e.g. {@code facing/half} when a stairs key is overridden
     * with a full block. Unknown/invalid block ids are left untouched so the caller reports a clear parse error.
     */
    private static String dropUnsupportedProps(String spec, String paletteKey, List<String> warnings) {
        String[] parts = splitBlockSpec(spec);
        if (parts[1].isEmpty()) {
            return spec;
        }
        BlockStateSupport.RawParseResult probe = P2SGameCompat.parseBlockStateRaw(parts[0]);
        if (probe == null || probe.state() == null) {
            return spec;
        }
        Set<String> supported = P2SGameCompat.statePropertyValues(probe.state()).keySet();
        Map<String, String> props = parseStateProps(parts[1]);
        List<String> dropped = new ArrayList<>();
        for (String k : new ArrayList<>(props.keySet())) {
            if (!supported.contains(k)) {
                dropped.add(k + "=" + props.remove(k));
            }
        }
        if (!dropped.isEmpty()) {
            String msg = "palette_override '" + paletteKey + "': " + parts[0] + " has no properties " + dropped + "; dropped";
            if (!warnings.contains(msg)) {
                warnings.add(msg);
            }
        }
        return formatStateProps(parts[0], props);
    }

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

    /** Formats {@code blockId[...]} keeping every property whose value differs from the block's default state. */
    static String formatNonDefaultProps(String blockId, Map<String, String> allProps, Map<String, String> defProps) {
        Map<String, String> kept = new LinkedHashMap<>();
        if (allProps != null) {
            for (Map.Entry<String, String> e : allProps.entrySet()) {
                String val = e.getValue();
                if (e.getKey() == null || val == null) continue;
                String defVal = defProps == null ? null : defProps.get(e.getKey());
                if (defVal == null || !defVal.equals(val)) {
                    kept.put(e.getKey(), val);
                }
            }
        }
        return kept.isEmpty() ? blockId : formatStateProps(blockId, kept);
    }

    // ---------------------------------------------------------------- Pure validation helpers (unit-tested)

    /** Vanilla dimension-type limits: min_y >= -2032 and min_y + height <= 2032. */
    public static final int WORLD_Y_LIMIT_MIN = -2032;
    public static final int WORLD_Y_LIMIT_MAX = 2031;
    public static final int WORLD_XZ_LIMIT = 30_000_000;

    /**
     * Validates an extraction box (inclusive, already min/max ordered) against world coordinate limits and
     * {@link #MAX_EXTRACT_VOLUME} using overflow-safe long math. Returns an error message or {@code null}.
     */
    public static String validateExtractRegion(int[] min, int[] max) {
        if (min == null || max == null || min.length != 3 || max.length != 3) {
            return "Extraction region must be two [x, y, z] corners";
        }
        for (int i = 0; i < 3; i++) {
            if (min[i] > max[i]) {
                return "Extraction region min corner must not exceed max corner";
            }
        }
        if (min[0] < -WORLD_XZ_LIMIT || max[0] > WORLD_XZ_LIMIT || min[2] < -WORLD_XZ_LIMIT || max[2] > WORLD_XZ_LIMIT) {
            return "Extraction region X/Z must lie within +/-" + WORLD_XZ_LIMIT;
        }
        if (min[1] < WORLD_Y_LIMIT_MIN || max[1] > WORLD_Y_LIMIT_MAX) {
            return "Extraction region Y must lie within world height limits [" + WORLD_Y_LIMIT_MIN + ", "
                    + WORLD_Y_LIMIT_MAX + "]";
        }
        long dx = (long) max[0] - (long) min[0] + 1L;
        long dy = (long) max[1] - (long) min[1] + 1L;
        long dz = (long) max[2] - (long) min[2] + 1L;
        if (dx > MAX_EXTRACT_VOLUME || dy > MAX_EXTRACT_VOLUME || dz > MAX_EXTRACT_VOLUME
                || dx * dy > MAX_EXTRACT_VOLUME || dx * dy * dz > MAX_EXTRACT_VOLUME) {
            return "Prefab extraction region " + dx + "x" + dy + "x" + dz + " exceeds max volume " + MAX_EXTRACT_VOLUME
                    + " blocks; extract a smaller box";
        }
        return null;
    }

    /** True when the inclusive box [min,max] lies fully inside the inclusive box [outerMin,outerMax]. */
    public static boolean boxContains(int[] outerMin, int[] outerMax, int[] min, int[] max) {
        if (outerMin == null || outerMax == null || min == null || max == null) {
            return false;
        }
        for (int i = 0; i < 3; i++) {
            if (min[i] < outerMin[i] || max[i] > outerMax[i]) {
                return false;
            }
        }
        return true;
    }

    /**
     * Requires the extraction box to lie within the active project bounds or the player's current selection
     * (either may be {@code null} when unavailable). Returns an error message or {@code null}.
     */
    public static String checkExtractAllowed(int[] min, int[] max, int[] projMin, int[] projMax,
                                             int[] selMin, int[] selMax) {
        if (boxContains(projMin, projMax, min, max) || boxContains(selMin, selMax, min, max)) {
            return null;
        }
        StringBuilder sb = new StringBuilder("Extraction region ").append(fmtBox(min, max))
                .append(" must lie inside ");
        if (projMin == null && selMin == null) {
            return sb.append("the active project bounds or your current selection, but neither is available. ")
                    .append("Open a project or select the structure first").toString();
        }
        boolean first = true;
        if (projMin != null) {
            sb.append("the project bounds ").append(fmtBox(projMin, projMax));
            first = false;
        }
        if (selMin != null) {
            sb.append(first ? "" : " or ").append("your selection ").append(fmtBox(selMin, selMax));
        }
        return sb.toString();
    }

    private static String fmtBox(int[] min, int[] max) {
        return "[" + min[0] + "," + min[1] + "," + min[2] + "]..[" + max[0] + "," + max[1] + "," + max[2] + "]";
    }

    private static int clampToInt(long v) {
        return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, v));
    }

    /** Result of resolving an extract id + category into a canonical {@code category/slug} id. */
    public static final class IdResolution {
        public final String id;
        public final String category;
        public final String note;

        IdResolution(String id, String category, String note) {
            this.id = id;
            this.category = category;
            this.note = note;
        }
    }

    /**
     * Canonicalizes an extract id: the category is always the id's first segment. If the id has no category
     * prefix the {@code category} argument (default custom) is used. Ids with more than two segments are rejected.
     */
    public static IdResolution resolveExtractId(String rawId, String rawCategory) {
        boolean hasCategoryArg = rawCategory != null && !P2SBackport.isBlank(rawCategory);
        String id = normalizePrefabId(rawId, hasCategoryArg ? rawCategory : "custom");
        String category = id.substring(0, id.indexOf('/'));
        String note = null;
        if (hasCategoryArg && !normalizeCategory(rawCategory).equals(category)) {
            note = "category '" + normalizeCategory(rawCategory) + "' was ignored: a prefab's category always equals "
                    + "its id prefix ('" + category + "')";
        }
        return new IdResolution(id, category, note);
    }

    /**
     * Picks a unique default part name ({@code prefab_<slug>}, {@code prefab_<slug>_2}, ...) that does not collide
     * with any existing part name.
     */
    public static String uniqueDefaultPartName(String prefabId, java.util.Collection<String> existingNames) {
        String slug = slugify(prefabId == null ? "" : prefabId);
        String base = "prefab_" + (slug.isEmpty() ? "component" : slug);
        Set<String> used = new HashSet<>();
        if (existingNames != null) {
            for (String n : existingNames) {
                if (n != null) used.add(n);
            }
        }
        return uniqueKey(base, used);
    }

    /** Outcome of choosing the target [[part]] name for {@code place_prefab}. */
    public static final class PartNameDecision {
        public final String name;
        public final boolean replace;
        public final String error;

        PartNameDecision(String name, boolean replace, String error) {
            this.name = name;
            this.replace = replace;
            this.error = error;
        }
    }

    /**
     * Without an explicit name a unique default is generated (never replaces). An explicit name that collides with an
     * existing part is an error unless {@code replaceExisting} is true.
     */
    public static PartNameDecision decidePlacePartName(String prefabId, String explicitName,
                                                       java.util.Collection<String> existingNames,
                                                       boolean replaceExisting) {
        if (explicitName == null || P2SBackport.isBlank(explicitName)) {
            return new PartNameDecision(uniqueDefaultPartName(prefabId, existingNames), false, null);
        }
        String name = explicitName.trim();
        boolean exists = existingNames != null && existingNames.contains(name);
        if (exists && !replaceExisting) {
            return new PartNameDecision(name, false, "Part '" + name + "' already exists in the target file. "
                    + "Pass replace_existing=true to replace it, or omit part_name to get a unique default name");
        }
        return new PartNameDecision(name, exists, null);
    }

    /** Returns an error listing valid keys when {@code overrideKeys} contains keys absent from {@code palette}. */
    public static String validatePaletteOverrideKeys(Map<String, String> palette, java.util.Collection<String> overrideKeys) {
        if (overrideKeys == null || overrideKeys.isEmpty()) {
            return null;
        }
        List<String> unknown = new ArrayList<>();
        for (String k : overrideKeys) {
            if (k == null || palette == null || !palette.containsKey(k.trim())) {
                unknown.add(String.valueOf(k));
            }
        }
        if (unknown.isEmpty()) {
            return null;
        }
        List<String> valid = palette == null ? new ArrayList<String>() : new ArrayList<>(palette.keySet());
        return "Unknown palette_override key(s) " + unknown + "; valid keys for this prefab: " + valid;
    }

    /** Splits {@code id[k=v,...]} into its block id (index 0) and bracketed property suffix (index 1, may be empty). */
    static String[] splitBlockSpec(String spec) {
        String s = spec == null ? "" : spec.trim();
        int br = s.indexOf('[');
        if (br > 0 && s.endsWith("]")) {
            return new String[]{s.substring(0, br).trim(), s.substring(br)};
        }
        return new String[]{s, ""};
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
        String c = raw.trim().toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}_ -]", "").trim();
        return c.isEmpty() ? "custom" : c;
    }

    /**
     * Canonical prefab id {@code <category>/<slug>}. A bare name gets {@code fallbackCategory} as prefix.
     *
     * @throws IllegalArgumentException when the id has more than two path segments
     */
    public static String normalizePrefabId(String rawId, String fallbackCategory) {
        String cat = categoryPath(fallbackCategory);
        if (rawId == null || P2SBackport.isBlank(rawId)) {
            return cat + "/prefab-" + (System.currentTimeMillis() % 100000L);
        }
        String clean = rawId.trim().replace('\\', '/');
        while (clean.startsWith("/")) clean = clean.substring(1);
        while (clean.endsWith("/")) clean = clean.substring(0, clean.length() - 1);
        if (clean.toLowerCase(Locale.ROOT).endsWith(".toml")) clean = clean.substring(0, clean.length() - 5);
        String[] segs = clean.split("/+");
        if (segs.length > 2) {
            throw new IllegalArgumentException("Prefab id '" + rawId.trim() + "' has " + segs.length
                    + " path segments; use <category>/<name>, e.g. " + categoryPath(segs[0]) + "/"
                    + slugify(segs[segs.length - 1]));
        }
        if (segs.length == 2) {
            String c = categoryPath(segs[0]);
            String slug = slugify(segs[1]);
            return c + "/" + (slug.isEmpty() ? "prefab" : slug);
        }
        String slug = slugify(clean);
        return cat + "/" + (slug.isEmpty() ? "prefab" : slug);
    }

    private static String categoryPath(String category) {
        String path = normalizeCategory(category).replace(' ', '-');
        return path.matches("(?i)con|prn|aux|nul|com[0-9]|lpt[0-9]") ? "_" + path : path;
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

    private static void applyMetaValue(PrefabMeta meta, String key, String val) {
        if ("id".equals(key)) {
            meta.id = unquote(val);
        } else if ("name".equals(key)) {
            meta.name = unquote(val);
        } else if ("category".equals(key)) {
            meta.category = normalizeCategory(unquote(val));
        } else if ("description".equals(key)) {
            meta.description = unquote(val);
        } else if ("front_facing".equals(key)) {
            meta.frontFacing = unquote(val);
        } else if ("tags".equals(key)) {
            meta.tags = parseStringArray(val);
        } else if ("size".equals(key)) {
            int[] arr = parseIntTriple(val);
            if (arr != null) meta.size = arr;
        } else if ("anchor".equals(key)) {
            int[] arr = parseIntTriple(val);
            if (arr != null) meta.anchor = arr;
        }
    }

    /** Net '[' minus ']' depth outside of quoted strings. */
    private static int bracketDepth(CharSequence s) {
        int depth = 0;
        char quote = 0;
        boolean escaped = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (quote != 0) {
                if (escaped) {
                    escaped = false;
                } else if (quote == '"' && c == '\\') {
                    escaped = true;
                } else if (c == quote) {
                    quote = 0;
                }
                continue;
            }
            if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '[') {
                depth++;
            } else if (c == ']') {
                depth--;
            }
        }
        return depth;
    }

    /** Unquotes a TOML basic ("...", with escapes) or literal ('...') string; bare values are returned trimmed. */
    static String unquote(String val) {
        if (val == null) return "";
        String v = val.trim();
        if (v.length() >= 2 && v.startsWith("'") && v.endsWith("'")) {
            return v.substring(1, v.length() - 1);
        }
        if (v.length() >= 2 && v.startsWith("\"") && v.endsWith("\"")) {
            return unescapeBasic(v.substring(1, v.length() - 1));
        }
        return v;
    }

    private static String unescapeBasic(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != '\\' || i + 1 >= s.length()) {
                sb.append(c);
                continue;
            }
            char n = s.charAt(++i);
            switch (n) {
                case 'n': sb.append('\n'); break;
                case 't': sb.append('\t'); break;
                case 'r': sb.append('\r'); break;
                case 'b': sb.append('\b'); break;
                case 'f': sb.append('\f'); break;
                case '"': sb.append('"'); break;
                case '\\': sb.append('\\'); break;
                case 'u':
                    if (i + 4 < s.length()) {
                        try {
                            sb.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16));
                            i += 4;
                            break;
                        } catch (NumberFormatException ignored) {
                            // fall through to literal
                        }
                    }
                    sb.append('\\').append(n);
                    break;
                default:
                    sb.append('\\').append(n);
                    break;
            }
        }
        return sb.toString();
    }

    /** Splits the inside of a TOML array on top-level commas, respecting quoted strings. */
    private static List<String> splitArrayItems(String val) {
        List<String> out = new ArrayList<>();
        if (val == null) return out;
        String v = val.trim();
        if (v.startsWith("[") && v.endsWith("]")) {
            v = v.substring(1, v.length() - 1);
        }
        StringBuilder cur = new StringBuilder();
        char quote = 0;
        boolean escaped = false;
        int depth = 0;
        for (int i = 0; i < v.length(); i++) {
            char c = v.charAt(i);
            if (quote != 0) {
                cur.append(c);
                if (escaped) {
                    escaped = false;
                } else if (quote == '"' && c == '\\') {
                    escaped = true;
                } else if (c == quote) {
                    quote = 0;
                }
                continue;
            }
            if (c == '"' || c == '\'') {
                quote = c;
                cur.append(c);
            } else if (c == '[') {
                depth++;
                cur.append(c);
            } else if (c == ']') {
                depth--;
                cur.append(c);
            } else if (c == ',' && depth == 0) {
                out.add(cur.toString().trim());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        String last = cur.toString().trim();
        if (!last.isEmpty()) {
            out.add(last);
        }
        return out;
    }

    static List<String> parseStringArray(String val) {
        List<String> out = new ArrayList<>();
        for (String item : splitArrayItems(val)) {
            String s = unquote(item).trim();
            if (!s.isEmpty()) out.add(s);
        }
        return out;
    }

    private static int[] parseIntTriple(String val) {
        if (val == null) return null;
        String[] parts = splitArrayItems(val).toArray(new String[0]);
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
        String safe = s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t");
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

    private static String jsonString(JsonObject args, String key) {
        try {
            return args != null && args.has(key) && !args.get(key).isJsonNull() ? args.get(key).getAsString() : "";
        } catch (RuntimeException ex) {
            return "";
        }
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
