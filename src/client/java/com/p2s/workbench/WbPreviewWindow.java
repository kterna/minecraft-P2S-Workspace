package com.p2s.workbench;

import com.p2s.ClientServerBridge;
import com.p2s.ClientSessionState;
import com.p2s.P2SBackport;
import com.p2s.P2SI18n;
import com.p2s.compat.P2SGameCompat;
import com.p2s.compat.P2SGfx;
import com.p2s.compat.P2SInputCompat;
import com.p2s.preview.ClientPreviewStore;
import com.p2s.preview.OrbitCamera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;

import java.util.List;

/**
 * Right-side framed architectural preview window.
 * Keeps ONLY the inner viewport rectangle (vx1, vy1, vx2, vy2) transparent so the live Minecraft
 * 3D world renders inside a bounded Studio card while masking the rest of the screen.
 */
public final class WbPreviewWindow {
    private boolean collapsed;
    private boolean dragging;
    private boolean userPreferPlayerView;

    // Outer card bounds
    private int cardX;
    private int cardY;
    private int cardW;
    private int cardH;

    // Inner transparent world viewport bounds
    private int vx1;
    private int vy1;
    private int vx2;
    private int vy2;

    public boolean isCollapsed() {
        return collapsed;
    }

    public void setCollapsed(boolean collapsed) {
        this.collapsed = collapsed;
        if (collapsed) {
            dragging = false;
            OrbitCamera.endDrag();
        }
    }

    public boolean isUserPreferPlayerView() {
        return userPreferPlayerView;
    }

    public void setUserPreferPlayerView(boolean preferPlayerView) {
        this.userPreferPlayerView = preferPlayerView;
    }

    public void toggleCollapsed() {
        setCollapsed(!collapsed);
    }

    public int cardX() {
        return cardX;
    }

    public int vx1() {
        return vx1;
    }

    public int vy1() {
        return vy1;
    }

    public int vx2() {
        return vx2;
    }

    public int vy2() {
        return vy2;
    }

    public boolean hasViewport() {
        return !collapsed && vx2 - vx1 >= 40 && vy2 - vy1 >= 40;
    }

    public boolean isInViewport(double mx, double my) {
        return hasViewport() && mx >= vx1 && mx < vx2 && my >= vy1 && my < vy2;
    }

    public void computeBounds(int colX, int bodyY, int colW, int bodyH) {
        int pad = 8;
        cardX = colX + pad;
        cardY = bodyY + pad;
        cardW = Math.max(0, colW - pad * 2);
        cardH = Math.max(0, bodyH - pad * 2);

        if (collapsed || cardW < 80 || cardH < 100) {
            vx1 = vy1 = vx2 = vy2 = 0;
            return;
        }
        int headerH = 24;
        int footerH = Math.min(72, Math.max(48, cardH / 4));
        vx1 = cardX + 6;
        vy1 = cardY + headerH + 4;
        vx2 = cardX + cardW - 6;
        vy2 = Math.max(vy1 + 32, cardY + cardH - footerH - 4);
    }

    /** Paints the Studio backdrop around (or over) the world so only the framed viewport stays transparent. */
    public void renderBackdropMask(P2SGfx gfx, int screenW, int screenH, boolean showPreview) {
        int backdrop = WbUi.c("backdrop");
        if (!showPreview || !hasViewport()) {
            gfx.fill(0, 0, screenW, screenH, backdrop);
            return;
        }
        // 4 non-overlapping rectangles around (vx1, vy1, vx2, vy2)
        gfx.fill(0, 0, screenW, vy1, backdrop);
        gfx.fill(0, vy2, screenW, screenH, backdrop);
        gfx.fill(0, vy1, vx1, vy2, backdrop);
        gfx.fill(vx2, vy1, screenW, vy2, backdrop);
    }

