package com.p2s;

import com.p2s.store.PrefabStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PrefabEngineTest {
    @Test
    void roundTripsPrefabTomlAndResolvesSemanticPaletteWithStateOverrides() {
        String sample = "[prefab]\n"
                + "id = \"windows/bay-test\"\n"
                + "name = \"Bay Test\"\n"
                + "category = \"windows\"\n"
                + "tags = [\"medieval\", \"window\"]\n"
                + "size = [5, 4, 2]\n"
                + "anchor = [2, 0, 0]\n"
                + "front_facing = \"south\"\n"
                + "description = \"Test window\"\n\n"
                + "[palette]\n"
                + "frame = \"minecraft:spruce_log\"\n"
                + "sill = \"minecraft:spruce_stairs[half=top]\"\n\n"
                + "[[part]]\n"
                + "name = \"main\"\n"
                + "priority = 10\n\n"
                + "[[part.action]]\n"
                + "type = \"line\"\n"
                + "block = \"frame[axis=y]\"\n"
                + "from = [0, 0, 0]\n"
                + "to = [0, 3, 0]\n";

        PrefabEngine.PrefabDocument parsed = PrefabEngine.parsePrefabToml(sample);
        assertEquals("windows/bay-test", parsed.meta.id);
        assertEquals("Bay Test", parsed.meta.name);
        assertEquals("windows", parsed.meta.category);
        assertArrayEquals(new int[]{5, 4, 2}, parsed.meta.size);
        assertArrayEquals(new int[]{2, 0, 0}, parsed.meta.anchor);
        assertEquals(2, parsed.meta.tags.size());
        assertEquals(1, parsed.parts.size());

        // Palette resolution with property suffix + merging
        assertEquals("minecraft:spruce_log[axis=y]",
                PrefabEngine.resolveBlockExpression("frame[axis=y]", parsed.palette));
        assertEquals("minecraft:spruce_stairs[half=top,facing=north]",
                PrefabEngine.resolveBlockExpression("sill[facing=north]", parsed.palette));

        String rewritten = PrefabEngine.writePrefabToml(parsed);
        PrefabEngine.PrefabDocument reparsed = PrefabEngine.parsePrefabToml(rewritten);
        assertEquals(parsed.meta.id, reparsed.meta.id);
        assertEquals(parsed.palette, reparsed.palette);
        assertEquals(1, reparsed.parts.size());
    }

    @Test
    void transformsPointsAroundAnchorWithMirrorAndClockwiseRotation() {
        int[] size = new int[]{5, 4, 3};
        int[] anchor = new int[]{2, 0, 1};
        int[] at = new int[]{10, 5, 20};

        // Anchor itself always maps exactly to `at` for all rotations and mirrors
        for (String mirror : new String[]{"none", "x", "z"}) {
            for (int deg : new int[]{0, 90, 180, 270}) {
                int turns = PrefabEngine.normalizeQuarterTurns(deg);
                int[] mapped = PrefabEngine.transformPoint(anchor, size, anchor, at, turns, mirror);
                assertArrayEquals(at, mapped, "anchor mismatch for mirror=" + mirror + " deg=" + deg);
            }
        }

        // Vector (dx=0, dz=-1) (North) rotated 90 deg CW -> (dx=+1, dz=0) (East)
        int[] northOfAnchor = new int[]{2, 1, 0};
        int[] rot90 = PrefabEngine.transformPoint(northOfAnchor, size, anchor, at, 1, "none");
        assertArrayEquals(new int[]{11, 6, 20}, rot90);

        // Plane axis swaps x <-> z on odd quarter turns
        assertEquals("z", PrefabEngine.transformPlaneAxis("x", 1));
        assertEquals("x", PrefabEngine.transformPlaneAxis("z", 3));
        assertEquals("y", PrefabEngine.transformPlaneAxis("y", 1));
    }

    @Test
    void infersReadableSemanticPaletteKeys() {
        Map<String, Integer> counts = new LinkedHashMap<>();
        counts.put("minecraft:stone_bricks", 40);
        counts.put("minecraft:spruce_log", 12);
        counts.put("minecraft:glass_pane", 8);
        counts.put("minecraft:spruce_stairs", 6);
        counts.put("minecraft:glowstone", 2);

        Map<String, String> keys = PrefabEngine.inferSemanticPaletteKeys(counts);
        assertEquals("wall", keys.get("minecraft:stone_bricks"));
        assertEquals("frame", keys.get("minecraft:spruce_log"));
        assertEquals("glass", keys.get("minecraft:glass_pane"));
        assertEquals("stairs", keys.get("minecraft:spruce_stairs"));
        assertEquals("light", keys.get("minecraft:glowstone"));
    }

    @Test
    void bootstrapsSevenGoldenPrefabsAndSupportsCrud(@TempDir Path tempDir) {
        PrefabStore.setRootForTest(tempDir);
        try {
            List<PrefabStore.PrefabSummary> all = PrefabStore.listPrefabs("", "");
            assertEquals(7, all.size(), "Expected 7 built-in golden prefabs");

            List<PrefabStore.PrefabSummary> windows = PrefabStore.listPrefabs("windows", "");
            assertEquals(1, windows.size());
            assertEquals("windows/medieval-bay-window", windows.get(0).id());

            PrefabStore.PrefabEntry entry = PrefabStore.readPrefab("gates/japanese-torii-gate");
            assertNotNull(entry);
            assertTrue(entry.rawToml().contains("minecraft:red_terracotta"));

            // Save & delete custom prefab
            String customToml = "[prefab]\nid = \"custom/test-bench\"\nname = \"Test Bench\"\ncategory = \"custom\"\n"
                    + "size = [3, 1, 1]\nanchor = [1, 0, 0]\n\n[palette]\nseat = \"minecraft:oak_slab\"\n\n"
                    + "[[part]]\nname = \"bench\"\npriority = 10\n\n[[part.action]]\ntype = \"line\"\nblock = \"seat\"\n"
                    + "from = [0, 0, 0]\nto = [2, 0, 0]\n";
            PrefabStore.PrefabEntry saved = PrefabStore.savePrefab("custom/test-bench", customToml);
            assertNotNull(saved);
            assertEquals("custom/test-bench", saved.summary().id());
            assertEquals(8, PrefabStore.listPrefabs("", "").size());
            assertTrue(PrefabStore.deletePrefab("custom/test-bench"));
            assertEquals(7, PrefabStore.listPrefabs("", "").size());
        } finally {
            PrefabStore.setRootForTest(null);
        }
    }
}
