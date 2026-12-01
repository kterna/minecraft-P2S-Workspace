package com.p2s;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.p2s.compat.P2SGameCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Deterministic sparse non-air world capture, 3D greedy TOML generation, multi-file project
 * materialization, necessary-block equivalence checking, and program-side BlockState override.
 */
public final class WorldCaptureEngine {
    public static final int MAX_CAPTURE_VOLUME = 131_072;
    public static final String RAW_CAPTURE_PATH = "captured.toml";
    public static final String STATE_OVERRIDE_PART = "_state_overrides";
    private static final int Y_BAND_HEIGHT = 4;
    private static final int MAX_POINTS_PER_ACTION = 256;
    private static final int MAX_DIAGNOSTIC_SAMPLES = 20;

    static final List<String> COMMON_STATE_KEYS = Collections.unmodifiableList(Arrays.asList(
            "facing",
            "axis",
            "half",
            "hinge",
            "open",
            "part",
            "extended",
            "lit",
            "powered",
            "type",
            "face",
            "attachment",
            "vertical_direction",
            "orientation"
    ));
    private static final Set<String> COMMON_STATE_KEY_SET = new HashSet<>(COMMON_STATE_KEYS);

    private WorldCaptureEngine() {
    }

    public static final class BaselineVoxel {
        public int x;
        public int y;
        public int z;
        public String state;

        public BaselineVoxel() {
        }

