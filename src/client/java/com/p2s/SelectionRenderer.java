package com.p2s;

import com.p2s.compat.P2SClientLifecycleCompat;
import com.p2s.compat.P2SWorldRenderCompat;
import com.p2s.preview.BuildViewCaptureManager;
import com.p2s.preview.OrbitCamera;
import com.p2s.workbench.WbPalette;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

public final class SelectionRenderer {
    private SelectionRenderer() {
    }

    public static void register() {
        P2SWorldRenderCompat.registerAfterTranslucent(context -> {
            if (BuildViewCaptureManager.isCapturing() && !BuildViewCaptureManager.showBoundsDuringCapture()) {
                return;
            }
            BlockPos p1 = ClientSelectionManager.getPos1();
            BlockPos p2 = ClientSelectionManager.getPos2();
            boolean studioOpen = P2SClientLifecycleCompat.currentScreen(Minecraft.getInstance()) instanceof P2SWorkbenchScreen;
            boolean hasProjectBounds = ClientSessionState.hasProject() && ClientSessionState.hasSize() && studioOpen;
            boolean hasNearbyFallback = studioOpen && OrbitCamera.active()
                    && OrbitCamera.targetKind() == OrbitCamera.TargetKind.NEARBY
                    && OrbitCamera.activeTargetBox() != null;
            if (p1 == null && p2 == null && !hasProjectBounds && !hasNearbyFallback) {
                return;
            }

            AABB selBox = null;
            if (p1 != null && p2 != null) {
                int minX = Math.min(p1.getX(), p2.getX());
                int minY = Math.min(p1.getY(), p2.getY());
                int minZ = Math.min(p1.getZ(), p2.getZ());
                int maxX = Math.max(p1.getX(), p2.getX()) + 1;
                int maxY = Math.max(p1.getY(), p2.getY()) + 1;
                int maxZ = Math.max(p1.getZ(), p2.getZ()) + 1;
                selBox = new AABB(minX, minY, minZ, maxX, maxY, maxZ);
                context.drawLineBox(selBox, 0.0f, 1.0f, 0.0f, 0.8f);
            } else if (p1 != null || p2 != null) {
                BlockPos p = p1 != null ? p1 : p2;
                AABB box = new AABB(p.getX(), p.getY(), p.getZ(), p.getX() + 1, p.getY() + 1, p.getZ() + 1);
                context.drawLineBox(box, 1.0f, 1.0f, 0.0f, 0.8f);
            }

            if (hasProjectBounds) {
                int ox = ClientSessionState.getOriginX();
                int oy = ClientSessionState.getOriginY();
                int oz = ClientSessionState.getOriginZ();
                AABB projBox = new AABB(ox, oy, oz,
                        ox + Math.max(1, ClientSessionState.getSizeX()),
                        oy + Math.max(1, ClientSessionState.getSizeY()),
                        oz + Math.max(1, ClientSessionState.getSizeZ()));
                if (!projBox.equals(selBox)) {
                    int accent = WbPalette.color("accent");
                    float r = ((accent >> 16) & 0xFF) / 255f;
                    float g = ((accent >> 8) & 0xFF) / 255f;
                    float b = (accent & 0xFF) / 255f;
                    context.drawLineBox(projBox.inflate(0.02), r, g, b, 0.65f);
                }
            } else if (hasNearbyFallback && selBox == null && p1 == null && p2 == null) {
                int accent = WbPalette.color("accent");
                float r = ((accent >> 16) & 0xFF) / 255f;
                float g = ((accent >> 8) & 0xFF) / 255f;
                float b = (accent & 0xFF) / 255f;
                context.drawLineBox(OrbitCamera.activeTargetBox().inflate(0.02), r, g, b, 0.42f);
            }
        });
    }
}
