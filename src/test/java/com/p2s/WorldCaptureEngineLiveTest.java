package com.p2s;

import com.p2s.WorldCaptureEngine.BaselineVoxel;
import com.p2s.WorldCaptureEngine.CaptureBaselineRecord;
import com.p2s.WorldCaptureEngine.EquivalenceReport;
import com.p2s.compat.P2SGameCompat;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;

import static org.junit.jupiter.api.Assertions.*;

class WorldCaptureEngineLiveTest {
    @BeforeAll
    static void boot() {
        Assumptions.assumeTrue(TestBootstrap.tryEnsureBootstrapped(),
                "Live registry bootstrap unsupported outside KnotClassLoader on this legacy mapping target");
    }

    @Test
    void multiFileProjectMaterializationVerifiesNecessaryBlocksAndOverridesCommonStates() {
        ProjectPersistence.ProjectRecord project = new ProjectPersistence.ProjectRecord();
        project.id = "live-capture-test";
        project.boundsOrigin = vec(100, 64, 200);
        project.boundsSize = vec(4, 3, 4);
        project.workspaceFiles = new LinkedHashMap<>();

        // Raw captured placeholder (should be ignored automatically once modular files exist)
        ProjectPersistence.WorkspaceFileRecord raw = new ProjectPersistence.WorkspaceFileRecord();
        raw.path = "captured.toml";
        raw.current = new StructureBuilder.VbsScriptV2();
        project.workspaceFiles.put("captured.toml", raw);

        // File 1: terrain/floor (priority 0)
        String terrainToml = "format_version = 1\n\n[workspace]\nname = \"terrain\"\ntype = \"floor\"\n\n"
                + "[palette]\nstone = \"minecraft:stone\"\n\n"
                + "[[part]]\nname = \"ground\"\npriority = 0\n\n"
                + "[[part.action]]\ntype = \"plane\"\nblock = \"stone\"\naxis = \"y\"\nmode = \"solid\"\n"
                + "from = [0, 0, 0]\nto = [3, 0, 3]\n";
        ProjectPersistence.WorkspaceFileRecord terrain = workspace("terrain.toml", terrainToml, 100, 64, 200, 4, 3, 4);
        project.workspaceFiles.put("terrain.toml", terrain);

        // File 2: walls + stairs/door (priority 20), intentionally leaving stair/door facing default
        String structureToml = "format_version = 1\n\n[workspace]\nname = \"structure\"\ntype = \"facade\"\n\n"
                + "[palette]\nplank = \"minecraft:oak_planks\"\nstair = \"minecraft:oak_stairs\"\ndoor = \"minecraft:oak_door\"\n\n"
                + "[[part]]\nname = \"pillar_and_details\"\npriority = 20\n\n"
                + "[[part.action]]\ntype = \"line\"\nblock = \"plank\"\nfrom = [0, 1, 0]\nto = [0, 2, 0]\n\n"
                + "[[part.action]]\ntype = \"points\"\nblock = \"stair\"\nat = [[1, 1, 1]]\n\n"
                + "[[part.action]]\ntype = \"points\"\nblock = \"door\"\nat = [[2, 1, 2]]\n";
        ProjectPersistence.WorkspaceFileRecord structure = workspace("structure.toml", structureToml, 100, 64, 200, 4, 3, 4);
        project.workspaceFiles.put("structure.toml", structure);

        // Build baseline containing exact live serialized states at those coordinates (no air!)
        CaptureBaselineRecord baseline = new CaptureBaselineRecord();
        baseline.projectId = project.id;
        baseline.sizeX = 4;
        baseline.sizeY = 3;
        baseline.sizeZ = 4;
        baseline.rawWorkspacePath = "captured.toml";
        baseline.voxels = new ArrayList<>();
        String stoneFull = BlockStateSupport.formatCanonical(BlockStateSupport.parseOrNull("minecraft:stone"));
        for (int x = 0; x < 4; x++) {
            for (int z = 0; z < 4; z++) {
                baseline.voxels.add(new BaselineVoxel(x, 0, z, stoneFull));
            }
        }
        String plankFull = BlockStateSupport.formatCanonical(BlockStateSupport.parseOrNull("minecraft:oak_planks"));
        baseline.voxels.add(new BaselineVoxel(0, 1, 0, plankFull));
        baseline.voxels.add(new BaselineVoxel(0, 2, 0, plankFull));

        BlockState expectedStair = BlockStateSupport.parseOrNull("minecraft:oak_stairs[facing=east,half=top]");
        assertNotNull(expectedStair);
        baseline.voxels.add(new BaselineVoxel(1, 1, 1, P2SGameCompat.serializeBlockState(expectedStair)));

        BlockState expectedDoor = BlockStateSupport.parseOrNull("minecraft:oak_door[facing=south,half=lower,open=true]");
        assertNotNull(expectedDoor);
        baseline.voxels.add(new BaselineVoxel(2, 1, 2, P2SGameCompat.serializeBlockState(expectedDoor)));
        baseline.nonAirCount = baseline.voxels.size();

        EquivalenceReport beforeOverride = WorldCaptureEngine.verifyProjectEquivalence(project, baseline, null, null);
        assertEquals(Arrays.asList("terrain.toml", "structure.toml"), beforeOverride.filesChecked);
        assertTrue(beforeOverride.equivalent, "Necessary non-air blocks & IDs match across modular files");
        assertEquals(0, beforeOverride.missing);
        assertEquals(0, beforeOverride.extra);
        assertEquals(0, beforeOverride.blockMismatch);
        assertEquals(2, beforeOverride.commonStateDiffs, "Stair and door common states differ from baseline");

        // Programmatically override common states onto structure.toml and re-verify
        int overridden = WorldCaptureEngine.applyStateOverridesToScript(
                structure.pendingPatch.nextScript,
                project.boundsOrigin.toBlockPos(),
                structure.origin.toBlockPos(),
                beforeOverride.stateOverrideCandidates
        );
        assertEquals(2, overridden);

        EquivalenceReport afterOverride = WorldCaptureEngine.verifyProjectEquivalence(project, baseline, null, null);
        assertTrue(afterOverride.equivalent);
        assertEquals(0, afterOverride.commonStateDiffs, "Program state override eliminates all common state diffs");
    }

