package com.p2s;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.p2s.agent.core.AbortSignal;
import com.p2s.agent.script.AuditScript;
import com.p2s.agent.script.ScriptSandbox;
import com.p2s.store.SkillStore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Runs the bundled build-audit scripts against a hand-made world.scan payload. */
class BuildAuditScriptTest {
    @TempDir
    Path tempDir;

    @AfterEach
    void reset() {
        SkillStore.setRootForTests(null);
    }

    // Palette: 0 unloaded, 1 air, 2 stone, 3 torch, 4 water, 5 planks, 6 lower door half, 7 poppy, 8 lily pad
    private static final int AIR = 1, STONE = 2, TORCH = 3, WATER = 4, PLANKS = 5, DOOR = 6, POPPY = 7, LILY = 8;

    /** Core box (0,0,0)..(4,4,4) with a one-cell pad; stone ground in the pad layer below. */
    private static final class FakeWorld implements ScriptSandbox.WorldApi {
        final int dx = 7, dy = 7, dz = 7;
        final int[] cells = new int[dx * dy * dz];
        final List<Integer> unsupported = new ArrayList<>();
        JsonObject lastArgs;

        FakeWorld() {
            java.util.Arrays.fill(cells, AIR);
            for (int x = -1; x <= 5; x++) {
                for (int z = -1; z <= 5; z++) {
                    set(x, -1, z, STONE);
                }
            }
        }

        int idx(int x, int y, int z) {
            return ((y + 1) * dz + (z + 1)) * dx + (x + 1);
        }

        void set(int x, int y, int z, int id) {
            cells[idx(x, y, z)] = id;
        }

        @Override
        public JsonObject scan(JsonObject args, AbortSignal signal) {
            lastArgs = args;
            JsonObject p = new JsonObject();
            p.addProperty("ok", true);
            p.add("from", arr(-1, -1, -1));
            p.add("to", arr(5, 5, 5));
            p.add("size", arr(dx, dy, dz));
            p.addProperty("pad", 1);
            p.add("core_from", arr(0, 0, 0));
            p.add("core_to", arr(4, 4, 4));
            p.addProperty("unloaded", 0);
            JsonArray palette = new JsonArray();
            palette.add(entry("unloaded", true, false, false, false, null));
            palette.add(entry("minecraft:air", true, false, false, false, null));
            palette.add(entry("minecraft:stone", false, true, true, false, null));
            palette.add(entry("minecraft:torch", false, false, false, false, null));
            palette.add(entry("minecraft:water", false, false, false, true, null));
            palette.add(entry("minecraft:oak_planks", false, true, true, false, null));
            JsonObject door = new JsonObject();
            door.addProperty("half", "lower");
            door.addProperty("facing", "north");
            palette.add(entry("minecraft:oak_door", false, true, false, false, door));
            palette.add(entry("minecraft:poppy", false, false, false, false, null));
            palette.add(entry("minecraft:lily_pad", false, true, false, false, null));
            p.add("palette", palette);
            p.addProperty("width", 1);
            p.addProperty("cells", WorldScanner.encode(cells, 1));
            JsonArray bad = new JsonArray();
            for (int i : unsupported) {
                bad.add(i);
            }
            p.add("unsupported", bad);
            p.addProperty("unsupported_count", unsupported.size());
            if (args.has("owners") && args.get("owners").getAsBoolean()) {
                JsonArray owners = new JsonArray();
                owners.add("base.toml");
                owners.add("roof.toml");
                p.add("owners", owners);
                int[] owner = new int[cells.length];
                owner[idx(0, 2, 0)] = 2;
                p.addProperty("owner_width", 1);
                p.addProperty("owner", WorldScanner.encode(owner, 1));
                JsonArray overlaps = new JsonArray();
                JsonArray one = new JsonArray();
                one.add(idx(0, 2, 0));
                one.add(0);
                one.add(1);
                overlaps.add(one);
                p.add("overlaps", overlaps);
                p.addProperty("overlap_count", 1);
            }
            return p;
        }

