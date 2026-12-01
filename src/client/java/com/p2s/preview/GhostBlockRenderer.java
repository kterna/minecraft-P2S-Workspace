package com.p2s.preview;

import com.p2s.ClientSessionState;
import com.p2s.compat.P2SWorldRenderCompat;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Draws translucent ghost blocks and removal outlines for pending workspace patches. Registered once
 * at client init and reads only {@link ClientPreviewStore}.
 */
public final class GhostBlockRenderer {
    static final int FRAME_BUDGET = 12_000;
    static final double BASE_MAX_DISTANCE = 256;
    static final float FOCUS_ALPHA = 0.55f;
    static final float OTHER_ALPHA = 0.2f;

    private GhostBlockRenderer() {
    }

    public static void register() {
        P2SWorldRenderCompat.registerAfterTranslucent(GhostBlockRenderer::render);
    }

    private static void render(P2SWorldRenderCompat.RenderContext context) {
        java.util.List<ClientPreviewStore.FilePreview> files = ClientPreviewStore.files();
        if (files.isEmpty() || ClientPreviewStore.hidden()) {
            return;
        }
        Vec3 cam = context.cameraPos();
        String selected = ClientSessionState.getSelectedWorkspacePath();
        boolean anyFocus = files.stream().anyMatch(file -> file.path().equals(selected));
        double maxDist = OrbitCamera.active()
                ? Math.max(BASE_MAX_DISTANCE, OrbitCamera.distance() + 256.0)
                : BASE_MAX_DISTANCE;
        double maxSq = maxDist * maxDist;
        int budget = FRAME_BUDGET;

        // Pass 1: translucent ghost blocks (focused file first so it keeps budget when frame budget runs out).
        int[] add = PreviewColors.add();
        int[] remove = PreviewColors.remove();
        int[] fileOutline = PreviewColors.file();
        for (int pass = 0; pass < 2; pass++) {
            for (ClientPreviewStore.FilePreview file : files) {
                boolean focus = !anyFocus || file.path().equals(selected);
                if (focus != (pass == 0)) {
                    continue;
                }
                float alpha = focus ? FOCUS_ALPHA : OTHER_ALPHA;
                for (ClientPreviewStore.Ghost ghost : file.ghosts()) {
                    double dx = ghost.pos().getX() + 0.5 - cam.x;
                    double dy = ghost.pos().getY() + 0.5 - cam.y;
                    double dz = ghost.pos().getZ() + 0.5 - cam.z;
                    if (dx * dx + dy * dy + dz * dz > maxSq) {
                        continue;
                    }
                    if (ghost.removal() || ghost.state().getRenderShape() != RenderShape.MODEL) {
                        continue;
                    }
                    if (budget-- <= 0) {
                        continue;
                    }
                    context.renderGhostBlock(ghost.state(), ghost.pos(), alpha);
                }
            }
        }
        // Pass 2: batched line boxes (removals, non-model outlines, and focused file bounds) to avoid thrashing buffers.
        for (int pass = 0; pass < 2; pass++) {
            for (ClientPreviewStore.FilePreview file : files) {
                boolean focus = !anyFocus || file.path().equals(selected);
                if (focus != (pass == 0)) {
                    continue;
                }
                for (ClientPreviewStore.Ghost ghost : file.ghosts()) {
                    double dx = ghost.pos().getX() + 0.5 - cam.x;
                    double dy = ghost.pos().getY() + 0.5 - cam.y;
                    double dz = ghost.pos().getZ() + 0.5 - cam.z;
                    if (dx * dx + dy * dy + dz * dz > maxSq) {
                        continue;
                    }
                    if (ghost.removal() || ghost.state().getRenderShape() != RenderShape.MODEL) {
                        int[] color = ghost.removal() ? remove : add;
                        // An outline inside an opaque block is hidden by that very block's depth.
                        context.drawLineBox(new AABB(ghost.pos()).inflate(0.006),
                                color[0] / 255f, color[1] / 255f, color[2] / 255f, focus ? 0.95f : 0.55f);
                    }
                }
                if (focus && anyFocus && file.bounds() != null) {
                    context.drawLineBox(file.bounds().inflate(0.03),
                            fileOutline[0] / 255f, fileOutline[1] / 255f, fileOutline[2] / 255f, 1f);
                }
            }
        }
    }
}
