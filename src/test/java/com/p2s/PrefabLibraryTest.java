package com.p2s;

import com.p2s.store.PrefabStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Pure-logic regression tests for the Prefab Library (no BlockState / game init required). */
class PrefabLibraryTest {
    private static final List<String> BUILTIN_IDS = Arrays.asList(
            "windows/medieval-bay-window",
            "doors/arch-oak-entry",
            "roofs/gable-truss-7w",
            "lamps/street-lamp-post",
            "fences/stone-pillar-wall",
            "furniture/fireplace-hearth",
            "gates/japanese-torii-gate");

    private static final String CUSTOM_TOML = "[prefab]\nid = \"custom/bench\"\nname = \"Bench\"\ncategory = \"custom\"\n"
            + "size = [3, 1, 1]\nanchor = [1, 0, 0]\n\n[palette]\nseat = \"minecraft:oak_slab\"\n\n"
            + "[[part]]\nname = \"bench\"\npriority = 10\n\n[[part.action]]\ntype = \"line\"\nblock = \"seat\"\n"
            + "from = [0, 0, 0]\nto = [2, 0, 0]\n";

    // ------------------------------------------------------------ place_prefab part naming

    @Test
    void defaultPartNamesAreUniqueAndNeverReplace() {
        String id = "lamps/street-lamp-post";
        List<String> existing = new ArrayList<>();
        String first = PrefabEngine.uniqueDefaultPartName(id, existing);
        assertEquals("prefab_lamps_street-lamp-post", first);
        existing.add(first);
        assertEquals("prefab_lamps_street-lamp-post_2", PrefabEngine.uniqueDefaultPartName(id, existing));
        existing.add("prefab_lamps_street-lamp-post_2");
        assertEquals("prefab_lamps_street-lamp-post_3", PrefabEngine.uniqueDefaultPartName(id, existing));

        // Four stamps into the same file produce four distinct parts.
        List<String> names = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            PrefabEngine.PartNameDecision d = PrefabEngine.decidePlacePartName(id, "", names, false);
            assertNull(d.error);
            assertFalse(d.replace);
            names.add(d.name);
        }
        assertEquals(4, new HashSet<>(names).size());
    }

    @Test
    void explicitPartNameCollisionRequiresReplaceExisting() {
        List<String> existing = Arrays.asList("walls", "roof");
        PrefabEngine.PartNameDecision blocked = PrefabEngine.decidePlacePartName("doors/arch-oak-entry", "walls", existing, false);
        assertNotNull(blocked.error);
        assertTrue(blocked.error.contains("replace_existing"));

        PrefabEngine.PartNameDecision replace = PrefabEngine.decidePlacePartName("doors/arch-oak-entry", "walls", existing, true);
        assertNull(replace.error);
        assertTrue(replace.replace);
        assertEquals("walls", replace.name);

        PrefabEngine.PartNameDecision fresh = PrefabEngine.decidePlacePartName("doors/arch-oak-entry", "porch", existing, false);
        assertNull(fresh.error);
        assertFalse(fresh.replace);
    }

    // ------------------------------------------------------------ extract_prefab region validation

    @Test
    void extractRegionValidationRejectsOverflowAndOutOfWorldCoordinates() {
        // Y up to Integer.MAX_VALUE used to hang the scan loop forever.
        assertNotNull(PrefabEngine.validateExtractRegion(new int[]{0, 0, 0}, new int[]{0, Integer.MAX_VALUE, 0}));
        assertNotNull(PrefabEngine.validateExtractRegion(new int[]{0, Integer.MIN_VALUE, 0}, new int[]{0, 0, 0}));
        // Huge spans whose int product would overflow must be rejected, not wrap to a small number.
        assertNotNull(PrefabEngine.validateExtractRegion(new int[]{-30_000_000, 0, -30_000_000}, new int[]{30_000_000, 0, 30_000_000}));
        assertNotNull(PrefabEngine.validateExtractRegion(new int[]{Integer.MIN_VALUE, 0, 0}, new int[]{Integer.MAX_VALUE, 0, 0}));
        // Exceeds volume
        assertNotNull(PrefabEngine.validateExtractRegion(new int[]{0, 0, 0}, new int[]{40, 40, 40}));
        // Valid
        assertNull(PrefabEngine.validateExtractRegion(new int[]{100, -64, 200}, new int[]{109, -55, 209}));
        assertNull(PrefabEngine.validateExtractRegion(new int[]{0, 0, 0}, new int[]{31, 31, 31}));
    }

    @Test
    void extractRegionMustLieInsideProjectOrSelection() {
        int[] projMin = {0, 60, 0};
        int[] projMax = {31, 90, 31};
        int[] selMin = {100, 60, 100};
        int[] selMax = {110, 70, 110};

        assertNull(PrefabEngine.checkExtractAllowed(new int[]{2, 60, 2}, new int[]{8, 70, 8}, projMin, projMax, selMin, selMax));
        assertNull(PrefabEngine.checkExtractAllowed(new int[]{101, 61, 101}, new int[]{105, 65, 105}, projMin, projMax, selMin, selMax));
        assertNull(PrefabEngine.checkExtractAllowed(new int[]{101, 61, 101}, new int[]{105, 65, 105}, null, null, selMin, selMax));

        String straddle = PrefabEngine.checkExtractAllowed(new int[]{30, 60, 0}, new int[]{40, 70, 5}, projMin, projMax, selMin, selMax);
        assertNotNull(straddle);
        assertTrue(straddle.contains("project bounds"));
        assertTrue(straddle.contains("selection"));

        String none = PrefabEngine.checkExtractAllowed(new int[]{0, 0, 0}, new int[]{1, 1, 1}, null, null, null, null);
        assertNotNull(none);
    }

    @Test
    void extractIdKeepsCategoryConsistentWithIdPrefix() {
        PrefabEngine.IdResolution prefixed = PrefabEngine.resolveExtractId("custom/foo", "windows");
        assertEquals("custom/foo", prefixed.id);
        assertEquals("custom", prefixed.category);
        assertNotNull(prefixed.note);

        PrefabEngine.IdResolution bare = PrefabEngine.resolveExtractId("My Bay", "windows");
        assertEquals("windows/my-bay", bare.id);
        assertEquals("windows", bare.category);
        assertNull(bare.note);

        PrefabEngine.IdResolution defaulted = PrefabEngine.resolveExtractId("foo", "");
        assertEquals("custom/foo", defaulted.id);

        assertThrows(IllegalArgumentException.class, () -> PrefabEngine.resolveExtractId("a/b/c", "custom"));
        assertThrows(IllegalArgumentException.class, () -> PrefabEngine.normalizePrefabId("a/b/c", "custom"));
    }

    // ------------------------------------------------------------ transforms

    @Test
    void transformCombosOf180And270WithMirrorMatchExpectedCoordinates() {
        int[] size = {5, 4, 3};
        int[] origin = {0, 0, 0};
        int[] p = {1, 0, 2};

        // 180: (x, z) -> (-x, -z)
        assertArrayEquals(new int[]{-1, 0, -2}, PrefabEngine.transformPoint(p, size, origin, origin, 2, "none"));
        // 270 CW: (x, z) -> (z, -x)
        assertArrayEquals(new int[]{2, 0, -1}, PrefabEngine.transformPoint(p, size, origin, origin, 3, "none"));
        // mirror x then 180 == pure z flip around the anchor
        assertArrayEquals(new int[]{1, 0, -2}, PrefabEngine.transformPoint(p, size, origin, origin, 2, "x"));
        // mirror z then 270: z flip about anchor (1,0,-2) then (x, z) -> (z, -x)
        assertArrayEquals(new int[]{-2, 0, -1}, PrefabEngine.transformPoint(p, size, origin, origin, 3, "z"));

        // With an off-origin anchor and target the anchor always lands on `at`, and the footprint stays a bijection.
        int[] anchor = {2, 0, 1};
        int[] at = {10, 64, -5};
        for (String mirror : new String[]{"none", "x", "z"}) {
            for (int turns = 0; turns < 4; turns++) {
                assertArrayEquals(at, PrefabEngine.transformPoint(anchor, size, anchor, at, turns, mirror));
                Set<String> seen = new HashSet<>();
                int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
                for (int x = 0; x < size[0]; x++) {
                    for (int z = 0; z < size[2]; z++) {
                        int[] t = PrefabEngine.transformPoint(new int[]{x, 0, z}, size, anchor, at, turns, mirror);
                        seen.add(t[0] + "," + t[2]);
                        minX = Math.min(minX, t[0]);
                        maxX = Math.max(maxX, t[0]);
                        minZ = Math.min(minZ, t[2]);
                        maxZ = Math.max(maxZ, t[2]);
                    }
                }
                assertEquals(size[0] * size[2], seen.size(), "bijection mirror=" + mirror + " turns=" + turns);
                int w = maxX - minX + 1;
                int d = maxZ - minZ + 1;
                if ((turns & 1) == 1) {
                    assertEquals(size[2], w);
                    assertEquals(size[0], d);
                } else {
                    assertEquals(size[0], w);
                    assertEquals(size[2], d);
                }
            }
        }
    }

    // ------------------------------------------------------------ header parsing

    @Test
    void prefabHeaderSupportsMultiLineArraysQuotedCommasCommentsAndEscapes() {
        String toml = "[prefab] # header comment\n"
                + "id = \"custom/fancy\" # trailing\n"
                + "name = \"Fancy, \\\"Quoted\\\" #1\"\n"
                + "tags = [\n"
                + "  \"a, b\",  # first\n"
                + "  'lit#eral',\n"
                + "  \"tab\\there\",\n"
                + "]\n"
                + "size = [\n  3,\n  2,\n  1\n]\n"
                + "anchor = [1, 0, 0]\n"
                + "description = \"Line\\nTwo\"\n\n"
                + "[palette]\n"
                + "wall = \"minecraft:stone_bricks\"\n\n"
                + "[[part]]\nname = \"body\"\npriority = 10\n\n"
                + "[[part.action]]\ntype = \"line\"\nblock = \"wall\"\nfrom = [0, 0, 0]\nto = [2, 0, 0]\n";
        PrefabEngine.PrefabDocument doc = PrefabEngine.parsePrefabToml(toml);
        assertEquals("custom/fancy", doc.meta.id);
        assertEquals("Fancy, \"Quoted\" #1", doc.meta.name);
        assertEquals(Arrays.asList("a, b", "lit#eral", "tab\there"), doc.meta.tags);
        assertArrayEquals(new int[]{3, 2, 1}, doc.meta.size);
        assertEquals("Line\nTwo", doc.meta.description);
        assertEquals("", doc.meta.frontFacing, "front_facing must not be invented when absent");
        assertEquals(1, doc.parts.size());

        // Round trip keeps escaped values intact
        PrefabEngine.PrefabDocument again = PrefabEngine.parsePrefabToml(PrefabEngine.writePrefabToml(doc));
        assertEquals(doc.meta.name, again.meta.name);
        assertEquals(doc.meta.tags, again.meta.tags);
        assertEquals(doc.meta.description, again.meta.description);
    }

    @Test
    void fullBlockStatesSurviveTheSemanticPaletteRoundTrip() {
        // Non-default properties beyond the old COMMON_STATE_KEYS set (rotation, persistent, connections, delay...)
        Map<String, String> all = new java.util.LinkedHashMap<>();
        all.put("rotation", "7");
        all.put("waterlogged", "true");
        Map<String, String> def = new java.util.LinkedHashMap<>();
        def.put("rotation", "0");
        def.put("waterlogged", "false");
        assertEquals("minecraft:oak_sign[rotation=7,waterlogged=true]",
                PrefabEngine.formatNonDefaultProps("minecraft:oak_sign", all, def));
        all.put("rotation", "0");
        all.put("waterlogged", "false");
        assertEquals("minecraft:oak_sign", PrefabEngine.formatNonDefaultProps("minecraft:oak_sign", all, def));

        String toml = "[prefab]\nid = \"custom/leafy\"\nsize = [2, 1, 1]\nanchor = [0, 0, 0]\n\n"
                + "[palette]\nfoliage = \"minecraft:oak_leaves\"\nrepeater = \"minecraft:repeater\"\n\n"
                + "[[part]]\nname = \"s\"\npriority = 0\n\n"
                + "[[part.action]]\ntype = \"points\"\nblock = \"foliage[distance=1,persistent=true]\"\nat = [[0, 0, 0]]\n\n"
                + "[[part.action]]\ntype = \"points\"\nblock = \"repeater[delay=3,facing=east]\"\nat = [[1, 0, 0]]\n";
        PrefabEngine.PrefabDocument doc = PrefabEngine.parsePrefabToml(PrefabEngine.writePrefabToml(PrefabEngine.parsePrefabToml(toml)));
        assertEquals("minecraft:oak_leaves[distance=1,persistent=true]",
                PrefabEngine.resolveBlockExpression(doc.parts.get(0).actions.get(0).block, doc.palette));
        assertEquals("minecraft:repeater[delay=3,facing=east]",
                PrefabEngine.resolveBlockExpression(doc.parts.get(0).actions.get(1).block, doc.palette));
    }

    @Test
    void paletteOverrideRejectsUnknownKeysWithValidKeyList() {
        Map<String, String> palette = new java.util.LinkedHashMap<>();
        palette.put("frame", "minecraft:spruce_log");
        palette.put("sill", "minecraft:spruce_stairs[half=top]");
        assertNull(PrefabEngine.validatePaletteOverrideKeys(palette, Arrays.asList("frame", "sill")));
        String err = PrefabEngine.validatePaletteOverrideKeys(palette, Collections.singletonList("roof"));
        assertNotNull(err);
        assertTrue(err.contains("roof"));
        assertTrue(err.contains("frame") && err.contains("sill"));
    }

    @Test
    void rewritePrefabIdentityPreservesFormattingAndInsertsMissingKeys() {
        String raw = "# my prefab\n[prefab] # hdr\nid = \"windows/old\" # c\nname = \"X\"\n\n[palette]\nid = \"minecraft:stone\"\n";
        String out = PrefabEngine.rewritePrefabIdentity(raw, "custom/new", "custom");
        assertTrue(out.startsWith("# my prefab\n[prefab] # hdr\n"));
        assertTrue(out.contains("id = \"custom/new\"\n"));
        assertTrue(out.contains("category = \"custom\"\n"));
        // palette key named "id" must not be touched
        assertTrue(out.contains("[palette]\nid = \"minecraft:stone\"\n"));
        assertFalse(out.contains("windows/old"));
        PrefabEngine.PrefabDocument doc = PrefabEngine.parsePrefabToml(out);
        assertEquals("custom/new", doc.meta.id);
        assertEquals("custom", doc.meta.category);

        String noHeader = PrefabEngine.rewritePrefabIdentity("[palette]\nwall = \"minecraft:stone\"\n", "custom/a", "custom");
        assertEquals("custom/a", PrefabEngine.parsePrefabToml(noHeader).meta.id);
    }

    // ------------------------------------------------------------ PrefabStore

    @Test
    void storeIdsAreRelativePathsAndReadDeleteAgreeWithList(@TempDir Path tempDir) throws Exception {
        PrefabStore.setRootForTest(tempDir);
        try {
            // A hand-copied file whose meta.id shadows a built-in
            Path dup = tempDir.resolve("custom/copy-of-window.toml");
            Files.createDirectories(dup.getParent());
            String windowToml = readResource("windows/medieval-bay-window.toml");
            Files.write(dup, windowToml.getBytes(StandardCharsets.UTF_8));

            List<String> ids = new ArrayList<>();
            for (PrefabStore.PrefabSummary s : PrefabStore.listPrefabs("", "")) {
                ids.add(s.id());
                assertNotNull(PrefabStore.readPrefab(s.id()), "listed id must be readable: " + s.id());
                assertEquals(s.id().substring(0, s.id().indexOf('/')), s.category());
            }
            assertTrue(ids.contains("custom/copy-of-window"));
            assertTrue(ids.contains("windows/medieval-bay-window"));
            assertEquals(new HashSet<>(ids).size(), ids.size(), "ids must be unique");

            // Saving rewrites meta.id/category to match the path
            PrefabStore.PrefabEntry saved = PrefabStore.savePrefab("custom/renamed", windowToml);
            assertEquals("custom/renamed", saved.summary().id());
            assertEquals("custom", saved.summary().category());
            PrefabEngine.PrefabDocument doc = PrefabEngine.parsePrefabToml(saved.rawToml());
            assertEquals("custom/renamed", doc.meta.id);
            assertEquals("custom", doc.meta.category);

            assertTrue(PrefabStore.deletePrefab("custom/copy-of-window"));
            assertNull(PrefabStore.readPrefab("custom/copy-of-window"));
        } finally {
            PrefabStore.setRootForTest(null);
        }
    }

    @Test
    void storeProtectsExistingAndBuiltinIds(@TempDir Path tempDir) {
        PrefabStore.setRootForTest(tempDir);
        try {
            assertTrue(PrefabStore.isBuiltin("windows/medieval-bay-window"));
            assertTrue(PrefabStore.isBuiltin("/windows/medieval-bay-window.toml"));
            assertFalse(PrefabStore.isBuiltin("custom/bench"));

            PrefabStore.savePrefab("custom/bench", CUSTOM_TOML, false, false);
            assertTrue(PrefabStore.exists("custom/bench"));
            IllegalStateException dupe = assertThrows(IllegalStateException.class,
                    () -> PrefabStore.savePrefab("custom/bench", CUSTOM_TOML, false, false));
            assertTrue(dupe.getMessage().contains("already exists"));
            assertNotNull(PrefabStore.savePrefab("custom/bench", CUSTOM_TOML, true, false));

            IllegalArgumentException builtin = assertThrows(IllegalArgumentException.class,
                    () -> PrefabStore.savePrefab("windows/medieval-bay-window", CUSTOM_TOML, true, false));
            assertTrue(builtin.getMessage().contains("custom/"));

            assertThrows(IllegalArgumentException.class,
                    () -> PrefabStore.savePrefab("a/b/c", CUSTOM_TOML, true, false));
        } finally {
            PrefabStore.setRootForTest(null);
        }
    }

    @Test
    void deletedBuiltinsStayHiddenUntilRestored(@TempDir Path tempDir) {
        PrefabStore.setRootForTest(tempDir);
        try {
            assertEquals(7, PrefabStore.listPrefabs("", "").size());
            long rev0 = PrefabStore.revision();
            assertTrue(PrefabStore.deletePrefab("doors/arch-oak-entry"));
            assertTrue(PrefabStore.revision() > rev0);
            assertTrue(Files.exists(tempDir.resolve("hidden_defaults.json")));

            // Simulate a restart: bootstrap must not resurrect the deleted built-in
            PrefabStore.setRootForTest(tempDir);
            assertEquals(6, PrefabStore.listPrefabs("", "").size());
            assertFalse(PrefabStore.exists("doors/arch-oak-entry"));

            long rev1 = PrefabStore.revision();
            assertEquals(1, PrefabStore.restoreDefaults());
            assertTrue(PrefabStore.revision() > rev1);
            assertTrue(PrefabStore.exists("doors/arch-oak-entry"));
            assertEquals(7, PrefabStore.listPrefabs("", "").size());
            assertEquals(0, PrefabStore.restoreDefaults());
        } finally {
            PrefabStore.setRootForTest(null);
        }
    }

    // ------------------------------------------------------------ built-in prefab integrity

    @Test
    void everyBuiltinPrefabParsesAndIsGeometricallyConsistent() throws Exception {
        for (String id : BUILTIN_IDS) {
            String raw = readResource(id + ".toml");
            PrefabEngine.PrefabDocument doc = PrefabEngine.parsePrefabToml(raw);
            assertEquals(id, doc.meta.id, "meta.id must match path");
            assertEquals(id.substring(0, id.indexOf('/')), doc.meta.category, id);
            int[] size = doc.meta.size;
            int[] anchor = doc.meta.anchor;
            for (int i = 0; i < 3; i++) {
                assertTrue(anchor[i] >= 0 && anchor[i] < size[i], id + " anchor outside size on axis " + i);
            }
            assertFalse(doc.parts.isEmpty(), id);

            Set<String> referenced = new HashSet<>();
            Set<String> occupied = new HashSet<>();
            List<int[]> lowerDoors = new ArrayList<>();
            for (WorkspaceTomlCodec.WorkspacePart part : doc.parts) {
                for (WorkspaceTomlCodec.WorkspaceAction a : part.actions) {
                    String key = a.block.contains("[") ? a.block.substring(0, a.block.indexOf('[')) : a.block;
                    assertTrue(doc.palette.containsKey(key) || key.contains(":"), id + " unknown palette key " + key);
                    referenced.add(key);
                    List<int[]> pts = new ArrayList<>();
                    if (a.from != null && a.to != null) {
                        int[] f = {a.from.get(0), a.from.get(1), a.from.get(2)};
                        int[] t = {a.to.get(0), a.to.get(1), a.to.get(2)};
                        for (int x = Math.min(f[0], t[0]); x <= Math.max(f[0], t[0]); x++)
                            for (int y = Math.min(f[1], t[1]); y <= Math.max(f[1], t[1]); y++)
                                for (int z = Math.min(f[2], t[2]); z <= Math.max(f[2], t[2]); z++)
                                    pts.add(new int[]{x, y, z});
                    }
                    if (a.at != null) {
                        for (List<Integer> p : a.at) pts.add(new int[]{p.get(0), p.get(1), p.get(2)});
                    }
                    for (int[] p : pts) {
                        for (int i = 0; i < 3; i++) {
                            assertTrue(p[i] >= 0 && p[i] < size[i], id + " coordinate outside size: " + Arrays.toString(p));
                        }
                        occupied.add(p[0] + "," + p[1] + "," + p[2]);
                        if (doc.palette.getOrDefault(key, "").endsWith("_door") && a.block.contains("half=lower")) {
                            lowerDoors.add(p);
                        }
                    }
                }
            }
            for (String key : doc.palette.keySet()) {
                assertTrue(referenced.contains(key), id + " palette key never used: " + key);
            }
            for (int[] d : lowerDoors) {
                assertTrue(occupied.contains(d[0] + "," + (d[1] - 1) + "," + d[2]),
                        id + " door at " + Arrays.toString(d) + " has no supporting block");
            }
        }
    }

    private static String readResource(String rel) throws Exception {
        try (InputStream in = PrefabLibraryTest.class.getResourceAsStream("/p2s_default_prefabs/" + rel)) {
            assertNotNull(in, "missing resource " + rel);
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] tmp = new byte[4096];
            int n;
            while ((n = in.read(tmp)) != -1) {
                buf.write(tmp, 0, n);
            }
            return new String(buf.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
