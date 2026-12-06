package com.p2s.preview;

import com.p2s.ClientSelectionManager;
import com.p2s.ClientSessionState;
import com.p2s.compat.P2SClientLifecycleCompat;
import com.p2s.compat.P2SGameCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Objects;

/**
 * Player-independent 3D architectural camera for the Studio preview viewport.
 * Automatically frames project, pending patch, selection, single-point anchor, or nearby ground
 * regions from a fixed isometric angle without involving the player's facing direction.
 */
public final class OrbitCamera {
    public enum Preset {
        ISO,
        TOP,
        FRONT,
        CUSTOM
    }

    public enum TargetKind {
        NONE,
        PROJECT,
        PENDING,
        SELECTION,
        ANCHOR,
        NEARBY
    }

    public static final double PREVIEW_FOV_DEG = 46.0;
    static final double MIN_DISTANCE = 4.0;
    static final double HARD_MAX_DISTANCE = 4096.0;

    private static final float[] ISO_CORNER_YAWS = {135f, -135f, -45f, 45f};
    private static final float[] CARDINAL_YAWS = {180f, 90f, 0f, -90f};
    private static final float ISO_PITCH = 36f;
    private static final float TOP_PITCH = 82f;
    private static final float FRONT_PITCH = 10f;

    private static boolean active;
    private static boolean dragging;
    private static boolean customZoom;
    private static Vec3 center = Vec3.ZERO;
    private static float yaw = ISO_CORNER_YAWS[0];
    private static float pitch = ISO_PITCH;
    private static double distance = 32;
    private static Preset preset = Preset.ISO;
    private static int isoCornerIndex = 0;
    private static int cardinalIndex = 0;
    private static TargetKind targetKind = TargetKind.NONE;
    private static AABB activeTargetBox;
    private static AABB nearbyFallbackBox;
    private static String lastSyncedSignature = "";
    private static boolean explicitFocusActive;
    private static String explicitBaseSignature = "";

    private static double lastVpWFrac = 0.25;
    private static double lastVpHFrac = 0.65;
    private static double lastAspect = 16.0 / 9.0;
    private static double lastFovDeg = PREVIEW_FOV_DEG;

    private OrbitCamera() {
    }

    public static boolean active() {
        return active;
    }

    public static boolean dragging() {
        return dragging;
    }

    public static Preset preset() {
        return preset;
    }

    public static TargetKind targetKind() {
        return targetKind;
    }

    public static AABB activeTargetBox() {
        return activeTargetBox;
    }

    public static double distance() {
        return distance;
    }