    public void renderCard(
            P2SGfx gfx,
            WbUi.Regions regions,
            Font font,
            double mx,
            double my,
            boolean fullscreen,
            Runnable onFullscreenToggle,
            Runnable onCollapseToggle
    ) {
        if (collapsed || cardW < 80 || cardH < 100) {
            return;
        }

        // Card chrome surrounding the inner viewport (must not cover vx1..vx2 x vy1..vy2)
        int topStripH = vy1 - cardY;
        int botStripY = vy2;
        int botStripH = (cardY + cardH) - botStripY;
        int panelCol = WbUi.c("panel");
        int lineCol = WbUi.c("line");

        WbUi.rect(gfx, cardX, cardY, cardW, topStripH, panelCol);
        WbUi.rect(gfx, cardX, botStripY, cardW, botStripH, panelCol);
        WbUi.rect(gfx, cardX, vy1, vx1 - cardX, vy2 - vy1, panelCol);
        WbUi.rect(gfx, vx2, vy1, (cardX + cardW) - vx2, vy2 - vy1, panelCol);
        WbUi.border(gfx, cardX, cardY, cardW, cardH, lineCol);

        // Card Header (24px)
        int hy = cardY + 1;
        WbUi.rect(gfx, cardX + 1, hy, cardW - 2, 23, WbUi.c("inset"));
        gfx.fill(cardX + 1, cardY + 24, cardX + cardW - 1, cardY + 25, lineCol);

        int hx = cardX + 7;
        WbIcons.draw(gfx, WbIcons.Icon.PREVIEW, hx, hy + 7, WbUi.c("accent"));
        hx += 13;
        String title = P2SI18n.tr(cardW < 235 ? "screen.p2s.wb.preview.expand" : "screen.p2s.wb.preview.title").getString();
        String sizeTag = buildBoundsTag();

        int rightBtnW = 32;
        int fsBtnW = 34;
        int resetBtnW = 34;
        int buttonsW = rightBtnW + fsBtnW + resetBtnW + 14;
        int titleMaxW = Math.max(24, cardW - (hx - cardX) - buttonsW - 6);
        String headerTxt = sizeTag.isEmpty() ? title : (title + " · " + sizeTag);
        gfx.drawString(font, WbUi.clip(font, headerTxt, titleMaxW), hx, hy + 7, WbUi.c("text"), false);

        int bxRight = cardX + cardW - 5 - rightBtnW;
        WbUi.button(gfx, regions, font, mx, my, bxRight, hy + 4, rightBtnW, 16,
                P2SI18n.tr("screen.p2s.wb.preview.collapse").getString(),
                null, WbUi.ButtonStyle.GHOST, true, false,
                P2SI18n.tr("screen.p2s.wb.preview.collapse_tip"), onCollapseToggle);

        int bxFs = bxRight - fsBtnW - 3;
        WbUi.button(gfx, regions, font, mx, my, bxFs, hy + 4, fsBtnW, 16,
                P2SI18n.tr(fullscreen ? "screen.p2s.wb.preview.exit_fullscreen" : "screen.p2s.wb.preview.fullscreen").getString(),
                null, fullscreen ? WbUi.ButtonStyle.ACCENT_OUTLINE : WbUi.ButtonStyle.SECONDARY, true, fullscreen,
                P2SI18n.tr("screen.p2s.wb.preview.fullscreen_tip"), onFullscreenToggle);

        int bxReset = bxFs - resetBtnW - 3;
        boolean canReset = OrbitCamera.hasRegionTarget() || OrbitCamera.active();
        WbUi.button(gfx, regions, font, mx, my, bxReset, hy + 4, resetBtnW, 16,
                P2SI18n.tr("screen.p2s.wb.preview.reset_short").getString(),
                null, WbUi.ButtonStyle.SECONDARY, canReset, false,
                P2SI18n.tr("screen.p2s.wb.world.reset"), () -> {
                    userPreferPlayerView = false;
                    if (!OrbitCamera.focusDefaultRegion()) {
                        OrbitCamera.stop();
                    }
                });

        // Inner viewport crisp frame + corner accent ticks
        WbUi.border(gfx, vx1 - 1, vy1 - 1, (vx2 - vx1) + 2, (vy2 - vy1) + 2, lineCol);
        int acc = WbUi.c("accent");
        int corner = 7;
        // Top-left L
        gfx.fill(vx1 - 1, vy1 - 1, vx1 - 1 + corner, vy1, acc);
        gfx.fill(vx1 - 1, vy1 - 1, vx1, vy1 - 1 + corner, acc);
        // Top-right L
        gfx.fill(vx2 + 1 - corner, vy1 - 1, vx2 + 1, vy1, acc);
        gfx.fill(vx2, vy1 - 1, vx2 + 1, vy1 - 1 + corner, acc);
        // Bottom-left L
        gfx.fill(vx1 - 1, vy2, vx1 - 1 + corner, vy2 + 1, acc);
        gfx.fill(vx1 - 1, vy2 + 1 - corner, vx1, vy2 + 1, acc);
        // Bottom-right L
        gfx.fill(vx2 + 1 - corner, vy2, vx2 + 1, vy2 + 1, acc);
        gfx.fill(vx2, vy2 + 1 - corner, vx2 + 1, vy2 + 1, acc);

        // Minimal in-viewport overlay badges (kept tiny at edges so center model is unobstructed)
        renderViewportOverlays(gfx, regions, font, mx, my);

        // Bottom metadata & pending file filter strip inside card
        renderFooter(gfx, regions, font, mx, my, botStripY + 4);
    }