    @Test
    void airCarvingWithinSamePartRemovesPriorBlockDuringEquivalenceCheck() {
        ProjectPersistence.ProjectRecord project = new ProjectPersistence.ProjectRecord();
        project.id = "live-air-carve-test";
        project.boundsOrigin = vec(0, 0, 0);
        project.boundsSize = vec(2, 1, 2);
        project.workspaceFiles = new LinkedHashMap<>();

        String toml = "format_version = 1\n\n[workspace]\nname = \"carve\"\ntype = \"manual\"\n\n"
                + "[palette]\nstone = \"minecraft:stone\"\n\n"
                + "[[part]]\nname = \"base\"\npriority = 1\n\n"
                + "[[part.action]]\ntype = \"box\"\nblock = \"stone\"\nfrom = [0, 0, 0]\nto = [1, 0, 1]\n\n"
                + "[[part.action]]\ntype = \"points\"\nblock = \"minecraft:air\"\nat = [[0, 0, 0]]\n";
        project.workspaceFiles.put("carve.toml", workspace("carve.toml", toml, 0, 0, 0, 2, 1, 2));

        CaptureBaselineRecord baseline = new CaptureBaselineRecord();
        baseline.projectId = project.id;
        baseline.sizeX = 2;
        baseline.sizeY = 1;
        baseline.sizeZ = 2;
        String stoneFull = BlockStateSupport.formatCanonical(BlockStateSupport.parseOrNull("minecraft:stone"));
        baseline.voxels = Arrays.asList(
                new BaselineVoxel(1, 0, 0, stoneFull),
                new BaselineVoxel(0, 0, 1, stoneFull),
                new BaselineVoxel(1, 0, 1, stoneFull)
        );

        EquivalenceReport carvedMatch = WorldCaptureEngine.verifyProjectEquivalence(project, baseline, null, null);
        assertTrue(carvedMatch.equivalent, "Carved (0,0,0) air cell must not leave stone behind");
        assertEquals(0, carvedMatch.extra);
        assertEquals(0, carvedMatch.missing);
    }