        private static JsonObject entry(String id, boolean air, boolean collision, boolean full, boolean fluid, JsonObject props) {
            JsonObject e = new JsonObject();
            e.addProperty("state", id);
            e.addProperty("id", id);
            e.addProperty("air", air);
            if ("unloaded".equals(id)) {
                e.addProperty("unloaded", true);
                return e;
            }
            e.addProperty("collision", collision);
            e.addProperty("full", full);
            e.addProperty("fluid", fluid);
            if (props != null) {
                e.add("props", props);
            }
            return e;
        }

        private static JsonArray arr(int x, int y, int z) {
            JsonArray a = new JsonArray();
            a.add(x);
            a.add(y);
            a.add(z);
            return a;
        }
    }

    private static FakeWorld scene() {
        FakeWorld w = new FakeWorld();
        // A grounded stone pillar.
        w.set(0, 0, 0, STONE);
        w.set(0, 1, 0, STONE);
        w.set(0, 2, 0, STONE);
        // Stone held up only by a torch on a grounded block: looks floating.
        w.set(2, 0, 2, STONE);
        w.set(2, 1, 2, TORCH);
        w.set(2, 2, 2, STONE);
        // Planks resting on water only: looks floating. A lily pad on water is fine.
        w.set(4, 0, 0, WATER);
        w.set(4, 1, 0, PLANKS);
        w.set(4, 0, 2, WATER);
        w.set(4, 1, 2, LILY);
        // A block touching nothing at all.
        w.set(4, 4, 4, STONE);
        // A door without its upper half, and a flower that cannot survive.
        w.set(1, 0, 4, DOOR);
        w.set(3, 0, 3, POPPY);
        w.unsupported.add(w.idx(3, 0, 3));
        return w;
    }

    private JsonObject audit(JsonObject args, FakeWorld world) {
        SkillStore.setRootForTests(tempDir);
        return ClientBuildAudit.run(args, world, AbortSignal.create());
    }

    @Test
    void defaultChecksFindEachKindOfDefect() {
        FakeWorld world = scene();
        JsonObject res = audit(new JsonObject(), world);
        assertTrue(res.get("ok").getAsBoolean(), res.toString());
        assertEquals(1, world.lastArgs.get("pad").getAsInt());
        assertFalse(world.lastArgs.get("light").getAsBoolean(), "light is only scanned for dark_interiors");
        assertFalse(world.lastArgs.get("owners").getAsBoolean(), "owners are only scanned for file_overlaps");

        JsonObject counts = res.getAsJsonObject("category_counts");
        assertEquals(1, counts.get("unsupported_blocks").getAsInt(), res.toString());
        assertEquals(1, counts.get("broken_multiblocks").getAsInt(), res.toString());
        assertEquals(1, counts.get("floating_islands").getAsInt(), res.toString());
        assertEquals(2, counts.get("visual_floating").getAsInt(), res.toString());
        assertFalse(counts.has("dark_interiors"));
        assertFalse(counts.has("file_overlaps"));
        assertFalse(res.get("healthy").getAsBoolean());

        JsonArray island = res.getAsJsonArray("floating_islands");
        assertEquals("[4,4,4]", island.get(0).getAsJsonObject().get("sample").toString());
        String visual = res.getAsJsonArray("visual_floating").toString();
        assertTrue(visual.contains("minecraft:torch"), visual);
        assertTrue(visual.contains("minecraft:water"), visual);
        assertFalse(visual.contains("[4,1,2]"), "a lily pad on water is not reported: " + visual);
        assertFalse(visual.contains("[4,4,4]"), "fully detached blocks are left to floating_islands: " + visual);
        assertTrue(res.get("other_checks").toString().contains("file_overlaps"));
    }

