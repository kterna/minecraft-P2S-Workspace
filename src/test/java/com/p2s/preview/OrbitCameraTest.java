package com.p2s.preview;

import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class OrbitCameraTest {
    @AfterEach
    void resetCamera() {
        OrbitCamera.stop();
    }

    @Test
    void largeStructureFitsBeyondLegacy128BlockCapAndCanZoomOutFurther() {
        OrbitCamera.updateViewportMetrics(0.25, 0.65, 16.0 / 9.0, OrbitCamera.PREVIEW_FOV_DEG);
        AABB bigBuild = new AABB(0, 64, 0, 80, 104, 80);

        OrbitCamera.focusRegion(bigBuild);

        assertTrue(OrbitCamera.active());
        double initialDist = OrbitCamera.distance();
        assertTrue(initialDist > 128.0, "Expected auto-fit distance > 128 for 80x40x80 build, got " + initialDist);
        assertTrue(OrbitCamera.maxZoomDistance() >= initialDist * 1.9);

        OrbitCamera.zoom(-1.0);
        assertTrue(OrbitCamera.distance() > initialDist, "Scroll out should pull camera further back");

        for (int i = 0; i < 40; i++) {
            OrbitCamera.zoom(-1.0);
        }
        assertEquals(OrbitCamera.maxZoomDistance(), OrbitCamera.distance(), 1e-6);
    }

    @Test
    void scrollInAndOutAreSymmetricWithinBounds() {
        OrbitCamera.updateViewportMetrics(0.28, 0.65, 16.0 / 9.0, OrbitCamera.PREVIEW_FOV_DEG);
        OrbitCamera.focusRegion(new AABB(0, 64, 0, 32, 84, 32));
        double start = OrbitCamera.distance();

        OrbitCamera.zoom(1.0);
        assertTrue(OrbitCamera.distance() < start);
        OrbitCamera.zoom(-1.0);
        assertEquals(start, OrbitCamera.distance(), 1e-6);
    }

    @Test
    void explicitFocusPersistsAcrossSyncPreviewRegionUntilBaseChanges() {
        com.p2s.ClientSelectionManager.onSyncFromServer(
                new net.minecraft.core.BlockPos(0, 64, 0),
                new net.minecraft.core.BlockPos(40, 80, 40)
        );
        try {
            assertTrue(OrbitCamera.syncPreviewRegion(false));
            AABB fileBox = new AABB(5, 64, 5, 12, 70, 12);
            OrbitCamera.focusRegion(fileBox);
            assertEquals(fileBox, OrbitCamera.activeTargetBox());

            // Subsequent frame sync while base selection is unchanged must keep the explicit file focus!
            assertTrue(OrbitCamera.syncPreviewRegion(false));
            assertEquals(fileBox, OrbitCamera.activeTargetBox(), "syncPreviewRegion must not overwrite explicit file focus");

            // Changing the underlying selection must re-sync automatically
            com.p2s.ClientSelectionManager.onSyncFromServer(
                    new net.minecraft.core.BlockPos(100, 64, 100),
                    new net.minecraft.core.BlockPos(120, 80, 120)
            );
            assertTrue(OrbitCamera.syncPreviewRegion(false));
            assertNotEquals(fileBox, OrbitCamera.activeTargetBox());
        } finally {
            com.p2s.ClientSelectionManager.clearLocal();
        }
    }
}
