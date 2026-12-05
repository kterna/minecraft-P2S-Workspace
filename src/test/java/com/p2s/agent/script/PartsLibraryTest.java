package com.p2s.agent.script;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.p2s.StructureBuilder;
import com.p2s.TestBootstrap;
import com.p2s.agent.core.AbortSignal;
import com.p2s.agent.vfs.MemoryFs;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.*;

/** The bundled component library (component-library/subdocs/parts.js) as scripts see it. */
class PartsLibraryTest {
    private final ExecutorService pool = Executors.newFixedThreadPool(2);

    @AfterEach
    void shutdown() {
        pool.shutdownNow();
    }

    private static String partsSource() throws Exception {
        try (InputStream in = PartsLibraryTest.class.getResourceAsStream(
                "/p2s_default_skills/component-library/subdocs/parts.js")) {
            assertNotNull(in, "bundled parts.js");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private ScriptSandbox.Result run(String source, List<ScriptSandbox.Library> libraries) {
        return ScriptSandbox.run(source, Collections.emptyList(), new MemoryFs(), new HashMap<>(), AbortSignal.create(),
                pool, ScriptSandbox.Options.defaults(), null, libraries);
    }

    private JsonArray actions(String expression) throws Exception {
        ScriptSandbox.Result result = run("return JSON.stringify(" + expression + ")",
                Collections.singletonList(new ScriptSandbox.Library("parts.js", partsSource())));
        assertTrue(result.ok(), result.error());
        return com.p2s.P2SJson.parse(result.output()).getAsJsonArray();
    }

    private static List<String> describe(JsonArray actions) {
        List<String> out = new ArrayList<>();
        for (JsonElement element : actions) {
            JsonObject a = element.getAsJsonObject();
            out.add(a.get("type").getAsString() + " " + a.get("block").getAsString()
                    + (a.has("facing") ? " " + a.get("facing").getAsString() : "")
                    + (a.has("from") ? " " + a.get("from") + "->" + a.get("to") : " " + a.get("at")));
        }
        return out;
    }

    @Test
    void gableRoofClimbsToARidgeFromBothEaves() throws Exception {
        List<String> roof = describe(actions("parts.gableRoof({from:[0,5,0], to:[6,5,4], block:'minecraft:oak_stairs',"
                + " ridgeBlock:'minecraft:oak_slab', gable:'minecraft:oak_planks'})"));
        assertTrue(roof.contains("line minecraft:oak_stairs south [-1,5,-1]->[7,5,-1]"), roof.toString());
        assertTrue(roof.contains("line minecraft:oak_stairs north [-1,5,5]->[7,5,5]"), roof.toString());
        assertTrue(roof.contains("line minecraft:oak_stairs south [-1,7,1]->[7,7,1]"), roof.toString());
        assertTrue(roof.contains("line minecraft:oak_slab [-1,8,2]->[7,8,2]"), roof.toString());
        assertTrue(roof.contains("line minecraft:oak_planks [0,5,0]->[0,5,4]"), roof.toString());
        assertTrue(roof.contains("line minecraft:oak_planks [6,7,2]->[6,7,2]"), roof.toString());
        assertEquals(13, roof.size(), roof.toString());
    }

    @Test
    void hipRoofRingsFaceInwardAndCapThePeak() throws Exception {
        List<String> roof = describe(actions("parts.hipRoof({from:[0,4,0], to:[4,4,2], block:'minecraft:spruce_stairs',"
                + " overhang:0, top:'minecraft:spruce_slab'})"));
        assertEquals("line minecraft:spruce_stairs south [0,4,0]->[4,4,0]", roof.get(0));
        assertTrue(roof.contains("line minecraft:spruce_stairs east [0,4,1]->[0,4,1]"), roof.toString());
        assertEquals("box minecraft:spruce_slab [1,5,1]->[3,5,1]", roof.get(roof.size() - 1));
    }

    @Test
    void doubleDoorHasMirroredHingesAndFacesIntoTheBuilding() throws Exception {
        List<String> door = describe(actions("parts.door({at:[2,1,0], facing:'north', block:'minecraft:oak_door', double:true})"));
        assertEquals(4, door.size(), door.toString());
        assertEquals("points minecraft:oak_door[half=lower,hinge=left] south [[2,1,0]]", door.get(0));
        // Seen from outside a north wall, "right" is west (-x).
        assertEquals("points minecraft:oak_door[half=upper,hinge=right] south [[1,2,0]]", door.get(3));
    }

    @Test
    void componentsProduceValidBlockStates() throws Exception {
        Assumptions.assumeTrue(TestBootstrap.tryEnsureBootstrapped(), "Minecraft registries unavailable");
        JsonArray all = new JsonArray();
        String[] calls = {
                "parts.gableRoof({from:[0,5,0], to:[8,5,6], block:'minecraft:oak_stairs', ridgeBlock:'minecraft:oak_slab', gable:'minecraft:oak_planks'})",
                "parts.gableRoof({from:[0,5,0], to:[4,5,9], block:'minecraft:oak_stairs', ridgeBlock:'minecraft:oak_slab'})",
                "parts.hipRoof({from:[0,5,0], to:[8,5,6], block:'minecraft:spruce_stairs', top:'minecraft:spruce_slab'})",
                "parts.window({at:[2,2,0], facing:'south', width:3, height:2, glass:'minecraft:glass_pane',"
                        + " frame:'minecraft:spruce_log', sill:'minecraft:spruce_stairs', shutters:'minecraft:spruce_trapdoor'})",
                "parts.door({at:[4,1,0], facing:'east', block:'minecraft:spruce_door', double:true, frame:'minecraft:stone_bricks', lintel:'minecraft:spruce_planks'})",
                "parts.stairs({from:[0,1,0], dir:'west', height:4, width:2, block:'minecraft:stone_brick_stairs', support:'minecraft:stone_bricks'})",
                "parts.chimney({at:[1,6,1], height:4, size:2, block:'minecraft:bricks', top:'minecraft:campfire'})",
                "parts.wallWithOpenings({from:[0,1,0], length:7, height:4, facing:'north', block:'minecraft:oak_planks',"
                        + " openings:[{offset:1, width:2, height:2, fill:'minecraft:glass_pane'}, {offset:4, width:1, sill:0}]})",
                "parts.floor({from:[0,0,0], to:[6,0,6], block:'minecraft:oak_planks', border:'minecraft:dark_oak_planks'})",
                "parts.pillars({from:[0,1,0], to:[12,1,0], every:4, height:5, block:'minecraft:oak_log'})"};
        for (String call : calls) {
            all.addAll(actions(call));
        }
        for (JsonElement element : all) {
            JsonObject a = element.getAsJsonObject();
            String facing = a.has("facing") ? a.get("facing").getAsString() : null;
            assertDoesNotThrow(() -> StructureBuilder.resolveActionStateStrict(new HashMap<>(), new HashMap<>(),
                    a.get("block").getAsString(), facing), a.toString());
        }
    }

    @Test
    void brokenLibraryIsSkippedWithAWarningAndErrorsNameTheirFile() throws Exception {
        List<ScriptSandbox.Library> libraries = new ArrayList<>();
        libraries.add(new ScriptSandbox.Library("skills/component-library/subdocs/parts.js", partsSource()));
        libraries.add(new ScriptSandbox.Library("skills/component-library/subdocs/parts-broken.js", "parts.x = function( {"));
        ScriptSandbox.Result ok = run("return typeof parts.gableRoof", libraries);
        assertTrue(ok.ok(), ok.error());
        assertEquals("function", ok.output());
        assertTrue(String.join("\n", ok.console()).contains("parts-broken.js was not loaded"), ok.console().toString());

        ScriptSandbox.Result bad = run("return parts.door({at:[0,0,0], facing:'up', block:'minecraft:oak_door'})", libraries);
        assertFalse(bad.ok());
        assertTrue(bad.error().contains("facing must be"), bad.error());
        assertTrue(bad.error().contains("parts.js line"), bad.error());
    }
}