    @Test
    void compositeProjectDiffPreservesOverlappingHigherPriorityFileBlocks() {
        ProjectPersistence.ProjectRecord project = new ProjectPersistence.ProjectRecord();
        project.id = "live-composite-diff-test";
        project.boundsOrigin = vec(10, 64, 10);
        project.boundsSize = vec(4, 2, 4);
        project.workspaceFiles = new LinkedHashMap<>();

        String lowBeforeToml = "format_version = 1\n\n[workspace]\nname = \"low\"\ntype = \"floor\"\n\n"
                + "[palette]\nstone = \"minecraft:stone\"\n\n"
                + "[[part]]\nname = \"base\"\npriority = 10\n\n"
                + "[[part.action]]\ntype = \"points\"\nblock = \"stone\"\nat = [[0, 0, 0], [1, 0, 0]]\n";
        String lowAfterToml = "format_version = 1\n\n[workspace]\nname = \"low\"\ntype = \"floor\"\n\n"
                + "[palette]\nstone = \"minecraft:stone\"\n\n"
                + "[[part]]\nname = \"base\"\npriority = 10\n\n"
                + "[[part.action]]\ntype = \"points\"\nblock = \"stone\"\nat = [[1, 0, 0]]\n";
        String highToml = "format_version = 1\n\n[workspace]\nname = \"high\"\ntype = \"component\"\n\n"
                + "[palette]\nplank = \"minecraft:oak_planks\"\n\n"
                + "[[part]]\nname = \"overlay\"\npriority = 50\n\n"
                + "[[part.action]]\ntype = \"points\"\nblock = \"plank\"\nat = [[0, 0, 0]]\n";

        ProjectPersistence.WorkspaceFileRecord lowWs = workspace("low.toml", lowBeforeToml, 10, 64, 10, 4, 2, 4);
        lowWs.current = lowWs.pendingPatch.nextScript;
        lowWs.pendingPatch = null;
        ProjectPersistence.WorkspaceFileRecord highWs = workspace("high.toml", highToml, 10, 64, 10, 4, 2, 4);
        highWs.current = highWs.pendingPatch.nextScript;
        highWs.pendingPatch = null;
        project.workspaceFiles.put("low.toml", lowWs);
        project.workspaceFiles.put("high.toml", highWs);

        StructureBuilder.VbsScriptV2 lowAfter = WorkspaceTomlCodec.toScript(WorkspaceTomlCodec.parse(lowAfterToml));
        // Removing (0,0,0) from low.toml must produce 0 world ops because high.toml owns (0,0,0) at priority 50!
        StructurePatchEngine.DiffResult compositeDiff = StructurePatchEngine.diffProjectComposite(
                project, "low.toml", lowWs.current, lowAfter);
        assertEquals(0, compositeDiff.changedBlocks, "Higher-priority overlapping file block must not be erased");

        // Explicit minecraft:air carving where no project file had a block must emit AIR BlockOp!
        String carveToml = "format_version = 1\n\n[workspace]\nname = \"low\"\ntype = \"floor\"\n\n"
                + "[palette]\nstone = \"minecraft:stone\"\n\n"
                + "[[part]]\nname = \"base\"\npriority = 10\n\n"
                + "[[part.action]]\ntype = \"points\"\nblock = \"stone\"\nat = [[0, 0, 0], [1, 0, 0]]\n\n"
                + "[[part.action]]\ntype = \"points\"\nblock = \"minecraft:air\"\nat = [[2, 0, 0]]\n";
        StructureBuilder.VbsScriptV2 carved = WorkspaceTomlCodec.toScript(WorkspaceTomlCodec.parse(carveToml));
        StructurePatchEngine.DiffResult carveDiff = StructurePatchEngine.diffProjectComposite(
                project, "low.toml", lowWs.current, carved);
        assertEquals(1, carveDiff.changedBlocks, "Explicit air carve must emit a world AIR BlockOp");
        assertEquals(12, carveDiff.forwardOps.get(0).x());
        assertTrue(carveDiff.forwardOps.get(0).state().isAir());

        // Composite Undo restore: restoring low.toml with worldBefore containing (10,64,10)=dirt and (11,64,10)=grass_block
        // must NOT overwrite (10,64,10) owned by high.toml, while restoring (11,64,10) to grass_block!
        java.util.List<ProjectPersistence.WorldBlockSnapshot> snaps = Arrays.asList(
                new ProjectPersistence.WorldBlockSnapshot(10, 64, 10, "minecraft:dirt"),
                new ProjectPersistence.WorldBlockSnapshot(11, 64, 10, "minecraft:grass_block")
        );
        java.util.List<PatchModels.BlockOp> restoreOps = StructurePatchEngine.computeCompositeRestoreOps(
                project, "low.toml", lowWs.current, new StructureBuilder.VbsScriptV2(), snaps);
        assertEquals(1, restoreOps.size(), "Undo must skip (10,64,10) owned by high.toml and only restore (11,64,10)");
        assertEquals(11, restoreOps.get(0).x());
        assertEquals("minecraft:grass_block", P2SGameCompat.blockId(restoreOps.get(0).state()));
    }

    private static ProjectPersistence.WorkspaceFileRecord workspace(
            String path, String toml, int ox, int oy, int oz, int sx, int sy, int sz
    ) {
        WorkspaceTomlCodec.WorkspaceTomlDocument doc = WorkspaceTomlCodec.parse(toml);
        ProjectPersistence.WorkspaceFileRecord ws = new ProjectPersistence.WorkspaceFileRecord();
        ws.path = path;
        ws.origin = vec(ox, oy, oz);
        ws.size = vec(sx, sy, sz);
        ws.current = new StructureBuilder.VbsScriptV2();
        ws.pendingPatch = new ProjectPersistence.PendingPatchRecord();
        ws.pendingPatch.nextScript = WorkspaceTomlCodec.toScript(doc);
        return ws;
    }

    private static ProjectPersistence.Vec3Data vec(int x, int y, int z) {
        ProjectPersistence.Vec3Data v = new ProjectPersistence.Vec3Data();
        v.x = x;
        v.y = y;
        v.z = z;
        return v;
    }
}