        public BaselineVoxel(int x, int y, int z, String state) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.state = state;
        }
    }

    public static final class CaptureBaselineRecord {
        public String projectId;
        public long capturedAt;
        public int originX;
        public int originY;
        public int originZ;
        public int sizeX;
        public int sizeY;
        public int sizeZ;
        public int nonAirCount;
        public String rawWorkspacePath = RAW_CAPTURE_PATH;
        public List<BaselineVoxel> voxels = new ArrayList<>();
    }

    public static final class GridPos {
        public final int x;
        public final int y;
        public final int z;

        public GridPos(int x, int y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof GridPos)) return false;
            GridPos other = (GridPos) o;
            return x == other.x && y == other.y && z == other.z;
        }

        @Override
        public int hashCode() {
            return Objects.hash(x, y, z);
        }
    }

    public static final class VoxelEntry {
        public final int x;
        public final int y;
        public final int z;
        public final String blockId;
        public final Map<String, String> properties;
        public final String compactSpec;
        public final String fullSpec;

        public VoxelEntry(int x, int y, int z, String blockId, Map<String, String> properties,
                          String compactSpec, String fullSpec) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.blockId = blockId == null ? "" : blockId;
            this.properties = properties == null ? Collections.emptyMap() : new LinkedHashMap<>(properties);
            this.compactSpec = compactSpec == null ? this.blockId : compactSpec;
            this.fullSpec = fullSpec == null ? this.compactSpec : fullSpec;
        }
    }

    public static final class CaptureResult {
        public CaptureBaselineRecord baseline;
        public StructureBuilder.VbsScriptV2 script;
        public String toml;
        public int actionCount;
        public int paletteCount;
        public Map<String, Integer> blockCounts = new LinkedHashMap<>();
        public List<String> layerSummary = new ArrayList<>();
    }

    public static final class EquivalenceReport {
        public boolean equivalent;
        public int baselineCount;
        public int candidateCount;
        public int missing;
        public int extra;
        public int blockMismatch;
        public int outOfBounds;
        public int commonStateDiffs;
        public int noiseStateDiffs;
        public List<String> filesChecked = new ArrayList<>();
        public List<String> diagnostics = new ArrayList<>();
        public List<String> commonStateSamples = new ArrayList<>();
        public List<VoxelEntry> stateOverrideCandidates = new ArrayList<>();
    }

    public static void validateCaptureSize(Vec3i size) {
        if (size == null || size.getX() <= 0 || size.getY() <= 0 || size.getZ() <= 0) {
            throw new IllegalArgumentException("Capture region must have positive bounds");
        }
        long sx = size.getX();
        long sy = size.getY();
        long sz = size.getZ();
        if (sx > MAX_CAPTURE_VOLUME || sy > MAX_CAPTURE_VOLUME || sz > MAX_CAPTURE_VOLUME
                || sx * sy > MAX_CAPTURE_VOLUME || (sx * sy) * sz > MAX_CAPTURE_VOLUME) {
            throw new IllegalArgumentException("Capture volume exceeds limit " + MAX_CAPTURE_VOLUME);
        }
    }

    public static CaptureResult captureFromWorld(ServerLevel level, String projectId, BlockPos origin, Vec3i size) {
        if (level == null) {
            throw new IllegalStateException("Server world is unavailable");
        }
        if (origin == null) {
            throw new IllegalArgumentException("Capture region must have positive bounds");
        }
        validateCaptureSize(size);

        List<VoxelEntry> nonAir = new ArrayList<>();
        List<BaselineVoxel> baselineVoxels = new ArrayList<>();
        Map<String, Integer> blockCounts = new LinkedHashMap<>();
        int[] perLayerCounts = new int[size.getY()];
        int unloaded = 0;

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int ry = 0; ry < size.getY(); ry++) {
            for (int rz = 0; rz < size.getZ(); rz++) {
                for (int rx = 0; rx < size.getX(); rx++) {
                    cursor.set(origin.getX() + rx, origin.getY() + ry, origin.getZ() + rz);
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
                    Map<String, String> defaultProps = P2SGameCompat.statePropertyValues(state.getBlock().defaultBlockState());
                    String compact = formatCommonCompact(blockId, allProps, defaultProps);
                    String canonical = BlockStateSupport.formatCanonical(state);

                    nonAir.add(new VoxelEntry(rx, ry, rz, blockId, allProps, compact, canonical));
                    baselineVoxels.add(new BaselineVoxel(rx, ry, rz, canonical));
                    blockCounts.merge(blockId, 1, Integer::sum);
                    perLayerCounts[ry]++;
                }
            }
        }
        if (unloaded > 0) {
            throw new IllegalStateException("Region has " + unloaded + " unloaded blocks; load all chunks before capturing");
        }

        CaptureBaselineRecord baseline = new CaptureBaselineRecord();
        baseline.projectId = projectId == null ? "" : projectId;
        baseline.capturedAt = System.currentTimeMillis();
        baseline.originX = origin.getX();
        baseline.originY = origin.getY();
        baseline.originZ = origin.getZ();
        baseline.sizeX = size.getX();
        baseline.sizeY = size.getY();
        baseline.sizeZ = size.getZ();
        baseline.nonAirCount = baselineVoxels.size();
        baseline.rawWorkspacePath = RAW_CAPTURE_PATH;
        baseline.voxels = baselineVoxels;

        CaptureResult result = buildCaptureScriptAndToml(
                origin.getX(), origin.getY(), origin.getZ(),
                size.getX(), size.getY(), size.getZ(),
                nonAir
        );
        result.baseline = baseline;
        result.blockCounts = sortByCountDescending(blockCounts);
        result.layerSummary = buildLayerSummary(perLayerCounts);
        return result;
    }

    /** Pure capture encoder from sparse non-air voxels into greedy-meshed TOML/script (air omitted). */
    public static CaptureResult buildCaptureScriptAndToml(
            int originX, int originY, int originZ,
            int sizeX, int sizeY, int sizeZ,
            List<VoxelEntry> nonAirVoxels
    ) {
        CaptureResult result = new CaptureResult();
        StructureBuilder.VbsScriptV2 script = new StructureBuilder.VbsScriptV2();
        script.palette = new LinkedHashMap<>();
        script.structures = new ArrayList<>();

        Map<String, String> specToKey = new LinkedHashMap<>();
        List<String> keySpecs = new ArrayList<>();
        Map<String, Integer> counts = new LinkedHashMap<>();
        int[] perLayer = new int[Math.max(1, sizeY)];

        if (nonAirVoxels != null) {
            for (VoxelEntry voxel : nonAirVoxels) {
                if (voxel == null || P2SBackport.isBlank(voxel.blockId)) {
                    continue;
                }
                if (voxel.x < 0 || voxel.y < 0 || voxel.z < 0
                        || voxel.x >= sizeX || voxel.y >= sizeY || voxel.z >= sizeZ) {
                    continue;
                }
                counts.merge(voxel.blockId, 1, Integer::sum);
                perLayer[voxel.y]++;
                String spec = P2SBackport.isBlank(voxel.compactSpec) ? voxel.blockId : voxel.compactSpec;
                if (!specToKey.containsKey(spec)) {
                    String key = allocatePaletteKey(specToKey.values(), spec);
                    specToKey.put(spec, key);
                    script.palette.put(key, spec);
                    keySpecs.add(key);
                }
            }
        }

        Map<String, Integer> keyToIndex = new HashMap<>();
        for (int i = 0; i < keySpecs.size(); i++) {
            keyToIndex.put(keySpecs.get(i), i + 1);
        }

        int totalActions = 0;
        if (nonAirVoxels != null && !nonAirVoxels.isEmpty()) {
            int bandCount = (sizeY + Y_BAND_HEIGHT - 1) / Y_BAND_HEIGHT;
            @SuppressWarnings("unchecked")
            List<VoxelEntry>[] bands = new List[bandCount];
            for (int b = 0; b < bandCount; b++) {
                bands[b] = new ArrayList<>();
            }
            for (VoxelEntry voxel : nonAirVoxels) {
                if (voxel == null || P2SBackport.isBlank(voxel.blockId)) {
                    continue;
                }
                if (voxel.x < 0 || voxel.y < 0 || voxel.z < 0
                        || voxel.x >= sizeX || voxel.y >= sizeY || voxel.z >= sizeZ) {
                    continue;
                }
                bands[voxel.y / Y_BAND_HEIGHT].add(voxel);
            }

            for (int b = 0; b < bandCount; b++) {
                if (bands[b].isEmpty()) {
                    continue;
                }
                int yStart = b * Y_BAND_HEIGHT;
                int yEnd = Math.min(sizeY - 1, yStart + Y_BAND_HEIGHT - 1);
                int bandH = yEnd - yStart + 1;
                int[][][] grid = new int[sizeX][bandH][sizeZ];
                for (VoxelEntry voxel : bands[b]) {
                    String spec = P2SBackport.isBlank(voxel.compactSpec) ? voxel.blockId : voxel.compactSpec;
                    Integer idx = keyToIndex.get(specToKey.get(spec));
                    if (idx != null) {
                        grid[voxel.x][voxel.y - yStart][voxel.z] = idx;
                    }
                }
                StructureBuilder.StructurePart part = new StructureBuilder.StructurePart();
                part.name = bandCount == 1
                        ? "captured_structure"
                        : String.format(Locale.ROOT, "captured_y%02d_%02d", yStart, yEnd);
                part.priority = b;
                part.actions = greedyMeshBand(grid, sizeX, bandH, sizeZ, yStart, keySpecs);
                if (!part.actions.isEmpty()) {
                    totalActions += part.actions.size();
                    script.structures.add(part);
                }
            }
        }

        ProjectPersistence.WorkspaceFileRecord ws = new ProjectPersistence.WorkspaceFileRecord();
        ws.path = RAW_CAPTURE_PATH;
        ws.name = "captured";
        ws.type = "generated";
        ws.origin = new ProjectPersistence.Vec3Data();
        ws.origin.x = originX;
        ws.origin.y = originY;
        ws.origin.z = originZ;
        ws.size = new ProjectPersistence.Vec3Data();
        ws.size.x = sizeX;
        ws.size.y = sizeY;
        ws.size.z = sizeZ;

        result.script = script;
        result.toml = WorkspaceTomlCodec.write(WorkspaceTomlCodec.fromWorkspace(ws, script));
        result.actionCount = totalActions;
        result.paletteCount = script.palette.size();
        result.blockCounts = sortByCountDescending(counts);
        result.layerSummary = buildLayerSummary(perLayer);
        return result;
    }

    private static List<StructureBuilder.VbsAction> greedyMeshBand(
            int[][][] grid, int sizeX, int bandH, int sizeZ, int yOffset, List<String> keysByZeroIndex
    ) {
        List<StructureBuilder.VbsAction> actions = new ArrayList<>();
        Map<Integer, List<List<Integer>>> isolatedPoints = new LinkedHashMap<>();

        for (int ly = 0; ly < bandH; ly++) {
            for (int z = 0; z < sizeZ; z++) {
                for (int x = 0; x < sizeX; x++) {
                    int val = grid[x][ly][z];
                    if (val == 0) {
                        continue;
                    }
                    int dx = 1;
                    while (x + dx < sizeX && grid[x + dx][ly][z] == val) {
                        dx++;
                    }
                    int dz = 1;
                    outerZ:
                    while (z + dz < sizeZ) {
                        for (int ix = 0; ix < dx; ix++) {
                            if (grid[x + ix][ly][z + dz] != val) {
                                break outerZ;
                            }
                        }
                        dz++;
                    }
                    int dy = 1;
                    outerY:
                    while (ly + dy < bandH) {
                        for (int iz = 0; iz < dz; iz++) {
                            for (int ix = 0; ix < dx; ix++) {
                                if (grid[x + ix][ly + dy][z + iz] != val) {
                                    break outerY;
                                }
                            }
                        }
                        dy++;
                    }
                    for (int iy = 0; iy < dy; iy++) {
                        for (int iz = 0; iz < dz; iz++) {
                            for (int ix = 0; ix < dx; ix++) {
                                grid[x + ix][ly + iy][z + iz] = 0;
                            }
                        }
                    }

                    int x1 = x;
                    int y1 = yOffset + ly;
                    int z1 = z;
                    int x2 = x1 + dx - 1;
                    int y2 = y1 + dy - 1;
                    int z2 = z1 + dz - 1;
                    String blockKey = keysByZeroIndex.get(val - 1);

                    if (dx == 1 && dy == 1 && dz == 1) {
                        isolatedPoints.computeIfAbsent(val, ignored -> new ArrayList<>())
                                .add(Arrays.asList(x1, y1, z1));
                    } else if ((dx == 1 ? 1 : 0) + (dy == 1 ? 1 : 0) + (dz == 1 ? 1 : 0) == 2) {
                        StructureBuilder.VbsAction line = new StructureBuilder.VbsAction();
                        line.type = "line";
                        line.block = blockKey;
                        line.from = Arrays.asList(x1, y1, z1);
                        line.to = Arrays.asList(x2, y2, z2);
                        actions.add(line);
                    } else if (dx == 1 || dy == 1 || dz == 1) {
                        StructureBuilder.VbsAction plane = new StructureBuilder.VbsAction();
                        plane.type = "plane";
                        plane.block = blockKey;
                        plane.mode = "solid";
                        plane.axis = dx == 1 ? "x" : (dy == 1 ? "y" : "z");
                        plane.from = Arrays.asList(x1, y1, z1);
                        plane.to = Arrays.asList(x2, y2, z2);
                        actions.add(plane);
                    } else {
                        StructureBuilder.VbsAction box = new StructureBuilder.VbsAction();
                        box.type = "box";
                        box.block = blockKey;
                        box.mode = "solid";
                        box.from = Arrays.asList(x1, y1, z1);
                        box.to = Arrays.asList(x2, y2, z2);
                        actions.add(box);
                    }
                }
            }
        }

        for (Map.Entry<Integer, List<List<Integer>>> entry : isolatedPoints.entrySet()) {
            String blockKey = keysByZeroIndex.get(entry.getKey() - 1);
            List<List<Integer>> pts = entry.getValue();
            for (int i = 0; i < pts.size(); i += MAX_POINTS_PER_ACTION) {
                StructureBuilder.VbsAction points = new StructureBuilder.VbsAction();
                points.type = "points";
                points.block = blockKey;
                points.at = new ArrayList<>(pts.subList(i, Math.min(pts.size(), i + MAX_POINTS_PER_ACTION)));
                actions.add(points);
            }
        }
        return actions;
    }

    public static EquivalenceReport verifyProjectEquivalence(
            ProjectPersistence.ProjectRecord project,
            CaptureBaselineRecord baseline,
            List<String> candidatePathsArg,
            List<String> excludePathsArg
    ) {
        return verifyProjectEquivalence(project, baseline, candidatePathsArg, excludePathsArg, null);
    }

    public static EquivalenceReport verifyProjectEquivalence(
            ProjectPersistence.ProjectRecord project,
            CaptureBaselineRecord baseline,
            List<String> candidatePathsArg,
            List<String> excludePathsArg,
            Map<String, StructureBuilder.VbsScriptV2> scriptOverrides
    ) {
        if (project == null || project.boundsOrigin == null || project.boundsSize == null) {
            throw new IllegalArgumentException("Current project has incomplete bounds");
        }
        if (baseline == null || baseline.voxels == null) {
            throw new IllegalArgumentException("Project has no captured baseline");
        }
        Set<String> includedPaths = resolveCandidatePaths(project, baseline.rawWorkspacePath, candidatePathsArg, excludePathsArg);
        List<PartPlacement> orderedParts = new ArrayList<>();
        int fileOrder = 0;
        for (String path : includedPaths) {
            ProjectPersistence.WorkspaceFileRecord ws = project.workspaceFiles.get(path);
            if (ws == null) {
                continue;
            }
            StructureBuilder.VbsScriptV2 effective;
            if (scriptOverrides != null && scriptOverrides.containsKey(path)) {
                effective = scriptOverrides.get(path);
            } else {
                effective = ws.pendingPatch != null && ws.pendingPatch.nextScript != null
                        ? ws.pendingPatch.nextScript
                        : ws.current;
            }
            if (effective == null || effective.structures == null) {
                fileOrder++;
                continue;
            }
            int offX = (ws.origin == null ? project.boundsOrigin.x : ws.origin.x) - project.boundsOrigin.x;
            int offY = (ws.origin == null ? project.boundsOrigin.y : ws.origin.y) - project.boundsOrigin.y;
            int offZ = (ws.origin == null ? project.boundsOrigin.z : ws.origin.z) - project.boundsOrigin.z;
            for (int pIdx = 0; pIdx < effective.structures.size(); pIdx++) {
                StructureBuilder.StructurePart part = effective.structures.get(pIdx);
                if (part == null) {
                    continue;
                }
                orderedParts.add(new PartPlacement(path, effective.palette, part, part.priority, fileOrder, pIdx, offX, offY, offZ));
            }
            fileOrder++;
        }

        orderedParts.sort(Comparator
                .comparingInt((PartPlacement p) -> p.priority)
                .thenComparingInt(p -> p.fileOrder)
                .thenComparingInt(p -> p.partIndex));

        Map<GridPos, VoxelEntry> candidateMap = new LinkedHashMap<>();
        int outOfBounds = 0;
        for (PartPlacement placement : orderedParts) {
            StructureBuilder.VbsScriptV2 single = new StructureBuilder.VbsScriptV2();
            single.palette = placement.palette == null ? Collections.emptyMap() : placement.palette;
            single.structures = Collections.singletonList(placement.part);
            Map<StructurePatchEngine.Int3, BlockState> materialized = StructurePatchEngine.materialize(single);
            for (Map.Entry<StructurePatchEngine.Int3, BlockState> entry : materialized.entrySet()) {
                StructurePatchEngine.Int3 pos = entry.getKey();
                BlockState state = entry.getValue();
                int gx = pos.x() + placement.offX;
                int gy = pos.y() + placement.offY;
                int gz = pos.z() + placement.offZ;
                if (gx < 0 || gy < 0 || gz < 0
                        || gx >= baseline.sizeX || gy >= baseline.sizeY || gz >= baseline.sizeZ) {
                    outOfBounds++;
                    continue;
                }
                if (state == null || state.isAir()) {
                    candidateMap.remove(new GridPos(gx, gy, gz));
                    continue;
                }
                String blockId = P2SGameCompat.blockId(state);
                Map<String, String> allProps = P2SGameCompat.statePropertyValues(state);
                Map<String, String> defaultProps = P2SGameCompat.statePropertyValues(state.getBlock().defaultBlockState());
                String compact = formatCommonCompact(blockId, allProps, defaultProps);
                String canonical = BlockStateSupport.formatCanonical(state);
                candidateMap.put(new GridPos(gx, gy, gz), new VoxelEntry(gx, gy, gz, blockId, allProps, compact, canonical));
            }
        }

        EquivalenceReport report = compareVoxels(baseline, candidateMap, outOfBounds);
        report.filesChecked = new ArrayList<>(includedPaths);
        return report;
    }

    /** Pure voxel comparison helper checking non-air identity + common/noise state differences. */
    public static EquivalenceReport compareVoxels(
            CaptureBaselineRecord baseline,
            Map<GridPos, VoxelEntry> candidateMap,
            int outOfBounds
    ) {
        EquivalenceReport report = new EquivalenceReport();
        if (baseline == null || baseline.voxels == null) {
            throw new IllegalArgumentException("Baseline is empty");
        }
        Map<GridPos, VoxelEntry> candidate = candidateMap == null ? Collections.emptyMap() : candidateMap;
        Map<GridPos, BaselineVoxel> baseMap = new LinkedHashMap<>();
        for (BaselineVoxel v : baseline.voxels) {
            if (v == null || P2SBackport.isBlank(v.state)) {
                continue;
            }
            baseMap.put(new GridPos(v.x, v.y, v.z), v);
        }

        report.baselineCount = baseMap.size();
        report.candidateCount = candidate.size();
        report.outOfBounds = Math.max(0, outOfBounds);

        for (Map.Entry<GridPos, BaselineVoxel> entry : baseMap.entrySet()) {
            GridPos pos = entry.getKey();
            BaselineVoxel bv = entry.getValue();
            ParsedBlockSpec parsedBase = parseSpecProperties(bv.state);
            VoxelEntry cv = candidate.get(pos);
            if (cv == null) {
                report.missing++;
                if (report.diagnostics.size() < MAX_DIAGNOSTIC_SAMPLES) {
                    report.diagnostics.add("MISSING [" + pos.x + "," + pos.y + "," + pos.z + "] expected " + parsedBase.blockId);
                }
                continue;
            }
            if (!Objects.equals(parsedBase.blockId, normalizeBlockId(cv.blockId))) {
                report.blockMismatch++;
                if (report.diagnostics.size() < MAX_DIAGNOSTIC_SAMPLES) {
                    report.diagnostics.add("MISMATCH [" + pos.x + "," + pos.y + "," + pos.z + "] expected "
                            + parsedBase.blockId + " got " + cv.blockId);
                }
                continue;
            }
            Map<String, String> baseCommon = extractCommonProperties(parsedBase.properties);
            Map<String, String> candCommon = extractCommonProperties(cv.properties);
            if (!Objects.equals(baseCommon, candCommon)) {
                report.commonStateDiffs++;
                String baseCommonSpec = formatCommonCompact(parsedBase.blockId, baseCommon, null);
                String candCommonSpec = formatCommonCompact(cv.blockId, candCommon, null);
                report.stateOverrideCandidates.add(new VoxelEntry(
                        pos.x, pos.y, pos.z, parsedBase.blockId, baseCommon, baseCommonSpec, bv.state));
                if (report.commonStateSamples.size() < MAX_DIAGNOSTIC_SAMPLES) {
                    report.commonStateSamples.add("STATE [" + pos.x + "," + pos.y + "," + pos.z + "] baseline="
                            + baseCommonSpec + " candidate=" + candCommonSpec);
                }
            } else if (!Objects.equals(bv.state, cv.fullSpec)) {
                report.noiseStateDiffs++;
            }
        }

        for (Map.Entry<GridPos, VoxelEntry> entry : candidate.entrySet()) {
            GridPos pos = entry.getKey();
            if (!baseMap.containsKey(pos)) {
                report.extra++;
                if (report.diagnostics.size() < MAX_DIAGNOSTIC_SAMPLES) {
                    report.diagnostics.add("EXTRA [" + pos.x + "," + pos.y + "," + pos.z + "] unexpected " + entry.getValue().blockId);
                }
            }
        }

        if (report.outOfBounds > 0 && report.diagnostics.size() < MAX_DIAGNOSTIC_SAMPLES) {
            report.diagnostics.add("OUT_OF_BOUNDS count=" + report.outOfBounds);
        }

        report.equivalent = report.missing == 0
                && report.extra == 0
                && report.blockMismatch == 0
                && report.outOfBounds == 0;
        return report;
    }

    /**
     * Programmatically overrides differing common BlockState properties onto {@code targetScript}
     * using a high-priority {@value #STATE_OVERRIDE_PART} part.
     */
    public static int applyStateOverridesToScript(
            StructureBuilder.VbsScriptV2 targetScript,
            BlockPos projectOrigin,
            BlockPos workspaceOrigin,
            List<VoxelEntry> overrideVoxels
    ) {
        return applyStateOverridesToScript(targetScript, projectOrigin, workspaceOrigin, null, overrideVoxels, 1000);
    }

    public static int applyStateOverridesToScript(
            StructureBuilder.VbsScriptV2 targetScript,
            BlockPos projectOrigin,
            BlockPos workspaceOrigin,
            Vec3i workspaceSize,
            List<VoxelEntry> overrideVoxels,
            int minPriority
    ) {
        if (targetScript == null || overrideVoxels == null || overrideVoxels.isEmpty()) {
            return 0;
        }
        if (targetScript.palette == null) {
            targetScript.palette = new LinkedHashMap<>();
        }
        if (targetScript.structures == null) {
            targetScript.structures = new ArrayList<>();
        }

        // Preserve any prior _state_overrides points so repeated refactor passes merge instead of wiping them.
        Map<GridPos, String> mergedByLocalPos = new LinkedHashMap<>();
        for (StructureBuilder.StructurePart existing : targetScript.structures) {
            if (existing == null || !STATE_OVERRIDE_PART.equals(existing.name) || existing.actions == null) {
                continue;
            }
            for (StructureBuilder.VbsAction action : existing.actions) {
                if (action == null || action.at == null || action.block == null) {
                    continue;
                }
                String resolvedSpec = targetScript.palette.getOrDefault(action.block, action.block);
                if (resolvedSpec == null || P2SBackport.isBlank(resolvedSpec)) {
                    continue;
                }
                String trimmedSpec = P2SBackport.strip(resolvedSpec);
                for (List<Integer> pt : action.at) {
                    if (pt == null || pt.size() < 3 || pt.get(0) == null || pt.get(1) == null || pt.get(2) == null) {
                        continue;
                    }
                    int lx = pt.get(0);
                    int ly = pt.get(1);
                    int lz = pt.get(2);
                    if (workspaceSize != null) {
                        if (lx < 0 || ly < 0 || lz < 0
                                || lx >= workspaceSize.getX() || ly >= workspaceSize.getY() || lz >= workspaceSize.getZ()) {
                            continue;
                        }
                    }
                    mergedByLocalPos.put(new GridPos(lx, ly, lz), trimmedSpec);
                }
            }
        }
        targetScript.structures.removeIf(p -> p != null && STATE_OVERRIDE_PART.equals(p.name));

        int offX = (projectOrigin == null ? 0 : projectOrigin.getX()) - (workspaceOrigin == null ? 0 : workspaceOrigin.getX());
        int offY = (projectOrigin == null ? 0 : projectOrigin.getY()) - (workspaceOrigin == null ? 0 : workspaceOrigin.getY());
        int offZ = (projectOrigin == null ? 0 : projectOrigin.getZ()) - (workspaceOrigin == null ? 0 : workspaceOrigin.getZ());

        int newCount = 0;
        for (VoxelEntry voxel : overrideVoxels) {
            if (voxel == null || P2SBackport.isBlank(voxel.compactSpec)) {
                continue;
            }
            int lx = voxel.x + offX;
            int ly = voxel.y + offY;
            int lz = voxel.z + offZ;
            if (workspaceSize != null) {
                if (lx < 0 || ly < 0 || lz < 0
                        || lx >= workspaceSize.getX() || ly >= workspaceSize.getY() || lz >= workspaceSize.getZ()) {
                    continue;
                }
            }
            mergedByLocalPos.put(new GridPos(lx, ly, lz), P2SBackport.strip(voxel.compactSpec));
            newCount++;
        }

        if (mergedByLocalPos.isEmpty()) {
            return 0;
        }

        Map<String, String> specToExistingKey = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : targetScript.palette.entrySet()) {
            if (entry.getValue() != null) {
                specToExistingKey.putIfAbsent(P2SBackport.strip(entry.getValue()), entry.getKey());
            }
        }

        Map<String, List<List<Integer>>> grouped = new LinkedHashMap<>();
        for (Map.Entry<GridPos, String> entry : mergedByLocalPos.entrySet()) {
            GridPos pos = entry.getKey();
            String spec = entry.getValue();
            String key = specToExistingKey.get(spec);
            if (key == null) {
                key = allocatePaletteKey(targetScript.palette.keySet(), spec);
                targetScript.palette.put(key, spec);
                specToExistingKey.put(spec, key);
            }
            grouped.computeIfAbsent(key, ignored -> new ArrayList<>())
                    .add(Arrays.asList(pos.x, pos.y, pos.z));
        }

        int maxExisting = Integer.MIN_VALUE;
        for (StructureBuilder.StructurePart existing : targetScript.structures) {
            if (existing != null && existing.priority > maxExisting) {
                maxExisting = existing.priority;
            }
        }
        StructureBuilder.StructurePart part = new StructureBuilder.StructurePart();
        part.name = STATE_OVERRIDE_PART;
        if (maxExisting == Integer.MIN_VALUE) {
            part.priority = Math.max(minPriority, 1000);
        } else if (maxExisting >= Integer.MAX_VALUE - 10) {
            part.priority = Integer.MAX_VALUE;
        } else {
            part.priority = Math.max(minPriority, maxExisting + 10);
        }
        part.actions = new ArrayList<>();
        for (Map.Entry<String, List<List<Integer>>> entry : grouped.entrySet()) {
            List<List<Integer>> pts = entry.getValue();
            for (int i = 0; i < pts.size(); i += MAX_POINTS_PER_ACTION) {
                StructureBuilder.VbsAction action = new StructureBuilder.VbsAction();
                action.type = "points";
                action.block = entry.getKey();
                action.at = new ArrayList<>(pts.subList(i, Math.min(pts.size(), i + MAX_POINTS_PER_ACTION)));
                part.actions.add(action);
            }
        }
        targetScript.structures.add(part);
        return newCount;
    }

    public static Set<String> resolveCandidatePaths(
            ProjectPersistence.ProjectRecord project,
            String rawPath,
            List<String> candidatePathsArg,
            List<String> excludePathsArg
    ) {
        Set<String> selected = new LinkedHashSet<>();
        if (project == null || project.workspaceFiles == null || project.workspaceFiles.isEmpty()) {
            return selected;
        }
        if (candidatePathsArg != null && !candidatePathsArg.isEmpty()) {
            for (String raw : candidatePathsArg) {
                String norm = ProjectPersistence.normalizeWorkspacePath(raw);
                if (project.workspaceFiles.containsKey(norm)) {
                    selected.add(norm);
                }
            }
        } else {
            String normalizedRaw = ProjectPersistence.normalizeWorkspacePath(rawPath == null ? RAW_CAPTURE_PATH : rawPath);
            Set<String> excludes = new HashSet<>();
            if (excludePathsArg != null && !excludePathsArg.isEmpty()) {
                for (String raw : excludePathsArg) {
                    excludes.add(ProjectPersistence.normalizeWorkspacePath(raw));
                }
            } else if (project.workspaceFiles.size() > 1 && project.workspaceFiles.containsKey(normalizedRaw)) {
                excludes.add(normalizedRaw);
            }
            for (String path : project.workspaceFiles.keySet()) {
                if (!excludes.contains(path)) {
                    selected.add(path);
                }
            }
        }
        return selected;
    }

    public static JsonObject toCaptureSummaryJson(String rawPath, CaptureResult capture) {
        JsonObject summary = new JsonObject();
        summary.addProperty("raw_path", rawPath == null ? RAW_CAPTURE_PATH : rawPath);
        if (capture.baseline != null) {
            summary.addProperty("non_air_count", capture.baseline.nonAirCount);
            JsonArray size = new JsonArray();
            size.add(capture.baseline.sizeX);
            size.add(capture.baseline.sizeY);
            size.add(capture.baseline.sizeZ);
            summary.add("size", size);
        }
        summary.addProperty("action_count", capture.actionCount);
        summary.addProperty("palette_count", capture.paletteCount);
        JsonObject counts = new JsonObject();
        int shown = 0;
        for (Map.Entry<String, Integer> entry : capture.blockCounts.entrySet()) {
            if (shown++ >= 30) {
                break;
            }
            counts.addProperty(entry.getKey(), entry.getValue());
        }
        summary.add("block_counts", counts);
        JsonArray layers = new JsonArray();
        for (String line : capture.layerSummary) {
            layers.add(line);
        }
        summary.add("layer_summary", layers);
        return summary;
    }

    public static JsonObject toReportJson(EquivalenceReport report) {
        JsonObject obj = new JsonObject();
        obj.addProperty("equivalent", report.equivalent);
        obj.addProperty("baseline_count", report.baselineCount);
        obj.addProperty("candidate_count", report.candidateCount);
        obj.addProperty("missing", report.missing);
        obj.addProperty("extra", report.extra);
        obj.addProperty("block_mismatch", report.blockMismatch);
        obj.addProperty("out_of_bounds", report.outOfBounds);
        obj.addProperty("common_state_diffs", report.commonStateDiffs);
        obj.addProperty("noise_state_diffs", report.noiseStateDiffs);
        obj.addProperty("override_needed", report.commonStateDiffs > 0);
        JsonArray files = new JsonArray();
        report.filesChecked.forEach(files::add);
        obj.add("files_checked", files);
        JsonArray diags = new JsonArray();
        report.diagnostics.forEach(diags::add);
        obj.add("diagnostics", diags);
        JsonArray stateSamples = new JsonArray();
        report.commonStateSamples.forEach(stateSamples::add);
        obj.add("common_state_samples", stateSamples);
        return obj;
    }

    static String formatCommonCompact(String blockId, Map<String, String> allProps, Map<String, String> defaultProps) {
        String id = normalizeBlockId(blockId);
        if (allProps == null || allProps.isEmpty()) {
            return id;
        }
        List<String> parts = new ArrayList<>();
        for (String key : COMMON_STATE_KEYS) {
            if (!allProps.containsKey(key)) {
                continue;
            }
            String value = allProps.get(key);
            if (value == null) {
                continue;
            }
            if (defaultProps != null && Objects.equals(value, defaultProps.get(key))) {
                continue;
            }
            parts.add(key + "=" + value);
        }
        return parts.isEmpty() ? id : id + "[" + String.join(",", parts) + "]";
    }

    static Map<String, String> extractCommonProperties(Map<String, String> allProps) {
        Map<String, String> out = new LinkedHashMap<>();
        if (allProps == null || allProps.isEmpty()) {
            return out;
        }
        for (String key : COMMON_STATE_KEYS) {
            if (allProps.containsKey(key)) {
                out.put(key, allProps.get(key));
            }
        }
        return out;
    }

    static ParsedBlockSpec parseSpecProperties(String rawSpec) {
        String trimmed = rawSpec == null ? "" : P2SBackport.strip(rawSpec);
        String id = normalizeBlockId(BlockStateSupport.extractBaseBlockId(trimmed));
        Map<String, String> props = new LinkedHashMap<>();
        int open = trimmed.indexOf('[');
        int close = trimmed.lastIndexOf(']');
        if (open >= 0 && close > open) {
            String inner = trimmed.substring(open + 1, close);
            for (String pair : inner.split(",")) {
                int eq = pair.indexOf('=');
                if (eq > 0 && eq < pair.length() - 1) {
                    String k = P2SBackport.strip(pair.substring(0, eq)).toLowerCase(Locale.ROOT);
                    String v = P2SBackport.strip(pair.substring(eq + 1)).toLowerCase(Locale.ROOT);
                    if (!k.isEmpty()) {
                        props.put(k, v);
                    }
                }
            }
        }
        return new ParsedBlockSpec(id, props);
    }

    private static String normalizeBlockId(String rawId) {
        if (rawId == null || P2SBackport.isBlank(rawId)) {
            return "";
        }
        String trimmed = P2SBackport.strip(rawId).toLowerCase(Locale.ROOT);
        return trimmed.contains(":") ? trimmed : "minecraft:" + trimmed;
    }

    private static String allocatePaletteKey(Iterable<String> existingKeys, String spec) {
        Set<String> used = new HashSet<>();
        if (existingKeys != null) {
            for (String k : existingKeys) {
                used.add(k);
            }
        }
        String base = sanitizeKey(spec);
        if (base.isEmpty()) {
            base = "block";
        }
        if (!used.contains(base)) {
            return base;
        }
        int suffix = 2;
        while (used.contains(base + "_" + suffix)) {
            suffix++;
        }
        return base + "_" + suffix;
    }

    private static String sanitizeKey(String spec) {
        String s = spec == null ? "" : spec.toLowerCase(Locale.ROOT);
        if (s.startsWith("minecraft:")) {
            s = s.substring("minecraft:".length());
        }
        s = s.replace('[', '_').replace(']', '_').replace('=', '_').replace(',', '_').replace(':', '_');
        s = s.replaceAll("[^a-z0-9_]+", "_").replaceAll("_+", "_");
        s = s.replaceAll("^_+|_+$", "");
        if (s.length() > 40) {
            s = s.substring(0, 40).replaceAll("_+$", "");
        }
        return s;
    }

    private static Map<String, Integer> sortByCountDescending(Map<String, Integer> raw) {
        List<Map.Entry<String, Integer>> list = new ArrayList<>(raw.entrySet());
        list.sort((a, b) -> {
            int cmp = Integer.compare(b.getValue(), a.getValue());
            return cmp != 0 ? cmp : a.getKey().compareTo(b.getKey());
        });
        Map<String, Integer> sorted = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> entry : list) {
            sorted.put(entry.getKey(), entry.getValue());
        }
        return sorted;
    }

    private static List<String> buildLayerSummary(int[] perLayer) {
        List<String> summary = new ArrayList<>();
        for (int y = 0; y < perLayer.length; y++) {
            if (perLayer[y] > 0) {
                summary.add("y=" + y + ": " + perLayer[y] + " blocks");
            }
        }
        return summary;
    }

    private static final class PartPlacement {
        final String path;
        final Map<String, String> palette;
        final StructureBuilder.StructurePart part;
        final int priority;
        final int fileOrder;
        final int partIndex;
        final int offX;
        final int offY;
        final int offZ;

        PartPlacement(String path, Map<String, String> palette, StructureBuilder.StructurePart part,
                      int priority, int fileOrder, int partIndex, int offX, int offY, int offZ) {
            this.path = path;
            this.palette = palette;
            this.part = part;
            this.priority = priority;
            this.fileOrder = fileOrder;
            this.partIndex = partIndex;
            this.offX = offX;
            this.offY = offY;
            this.offZ = offZ;
        }
    }

    static final class ParsedBlockSpec {
        final String blockId;
        final Map<String, String> properties;

        ParsedBlockSpec(String blockId, Map<String, String> properties) {
            this.blockId = blockId;
            this.properties = properties;
        }
    }
}
