package com.p2s;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class BuildAuditorTest {
    @Test
    void detectsFloatingIslandsWhenMainStructureIsGrounded() {
        int dx = 6, dy = 6, dz = 6;
        boolean[] occupied = new boolean[dx * dy * dz];
        boolean[] anchored = new boolean[dx * dy * dz];
        // Grounded pillar at x=1, z=1, y=0..3
        for (int y = 0; y <= 3; y++) {
            int idx = (y * dz + 1) * dx + 1;
            occupied[idx] = true;
            if (y == 0) anchored[idx] = true;
        }
        // Floating 2-block debris at (4,4,4) and (4,4,5)
        occupied[(4 * dz + 4) * dx + 4] = true;
        occupied[(4 * dz + 5) * dx + 4] = true;

        List<BuildAuditor.FloatingCluster> islands = BuildAuditor.findFloatingClusters(
                occupied, anchored, dx, dy, dz, 100, 64, 200);
        assertEquals(1, islands.size());
        BuildAuditor.FloatingCluster c = islands.get(0);
        assertEquals(2, c.size);
        assertEquals(104, c.minX);
        assertEquals(68, c.minY);
        assertEquals(204, c.minZ);
        assertEquals(205, c.maxZ);
    }

    @Test
    void skyBuildTreatsLargestComponentAsMainAndFlagsStrayDebris() {
        int dx = 5, dy = 5, dz = 5;
        boolean[] occupied = new boolean[dx * dy * dz];
        boolean[] anchored = new boolean[dx * dy * dz]; // nothing touches ground
        // Main floating island: 3x1x3 = 9 blocks at y=2
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                occupied[(2 * dz + z) * dx + x] = true;
            }
        }
        // Stray 1-block debris at (4, 4, 4)
        occupied[(4 * dz + 4) * dx + 4] = true;

        List<BuildAuditor.FloatingCluster> islands = BuildAuditor.findFloatingClusters(
                occupied, anchored, dx, dy, dz, 0, 100, 0);
        assertEquals(1, islands.size());
        assertEquals(1, islands.get(0).size);
        assertEquals(4, islands.get(0).sampleX);
        assertEquals(104, islands.get(0).sampleY);
    }

    @Test
    void multiblockChecksDoorsAndBedsWithoutHardcodedBlockLists() {
        // Door lower expects upper at dy=+1
        Map<String, String> lowerDoor = P2SBackport.mapOf("half", "lower", "facing", "north");
        BuildAuditor.PartnerExpectation exp = BuildAuditor.expectedMultiblockPartner(lowerDoor);
        assertNotNull(exp);
        assertEquals(0, exp.dx);
        assertEquals(1, exp.dy);
        assertEquals(0, exp.dz);
        assertEquals("upper", exp.expectedValue);
        assertNull(BuildAuditor.validateMultiblockPartner("minecraft:oak_door", exp,
                "minecraft:oak_door", P2SBackport.mapOf("half", "upper")));
        assertNotNull(BuildAuditor.validateMultiblockPartner("minecraft:oak_door", exp,
                "minecraft:air", Collections.<String, String>emptyMap()));

        // Stairs use half=top|bottom -> NOT a multiblock!
        assertNull(BuildAuditor.expectedMultiblockPartner(P2SBackport.mapOf("half", "top", "facing", "east")));

        // Bed foot facing north expects head at dz=-1
        BuildAuditor.PartnerExpectation bedExp = BuildAuditor.expectedMultiblockPartner(
                P2SBackport.mapOf("part", "foot", "facing", "north"));
        assertNotNull(bedExp);
        assertEquals(0, bedExp.dx);
        assertEquals(0, bedExp.dy);
        assertEquals(-1, bedExp.dz);
        assertEquals("head", bedExp.expectedValue);
        assertNull(BuildAuditor.validateMultiblockPartner("minecraft:red_bed", bedExp,
                "minecraft:red_bed", P2SBackport.mapOf("part", "head")));
        assertNotNull(BuildAuditor.validateMultiblockPartner("minecraft:red_bed", bedExp,
                "minecraft:red_bed", P2SBackport.mapOf("part", "foot")));
    }

    @Test
    void clustersContiguousDarkCellsPerFloorAndCapsOutput() {
        int dx = 5, dy = 2, dz = 5;
        boolean[] dark = new boolean[dx * dy * dz];
        // 2x2 dark zone on y=0 at x=0..1, z=0..1
        dark[(0 * dz + 0) * dx + 0] = true;
        dark[(0 * dz + 0) * dx + 1] = true;
        dark[(0 * dz + 1) * dx + 0] = true;
        dark[(0 * dz + 1) * dx + 1] = true;
        // Single isolated dark cell at (4, 1, 4)
        dark[(1 * dz + 4) * dx + 4] = true;

        List<BuildAuditor.DarkZone> zones = BuildAuditor.clusterDarkCells(dark, dx, dy, dz, 10, 65, 20);
        assertEquals(2, zones.size());
        assertEquals(4, zones.get(0).count);
        assertEquals(65, zones.get(0).y);
        assertEquals(1, zones.get(1).count);
        assertEquals(66, zones.get(1).y);

        JsonObject payload = BuildAuditor.buildPayload(10, 65, 20, 14, 66, 24, 50, 10, 0,
                true, 1, Collections.<BuildAuditor.BlockIssue>emptyList(),
                Collections.<BuildAuditor.BlockIssue>emptyList(),
                Collections.<BuildAuditor.FloatingCluster>emptyList(), zones);
        assertTrue(payload.get("ok").getAsBoolean());
        assertFalse(payload.get("healthy").getAsBoolean());
        assertEquals(2, payload.get("issue_count").getAsInt());
        assertEquals(1, payload.getAsJsonArray("dark_interiors").size());
        assertEquals(2, payload.getAsJsonObject("category_counts").get("dark_interiors").getAsInt());
    }
}
