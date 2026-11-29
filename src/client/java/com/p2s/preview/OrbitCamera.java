package com.p2s.preview;

import com.p2s.ClientSelectionManager;
import com.p2s.ClientSessionState;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Detached 3/4 region camera inside the P2S preview window: automatically frames the active project,
 * pending patch, or selection bounds inside the right viewport, supports dragging to orbit and wheel
 * zoom, and can toggle back to the player's own view or restore cleanly on panel close.
 */
public final class OrbitCamera {
    static final double MIN_DISTANCE = 4;
    /** Keeps the camera inside chunks the client is likely to have loaded. */
    static final double MAX_DISTANCE = 96;

    private static boolean active;
    private static boolean dragging;
    private static Vec3 center = Vec3.ZERO;
    private static float yaw;
    private static float pitch;
    private static double distance;
    private static double lastVpWFrac = 0.32;
    private static double lastVpHFrac = 0.65;
    private static double lastAspect = 16.0 / 9.0;
    private static double lastFovDeg = 70.0;

    private OrbitCamera() {
    }

    public static boolean active() {
        return active;
    }

    public static boolean dragging() {
        return dragging;
    }

    /** Right button pressed: enter orbit on first use, then follow the drag. */
    public static void beginDrag() {
        if (!active) {
            start();
        }
        dragging = active;
    }

    public static void endDrag() {
        dragging = false;
    }

    public static void drag(double dx, double dy) {
        if (!active) {
            return;
        }
        yaw = Mth.wrapDegrees(yaw + (float) dx * 0.4f);
        pitch = Mth.clamp(pitch + (float) dy * 0.4f, -10f, 89f);
    }

    public static void zoom(double wheel) {
        if (active && wheel != 0) {
            distance = Mth.clamp(distance * (wheel > 0 ? 0.9 : 1.1), MIN_DISTANCE, MAX_DISTANCE);
        }
    }

    /** Back to the player's own view. */
    public static void stop() {
        active = false;
        dragging = false;
    }

    public static void updateViewportMetrics(double vpWFrac, double vpHFrac, double aspect, double fovDeg) {
        if (vpWFrac > 0.05 && vpWFrac <= 1.0) lastVpWFrac = vpWFrac;
        if (vpHFrac > 0.05 && vpHFrac <= 1.0) lastVpHFrac = vpHFrac;
        if (aspect > 0.2) lastAspect = aspect;
        if (fovDeg >= 20.0 && fovDeg <= 130.0) lastFovDeg = fovDeg;
    }

    public static boolean hasRegionTarget() {
        return target() != null;
    }

    public static boolean focusDefaultRegion() {
        AABB box = target();
        if (box == null) {
            return false;
        }
        focusRegion(box);
        return true;
    }

    public static void focusRegion(AABB box) {
        if (box == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        center = box.getCenter();
        float baseYaw = mc != null && mc.player != null ? mc.player.getYRot() : 0f;
        // Offset by +28 deg from player approach direction so front, side, and roof all show clearly in 3/4 perspective.
        yaw = Mth.wrapDegrees(baseYaw + 28f);
        pitch = 28f;
        distance = fitDistance(box, yaw, pitch);
        active = true;
        dragging = false;
    }

    private static void start() {
        AABB box = target();
        if (box != null) {
            focusRegion(box);
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        Vec3 eye = mc.player.getEyePosition();
        box = new AABB(eye, eye).inflate(4);
        center = box.getCenter();
        distance = Mth.clamp(12, MIN_DISTANCE, MAX_DISTANCE);
        yaw = mc.player.getYRot();
        pitch = 28f;
        active = true;
    }

    private static double fitDistance(AABB box, float yawDeg, float pitchDeg) {
        double dx = Math.max(1.0, box.getXsize());
        double dy = Math.max(1.0, box.getYsize());
        double dz = Math.max(1.0, box.getZsize());
        double radYaw = Math.toRadians(yawDeg);
        double radPitch = Math.toRadians(pitchDeg);
        // Project AABB extents onto camera right and up axes so the whole region fits cleanly inside the right card.
        double cosY = Math.abs(Math.cos(radYaw));
        double sinY = Math.abs(Math.sin(radYaw));
        double cosP = Math.abs(Math.cos(radPitch));
        double sinP = Math.abs(Math.sin(radPitch));
        double horizSpan = dx * cosY + dz * sinY;
        double depthAlongHoriz = dx * sinY + dz * cosY;
        double vertSpan = dy * cosP + depthAlongHoriz * sinP;

        double halfVertTan = Math.tan(Math.toRadians(lastFovDeg * 0.5));
        double halfHorizTan = halfVertTan * lastAspect * lastVpWFrac;
        double effectiveVertTan = halfVertTan * lastVpHFrac;
        double distH = (horizSpan * 0.5 * 1.42) / Math.max(0.08, halfHorizTan);
        double distV = (vertSpan * 0.5 * 1.42) / Math.max(0.08, effectiveVertTan);
        return Mth.clamp(Math.max(distH, distV), MIN_DISTANCE, MAX_DISTANCE);
    }

    /** Project bounds (merged with pending), pending bounds alone, or current wand selection box. */
    public static AABB target() {
        AABB project = projectBounds();
        AABB pending = ClientPreviewStore.bounds();
        if (project != null) {
            return pending != null ? project.minmax(pending) : project;
        }
        if (pending != null) {
            return pending;
        }
        BlockPos a = ClientSelectionManager.getPos1();
        BlockPos b = ClientSelectionManager.getPos2();
        if (a != null && b != null) {
            return AABB.encapsulatingFullBlocks(a, b);
        }
        return null;
    }

    public static AABB projectBounds() {
        if (!ClientSessionState.hasProject() || !ClientSessionState.hasSize()) {
            return null;
        }
        int ox = ClientSessionState.getOriginX();
        int oy = ClientSessionState.getOriginY();
        int oz = ClientSessionState.getOriginZ();
        int sx = Math.max(1, ClientSessionState.getSizeX());
        int sy = Math.max(1, ClientSessionState.getSizeY());
        int sz = Math.max(1, ClientSessionState.getSizeZ());
        return new AABB(ox, oy, oz, ox + sx, oy + sy, oz + sz);
    }

    public static float yaw() {
        return yaw;
    }

    public static float pitch() {
        return pitch;
    }

    /** Camera position: back from the centre along the view direction. */
    public static Vec3 position() {
        Vec3 forward = Vec3.directionFromRotation(pitch, yaw);
        return center.subtract(forward.scale(distance));
    }
}