    private void renderViewportOverlays(P2SGfx gfx, WbUi.Regions regions, Font font, double mx, double my) {
        if (vx2 - vx1 < 90 || vy2 - vy1 < 60) {
            return;
        }
        int overlayBg = WbUi.withAlpha(WbUi.c("overlay"), 205);
        int overlayFg = WbUi.c("on-overlay");
        int borderCol = WbUi.c("line");

        // Top-left dynamic compass readout
        String compass = compassStrip();
        int cw = font.width(compass) + 8;
        WbUi.box(gfx, vx1 + 5, vy1 + 5, cw, 13, overlayBg, borderCol);
        gfx.drawString(font, compass, vx1 + 9, vy1 + 8, overlayFg, false);

        // Top-right proposal visibility toggle pill
        boolean hidden = ClientPreviewStore.hidden();
        String visLabel = P2SI18n.tr(hidden ? "screen.p2s.wb.world.applied_only" : "screen.p2s.wb.world.show").getString();
        int vw = Math.min(vx2 - vx1 - cw - 18, font.width(visLabel) + 12);
        if (vw >= 42) {
            int tx = vx2 - 5 - vw;
            int ty = vy1 + 5;
            boolean hov = WbUi.isHovered(mx, my, tx, ty, vw, 13);
            WbUi.box(gfx, tx, ty, vw, 13, hov ? WbUi.c("raised") : overlayBg, hov ? WbUi.c("accent") : borderCol);
            gfx.drawString(font, WbUi.clip(font, visLabel, vw - 8), tx + 4, ty + 3,
                    hidden ? WbUi.c("muted") : WbUi.c("accent"), false);
            regions.addClick(tx, ty, vw, 13, () -> ClientPreviewStore.setHidden(!ClientPreviewStore.hidden()));
        }

        // Bottom-left compact camera angle preset pills inside viewport (等轴 / 俯视 / 正视)
        OrbitCamera.Preset curPreset = OrbitCamera.active() ? OrbitCamera.preset() : null;
        OrbitCamera.Preset[] presets = {
                OrbitCamera.Preset.ISO,
                OrbitCamera.Preset.TOP,
                OrbitCamera.Preset.FRONT
        };
        String[] presetKeys = {
                "screen.p2s.wb.preview.preset.iso",
                "screen.p2s.wb.preview.preset.top",
                "screen.p2s.wb.preview.preset.front"
        };
        int px = vx1 + 5;
        int py = vy2 - 18;
        for (int i = 0; i < presets.length; i++) {
            OrbitCamera.Preset p = presets[i];
            String label = P2SI18n.tr(presetKeys[i]).getString();
            int pw = font.width(label) + 8;
            if (px + pw > vx2 - 5) {
                break;
            }
            boolean act = curPreset == p;
            boolean hov = WbUi.isHovered(mx, my, px, py, pw, 13);
            int pBg = act ? WbUi.c("selected") : (hov ? WbUi.c("raised") : overlayBg);
            int pBd = (act || hov) ? WbUi.c("accent") : borderCol;
            WbUi.box(gfx, px, py, pw, 13, pBg, pBd);
            gfx.drawString(font, label, px + 4, py + 3, act ? WbUi.c("accent") : overlayFg, false);
            regions.addClick(px, py, pw, 13, () -> {
                userPreferPlayerView = false;
                OrbitCamera.applyPreset(p);
            });
            px += pw + 3;
        }

        // Contextual region source tag (only when falling back to nearby ground or single anchor point)
        OrbitCamera.TargetKind kind = OrbitCamera.active() ? OrbitCamera.targetKind() : OrbitCamera.TargetKind.NONE;
        if (kind == OrbitCamera.TargetKind.NEARBY || kind == OrbitCamera.TargetKind.ANCHOR) {
            String tagKey = kind == OrbitCamera.TargetKind.ANCHOR
                    ? "screen.p2s.wb.preview.tag.anchor"
                    : "screen.p2s.wb.preview.tag.nearby";
            String tagTxt = WbUi.clip(font, P2SI18n.tr(tagKey).getString(), vx2 - vx1 - 14);
            int tw = font.width(tagTxt) + 8;
            int ty = vy1 + 21;
            WbUi.box(gfx, vx1 + 5, ty, tw, 13, overlayBg, borderCol);
            gfx.drawString(font, tagTxt, vx1 + 9, ty + 3, WbUi.c("muted"), false);
        }

        // Hover-only orbit hint pill placed cleanly above preset pills
        if (isInViewport(mx, my)) {
            String hint = P2SI18n.tr("screen.p2s.wb.world.hint").getString();
            String clippedHint = WbUi.clip(font, hint, vx2 - vx1 - 14);
            int hw = font.width(clippedHint) + 10;
            int hx = vx1 + (vx2 - vx1 - hw) / 2;
            int hy = vy2 - 34;
            WbUi.box(gfx, hx, hy, hw, 13, WbUi.withAlpha(WbUi.c("overlay"), 185), borderCol);
            gfx.drawString(font, clippedHint, hx + 5, hy + 3, WbUi.c("muted"), false);
        }
    }