    /** Right/left button pressed inside preview: activate region camera if needed, then follow drag. */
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
        yaw = Mth.wrapDegrees(yaw + (float) dx * 0.45f);
        pitch = Mth.clamp(pitch + (float) dy * 0.45f, -15f, 89f);
        preset = Preset.CUSTOM;
    }

    /**
     * Middle-drag: slides the orbit center in the view plane so the scene follows the cursor.
     * {@code viewportPx} is the preview viewport height in the same units as dx/dy.
     */
    public static void pan(double dx, double dy, double viewportPx) {
        if (!active || viewportPx <= 1) {
            return;
        }
        // Camera axes from yaw/pitch (Minecraft convention: yaw 0 looks toward +z, pitch > 0 looks down).
        double yawRad = Math.toRadians(yaw);
        double pitchRad = Math.toRadians(pitch);
        double rightX = -Math.cos(yawRad);
        double rightZ = -Math.sin(yawRad);
        double upX = -Math.sin(yawRad) * Math.sin(pitchRad);
        double upY = Math.cos(pitchRad);
        double upZ = Math.cos(yawRad) * Math.sin(pitchRad);
        // World units per pixel at the orbit center (perspective, preview FOV).
        double perPixel = 2.0 * Math.max(distance, MIN_DISTANCE) * Math.tan(Math.toRadians(PREVIEW_FOV_DEG * 0.5)) / viewportPx;
        double moveRight = -dx * perPixel;
        double moveUp = dy * perPixel;
        center = center.add(rightX * moveRight + upX * moveUp, upY * moveUp, rightZ * moveRight + upZ * moveUp);
        preset = Preset.CUSTOM;
    }

    /** Closest the orbit pivot gets before the wheel starts moving the pivot itself forward. */
    static final double DOLLY_PIVOT_DISTANCE = 6.0;

    /**
     * Wheel: moves the camera forward/back along the view direction. Far away it shortens the orbit distance; close
     * in, the orbit center travels with the camera, so the camera can fly into and through a build without a limit.
     */
    public static void zoom(double wheel) {
        if (!active || wheel == 0) {
            return;
        }
        double steps = Math.max(0.25, Math.min(3.0, Math.abs(wheel)));
        double step = Math.max(1.0, distance * 0.14) * steps;
        if (wheel > 0) {
            double shrink = Math.min(step, Math.max(0, distance - DOLLY_PIVOT_DISTANCE));
            distance -= shrink;
            moveCenterForward(step - shrink);
        } else {
            distance = Math.min(HARD_MAX_DISTANCE, distance + step);
        }
        customZoom = true;
        preset = Preset.CUSTOM;
    }

    private static void moveCenterForward(double amount) {
        if (amount <= 0) {
            return;
        }
        double yawRad = Math.toRadians(yaw);
        double pitchRad = Math.toRadians(pitch);
        double fx = -Math.sin(yawRad) * Math.cos(pitchRad);
        double fy = -Math.sin(pitchRad);
        double fz = Math.cos(yawRad) * Math.cos(pitchRad);
        center = center.add(fx * amount, fy * amount, fz * amount);
    }

    /** Immutable snapshot of OrbitCamera state so temporary capture poses restore seamlessly. */
    public static final class Snapshot {
        final boolean active;
        final boolean dragging;
        final boolean customZoom;
        final Vec3 center;
        final float yaw;
        final float pitch;
        final double distance;
        final Preset preset;
        final int isoCornerIndex;
        final int cardinalIndex;
        final TargetKind targetKind;
        final AABB activeTargetBox;
        final String lastSyncedSignature;
        final boolean explicitFocusActive;
        final String explicitBaseSignature;
        final double lastVpWFrac;
        final double lastVpHFrac;
        final double lastAspect;
        final double lastFovDeg;

        private Snapshot(
                boolean active, boolean dragging, boolean customZoom,
                Vec3 center, float yaw, float pitch, double distance,
                Preset preset, int isoCornerIndex, int cardinalIndex,
                TargetKind targetKind, AABB activeTargetBox, String lastSyncedSignature,
                boolean explicitFocusActive, String explicitBaseSignature,
                double lastVpWFrac, double lastVpHFrac, double lastAspect, double lastFovDeg
        ) {
            this.active = active;
            this.dragging = dragging;
            this.customZoom = customZoom;
            this.center = center;
            this.yaw = yaw;
            this.pitch = pitch;
            this.distance = distance;
            this.preset = preset;
            this.isoCornerIndex = isoCornerIndex;
            this.cardinalIndex = cardinalIndex;
            this.targetKind = targetKind;
            this.activeTargetBox = activeTargetBox;
            this.lastSyncedSignature = lastSyncedSignature;
            this.explicitFocusActive = explicitFocusActive;
            this.explicitBaseSignature = explicitBaseSignature;
            this.lastVpWFrac = lastVpWFrac;
            this.lastVpHFrac = lastVpHFrac;
            this.lastAspect = lastAspect;
            this.lastFovDeg = lastFovDeg;
        }
    }

    public static Snapshot captureSnapshot() {
        return new Snapshot(
                active, dragging, customZoom,
                center, yaw, pitch, distance,
                preset, isoCornerIndex, cardinalIndex,
                targetKind, activeTargetBox, lastSyncedSignature,
                explicitFocusActive, explicitBaseSignature,
                lastVpWFrac, lastVpHFrac, lastAspect, lastFovDeg
        );
    }

    public static void restoreSnapshot(Snapshot snap) {
        if (snap == null) {
            stop();
            return;
        }
        active = snap.active;
        dragging = snap.dragging;
        customZoom = snap.customZoom;
        center = snap.center == null ? Vec3.ZERO : snap.center;
        yaw = snap.yaw;
        pitch = snap.pitch;
        distance = snap.distance;
        preset = snap.preset == null ? Preset.ISO : snap.preset;
        isoCornerIndex = snap.isoCornerIndex;
        cardinalIndex = snap.cardinalIndex;
        targetKind = snap.targetKind == null ? TargetKind.NONE : snap.targetKind;
        activeTargetBox = snap.activeTargetBox;
        lastSyncedSignature = snap.lastSyncedSignature == null ? "" : snap.lastSyncedSignature;
        explicitFocusActive = snap.explicitFocusActive;
        explicitBaseSignature = snap.explicitBaseSignature == null ? "" : snap.explicitBaseSignature;
        lastVpWFrac = snap.lastVpWFrac;
        lastVpHFrac = snap.lastVpHFrac;
        lastAspect = snap.lastAspect;
        lastFovDeg = snap.lastFovDeg;
    }

    /** Resolves the best world bounding box to photograph (explicit override > project/selection > nearby player). */
    public static AABB resolveCaptureBox(AABB overrideBox) {
        if (overrideBox != null) {
            return overrideBox;
        }
        TargetResolution res = resolveTarget(false);
        return res != null ? res.box() : null;
    }

    /** Aims OrbitCamera at {@code box} full-screen centered for an automated architectural build capture. */
    public static void applyCapturePose(AABB box, float targetYaw, float targetPitch, Vec3 cameraPosition,
                                        double zoomMultiplier, double fov, double aspect) {
        if (box == null) {
            return;
        }
        lastVpWFrac = 1.0;
        lastVpHFrac = 1.0;
        if (aspect > 0.2) {
            lastAspect = aspect;
        }
        lastFovDeg = fov;
        yaw = Mth.wrapDegrees(targetYaw);
        pitch = Mth.clamp(targetPitch, -90f, 90f);
        preset = Preset.CUSTOM;
        if (cameraPosition == null) {
            center = box.getCenter();
            // Fit the subject in the unobstructed framebuffer before applying the requested zoom.
            double raw = computeRawFitDistance(box, yaw, pitch) * 0.86 / zoomMultiplier;
            distance = Mth.clamp(raw, 0.5, HARD_MAX_DISTANCE);
        } else {
            center = cameraPosition;
            distance = 0;
            double halfAngle = Math.atan(Math.tan(Math.toRadians(fov / 2.0)) / zoomMultiplier);
            lastFovDeg = Mth.clamp(Math.toDegrees(halfAngle) * 2.0, 5.0, 130.0);
        }
        activeTargetBox = box;
        customZoom = true;
        active = true;
        dragging = false;
    }

    /** Back to the player's own view. */
    public static void stop() {
        active = false;
        dragging = false;
        customZoom = false;
        targetKind = TargetKind.NONE;
        activeTargetBox = null;
        nearbyFallbackBox = null;
        lastSyncedSignature = "";
        explicitFocusActive = false;
        explicitBaseSignature = "";
    }

    public static void updateViewportMetrics(double vpWFrac, double vpHFrac, double aspect, double fovDeg) {
        boolean resized = Math.abs(vpWFrac - lastVpWFrac) > 0.015 || Math.abs(vpHFrac - lastVpHFrac) > 0.015;
        if (vpWFrac > 0.05 && vpWFrac <= 1.0) lastVpWFrac = vpWFrac;
        if (vpHFrac > 0.05 && vpHFrac <= 1.0) lastVpHFrac = vpHFrac;
        if (aspect > 0.2) lastAspect = aspect;
        if (fovDeg >= 20.0 && fovDeg <= 130.0) lastFovDeg = fovDeg;
        if (resized && active && !customZoom && activeTargetBox != null) {
            distance = fitDistance(activeTargetBox, yaw, pitch);
        }
    }

    public static void resetAutoFit() {
        customZoom = false;
        if (active && activeTargetBox != null) {
            distance = fitDistance(activeTargetBox, yaw, pitch);
        }
    }

    public static boolean hasExplicitRegionTarget() {
        TargetResolution res = resolveExplicitTarget();
        return res != null;
    }

    public static boolean hasRegionTarget() {
        return resolveTarget(false) != null;
    }

    /** Refreshes the camera if the active region target changed (project switched, selection set, etc.). */
    public static boolean syncPreviewRegion(boolean userPreferPlayerView) {
        if (userPreferPlayerView) {
            return false;
        }
        TargetResolution res = resolveTarget(true);
        if (res == null) {
            return false;
        }
        if (explicitFocusActive && active) {
            if (Objects.equals(res.signature(), explicitBaseSignature)) {
                return true;
            }
            explicitFocusActive = false;
            explicitBaseSignature = "";
        }
        if (!active || !Objects.equals(res.signature(), lastSyncedSignature)) {
            Preset targetPreset = active && (preset == Preset.TOP || preset == Preset.FRONT) ? preset : Preset.ISO;
            applyFocus(res.box(), res.kind(), res.signature(), targetPreset,
                    targetPreset == Preset.ISO ? ISO_CORNER_YAWS[isoCornerIndex] : yaw,
                    targetPreset == Preset.TOP ? TOP_PITCH : (targetPreset == Preset.FRONT ? FRONT_PITCH : ISO_PITCH));
        }
        return active;
    }

    public static boolean focusDefaultRegion() {
        nearbyFallbackBox = null;
        explicitFocusActive = false;
        explicitBaseSignature = "";
        TargetResolution res = resolveTarget(true);
        if (res == null) {
            return false;
        }
        isoCornerIndex = 0;
        applyFocus(res.box(), res.kind(), res.signature(), Preset.ISO, ISO_CORNER_YAWS[0], ISO_PITCH);
        return true;
    }

    public static void focusRegion(AABB box) {
        if (box == null) {
            return;
        }
        TargetResolution explicit = resolveExplicitTarget();
        TargetResolution auto = resolveTarget(true);
        TargetKind kind = explicit != null ? explicit.kind() : TargetKind.PROJECT;
        explicitFocusActive = true;
        explicitBaseSignature = auto != null ? auto.signature() : "";
        applyFocus(box, kind, "EXPLICIT:" + signatureForBox(box), Preset.ISO, ISO_CORNER_YAWS[isoCornerIndex], ISO_PITCH);
    }

    /** Cycles through canonical 3/4 isometric corners, top-down plan, or cardinal elevation. */
    public static void applyPreset(Preset requested) {
        if (requested == null || requested == Preset.CUSTOM) {
            return;
        }
        TargetResolution res = resolveTarget(true);
        AABB box = activeTargetBox != null ? activeTargetBox : (res != null ? res.box() : null);
        TargetKind kind = explicitFocusActive ? targetKind : (res != null ? res.kind() : targetKind);
        String sig = explicitFocusActive ? lastSyncedSignature : (res != null ? res.signature() : lastSyncedSignature);
        if (box == null) {
            return;
        }
        switch (requested) {
            case ISO:
                if (active && preset == Preset.ISO) {
                    isoCornerIndex = (isoCornerIndex + 1) % ISO_CORNER_YAWS.length;
                }
                applyFocus(box, kind, sig, Preset.ISO, ISO_CORNER_YAWS[isoCornerIndex], ISO_PITCH);
                break;
            case TOP:
                if (active && preset == Preset.TOP) {
                    cardinalIndex = (cardinalIndex + 1) % CARDINAL_YAWS.length;
                }
                applyFocus(box, kind, sig, Preset.TOP, CARDINAL_YAWS[cardinalIndex], TOP_PITCH);
                break;
            case FRONT:
                if (active && preset == Preset.FRONT) {
                    cardinalIndex = (cardinalIndex + 1) % CARDINAL_YAWS.length;
                }
                applyFocus(box, kind, sig, Preset.FRONT, CARDINAL_YAWS[cardinalIndex], FRONT_PITCH);
                break;
            default:
                break;
        }
    }

    private static void start() {
        if (!focusDefaultRegion()) {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.player == null) {
                return;
            }
            BlockPos p = P2SGameCompat.blockPosition(mc.player);
            AABB box = new AABB(p.getX() - 5, p.getY() - 1, p.getZ() - 5, p.getX() + 6, p.getY() + 6, p.getZ() + 6);
            applyFocus(box, TargetKind.NEARBY, "NEARBY", Preset.ISO, ISO_CORNER_YAWS[0], ISO_PITCH);
        }
    }

    private static void applyFocus(
            AABB box,
            TargetKind kind,
            String signature,
            Preset nextPreset,
            float targetYaw,
            float targetPitch
    ) {
        center = box.getCenter();
        yaw = Mth.wrapDegrees(targetYaw);
        pitch = Mth.clamp(targetPitch, -15f, 89f);
        preset = nextPreset;
        distance = fitDistance(box, yaw, pitch);
        targetKind = kind;
        activeTargetBox = box;
        lastSyncedSignature = signature == null ? "" : signature;
        customZoom = false;
        active = true;
        dragging = false;
    }

    private static double fitDistance(AABB box, float yawDeg, float pitchDeg) {
        return Mth.clamp(computeRawFitDistance(box, yawDeg, pitchDeg), MIN_DISTANCE, HARD_MAX_DISTANCE);
    }

    private static double computeRawFitDistance(AABB box, float yawDeg, float pitchDeg) {
        double dx = Math.max(1.0, box.maxX - box.minX);
        double dy = Math.max(1.0, box.maxY - box.minY);
        double dz = Math.max(1.0, box.maxZ - box.minZ);
        double radYaw = Math.toRadians(yawDeg);
        double radPitch = Math.toRadians(pitchDeg);
        // Project AABB extents onto camera right and up axes so the whole region fits inside the preview card.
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
        double distH = (horizSpan * 0.5 * 1.38) / Math.max(0.06, halfHorizTan);
        double distV = (vertSpan * 0.5 * 1.38) / Math.max(0.06, effectiveVertTan);
        return Math.max(distH, distV);
    }

    /** Project bounds (merged with pending), pending bounds alone, full selection, or single anchor. */
    private static TargetResolution resolveExplicitTarget() {
        AABB project = projectBounds();
        AABB pending = ClientPreviewStore.bounds();
        if (project != null) {
            AABB box = pending != null ? project.minmax(pending) : project;
            return new TargetResolution(box, TargetKind.PROJECT, "PROJECT:" + signatureForBox(box));
        }
        if (pending != null) {
            return new TargetResolution(pending, TargetKind.PENDING, "PENDING:" + signatureForBox(pending));
        }
        BlockPos a = ClientSelectionManager.getPos1();
        BlockPos b = ClientSelectionManager.getPos2();
        if (a != null && b != null) {
            AABB box = new AABB(
                    Math.min(a.getX(), b.getX()),
                    Math.min(a.getY(), b.getY()),
                    Math.min(a.getZ(), b.getZ()),
                    Math.max(a.getX(), b.getX()) + 1.0,
                    Math.max(a.getY(), b.getY()) + 1.0,
                    Math.max(a.getZ(), b.getZ()) + 1.0
            );
            return new TargetResolution(box, TargetKind.SELECTION, "SELECTION:" + signatureForBox(box));
        }
        if (a != null || b != null) {
            BlockPos anchor = a != null ? a : b;
            AABB box = new AABB(
                    anchor.getX() - 4, anchor.getY() - 1, anchor.getZ() - 4,
                    anchor.getX() + 5, anchor.getY() + 6, anchor.getZ() + 5
            );
            return new TargetResolution(box, TargetKind.ANCHOR, "ANCHOR:" + anchor.getX() + "," + anchor.getY() + "," + anchor.getZ());
        }
        return null;
    }

    private static TargetResolution resolveTarget(boolean createFallback) {
        TargetResolution explicit = resolveExplicitTarget();
        if (explicit != null) {
            nearbyFallbackBox = null;
            return explicit;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level == null) {
            return null;
        }
        if (nearbyFallbackBox == null) {
            if (!createFallback) {
                return new TargetResolution(computeNearbyFallbackBox(mc), TargetKind.NEARBY, "NEARBY");
            }
            nearbyFallbackBox = computeNearbyFallbackBox(mc);
        }
        return new TargetResolution(nearbyFallbackBox, TargetKind.NEARBY, "NEARBY");
    }

    private static AABB computeNearbyFallbackBox(Minecraft mc) {
        BlockPos anchor = P2SGameCompat.blockPosition(mc.player);
        BlockPos hitPos = P2SClientLifecycleCompat.crosshairBlockPos(mc);
        if (hitPos != null) {
            Vec3 playerPos = P2SGameCompat.entityPosition(mc.player);
            double dx = hitPos.getX() + 0.5 - playerPos.x;
            double dy = hitPos.getY() + 0.5 - playerPos.y;
            double dz = hitPos.getZ() + 0.5 - playerPos.z;
            if (dx * dx + dy * dy + dz * dz <= 28.0 * 28.0) {
                anchor = hitPos;
            }
        }
        return new AABB(
                anchor.getX() - 5, anchor.getY() - 1, anchor.getZ() - 5,
                anchor.getX() + 6, anchor.getY() + 6, anchor.getZ() + 6
        );
    }

    private static String signatureForBox(AABB box) {
        return Math.round(box.minX * 2) + "," + Math.round(box.minY * 2) + "," + Math.round(box.minZ * 2)
                + ":" + Math.round(box.maxX * 2) + "," + Math.round(box.maxY * 2) + "," + Math.round(box.maxZ * 2);
    }

    /** Project/pending/explicit selection bounds, or null if falling back to nearby preview. */
    public static AABB target() {
        TargetResolution res = resolveExplicitTarget();
        return res != null ? res.box() : null;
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

    public static double renderFov() {
        return BuildViewCaptureManager.isCapturing() ? lastFovDeg : PREVIEW_FOV_DEG;
    }

    public static float yaw() {
        return yaw;
    }

    public static float pitch() {
        return pitch;
    }

    /** Camera base position: pulled back from region center along inverse view ray. */
    public static Vec3 position() {
        Vec3 forward = Vec3.directionFromRotation(pitch, yaw);
        return center.subtract(forward.scale(distance));
    }

    private static final class TargetResolution {
        private final AABB box;
        private final TargetKind kind;
        private final String signature;

        private TargetResolution(AABB box, TargetKind kind, String signature) {
            this.box = box;
            this.kind = kind;
            this.signature = signature;
        }

        public AABB box() {
            return box;
        }

        public TargetKind kind() {
            return kind;
        }

        public String signature() {
            return signature;
        }
    }
}
