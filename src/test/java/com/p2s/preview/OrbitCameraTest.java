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

        OrbitCamera.zoom(-1.0);
        assertTrue(OrbitCamera.distance() > initialDist, "Scroll out should pull camera further back");

        for (int i = 0; i < 200; i++) {
            OrbitCamera.zoom(-1.0);
        }
        assertEquals(OrbitCamera.HARD_MAX_DISTANCE, OrbitCamera.distance(), 1e-6);
    }

    @Test
    void scrollInFliesForwardPastThePivotWithoutALimit() {
        OrbitCamera.updateViewportMetrics(0.28, 0.65, 16.0 / 9.0, OrbitCamera.PREVIEW_FOV_DEG);
        OrbitCamera.focusRegion(new AABB(0, 64, 0, 32, 84, 32));
        double start = OrbitCamera.distance();
        net.minecraft.world.phys.Vec3 before = OrbitCamera.position();

        OrbitCamera.zoom(1.0);
        assertTrue(OrbitCamera.distance() < start);
        for (int i = 0; i < 200; i++) {
            OrbitCamera.zoom(1.0);
        }
        // The orbit pivot stays a few blocks ahead while the camera keeps moving forward.
        assertEquals(OrbitCamera.DOLLY_PIVOT_DISTANCE, OrbitCamera.distance(), 1e-6);
        net.minecraft.world.phys.Vec3 after = OrbitCamera.position();
        double travelled = Math.sqrt(Math.pow(after.x - before.x, 2) + Math.pow(after.y - before.y, 2)
                + Math.pow(after.z - before.z, 2));
        assertTrue(travelled > start + 100, "camera should fly well past the old pivot, moved " + travelled);
    }

    @Test
    void middleDragPansTheCenterSideways() {
        OrbitCamera.updateViewportMetrics(0.28, 0.65, 16.0 / 9.0, OrbitCamera.PREVIEW_FOV_DEG);
        OrbitCamera.focusRegion(new AABB(0, 64, 0, 32, 84, 32));
        net.minecraft.world.phys.Vec3 before = OrbitCamera.position();
        float pitch = OrbitCamera.pitch();
        OrbitCamera.pan(100, 0, 200);
        net.minecraft.world.phys.Vec3 after = OrbitCamera.position();
        assertEquals(before.y, after.y, 1e-6, "horizontal drag keeps the height");
        assertTrue(Math.abs(after.x - before.x) + Math.abs(after.z - before.z) > 1.0);
        assertEquals(pitch, OrbitCamera.pitch(), 1e-6, "pan must not rotate");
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