    private void renderFooter(P2SGfx gfx, WbUi.Regions regions, Font font, double mx, double my, int y) {
        int fx = cardX + 7;
        int fw = cardW - 14;
        int bottomLimit = cardY + cardH - 5;

        // Legend line: +add / -remove swatches + camera mode tag
        int addCol = WbUi.c("preview-add");
        int remCol = WbUi.c("preview-remove");

        int addBlocks = 0;
        int remBlocks = 0;
        List<ClientPreviewStore.FilePreview> files = ClientPreviewStore.files();
        for (ClientPreviewStore.FilePreview fp : files) {
            if (fp.ghosts() == null) {
                continue;
            }
            for (ClientPreviewStore.Ghost g : fp.ghosts()) {
                if (g.removal()) {
                    remBlocks++;
                } else {
                    addBlocks++;
                }
            }
        }
        int cx = fx;
        WbUi.rect(gfx, cx, y + 2, 7, 7, addCol);
        String addStr = "+" + addBlocks;
        gfx.drawString(font, addStr, cx + 10, y + 1, WbUi.c("text"), false);
        cx += 14 + font.width(addStr);

        WbUi.rect(gfx, cx, y + 2, 7, 7, remCol);
        String remStr = "-" + remBlocks;
        gfx.drawString(font, remStr, cx + 10, y + 1, WbUi.c("text"), false);

        String modeStr = P2SI18n.tr(OrbitCamera.active() ? "screen.p2s.wb.preview.region" : "screen.p2s.wb.preview.player").getString();
        int modeW = Math.min(82, font.width(modeStr) + 10);
        int mxRight = fx + fw - modeW;
        if (cx + 16 + font.width(remStr) + modeW < fx + fw) {
            WbUi.button(gfx, regions, font, mx, my, mxRight, y - 1, modeW, 13,
                    modeStr, null, OrbitCamera.active() ? WbUi.ButtonStyle.ACCENT_OUTLINE : WbUi.ButtonStyle.GHOST,
                    true, OrbitCamera.active(), P2SI18n.tr("screen.p2s.wb.preview.mode_tip"), () -> {
                        if (OrbitCamera.active()) {
                            userPreferPlayerView = true;
                            OrbitCamera.stop();
                        } else {
                            userPreferPlayerView = false;
                            OrbitCamera.focusDefaultRegion();
                        }
                    });
        }

        int curY = y + 14;
        // Pending file chips for preview focus switching
        if (!files.isEmpty() && curY + 13 <= bottomLimit) {
            String activePath = ClientSessionState.getSelectedWorkspacePath();
            int px = fx;
            for (ClientPreviewStore.FilePreview fp : files) {
                String p = fp.path();
                String shortName = p.contains("/") ? p.substring(p.lastIndexOf('/') + 1) : p;
                String chip = WbUi.clip(font, shortName, Math.min(90, fw / 2));
                int chipW = font.width(chip) + 10;
                if (px + chipW > fx + fw) {
                    px = fx;
                    curY += 15;
                    if (curY + 13 > bottomLimit) {
                        break;
                    }
                }
                boolean sel = p.equals(activePath);
                boolean hov = WbUi.isHovered(mx, my, px, curY, chipW, 13);
                int bg = sel ? WbUi.c("selected") : (hov ? WbUi.c("raised") : WbUi.c("inset"));
                int bd = sel ? WbUi.c("accent") : WbUi.c("line");
                WbUi.box(gfx, px, curY, chipW, 13, bg, bd);
                gfx.drawString(font, chip, px + 5, curY + 3, sel ? WbUi.c("accent") : WbUi.c("text"), false);
                regions.addClick(px, curY, chipW, 13, () -> {
                    if (ClientSessionState.setSelectedWorkspacePath(p)) {
                        ClientServerBridge.sendSessionAction("session_select_workspace", p);
                    }
                    if (!userPreferPlayerView && fp.bounds() != null) {
                        OrbitCamera.focusRegion(fp.bounds());
                    }
                });
                px += chipW + 4;
            }
            curY += 16;
        }

        // Bottom summary line
        if (curY + font.lineHeight <= bottomLimit) {
            String summary = ClientSessionState.hasPendingPatch() && !P2SBackport.isBlank(ClientSessionState.getPendingSummary())
                    ? ClientSessionState.getPendingSummary()
                    : (!ClientSessionState.hasProject()
                        ? P2SI18n.tr("screen.p2s.wb.preview.no_project").getString()
                        : P2SI18n.tr("screen.p2s.wb.preview.total_blocks", ClientSessionState.getTotalBlocks()).getString());
            gfx.drawString(font, WbUi.clip(font, summary, fw), fx, curY, WbUi.c("muted"), false);
        }
    }