    @Test
    void optionalChecksAreSelectedByName() {
        FakeWorld world = scene();
        JsonObject args = new JsonObject();
        JsonArray checks = new JsonArray();
        checks.add("file_overlaps");
        args.add("checks", checks);
        JsonObject res = audit(args, world);
        assertTrue(res.get("ok").getAsBoolean(), res.toString());
        assertTrue(world.lastArgs.get("owners").getAsBoolean());
        assertEquals("[\"file_overlaps\"]", res.get("checks").toString());
        JsonObject overlap = res.getAsJsonArray("file_overlaps").get(0).getAsJsonObject();
        assertEquals("roof.toml", overlap.get("winner").getAsString());
        assertEquals(1, overlap.get("cells").getAsInt());

        JsonArray unknown = new JsonArray();
        unknown.add("nope");
        JsonObject bad = new JsonObject();
        bad.add("checks", unknown);
        JsonObject err = audit(bad, scene());
        assertFalse(err.get("ok").getAsBoolean());
        assertTrue(err.get("error").getAsString().contains("Available"), err.toString());
    }

    @Test
    void customCheckOverridesBuiltInAndErrorsPointAtTheFile() throws Exception {
        SkillStore.setRootForTests(tempDir);
        SkillStore.listSkills();
        Path dir = tempDir.resolve("skills/build-audit/subdocs");
        Files.write(dir.resolve("check-zz-quiet.js"),
                "check('floating_islands', { default: true }, function () { return []; });\n".getBytes(StandardCharsets.UTF_8));
        Files.write(dir.resolve("check-zz-broken.js"),
                "check('always_fails', { default: true }, function () {\n  throw new Error('boom');\n});\n".getBytes(StandardCharsets.UTF_8));
        JsonObject res = ClientBuildAudit.run(new JsonObject(), scene(), AbortSignal.create());
        assertTrue(res.get("ok").getAsBoolean(), res.toString());
        assertEquals(0, res.getAsJsonObject("category_counts").get("floating_islands").getAsInt());
        assertEquals("boom", res.getAsJsonObject("check_errors").get("always_fails").getAsString());

        Files.write(dir.resolve("check-zz-syntax.js"), "var ok = 1;\ncheck('x', {}, function ( {\n".getBytes(StandardCharsets.UTF_8));
        JsonObject syntax = ClientBuildAudit.run(new JsonObject(), scene(), AbortSignal.create());
        assertFalse(syntax.get("ok").getAsBoolean());
        assertTrue(syntax.get("error").getAsString().contains("check-zz-syntax.js line"), syntax.toString());
    }

    @Test
    void agentCannotChangeBuiltInChecksButCanAddOne() {
        SkillStore.setRootForTests(tempDir);
        SkillStore.AgentSubdocWriteResult builtIn = SkillStore.upsertSubdocFromAgent(
                "build-audit", "subdocs/check-floating.js", "", "", "check('x', {}, function () { return []; });", true, "", "");
        assertFalse(builtIn.ok());
        SkillStore.AgentSubdocWriteResult own = SkillStore.upsertSubdocFromAgent(
                "build-audit", "subdocs/check-roof-gaps.js", "", "", "check('roof_gaps', {}, function () { return []; });", false, "", "");
        assertTrue(own.ok(), own.error());
        String text = SkillStore.readSubdoc("build-audit", "subdocs/check-roof-gaps.js").body();
        assertFalse(text.startsWith("---"), "script subdocs get no frontmatter");
        List<AuditScript.Source> sources = SkillStore.auditScriptSources();
        assertEquals(8, sources.size(), "core + 6 built-in checks + 1 custom");
    }

    @Test
    void scannerEncodingRoundTripsThroughWorldJs() {
        assertEquals(1, WorldScanner.digitsFor(64));
        assertEquals(2, WorldScanner.digitsFor(65));
        assertEquals("01-_", WorldScanner.encode(new int[]{0, 1, 62, 63}, 1));
        assertEquals("0010", WorldScanner.encode(new int[]{0, 64}, 2));
    }
}
