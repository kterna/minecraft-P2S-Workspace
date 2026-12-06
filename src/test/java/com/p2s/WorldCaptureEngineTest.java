package com.p2s;

import com.p2s.WorldCaptureEngine.BaselineVoxel;
import com.p2s.WorldCaptureEngine.CaptureBaselineRecord;
import com.p2s.WorldCaptureEngine.CaptureResult;
import com.p2s.WorldCaptureEngine.EquivalenceReport;
import com.p2s.WorldCaptureEngine.GridPos;
import com.p2s.WorldCaptureEngine.VoxelEntry;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class WorldCaptureEngineTest {

    @Test
    void captureGreedyMeshesNonAirOnlyAndOmitsAirAndNoiseStates() {
        List<VoxelEntry> voxels = new ArrayList<>();
        Map<String, String> stairsProps = new LinkedHashMap<>();
        stairsProps.put("facing", "east");
        stairsProps.put("half", "top");
        stairsProps.put("shape", "outer_left");
        stairsProps.put("waterlogged", "false");
        Map<String, String> stairsDefaults = new LinkedHashMap<>();
        stairsDefaults.put("facing", "north");
        stairsDefaults.put("half", "bottom");
        stairsDefaults.put("shape", "straight");
        stairsDefaults.put("waterlogged", "false");

        String stairsCompact = WorldCaptureEngine.formatCommonCompact("minecraft:oak_stairs", stairsProps, stairsDefaults);
        assertEquals("minecraft:oak_stairs[facing=east,half=top]", stairsCompact);

        // 2x1x2 solid slab of stone bricks at y=0 (air everywhere else in 4x4x4 box)
        for (int x = 0; x < 2; x++) {
            for (int z = 0; z < 2; z++) {
                voxels.add(new VoxelEntry(x, 0, z, "minecraft:stone_bricks",
                        Collections.emptyMap(), "minecraft:stone_bricks", "minecraft:stone_bricks"));
            }
        }
        // Single stair block at (3, 1, 3)
        voxels.add(new VoxelEntry(3, 1, 3, "minecraft:oak_stairs",
                stairsProps, stairsCompact, "minecraft:oak_stairs[facing=east,half=top,shape=outer_left]"));

        CaptureResult result = WorldCaptureEngine.buildCaptureScriptAndToml(100, 64, 200, 4, 4, 4, voxels);
        assertNotNull(result.toml);
        assertFalse(result.toml.contains("minecraft:air"), "Air must never be written into captured TOML");
        assertTrue(result.toml.contains("type = \"plane\""), "2x1x2 slab should greedy-mesh into a plane");
        assertTrue(result.toml.contains("type = \"points\""), "Isolated voxel should be grouped as points");
        assertTrue(result.toml.contains("minecraft:oak_stairs[facing=east,half=top]"));
        assertFalse(result.toml.contains("shape=outer_left"));

        WorkspaceTomlCodec.WorkspaceTomlDocument parsed = WorkspaceTomlCodec.parse(result.toml);
        assertEquals("generated", parsed.workspace.type);
        assertEquals(2, parsed.palette.size());
        assertFalse(parsed.palette.values().stream().anyMatch(v -> v.endsWith(":air") || "air".equals(v)));
        assertEquals(2, result.actionCount);
    }

    @Test
    void equivalenceChecksNecessaryBlocksOnlyAndSeparatesOverridableStateDiffs() {
        CaptureBaselineRecord baseline = new CaptureBaselineRecord();
        baseline.projectId = "test-proj";
        baseline.sizeX = 4;
        baseline.sizeY = 4;
        baseline.sizeZ = 4;
        baseline.voxels = Arrays.asList(
                new BaselineVoxel(0, 0, 0, "minecraft:oak_leaves[distance=3,persistent=false]"),
                new BaselineVoxel(1, 0, 0, "minecraft:oak_stairs[facing=east,half=top,shape=straight]"),
                new BaselineVoxel(2, 0, 0, "minecraft:oak_door[facing=west,half=upper,hinge=right,open=true]")
        );

        Map<GridPos, VoxelEntry> candidate = new LinkedHashMap<>();
        candidate.put(new GridPos(0, 0, 0), new VoxelEntry(0, 0, 0, "minecraft:oak_leaves",
                Collections.singletonMap("distance", "7"), "minecraft:oak_leaves", "minecraft:oak_leaves[distance=7,persistent=true]"));
        candidate.put(new GridPos(1, 0, 0), new VoxelEntry(1, 0, 0, "minecraft:oak_stairs",
                Collections.singletonMap("facing", "north"), "minecraft:oak_stairs", "minecraft:oak_stairs[facing=north,half=bottom]"));
        Map<String, String> doorProps = new LinkedHashMap<>();
        doorProps.put("facing", "west");
        doorProps.put("half", "upper");
        doorProps.put("hinge", "right");
        doorProps.put("open", "true");
        candidate.put(new GridPos(2, 0, 0), new VoxelEntry(2, 0, 0, "minecraft:oak_door",
                doorProps, "minecraft:oak_door[facing=west,half=upper,hinge=right,open=true]",
                "minecraft:oak_door[facing=west,half=upper,hinge=right,open=true]"));

        EquivalenceReport report = WorldCaptureEngine.compareVoxels(baseline, candidate, 0);
        assertTrue(report.equivalent, "Matching block IDs/coordinates pass necessary-block equivalence");
        assertEquals(0, report.missing);
        assertEquals(0, report.extra);
        assertEquals(0, report.blockMismatch);
        assertEquals(1, report.noiseStateDiffs, "Leaves distance diff is noise, not common state override");
        assertEquals(1, report.commonStateDiffs, "Stair facing/half mismatch is flagged for program state override");
        assertEquals(1, report.stateOverrideCandidates.size());
        assertEquals("minecraft:oak_stairs[facing=east,half=top]", report.stateOverrideCandidates.get(0).compactSpec);
    }

    @Test
    void equivalenceFailsOnMissingExtraOrMismatchedBlocks() {
        CaptureBaselineRecord baseline = new CaptureBaselineRecord();
        baseline.sizeX = 4;
        baseline.sizeY = 4;
        baseline.sizeZ = 4;
        baseline.voxels = Arrays.asList(
                new BaselineVoxel(0, 0, 0, "minecraft:stone"),
                new BaselineVoxel(1, 0, 0, "minecraft:oak_planks")
        );

        Map<GridPos, VoxelEntry> candidate = new LinkedHashMap<>();
        candidate.put(new GridPos(0, 0, 0), new VoxelEntry(0, 0, 0, "minecraft:cobblestone",
                Collections.emptyMap(), "minecraft:cobblestone", "minecraft:cobblestone"));
        candidate.put(new GridPos(3, 0, 0), new VoxelEntry(3, 0, 0, "minecraft:glass",
                Collections.emptyMap(), "minecraft:glass", "minecraft:glass"));

        EquivalenceReport report = WorldCaptureEngine.compareVoxels(baseline, candidate, 2);
        assertFalse(report.equivalent);
        assertEquals(1, report.missing);
        assertEquals(1, report.extra);
        assertEquals(1, report.blockMismatch);
        assertEquals(2, report.outOfBounds);
    }

    @Test
    void airCarvingOmittedModeAndWorkspaceBoundsAndTomlEdgeCases() {
        // Omitted action mode defaults to solid in PatchValidator
        StructureBuilder.VbsScriptV2 script = new StructureBuilder.VbsScriptV2();
        script.palette.put("stone", "minecraft:stone");
        script.palette.put("oak.planks", "minecraft:oak_planks");
        StructureBuilder.StructurePart part = new StructureBuilder.StructurePart();
        part.name = "walls";
        StructureBuilder.VbsAction box = new StructureBuilder.VbsAction();
        box.type = "box";
        box.block = "stone";
        box.from = Arrays.asList(0, 0, 0);
        box.to = Arrays.asList(1, 0, 1);
        box.mode = "";
        part.actions.add(box);
        script.structures.add(part);

        PatchModels.ValidationResult validation = new PatchModels.ValidationResult();
        PatchValidator.validatePartBasics(script, validation);
        PatchValidator.validateBounds(script, new net.minecraft.core.Vec3i(4, 4, 4), validation);
        assertTrue(validation.ok, String.join("; ", validation.errors));

        // Out-of-bounds overrides filtered when workspaceSize is supplied
        List<VoxelEntry> overrides = Arrays.asList(
                new VoxelEntry(1, 0, 1, "minecraft:oak_stairs", Collections.singletonMap("facing", "east"),
                        "minecraft:oak_stairs[facing=east]", "minecraft:oak_stairs[facing=east]"),
                new VoxelEntry(5, 0, 5, "minecraft:oak_stairs", Collections.singletonMap("facing", "west"),
                        "minecraft:oak_stairs[facing=west]", "minecraft:oak_stairs[facing=west]")
        );
        int applied = WorldCaptureEngine.applyStateOverridesToScript(
                script, BlockPos.ZERO, BlockPos.ZERO, new net.minecraft.core.Vec3i(4, 4, 4), overrides, 1000);
        assertEquals(1, applied);

        // Quoted palette keys and trailing escaped backslashes before comments roundtrip cleanly
        part.actions.get(0).mode = "solid";
        String toml = WorkspaceTomlCodec.write(WorkspaceTomlCodec.fromWorkspace(null, script))
                .replace("name = \"walls\"", "name = \"walls\\\\\" # trailing comment");
        WorkspaceTomlCodec.WorkspaceTomlDocument parsed = WorkspaceTomlCodec.parse(toml);
        assertEquals("minecraft:oak_planks", parsed.palette.get("oak.planks"));
        assertEquals("walls\\", parsed.parts.get(0).name);
    }

    @Test
    void repeatedStateOverridesMergeInsteadOfWipingPriorOverridesAndVolumeCapRejectsHugeBox() {
        StructureBuilder.VbsScriptV2 script = new StructureBuilder.VbsScriptV2();
        script.palette = new LinkedHashMap<>();
        script.palette.put("stair", "minecraft:oak_stairs");
        StructureBuilder.StructurePart base = new StructureBuilder.StructurePart();
        base.name = "stairs";
        base.priority = 10;
        base.actions = new ArrayList<>();
        script.structures = new ArrayList<>(Collections.singletonList(base));

        // First override pass sets (1,0,1)
        List<VoxelEntry> first = Collections.singletonList(
                new VoxelEntry(1, 0, 1, "minecraft:oak_stairs", Collections.singletonMap("facing", "east"),
                        "minecraft:oak_stairs[facing=east]", "minecraft:oak_stairs[facing=east]")
        );
        assertEquals(1, WorldCaptureEngine.applyStateOverridesToScript(
                script, BlockPos.ZERO, BlockPos.ZERO, new net.minecraft.core.Vec3i(8, 8, 8), first, 1000));

        // Second override pass only reports (2,0,2) — (1,0,1) must be preserved!
        List<VoxelEntry> second = Collections.singletonList(
                new VoxelEntry(2, 0, 2, "minecraft:oak_stairs", Collections.singletonMap("facing", "west"),
                        "minecraft:oak_stairs[facing=west]", "minecraft:oak_stairs[facing=west]")
        );
        assertEquals(1, WorldCaptureEngine.applyStateOverridesToScript(
                script, BlockPos.ZERO, BlockPos.ZERO, new net.minecraft.core.Vec3i(8, 8, 8), second, 1000));

        StructureBuilder.StructurePart overridePart = null;
        for (StructureBuilder.StructurePart p : script.structures) {
            if (WorldCaptureEngine.STATE_OVERRIDE_PART.equals(p.name)) {
                overridePart = p;
            }
        }
        assertNotNull(overridePart);
        int totalPoints = 0;
        for (StructureBuilder.VbsAction a : overridePart.actions) {
            totalPoints += a.at.size();
        }
        assertEquals(2, totalPoints, "Second state override pass must preserve prior overrides");

        // Pre-materialization volume cap rejects 1024x256x1024 solid box in O(1) without allocating HashMap
        StructureBuilder.VbsScriptV2 huge = new StructureBuilder.VbsScriptV2();
        huge.palette = new LinkedHashMap<>();
        huge.palette.put("s", "minecraft:stone");
        StructureBuilder.StructurePart hugePart = new StructureBuilder.StructurePart();
        hugePart.name = "huge";
        hugePart.priority = 0;
        StructureBuilder.VbsAction hugeBox = new StructureBuilder.VbsAction();
        hugeBox.type = "box";
        hugeBox.mode = "solid";
        hugeBox.block = "s";
        hugeBox.from = Arrays.asList(0, 0, 0);
        hugeBox.to = Arrays.asList(1023, 255, 1023);
        hugePart.actions = Collections.singletonList(hugeBox);
        huge.structures = Collections.singletonList(hugePart);

        assertEquals(1024L * 256L * 1024L, StructurePatchEngine.estimateScriptVolume(huge));
        assertThrows(IllegalArgumentException.class, () -> StructurePatchEngine.materialize(huge));
        assertThrows(IllegalArgumentException.class, () -> StructurePatchEngine.analyzeOverrides(huge));

        // Capture volume check must reject long-overflow dimensions (2^26 * 2^12 * 2^26 wraps to 0 in 64-bit signed math)
        assertThrows(IllegalArgumentException.class, () -> WorldCaptureEngine.validateCaptureSize(
                new net.minecraft.core.Vec3i(1 << 26, 1 << 12, 1 << 26)));

        // Large outline plane (5000x5000 = 25M area, 19996 perimeter) must analyze in O(perimeter), not O(area)
        StructureBuilder.VbsScriptV2 outlineScript = new StructureBuilder.VbsScriptV2();
        outlineScript.palette = Collections.singletonMap("s", "minecraft:stone");
        StructureBuilder.StructurePart outlinePart = new StructureBuilder.StructurePart();
        outlinePart.name = "outline";
        outlinePart.priority = 0;
        StructureBuilder.VbsAction plane = new StructureBuilder.VbsAction();
        plane.type = "plane";
        plane.axis = "y";
        plane.mode = "outline";
        plane.block = "s";
        plane.from = Arrays.asList(0, 0, 0);
        plane.to = Arrays.asList(4999, 0, 4999);
        outlinePart.actions = Collections.singletonList(plane);
        outlineScript.structures = Collections.singletonList(outlinePart);
        StructurePatchEngine.OverrideStats outlineStats = StructurePatchEngine.analyzeOverrides(outlineScript);
        assertEquals(19996, outlineStats.totalWrites);

        // State override priority must saturate at Integer.MAX_VALUE instead of overflowing negative
        StructureBuilder.VbsScriptV2 maxPrioScript = new StructureBuilder.VbsScriptV2();
        maxPrioScript.palette = new LinkedHashMap<>();
        StructureBuilder.StructurePart maxPrioPart = new StructureBuilder.StructurePart();
        maxPrioPart.name = "maxp";
        maxPrioPart.priority = Integer.MAX_VALUE;
        maxPrioPart.actions = new ArrayList<>();
        maxPrioScript.structures = new ArrayList<>(Collections.singletonList(maxPrioPart));
        WorldCaptureEngine.applyStateOverridesToScript(
                maxPrioScript, BlockPos.ZERO, BlockPos.ZERO, new net.minecraft.core.Vec3i(4, 4, 4), first, 1000);
        StructureBuilder.StructurePart lastPart = maxPrioScript.structures.get(maxPrioScript.structures.size() - 1);
        assertEquals(WorldCaptureEngine.STATE_OVERRIDE_PART, lastPart.name);
        assertEquals(Integer.MAX_VALUE, lastPart.priority);
    }

    @Test
    void partsSharingTheSameBlockAreAJointNotAnOverwrite() {
        StructureBuilder.VbsScriptV2 script = new StructureBuilder.VbsScriptV2();
        script.palette = new LinkedHashMap<>();
        script.palette.put("post", "minecraft:stone_bricks");
        script.palette.put("cap", "minecraft:stone_brick_slab");
        script.structures = Arrays.asList(postPart("wall_a", "post"), postPart("wall_b", "post"), postPart("gate", "cap"));
        StructurePatchEngine.OverrideStats stats = StructurePatchEngine.analyzeOverrides(script);
        assertEquals(1, stats.overriddenBlocks, "only the different block (gate cap over the post) is an overwrite");
    }

    private static StructureBuilder.StructurePart postPart(String name, String block) {
        StructureBuilder.StructurePart part = new StructureBuilder.StructurePart();
        part.name = name;
        part.priority = 0;
        StructureBuilder.VbsAction point = new StructureBuilder.VbsAction();
        point.type = "points";
        point.block = block;
        point.at = Collections.singletonList(Arrays.asList(0, 0, 0));
        part.actions = Collections.singletonList(point);
        return part;
    }
}