    public boolean mouseClicked(double mx, double my, int button) {
        if (!isInViewport(mx, my)) {
            return false;
        }
        if (button == P2SInputCompat.MOUSE_MIDDLE) {
            dragging = false;
            userPreferPlayerView = false;
            if (!OrbitCamera.focusDefaultRegion()) {
                OrbitCamera.stop();
            }
            return true;
        }
        if (button == P2SInputCompat.MOUSE_LEFT || button == P2SInputCompat.MOUSE_RIGHT) {
            dragging = true;
            userPreferPlayerView = false;
            OrbitCamera.beginDrag();
            return true;
        }
        return false;
    }

    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (!dragging) {
            return false;
        }
        if (button == P2SInputCompat.MOUSE_LEFT || button == P2SInputCompat.MOUSE_RIGHT) {
            OrbitCamera.drag(dx, dy);
            return true;
        }
        return false;
    }

    public boolean mouseReleased(double mx, double my, int button) {
        if (!dragging) {
            return false;
        }
        dragging = false;
        OrbitCamera.endDrag();
        return true;
    }

    public boolean mouseScrolled(double mx, double my, double deltaY) {
        if (!isInViewport(mx, my)) {
            return false;
        }
        OrbitCamera.zoom(deltaY);
        return true;
    }

    private String buildBoundsTag() {
        AABB previewBounds = ClientPreviewStore.bounds();
        if (previewBounds != null) {
            int sx = Math.max(1, (int) Math.round(previewBounds.maxX - previewBounds.minX));
            int sy = Math.max(1, (int) Math.round(previewBounds.maxY - previewBounds.minY));
            int sz = Math.max(1, (int) Math.round(previewBounds.maxZ - previewBounds.minZ));
            return sx + "×" + sy + "×" + sz;
        }
        if (ClientSessionState.hasProject() && ClientSessionState.hasSize()) {
            return ClientSessionState.getSizeX() + "×" + ClientSessionState.getSizeY() + "×" + ClientSessionState.getSizeZ();
        }
        AABB activeBox = OrbitCamera.activeTargetBox();
        if (activeBox != null) {
            int sx = Math.max(1, (int) Math.round(activeBox.maxX - activeBox.minX));
            int sy = Math.max(1, (int) Math.round(activeBox.maxY - activeBox.minY));
            int sz = Math.max(1, (int) Math.round(activeBox.maxZ - activeBox.minZ));
            return sx + "×" + sy + "×" + sz;
        }
        return "";
    }

    private String compassStrip() {
        Minecraft mc = Minecraft.getInstance();
        float yaw = OrbitCamera.active() ? OrbitCamera.yaw() : (mc.player == null ? 0f : P2SGameCompat.yRot(mc.player));
        float norm = ((yaw % 360f) + 360f) % 360f;
        String[] dirs = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};
        int idx = Math.round(norm / 45f) % 8;
        int prev = (idx + 7) % 8;
        int next = (idx + 1) % 8;
        return dirs[prev] + " · " + dirs[idx] + " · " + dirs[next];
    }
}
