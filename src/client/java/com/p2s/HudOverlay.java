package com.p2s;

import com.p2s.compat.P2SClientLifecycleCompat;
import com.p2s.compat.P2SGfx;
import com.p2s.compat.P2SHudCompat;
import com.p2s.compat.P2STextLine;
import com.p2s.preview.BuildViewCaptureManager;
import com.p2s.workbench.WbIcons;
import com.p2s.workbench.WbUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.core.BlockPos;

/**
 * Compact top-right floating Studio status capsule shown during live gameplay whenever Studio
 * is closed and a P2S project, active run, pending review, or selection tool is in use.
 */
public final class HudOverlay {
    private HudOverlay() {
    }

    public static void register() {
        P2SHudCompat.register(gfx -> {
            Minecraft client = Minecraft.getInstance();
            if (client.player == null) {
                return;
            }
            boolean workbenchOpen = P2SClientLifecycleCompat.currentScreen(client) instanceof P2SWorkbenchScreen;
            if (!workbenchOpen) {
                BuildViewCaptureManager.onHudRender();
            }
            if (workbenchOpen || BuildViewCaptureManager.isCapturing()) {
                return;
            }
            boolean hasProject = ClientSessionState.hasProject();
            boolean running = ClientAgentManager.isAgentRunning();
            int pendingCount = ClientSessionState.getPendingWorkspacePaths().size();
            boolean holdingWand = ClientSelectionManager.isSelectionToolHeld(client.player);
            if (!hasProject && !ClientSessionState.isActive() && !running && pendingCount == 0 && !holdingWand) {
                return;
            }
            renderCapsule(gfx, client, hasProject, running, pendingCount, holdingWand);
        });
    }

    private static void renderCapsule(
            P2SGfx gfx,
            Minecraft client,
            boolean hasProject,
            boolean running,
            int pendingCount,
            boolean holdingWand
    ) {
        Font font = client.font;
        int screenW = P2SGfx.guiScaledWidth(client);

        String statusLabel;
        String accentField;
        if (running) {
            statusLabel = P2SI18n.tr("screen.p2s.wb.hud.running").getString();
            accentField = "tool-running";
        } else if (ClientSessionState.hasPendingChoice()) {
            statusLabel = P2SI18n.tr("screen.p2s.wb.hud.choice").getString();
            accentField = "info";
        } else if (pendingCount > 0) {
            statusLabel = P2SI18n.tr("screen.p2s.wb.hud.pending_status").getString();
            accentField = "warning";
        } else if (hasProject) {
            statusLabel = P2SI18n.tr("screen.p2s.wb.hud.ready").getString();
            accentField = "accent";
        } else {
            statusLabel = P2SI18n.tr("screen.p2s.wb.hud.selection").getString();
            accentField = "accent";
        }

        String pendingBadge = pendingCount > 0
                ? P2SI18n.tr("screen.p2s.wb.hud.pending_badge", pendingCount).getString()
                : "";

        String subLeft;
        if (holdingWand) {
            BlockPos p1 = ClientSelectionManager.getPos1();
            BlockPos p2 = ClientSelectionManager.getPos2();
            if (p1 != null && p2 != null) {
                int sx = Math.abs(p1.getX() - p2.getX()) + 1;
                int sy = Math.abs(p1.getY() - p2.getY()) + 1;
                int sz = Math.abs(p1.getZ() - p2.getZ()) + 1;
                subLeft = sx + "\u00D7" + sy + "\u00D7" + sz;
            } else {
                subLeft = P2SI18n.tr("screen.p2s.wb.hud.select_hint").getString();
            }
        } else if (hasProject && !P2SBackport.isBlank(ClientSessionState.getProjectName())) {
            subLeft = ClientSessionState.getProjectName();
        } else {
            subLeft = "P2S Studio";
        }
        String hotkeyHint = P2SI18n.tr("screen.p2s.wb.hud.open_key").getString();

        int row1W = 16 + font.width(statusLabel) + (pendingBadge.isEmpty() ? 0 : 14 + font.width(pendingBadge));
        int row2W = 14 + font.width(subLeft) + 12 + font.width(hotkeyHint);
        int boxW = Math.max(156, Math.min(240, Math.max(row1W, row2W) + 8));
        int boxH = 34;
        int x = Math.max(8, screenW - boxW - 10);
        int y = 10;

        int bg = WbUi.withAlpha(WbUi.c("panel"), 226);
        int line = WbUi.c("line");
        WbUi.box(gfx, x, y, boxW, boxH, bg, line);
        WbUi.rect(gfx, x, y + 1, 2, boxH - 2, WbUi.c(accentField));

        // Row 1
        WbIcons.draw(gfx, running ? WbIcons.Icon.CLOCK : (pendingCount > 0 ? WbIcons.Icon.REVIEW : WbIcons.Icon.PROJECTS),
                x + 7, y + 5, WbUi.c(accentField));
        gfx.drawString(font, statusLabel, x + 20, y + 6, WbUi.c("text"), false);
        if (!pendingBadge.isEmpty()) {
            int pw = font.width(pendingBadge) + 8;
            WbUi.box(gfx, x + boxW - pw - 6, y + 4, pw, 12, WbUi.c("inset"), WbUi.c("warning"));
            gfx.drawString(font, pendingBadge, x + boxW - pw - 2, y + 6, WbUi.c("warning"), false);
        }

        // Row 2
        int keyW = font.width(hotkeyHint);
        gfx.drawString(font, WbUi.clip(font, subLeft, Math.max(20, boxW - keyW - 18)), x + 8, y + 20, WbUi.c("muted"), false);
        gfx.drawString(font, hotkeyHint, x + boxW - keyW - 6, y + 20, WbUi.c("accent"), false);
    }
}
