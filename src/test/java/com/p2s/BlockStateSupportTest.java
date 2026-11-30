package com.p2s;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.p2s.compat.P2SGameCompat;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class BlockStateSupportTest {
    @BeforeAll
    static void boot() {
        Assumptions.assumeTrue(TestBootstrap.tryEnsureBootstrapped(),
                "Live registry bootstrap unsupported outside KnotClassLoader on this legacy mapping target");
    }

    @Test
    void parsesValidStatesAndRoundTripsCompactFormatting() {
        BlockStateSupport.ParsedSpec spec = BlockStateSupport.parseDetailed("minecraft:oak_stairs[facing=east,half=top]");
        assertTrue(spec.ok(), () -> "Expected valid parse: " + spec.error());
        assertEquals("minecraft:oak_stairs", spec.blockId());
        assertTrue(spec.explicitProperties().contains("facing"));
        assertTrue(spec.explicitProperties().contains("half"));

        String compact = BlockStateSupport.formatCompact(spec.state());
        assertEquals("minecraft:oak_stairs[facing=east,half=top]", compact);
        assertEquals(spec.state(), BlockStateSupport.parseOrNull(compact));

        BlockState defaultStone = BlockStateSupport.parseOrNull("stone");
        assertNotNull(defaultStone);
        assertEquals("minecraft:stone", BlockStateSupport.formatCompact(defaultStone));
    }

    @Test
    void enforcesStrictErrorsWithZeroSilentFallback() {
        // Typo must fail strictly even when levenshtein <= 6 would match minecraft:stone
        BlockStateSupport.ParsedSpec typo = BlockStateSupport.parseDetailed("minecraft:stne");
        assertFalse(typo.ok());
        assertNull(typo.state());
        assertNotNull(typo.error());

        // Trailing garbage must be rejected
        assertFalse(BlockStateSupport.parseDetailed("minecraft:stone extra").ok());
        assertFalse(BlockStateSupport.parseDetailed("minecraft:chest{Items:[]}").ok());

        // Unknown property must fail and list valid properties
        BlockStateSupport.ParsedSpec badProp = BlockStateSupport.parseDetailed("minecraft:oak_stairs[badprop=yes]");
        assertFalse(badProp.ok());
        assertTrue(badProp.error().contains("facing"), badProp.error());

        // Missing palette key fails in resolveActionStrict & StructurePatchEngine.materialize
        BlockStateSupport.ActionResolution missing = BlockStateSupport.resolveActionStrict(
                P2SBackport.mapOf("wall", "minecraft:stone"), "missing_key", null);
        assertFalse(missing.ok());
        assertNull(missing.state());

        String badToml = "format_version = 1\n\n[workspace]\nname = \"bad\"\ntype = \"manual\"\n\n"
                + "[palette]\nw = \"minecraft:stne\"\n\n[[part]]\nname = \"p\"\npriority = 0\n\n"
                + "[[part.action]]\ntype = \"points\"\nblock = \"w\"\nat = [[0, 0, 0]]\n";
        StructureBuilder.VbsScriptV2 badScript = WorkspaceTomlCodec.toScript(WorkspaceTomlCodec.parse(badToml));
        PatchModels.ValidationResult validation = new PatchModels.ValidationResult();
        PatchValidator.validateScriptStates(badScript, validation);
        assertFalse(validation.ok);
        assertFalse(validation.errors.isEmpty());
        assertThrows(IllegalArgumentException.class, () -> StructurePatchEngine.materialize(badScript));
    }

    @Test
    void detectsFacingConflictsAndIncompatibleFacingTargets() {
        // Combining explicit [facing=...] with action facing must error
        BlockStateSupport.ActionResolution conflict = BlockStateSupport.resolveActionStrict(
                P2SBackport.mapOf("s", "minecraft:oak_stairs[facing=east,half=top]"), "s", "north");
        assertFalse(conflict.ok());
        assertTrue(conflict.error().contains("Ambiguous facing"), conflict.error());

        // Non-conflicting property [half=top] + action facing=east succeeds cleanly
        BlockStateSupport.ActionResolution combined = BlockStateSupport.resolveActionStrict(
                P2SBackport.mapOf("s", "minecraft:oak_stairs[half=top]"), "s", "east");
        assertTrue(combined.ok(), combined::error);
        assertEquals("minecraft:oak_stairs[facing=east,half=top]", BlockStateSupport.formatCompact(combined.state()));

        // Facing on block without direction property (stone / oak_log) must fail cleanly
        BlockStateSupport.ActionResolution logFacing = BlockStateSupport.resolveActionStrict(
                P2SBackport.mapOf(), "minecraft:oak_log", "north");
        assertFalse(logFacing.ok());
        assertTrue(logFacing.error().contains("axis"), logFacing.error());

        // Unsupported direction (up on horizontal stairs) must fail cleanly
        BlockStateSupport.ActionResolution stairUp = BlockStateSupport.resolveActionStrict(
                P2SBackport.mapOf(), "minecraft:oak_stairs", "up");
        assertFalse(stairUp.ok());
        assertTrue(stairUp.error().contains("north"), stairUp.error());
    }

    @Test
    void adaptsToLiveMinecraftVersionWallPropertySchema() {
        Block wall = P2SGameCompat.findBlock("minecraft:cobblestone_wall");
        assertNotNull(wall);
        List<BlockStateSupport.PropertySpec> props = P2SGameCompat.describeBlockProperties(wall);
        BlockStateSupport.PropertySpec north = props.stream().filter(p -> "north".equals(p.name())).findFirst().orElse(null);
        assertNotNull(north);

        if ("boolean".equals(north.type())) {
            // MC 1.13.2 - 1.15.2: wall uses true/false, rejects low/tall
            assertTrue(BlockStateSupport.parseDetailed("minecraft:cobblestone_wall[north=true]").ok());
            BlockStateSupport.ParsedSpec rejected = BlockStateSupport.parseDetailed("minecraft:cobblestone_wall[north=tall]");
            assertFalse(rejected.ok());
            assertTrue(rejected.error().contains("true"), rejected.error());
        } else {
            // MC 1.16.5+: wall uses none/low/tall, rejects true
            assertTrue(BlockStateSupport.parseDetailed("minecraft:cobblestone_wall[north=tall]").ok());
            BlockStateSupport.ParsedSpec rejected = BlockStateSupport.parseDetailed("minecraft:cobblestone_wall[north=true]");
            assertFalse(rejected.ok());
            assertTrue(rejected.error().contains("tall"), rejected.error());
        }

        JsonObject descArgs = new JsonObject();
        JsonArray arr = new JsonArray();
        arr.add("minecraft:cobblestone_wall");
        arr.add("minecraft:oak_stairs[facing=north,half=top]");
        arr.add("minecraft:missing_block_id");
        descArgs.add("blocks", arr);
        JsonObject described = BlockStateSupport.handleDescribeBlockState(descArgs);
        assertTrue(described.get("ok").getAsBoolean());
        JsonArray blocks = described.getAsJsonArray("blocks");
        assertEquals(3, blocks.size());
        assertTrue(blocks.get(0).getAsJsonObject().get("exists").getAsBoolean());
        assertTrue(blocks.get(1).getAsJsonObject().get("parsed_ok").getAsBoolean());
        assertFalse(blocks.get(2).getAsJsonObject().get("exists").getAsBoolean());
    }

    @Test
    void rotatesAndMirrorsLiveStatefulBlocksAccurately() {
        assertEquals("minecraft:oak_stairs[facing=east,half=top]",
                BlockStateSupport.transformBlockSpecRotateY("minecraft:oak_stairs[facing=north,half=top]", 1));
        assertEquals("minecraft:oak_log[axis=z]",
                BlockStateSupport.transformBlockSpecRotateY("minecraft:oak_log[axis=x]", 1));
        assertEquals("minecraft:oak_stairs[facing=west,half=top]",
                BlockStateSupport.transformBlockSpecMirror("minecraft:oak_stairs[facing=east,half=top]", "x"));
        assertEquals("minecraft:oak_stairs[facing=east,half=bottom]",
                BlockStateSupport.transformBlockSpecMirror("minecraft:oak_stairs[facing=east,half=top]", "y"));

        Map<String, String> values = P2SGameCompat.statePropertyValues(
                BlockStateSupport.parseOrNull("minecraft:oak_stairs[facing=south,half=top]"));
        assertEquals("south", values.get("facing"));
        assertEquals("top", values.get("half"));
    }
}
