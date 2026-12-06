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
 * Compact top-right Studio status capsule shown during live gameplay while Studio is closed. It stays only while
 * something needs the player (agent running, choice waiting, changes pending, selection wand held); otherwise it
 * appears briefly when the status changes (e.g. a run finished) and fades out.
 */
public final class HudOverlay {
    /** How long a status change stays visible when nothing needs the player. */
    private static final long LINGER_MS = 6000L;
    private static final long FADE_MS = 1000L;
    private static String lastStatus = "";
    private static long statusChangedAtMs;

    private HudOverlay() {
    }

    public static void register() {
        P2SHudCompat.register(gfx -> {
            Minecraft client = Minecraft.getInstance();
            if (client.player == null) {
                return;
            }
            boolean workbenchOpen = P2SClientLifecycleCompat.currentScreen(client) instanceof P2SWorkbenchScreen;
            if (workbenchOpen || BuildViewCaptureManager.isCapturing()) {
                return;
            }
            boolean hasProject = ClientSessionState.hasProject();
            boolean running = ClientAgentManager.isAgentRunning();
            int pendingCount = ClientSessionState.getPendingWorkspacePaths().size();
            boolean holdingWand = ClientSelectionManager.isSelectionToolHeld(client.player);
            if (!hasProject && !ClientSessionState.isActive() && !running && pendingCount == 0 && !holdingWand) {
                lastStatus = "";
                return;
            }
            boolean choice = ClientSessionState.hasPendingChoice();
            String status = running + "|" + choice + "|" + pendingCount + "|" + hasProject + "|" + ClientSessionState.getProjectName();
            long now = System.currentTimeMillis();
            if (!status.equals(lastStatus)) {
                lastStatus = status;
                statusChangedAtMs = now;
            }
            int alpha = 255;
            if (!running && !choice && pendingCount == 0 && !holdingWand) {
                long age = now - statusChangedAtMs;
                if (age >= LINGER_MS) {
                    return;
                }
                if (age > LINGER_MS - FADE_MS) {
                    alpha = (int) (255 * (LINGER_MS - age) / FADE_MS);
                }
            }
            if (alpha < 8) {
                return;
            }
            renderCapsule(gfx, client, hasProject, running, pendingCount, holdingWand, alpha);
        });
    }

    private static void renderCapsule(
            P2SGfx gfx,
            Minecraft client,
            boolean hasProject,
            boolean running,
            int pendingCount,
            boolean holdingWand,
            int alpha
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

        int bg = WbUi.withAlpha(WbUi.c("panel"), 226 * alpha / 255);
        int line = fade(WbUi.c("line"), alpha);
        WbUi.box(gfx, x, y, boxW, boxH, bg, line);
        WbUi.rect(gfx, x, y + 1, 2, boxH - 2, fade(WbUi.c(accentField), alpha));

        // Row 1
        WbIcons.draw(gfx, running ? WbIcons.Icon.CLOCK : (pendingCount > 0 ? WbIcons.Icon.REVIEW : WbIcons.Icon.PROJECTS),
                x + 7, y + 5, fade(WbUi.c(accentField), alpha));
        gfx.drawString(font, statusLabel, x + 20, y + 6, fade(WbUi.c("text"), alpha), false);
        if (!pendingBadge.isEmpty()) {
            int pw = font.width(pendingBadge) + 8;
            WbUi.box(gfx, x + boxW - pw - 6, y + 4, pw, 12, fade(WbUi.c("inset"), alpha), fade(WbUi.c("warning"), alpha));
            gfx.drawString(font, pendingBadge, x + boxW - pw - 2, y + 6, fade(WbUi.c("warning"), alpha), false);
        }

        // Row 2
        int keyW = font.width(hotkeyHint);
        gfx.drawString(font, WbUi.clip(font, subLeft, Math.max(20, boxW - keyW - 18)), x + 8, y + 20, fade(WbUi.c("muted"), alpha), false);
        gfx.drawString(font, hotkeyHint, x + boxW - keyW - 6, y + 20, fade(WbUi.c("accent"), alpha), false);
    }

    /** Scales a color's alpha; text with alpha below ~4 is drawn opaque by vanilla, so callers skip tiny alphas. */
    private static int fade(int argb, int alpha) {
        if (alpha >= 255) {
            return argb;
        }
        int a = (argb >>> 24) * alpha / 255;
        return (Math.max(5, a) << 24) | (argb & 0xFFFFFF);
    }
}
