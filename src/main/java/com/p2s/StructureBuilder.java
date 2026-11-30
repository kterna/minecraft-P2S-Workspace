package com.p2s;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;
import com.p2s.compat.P2SGameCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class StructureBuilder {
    private static final Gson GSON = new GsonBuilder().create();

    private StructureBuilder() {
    }

    public static VbsScript parse(String json) {
        try {
            return GSON.fromJson(json, VbsScript.class);
        } catch (JsonSyntaxException e) {
            throw new IllegalArgumentException("无法解析 VBS JSON", e);
        }
    }

    public static VbsScriptV2 parseV2(String json) {
        try {
            return GSON.fromJson(json, VbsScriptV2.class);
        } catch (JsonSyntaxException e) {
            throw new IllegalArgumentException("无法解析 VBS V2 JSON", e);
        }
    }

    public static void build(ServerLevel world, BlockPos origin, VbsScript script) {
        if (script == null || script.structure == null) {
            throw new IllegalArgumentException("结构数据为空");
        }

        P2SMod.LOGGER.info("Building structure at {} with {} layers", origin, script.structure.size());
        Map<String, BlockStateSupport.ParsedSpec> palette = resolvePaletteSpecs(script.palette);
        BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos();

        for (VbsLayer layer : script.structure) {
            if (layer == null || layer.actions == null) {
                continue;
            }
            for (VbsAction action : layer.actions) {
                if (action == null || action.type == null) {
                    continue;
                }
                executeAction(world, origin, script.palette, palette, mutable, action);
            }
        }
    }

    public static void buildV2(ServerLevel world, BlockPos origin, VbsScriptV2 script) {
        if (script == null || script.structures == null) {
            throw new IllegalArgumentException("结构数据为空");
        }

        P2SMod.LOGGER.info("Building V2 structure at {} with {} parts", origin, script.structures.size());
        Map<String, BlockStateSupport.ParsedSpec> palette = resolvePaletteSpecs(script.palette);
        BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos();

        List<StructurePart> sorted = new ArrayList<>(script.structures);
        sorted.sort(Comparator.comparingInt(part -> part == null ? 0 : part.priority));

        for (StructurePart part : sorted) {
            if (part == null || part.actions == null) {
                continue;
            }
            for (VbsAction action : part.actions) {
                if (action == null || action.type == null) {
                    continue;
                }
                executeAction(world, origin, script.palette, palette, mutable, action);
            }
        }
    }

    public static VbsScriptV2 mergeScripts(VbsScriptV2 base, VbsScriptV2 delta) {
        if (base == null) {
            return delta;
        }
        if (delta == null) {
            return base;
        }

        VbsScriptV2 merged = new VbsScriptV2();

        if (base.palette != null) {
            merged.palette.putAll(base.palette);
        }
        if (delta.palette != null) {
            merged.palette.putAll(delta.palette);
        }

        Map<String, StructurePart> partMap = new LinkedHashMap<>();
        if (base.structures != null) {
            for (StructurePart part : base.structures) {
                if (part != null && part.name != null) {
                    partMap.put(part.name, part);
                }
            }
        }
        if (delta.structures != null) {
            for (StructurePart part : delta.structures) {
                if (part != null && part.name != null) {
                    partMap.put(part.name, part);
                }
            }
        }
        merged.structures = new ArrayList<>(partMap.values());
        return merged;
    }

    public static VbsScriptV2 fromV1(VbsScript v1) {
        if (v1 == null) {
            return null;
        }
        VbsScriptV2 v2 = new VbsScriptV2();
        if (v1.palette != null) {
            v2.palette.putAll(v1.palette);
        }
        if (v1.structure != null) {
            for (int i = 0; i < v1.structure.size(); i++) {
                VbsLayer layer = v1.structure.get(i);
                if (layer == null) {
                    continue;
                }
                StructurePart part = new StructurePart();
                part.name = "layer_" + i;
                part.priority = i * 10;
                part.actions = layer.actions;
                v2.structures.add(part);
            }
        }
        return v2;
    }

    public static VbsScript toV1(VbsScriptV2 v2) {
        if (v2 == null) {
            return null;
        }
        VbsScript v1 = new VbsScript();
        if (v2.palette != null) {
            v1.palette.putAll(v2.palette);
        }
        if (v2.structures != null) {
            List<StructurePart> parts = new ArrayList<>(v2.structures);
            parts.sort(Comparator.comparingInt(part -> part == null ? 0 : part.priority));
            for (StructurePart part : parts) {
                if (part == null) {
                    continue;
                }
                VbsLayer layer = new VbsLayer();
                layer.actions = part.actions;
                v1.structure.add(layer);
            }
        }
        return v1;
    }

    public static Map<String, BlockState> resolvePaletteStates(Map<String, String> paletteDef) {
        Map<String, BlockState> out = new LinkedHashMap<>();
        for (Map.Entry<String, BlockStateSupport.ParsedSpec> entry : resolvePaletteSpecs(paletteDef).entrySet()) {
            out.put(entry.getKey(), entry.getValue().state());
        }
        return out;
    }

    public static Map<String, BlockStateSupport.ParsedSpec> resolvePaletteSpecs(Map<String, String> paletteDef) {
        Map<String, BlockStateSupport.ParsedSpec> palette = new LinkedHashMap<>();
        if (paletteDef != null) {
            for (Map.Entry<String, String> entry : paletteDef.entrySet()) {
                palette.put(entry.getKey(), resolvePaletteSpec(entry.getValue(), entry.getKey()));
            }
        }
        return palette;
    }

    public static BlockState resolvePaletteBlockState(String rawId, String paletteKey) {
        return resolvePaletteSpec(rawId, paletteKey).state();
    }

    public static BlockState resolveDirectBlockState(String rawId) {
        return BlockStateSupport.parseOrNull(rawId);
    }

    public static List<String> searchBlockIds(String query, int limit) {
        String normalized = normalizeBlockQuery(query);
        if (P2SBackport.isBlank(normalized)) {
            return P2SBackport.listOf();
        }
        int capped = Math.min(Math.max(limit, 1), 50);
        String normalizedNoNs = normalized.startsWith("minecraft:") ? normalized.substring(10) : normalized;
        String[] tokens = normalizedNoNs.split("[^a-z0-9_]+");

        List<BlockMatch> matches = new ArrayList<>();
        for (String idStrRaw : P2SGameCompat.allBlockIds()) {
            String idStr = idStrRaw.toLowerCase();
            int colon = idStr.indexOf(':');
            String path = colon >= 0 ? idStr.substring(colon + 1) : idStr;
            int score = scoreBlockCandidate(normalized, normalizedNoNs, tokens, idStr, path);
            if (score == Integer.MAX_VALUE) {
                continue;
            }
            matches.add(new BlockMatch(idStrRaw, score));
        }

        matches.sort(Comparator.comparingInt((BlockMatch m) -> m.score).thenComparing(m -> m.id));
        List<String> out = new ArrayList<>();
        int size = Math.min(capped, matches.size());
        for (int i = 0; i < size; i++) {
            out.add(matches.get(i).id);
        }
        return out;
    }

    public static String closestBlockId(String query) {
        String normalized = normalizeBlockQuery(query);
        if (P2SBackport.isBlank(normalized)) {
            return "";
        }
        String closest = findClosestBlock(normalized);
        return closest == null ? "" : closest;
    }

    public static BlockState applyFacingState(BlockState state, String facing) {
        return applyFacing(state, facing);
    }

    public static BlockState resolveActionStateStrict(Map<String, String> rawPalette,
                                                      Map<String, BlockStateSupport.ParsedSpec> parsedPalette,
                                                      String blockRef, String facing) {
        if (blockRef == null || P2SBackport.isBlank(blockRef)) {
            throw new IllegalArgumentException("Action is missing 'block'");
        }
        String trimmedRef = P2SBackport.strip(blockRef);
        BlockStateSupport.ParsedSpec spec = parsedPalette == null ? null : parsedPalette.get(trimmedRef);
        String resolvedFrom;
        if (spec != null) {
            String rawVal = rawPalette == null ? null : rawPalette.get(trimmedRef);
            resolvedFrom = "palette['" + trimmedRef + "']" + (rawVal == null ? "" : " = '" + P2SBackport.strip(rawVal) + "'");
        } else if (rawPalette != null && rawPalette.containsKey(trimmedRef)) {
            spec = resolvePaletteSpec(rawPalette.get(trimmedRef), trimmedRef);
            resolvedFrom = "palette['" + trimmedRef + "']";
        } else {
            spec = BlockStateSupport.parseDetailed(trimmedRef);
            resolvedFrom = "'" + trimmedRef + "'";
            if (!spec.ok()) {
                throw new IllegalArgumentException(
                        "Block reference '" + trimmedRef + "' is neither a defined [palette] key nor a valid block state: "
                                + spec.error());
            }
        }
        BlockState state = spec.state();
        if (facing != null && !P2SBackport.isBlank(facing)) {
            String trimmedFacing = P2SBackport.strip(facing);
            if (spec.explicitProperties().contains("facing")) {
                throw new IllegalArgumentException(
                        "Ambiguous facing: action sets facing='" + trimmedFacing + "' while " + resolvedFrom
                                + " already sets [facing=...]; remove one");
            }
            state = applyFacing(state, trimmedFacing);
        }
        return state;
    }

    private static void executeAction(ServerLevel world, BlockPos origin, Map<String, String> rawPalette,
                                      Map<String, BlockStateSupport.ParsedSpec> palette,
                                      BlockPos.MutableBlockPos mutable, VbsAction action) {
        String type = normalize(action.type);
        BlockState state = resolveActionStateStrict(rawPalette, palette, action.block, action.facing);
        switch (type) {
            case "box":
                handleBox(world, origin, mutable, state, action);
                break;
            case "plane":
                handlePlane(world, origin, mutable, state, action);
                break;
            case "line":
                handleLine(world, origin, mutable, state, action);
                break;
            case "points":
                handlePoints(world, origin, mutable, state, action);
                break;
            case "fill":
            case "frame":
            case "set":
                throw new IllegalArgumentException(
                    "Legacy action type '" + type + "' is no longer supported. Use box/plane/line/points."
            );
            default:
                throw new IllegalArgumentException("Unsupported action type: " + action.type);
        }
    }

    private static void handleBox(ServerLevel world, BlockPos origin, BlockPos.MutableBlockPos mutable,
                                  BlockState state, VbsAction action) {
        int[] from = coords(action.from);
        int[] to = coords(action.to);
        if (from == null || to == null) {
            throw new IllegalArgumentException("box action requires from/to");
        }
        int[] bounds = bounds(from, to);
        int minX = bounds[0];
        int minY = bounds[1];
        int minZ = bounds[2];
        int maxX = bounds[3];
        int maxY = bounds[4];
        int maxZ = bounds[5];

        String mode = normalize(action.mode);
        if (P2SBackport.isBlank(mode)) {
            mode = "solid";
        }
        switch (mode) {
            case "solid":
                {
                for (int x = minX; x <= maxX; x++) {
                    for (int y = minY; y <= maxY; y++) {
                        for (int z = minZ; z <= maxZ; z++) {
                            place(world, origin, mutable, state, x, y, z);
                        }
                    }
                }
            }
                break;
            case "shell":
                {
                for (int x = minX; x <= maxX; x++) {
                    for (int y = minY; y <= maxY; y++) {
                        for (int z = minZ; z <= maxZ; z++) {
                            boolean boundary = x == minX || x == maxX || y == minY || y == maxY || z == minZ || z == maxZ;
                            if (!boundary) {
                                continue;
                            }
                            place(world, origin, mutable, state, x, y, z);
                        }
                    }
                }
            }
                break;
            case "walls":
                {
                for (int x = minX; x <= maxX; x++) {
                    for (int y = minY; y <= maxY; y++) {
                        for (int z = minZ; z <= maxZ; z++) {
                            boolean boundary = x == minX || x == maxX || z == minZ || z == maxZ;
                            if (!boundary) {
                                continue;
                            }
                            place(world, origin, mutable, state, x, y, z);
                        }
                    }
                }
            }
                break;
            default:
                throw new IllegalArgumentException("Unsupported box mode: " + action.mode);
        }
    }

    private static void handlePlane(ServerLevel world, BlockPos origin, BlockPos.MutableBlockPos mutable,
                                    BlockState state, VbsAction action) {
        int[] from = coords(action.from);
        int[] to = coords(action.to);
        if (from == null || to == null) {
            throw new IllegalArgumentException("plane action requires from/to");
        }
        int axisIdx = axisIndex(action.axis);
        if (axisIdx < 0) {
            throw new IllegalArgumentException("plane action requires axis=x|y|z");
        }
        if (from[axisIdx] != to[axisIdx]) {
            throw new IllegalArgumentException("plane action requires from/to with same coordinate on axis=" + normalize(action.axis));
        }
        int[] bounds = bounds(from, to);
        int minX = bounds[0];
        int minY = bounds[1];
        int minZ = bounds[2];
        int maxX = bounds[3];
        int maxY = bounds[4];
        int maxZ = bounds[5];

        String mode = normalize(action.mode);
        if (P2SBackport.isBlank(mode)) {
            mode = "solid";
        }

        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    if (!isOnAxisPlane(axisIdx, from, x, y, z)) {
                        continue;
                    }
                    if ("outline".equals(mode)) {
                        boolean boundary;
                        if (axisIdx == 0) {
                            boundary = y == minY || y == maxY || z == minZ || z == maxZ;
                        } else if (axisIdx == 1) {
                            boundary = x == minX || x == maxX || z == minZ || z == maxZ;
                        } else {
                            boundary = x == minX || x == maxX || y == minY || y == maxY;
                        }
                        if (!boundary) {
                            continue;
                        }
                    } else if (!"solid".equals(mode)) {
                        throw new IllegalArgumentException("Unsupported plane mode: " + action.mode);
                    }
                    place(world, origin, mutable, state, x, y, z);
                }
            }
        }
    }

    private static void handleLine(ServerLevel world, BlockPos origin, BlockPos.MutableBlockPos mutable,
                                   BlockState state, VbsAction action) {
        int[] from = coords(action.from);
        int[] to = coords(action.to);
        if (from == null || to == null) {
            throw new IllegalArgumentException("line action requires from/to");
        }
        drawLine(from[0], from[1], from[2], to[0], to[1], to[2], (x, y, z) -> place(world, origin, mutable, state, x, y, z));
    }

    private static void handlePoints(ServerLevel world, BlockPos origin, BlockPos.MutableBlockPos mutable,
                                     BlockState state, VbsAction action) {
        if (action.at == null) {
            throw new IllegalArgumentException("points action requires at");
        }
        for (List<Integer> point : action.at) {
            int[] c = coords(point);
            if (c == null) {
                continue;
            }
            place(world, origin, mutable, state, c[0], c[1], c[2]);
        }
    }

    private static boolean isOnAxisPlane(int axisIdx, int[] from, int x, int y, int z) {
        switch (axisIdx) {
            case 0:
                return x == from[0];
            case 1:
                return y == from[1];
            case 2:
                return z == from[2];
            default:
                return false;
        }
    }

    private static int axisIndex(String axis) {
        String v = normalize(axis);
        switch (v) {
            case "x":
                return 0;
            case "y":
                return 1;
            case "z":
                return 2;
            default:
                return -1;
        }
    }

    private static int[] bounds(int[] from, int[] to) {
        return new int[]{
                Math.min(from[0], to[0]),
                Math.min(from[1], to[1]),
                Math.min(from[2], to[2]),
                Math.max(from[0], to[0]),
                Math.max(from[1], to[1]),
                Math.max(from[2], to[2])
        };
    }

    private static void place(ServerLevel world, BlockPos origin, BlockPos.MutableBlockPos mutable,
                              BlockState state, int x, int y, int z) {
        mutable.set(origin.getX() + x, origin.getY() + y, origin.getZ() + z);
        world.setBlockAndUpdate(mutable, state);
    }

    private interface PointVisitor {
        void visit(int x, int y, int z);
    }

    private static void drawLine(int x1, int y1, int z1, int x2, int y2, int z2, PointVisitor visitor) {
        int dx = Math.abs(x2 - x1);
        int dy = Math.abs(y2 - y1);
        int dz = Math.abs(z2 - z1);
        int xs = x2 >= x1 ? 1 : -1;
        int ys = y2 >= y1 ? 1 : -1;
        int zs = z2 >= z1 ? 1 : -1;

        visitor.visit(x1, y1, z1);
        if (dx >= dy && dx >= dz) {
            int p1 = 2 * dy - dx;
            int p2 = 2 * dz - dx;
            while (x1 != x2) {
                x1 += xs;
                if (p1 >= 0) {
                    y1 += ys;
                    p1 -= 2 * dx;
                }
                if (p2 >= 0) {
                    z1 += zs;
                    p2 -= 2 * dx;
                }
                p1 += 2 * dy;
                p2 += 2 * dz;
                visitor.visit(x1, y1, z1);
            }
            return;
        }
        if (dy >= dx && dy >= dz) {
            int p1 = 2 * dx - dy;
            int p2 = 2 * dz - dy;
            while (y1 != y2) {
                y1 += ys;
                if (p1 >= 0) {
                    x1 += xs;
                    p1 -= 2 * dy;
                }
                if (p2 >= 0) {
                    z1 += zs;
                    p2 -= 2 * dy;
                }
                p1 += 2 * dx;
                p2 += 2 * dz;
                visitor.visit(x1, y1, z1);
            }
            return;
        }
        int p1 = 2 * dy - dz;
        int p2 = 2 * dx - dz;
        while (z1 != z2) {
            z1 += zs;
            if (p1 >= 0) {
                y1 += ys;
                p1 -= 2 * dz;
            }
            if (p2 >= 0) {
                x1 += xs;
                p2 -= 2 * dz;
            }
            p1 += 2 * dy;
            p2 += 2 * dx;
            visitor.visit(x1, y1, z1);
        }
    }

    private static int[] coords(List<Integer> list) {
        if (list == null || list.size() < 3) {
            return null;
        }
        return new int[]{list.get(0), list.get(1), list.get(2)};
    }

    private static String normalize(String value) {
        if (value == null) {
            return "";
        }
        return value.trim().toLowerCase();
    }

    private static BlockStateSupport.ParsedSpec resolvePaletteSpec(String rawId, String paletteKey) {
        if (rawId == null || P2SBackport.isBlank(rawId)) {
            throw new IllegalArgumentException("Palette key '" + paletteKey + "' has an empty block specification");
        }
        BlockStateSupport.ParsedSpec parsed = BlockStateSupport.parseDetailed(rawId);
        if (!parsed.ok()) {
            throw new IllegalArgumentException(
                    "Invalid block state for palette key '" + paletteKey + "' ('" + rawId + "'): " + parsed.error());
        }
        return parsed;
    }

    private static String findClosestBlock(String raw) {
        if (raw == null || P2SBackport.isBlank(raw)) {
            return null;
        }
        String target = raw.toLowerCase();
        String best = null;
        int bestScore = Integer.MAX_VALUE;
        for (String candidate : P2SGameCompat.allBlockIds()) {
            String candStr = candidate.toLowerCase();
            int colon = candStr.indexOf(':');
            String candPath = colon >= 0 ? candStr.substring(colon + 1) : candStr;
            int score = Math.min(levenshtein(target, candStr), levenshtein(target, candPath));
            if (candPath.contains(target) || candStr.contains(target)) {
                score = Math.min(score, 1); // prioritize substring matches
            }
            if (score < bestScore) {
                bestScore = score;
                best = candidate;
            }
        }
        return bestScore <= 6 ? best : null;
    }

    private static final class BlockMatch {
        private final String id;
        private final int score;

        private BlockMatch(String id, int score) {
            this.id = id;
            this.score = score;
        }
    }

    private static String normalizeBlockQuery(String query) {
        if (query == null) {
            return "";
        }
        return query.trim().toLowerCase().replace(' ', '_');
    }

    private static int scoreBlockCandidate(String normalized, String normalizedNoNs, String[] tokens, String idStr, String path) {
        if (P2SBackport.isBlank(normalized)) {
            return Integer.MAX_VALUE;
        }
        if (idStr.contains(normalized) || path.contains(normalized) || path.contains(normalizedNoNs)) {
            return 0;
        }
        boolean hasToken = false;
        boolean allTokens = true;
        for (String token : tokens) {
            if (P2SBackport.isBlank(token)) {
                continue;
            }
            hasToken = true;
            if (!idStr.contains(token) && !path.contains(token)) {
                allTokens = false;
                break;
            }
        }
        if (hasToken && allTokens) {
            return 1;
        }
        int score = Math.min(levenshtein(normalizedNoNs, path), levenshtein(normalized, idStr));
        return score <= 8 ? score + 2 : Integer.MAX_VALUE;
    }

    private static int levenshtein(String a, String b) {
        int m = a.length();
        int n = b.length();
        int[] prev = new int[n + 1];
        int[] curr = new int[n + 1];
        for (int j = 0; j <= n; j++) {
            prev[j] = j;
        }
        for (int i = 1; i <= m; i++) {
            curr[0] = i;
            char ca = a.charAt(i - 1);
            for (int j = 1; j <= n; j++) {
                int cost = ca == b.charAt(j - 1) ? 0 : 1;
                curr[j] = Math.min(Math.min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] tmp = prev;
            prev = curr;
            curr = tmp;
        }
        return prev[n];
    }

    private static BlockState applyFacing(BlockState state, String facing) {
        return P2SGameCompat.applyFacing(state, facing);
    }

    public static class VbsScript {
        public Map<String, String> palette = new HashMap<>();
        public List<VbsLayer> structure = new ArrayList<>();
    }

    public static class VbsScriptV2 {
        public Map<String, String> palette = new HashMap<>();
        public List<StructurePart> structures = new ArrayList<>();
    }

    public static class StructurePart {
        public String name;
        public int priority = 0;
        public List<VbsAction> actions = new ArrayList<>();
    }

    public static class VbsLayer {
        public List<VbsAction> actions = new ArrayList<>();
    }

    public static class VbsAction {
        public String type;
        public String block;
        public List<Integer> from;
        public List<Integer> to;
        public List<List<Integer>> at;
        public String mode;
        public String axis;
        public String facing;
    }
}
