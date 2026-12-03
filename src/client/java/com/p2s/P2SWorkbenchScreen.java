package com.p2s;

import com.google.gson.JsonObject;
import com.p2s.compat.P2SClientLifecycleCompat;
import com.p2s.compat.P2SGfx;
import com.p2s.compat.P2SInputCompat;
import com.p2s.compat.P2SScreenBase;
import com.p2s.compat.P2STextLine;
import com.p2s.compat.P2SWidgetCompat;
import com.p2s.image.ClientImageStore;
import com.p2s.preview.BuildViewCaptureManager;
import com.p2s.preview.OrbitCamera;
import com.p2s.screen.widget.P2SThemedEditBox;
import com.p2s.store.SkillStore;
import com.p2s.theme.P2STheme;
import com.p2s.workbench.LiquidGlassPainter;
import com.p2s.workbench.WbChatView;
import com.p2s.workbench.WbFilesView;
import com.p2s.workbench.WbIcons;
import com.p2s.workbench.WbImageStudioView;
import com.p2s.workbench.WbPreviewWindow;
import com.p2s.workbench.WbProjectsView;
import com.p2s.workbench.WbSessionsView;
import com.p2s.workbench.WbSettingsView;
import com.p2s.workbench.WbUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Full-screen standalone Studio IDE shell for Prompt2Structure.
 * Unifies Chat, Workspace Files (with in-place editing), Projects & Selection,
 * Sessions & Checkpoints, and Unified Settings (with visual theme swatches & inline Skills editor),
 * paired with a bounded right-side architectural preview viewport.
 */
public class P2SWorkbenchScreen extends P2SScreenBase {
    public enum Stage {
        CHAT("screen.p2s.wb.nav.chat", WbIcons.Icon.CHAT, true),
        IMAGES("screen.p2s.wb.nav.images", WbIcons.Icon.IMAGE, false),
        FILES("screen.p2s.wb.nav.files", WbIcons.Icon.FILES, true),
        PROJECTS("screen.p2s.wb.nav.projects", WbIcons.Icon.PROJECTS, false),
        SESSIONS("screen.p2s.wb.nav.sessions", WbIcons.Icon.SESSIONS, false),
        SETTINGS("screen.p2s.wb.nav.settings", WbIcons.Icon.SETTINGS, false);

        final String langKey;
        final WbIcons.Icon icon;
        final boolean showsPreview;

        Stage(String langKey, WbIcons.Icon icon, boolean showsPreview) {
            this.langKey = langKey;
            this.icon = icon;
            this.showsPreview = showsPreview;
        }
    }

    private static final int TOP_BAR_H = 30;
    private static final int BOT_BAR_H = 20;
    private static float savedPreviewWidthFrac = 0.34f;

    private final WbUi.Regions regions = new WbUi.Regions();
    private final WbPreviewWindow previewWindow = new WbPreviewWindow();

    private Stage stage;
    private boolean themePopoverOpen;
    private int themePopoverX, themePopoverY, themePopoverW, themePopoverH;
    private String lightboxImageId = "";
    private int lightboxX, lightboxY, lightboxW, lightboxH;
    private String quickToast = "";
    private long quickToastUntil;
    private boolean previewFullscreen;
    private boolean resizingPreview;
    private int splitterX = -1;
    private int splitterTop;
    private int splitterBot;
    private long lastSplitterClickMs;
    /** Vanilla hideGui before this screen hid the hotbar, crosshair and hand; null when untouched. */
    private Boolean previousHideGui;

    private WbChatView chatView;
    private WbImageStudioView imageStudioView;
    private WbFilesView filesView;
    private WbProjectsView projectsView;
    private WbSessionsView sessionsView;
    private WbSettingsView settingsView;
    private final List<P2SThemedEditBox> allEditBoxes = new ArrayList<>();

    public P2SWorkbenchScreen() {
        this(Stage.CHAT);
    }

    public P2SWorkbenchScreen(Stage initialStage) {
        super(P2SI18n.tr("screen.p2s.workbench.title"));
        this.stage = initialStage == null ? Stage.CHAT : initialStage;
    }

    @Override
    protected void init() {
        super.init();
        if (previousHideGui == null && minecraft != null) {
            previousHideGui = P2SClientLifecycleCompat.isHideGui(minecraft);
            P2SClientLifecycleCompat.setHideGui(minecraft, true);
        }
        if (chatView == null) {
            chatView = new WbChatView(this.font);
            imageStudioView = new WbImageStudioView(this.font);
            filesView = new WbFilesView(this.font);
            projectsView = new WbProjectsView(this.font);
            sessionsView = new WbSessionsView(this.font);
            settingsView = new WbSettingsView(this.font);
            allEditBoxes.clear();
            allEditBoxes.addAll(chatView.widgets());
            allEditBoxes.addAll(imageStudioView.widgets());
            allEditBoxes.addAll(filesView.widgets());
            allEditBoxes.addAll(projectsView.widgets());
            allEditBoxes.addAll(sessionsView.widgets());
            allEditBoxes.addAll(settingsView.widgets());
        }
        p2sClearWidgets();
        for (P2SThemedEditBox box : allEditBoxes) {
            P2SWidgetCompat.setVisible(box, false);
            p2sAddWidget(box);
        }
        if (stage == Stage.CHAT) {
            chatView.focusInput();
        }
        ensureRegionPreviewActive();
    }

    private int computePreviewColW(int railW) {
        int availW = Math.max(200, this.width - railW);
        int minW = 180;
        int maxW = Math.max(minW, availW - 210);
        return Math.max(minW, Math.min(maxW, Math.round(availW * savedPreviewWidthFrac)));
    }

    private void syncPreviewCameraMetrics() {
        if (!previewWindow.hasViewport()) {
            return;
        }
        double vpWFrac = (previewWindow.vx2() - previewWindow.vx1()) / Math.max(1.0, (double) this.width);
        double vpHFrac = (previewWindow.vy2() - previewWindow.vy1()) / Math.max(1.0, (double) this.height);
        double aspect = (double) this.width / Math.max(1.0, this.height);
        OrbitCamera.updateViewportMetrics(vpWFrac, vpHFrac, aspect, OrbitCamera.PREVIEW_FOV_DEG);
        OrbitCamera.syncPreviewRegion(false);
    }

    private void ensureRegionPreviewActive() {
        if (!stage.showsPreview || previewWindow.isCollapsed()) {
            return;
        }
        int railW = this.width < 680 ? 102 : 130;
        int bodyY = TOP_BAR_H;
        int bodyH = Math.max(120, this.height - TOP_BAR_H - BOT_BAR_H);
        if (previewFullscreen) {
            previewWindow.computeBounds(0, bodyY, this.width, bodyH);
        } else {
            int prevColW = computePreviewColW(railW);
            previewWindow.computeBounds(this.width - prevColW, bodyY, prevColW, bodyH);
        }
        syncPreviewCameraMetrics();
    }

    public void switchStage(Stage next) {
        if (next == null || next == stage) {
            return;
        }
        stage = next;
        if (!next.showsPreview) {
            previewFullscreen = false;
        }
        themePopoverOpen = false;
        blurAllEditBoxes();
        for (P2SThemedEditBox box : allEditBoxes) {
            P2SWidgetCompat.setVisible(box, false);
        }
        if (next == Stage.PROJECTS && projectsView != null) {
            projectsView.onActivated();
        } else if (next == Stage.IMAGES && imageStudioView != null) {
            imageStudioView.onActivated();
        } else if (next == Stage.SESSIONS && sessionsView != null) {
            sessionsView.onActivated();
        } else if (next == Stage.SETTINGS && settingsView != null) {
            settingsView.syncFromConfig();
        } else if (next == Stage.CHAT && chatView != null) {
            chatView.focusInput();
        }
        ensureRegionPreviewActive();
    }

    @Override
    public void p2sRenderBackground(P2SGfx gfx, int mouseX, int mouseY, float partialTick) {
        // Rendered inside p2sRender() around the bounded preview viewport so raw gameplay stays masked.
    }

    @Override
    public void p2sRender(P2SGfx gfx, int mouseX, int mouseY, float partialTick) {
        // Capture pure 3D world frames before any Studio blur or UI overlays are drawn.
        BuildViewCaptureManager.onPreScreenRender(this.width, this.height);

        regions.clear();
        for (P2SThemedEditBox box : allEditBoxes) {
            P2SWidgetCompat.setVisible(box, false);
            box.clearScrollClip();
        }

        int railW = this.width < 680 ? 102 : 130;
        int bodyY = TOP_BAR_H;
        int bodyH = Math.max(120, this.height - TOP_BAR_H - BOT_BAR_H);

        boolean previewAllowed = stage.showsPreview && (previewFullscreen || this.width >= 480);
        boolean showPreviewCol = previewAllowed && !previewWindow.isCollapsed();
        if (!showPreviewCol) {
            previewFullscreen = false;
        }
        int prevColW = !showPreviewCol ? 0 : (previewFullscreen ? this.width : computePreviewColW(railW));
        int centerX = railW;
        int centerW = Math.max(200, this.width - railW - prevColW);
        splitterX = -1;

        if (showPreviewCol) {
            if (previewFullscreen) {
                previewWindow.computeBounds(0, bodyY, this.width, bodyH);
            } else {
                previewWindow.computeBounds(this.width - prevColW, bodyY, prevColW, bodyH);
                splitterX = this.width - prevColW;
                splitterTop = bodyY;
                splitterBot = bodyY + bodyH;
            }
            if (!BuildViewCaptureManager.isCapturing()) {
                syncPreviewCameraMetrics();
            }
        }
        // Apply native GPU Gaussian blur behind translucent glass on non-preview stages so the 3D preview stays razor-sharp.
        if (WbUi.isLiquidGlass() && (!showPreviewCol || !previewWindow.hasViewport())) {
            gfx.blurBackground(partialTick);
        }
        // Mask full screen outside (vx1, vy1, vx2, vy2), or entire screen when preview collapsed/non-preview page.
        previewWindow.renderBackdropMask(gfx, this.width, this.height, showPreviewCol);

        // Active center stage view (hidden when preview is fullscreen)
        if (!previewFullscreen) {
            switch (stage) {
                case CHAT:
                    chatView.render(gfx, regions, centerX, bodyY, centerW, bodyH, mouseX, mouseY, chatCallbacks());
                    break;
                case IMAGES:
                    imageStudioView.render(gfx, regions, centerX, bodyY, centerW, bodyH, mouseX, mouseY, imageStudioCallbacks());
                    break;
                case FILES:
                    filesView.render(gfx, regions, centerX, bodyY, centerW, bodyH, mouseX, mouseY);
                    break;
                case PROJECTS:
                    projectsView.render(gfx, regions, centerX, bodyY, centerW, bodyH, mouseX, mouseY,
                            () -> switchStage(Stage.CHAT));
                    break;
                case SESSIONS:
                    sessionsView.render(gfx, regions, centerX, bodyY, centerW, bodyH, mouseX, mouseY,
                            () -> switchStage(Stage.CHAT));
                    break;
                case SETTINGS:
                    settingsView.render(gfx, regions, centerX, bodyY, centerW, bodyH, mouseX, mouseY);
                    break;
            }

            renderLeftRail(gfx, railW, bodyY, bodyH, mouseX, mouseY);
        }
        renderTopBar(gfx, previewAllowed, mouseX, mouseY);
        renderBottomBar(gfx);

        if (showPreviewCol) {
            previewWindow.renderCard(
                    gfx, regions, this.font, mouseX, mouseY,
                    previewFullscreen,
                    () -> {
                        previewFullscreen = !previewFullscreen;
                        if (previewFullscreen) {
                            blurAllEditBoxes();
                        }
                        ensureRegionPreviewActive();
                    },
                    () -> {
                        previewFullscreen = false;
                        previewWindow.toggleCollapsed();
                    }
            );
            if (!previewFullscreen && splitterX > 0) {
                boolean sHov = Math.abs(mouseX - splitterX) <= 4 && mouseY >= splitterTop && mouseY <= splitterBot;
                int sCol = (resizingPreview || sHov) ? WbUi.c("accent") : WbUi.c("line");
                gfx.fill(splitterX - (resizingPreview || sHov ? 1 : 0), splitterTop + 8, splitterX + 1, splitterBot - 8, sCol);
                int midY = (splitterTop + splitterBot) / 2;
                for (int dy = -6; dy <= 6; dy += 6) {
                    WbUi.rect(gfx, splitterX - 1, midY + dy, 3, 2, (resizingPreview || sHov) ? WbUi.c("accent") : WbUi.c("muted"));
                }
            }
        }

        if (themePopoverOpen) {
            renderThemePopover(gfx, mouseX, mouseY);
        }
        if (!P2SBackport.isBlank(lightboxImageId)) {
            renderLightboxOverlay(gfx, mouseX, mouseY);
        }

        Component tip = regions.hoveredTooltip(mouseX, mouseY);
        if (tip != null && !tip.getString().isEmpty()) {
            renderThemedTooltip(gfx, tip, mouseX, mouseY);
        }
    }

    private void renderThemedTooltip(P2SGfx gfx, Component tip, int mouseX, int mouseY) {
        int maxTipW = Math.min(260, Math.max(80, this.width - 20));
        List<P2STextLine> lines = P2STextLine.split(this.font, tip, maxTipW);
        if (lines.isEmpty()) {
            return;
        }
        int contentW = 0;
        for (P2STextLine line : lines) {
            contentW = Math.max(contentW, P2STextLine.width(this.font, line));
        }
        int lineStep = this.font.lineHeight + 2;
        int boxW = contentW + 10;
        int boxH = lines.size() * lineStep + 6;
        int tx = Math.max(4, Math.min(this.width - boxW - 4, mouseX + 10));
        int ty = mouseY - boxH - 6;
        if (ty < 4) {
            ty = Math.min(this.height - boxH - 4, mouseY + 14);
        }
        gfx.pushPopupLayer();
        WbUi.box(gfx, tx, ty, boxW, boxH, WbUi.c("panel"), WbUi.c("accent"));
        for (int i = 0; i < lines.size(); i++) {
            gfx.drawString(this.font, lines.get(i), tx + 5, ty + 4 + i * lineStep, WbUi.c("text"), false);
        }
        gfx.popPopupLayer();
    }

    private void renderTopBar(P2SGfx gfx, boolean previewAllowed, double mx, double my) {
        if (WbUi.isLiquidGlass()) {
            LiquidGlassPainter.drawGlass(
                    gfx, 0, 0, this.width, TOP_BAR_H, 0,
                    WbUi.glassFill(WbUi.c("panel"), 186, 214),
                    WbUi.glassRim(WbUi.c("line")),
                    LiquidGlassPainter.SurfaceKind.SHELL,
                    WbUi.isCurrentLightTheme()
            );
            gfx.fill(0, TOP_BAR_H - 1, this.width, TOP_BAR_H,
                    WbUi.withAlpha(0xFFFFFFFF, WbUi.isCurrentLightTheme() ? 165 : 64));
        } else {
            WbUi.rect(gfx, 0, 0, this.width, TOP_BAR_H, WbUi.c("panel"));
            gfx.fill(0, TOP_BAR_H - 1, this.width, TOP_BAR_H, WbUi.c("line"));
        }

        // Left: Logo + Brand + Project Pill + Session Pill + Bounds tag
        WbIcons.drawLogo(gfx, 8, 6, 1);
        int cx = 29;
        gfx.drawString(this.font, "P2S", cx, 10, WbUi.c("text"), false);
        cx += this.font.width("P2S") + 4;
        if (this.width >= 600) {
            gfx.drawString(this.font, "STUDIO", cx, 10, WbUi.c("faint"), false);
            cx += this.font.width("STUDIO") + 10;
        } else {
            cx += 6;
        }

        // Right controls first so we know remaining space for left pills
        int rx = this.width - 8;

        // Back to Game [O]
        String backTxt = P2SI18n.tr(this.width >= 720 ? "screen.p2s.wb.top.back_game" : "screen.p2s.wb.top.back_short").getString();
        int backW = Math.max(58, this.font.width(backTxt) + 28);
        rx -= backW;
        WbUi.button(gfx, regions, this.font, mx, my, rx, 6, backW, 18,
                backTxt, WbIcons.Icon.BACK, WbUi.ButtonStyle.ACCENT_OUTLINE, true, false,
                P2SI18n.tr("screen.p2s.wb.top.back_tip"), this::onClose);
        rx -= 5;

        // Theme swatch pill button
        P2STheme curTheme = P2STheme.current();
        String themeLabel = this.width >= 780 ? curTheme.name() : "";
        int themeW = themeLabel.isEmpty() ? 32 : (26 + Math.min(54, this.font.width(themeLabel)));
        rx -= themeW;
        boolean themeHov = WbUi.isHovered(mx, my, rx, 6, themeW, 18);
        WbUi.box(gfx, rx, 6, themeW, 18,
                themePopoverOpen ? WbUi.c("selected") : (themeHov ? WbUi.c("raised") : WbUi.c("inset")),
                themePopoverOpen ? WbUi.c("accent") : WbUi.c("line"));
        WbUi.rect(gfx, rx + 4, 10, 5, 10, curTheme.color("backdrop"));
        WbUi.rect(gfx, rx + 9, 10, 5, 10, curTheme.color("panel"));
        WbUi.rect(gfx, rx + 14, 10, 5, 10, curTheme.color("accent"));
        if (!themeLabel.isEmpty()) {
            gfx.drawString(this.font, WbUi.clip(this.font, themeLabel, themeW - 24), rx + 22, 11, WbUi.c("text"), false);
        }
        regions.addClick(rx, 6, themeW, 18, () -> themePopoverOpen = !themePopoverOpen);
        if (!themePopoverOpen) {
            regions.addTooltip(rx, 6, themeW, 18, P2SI18n.tr("screen.p2s.wb.menu.appearance"));
        }
        rx -= 5;

        // Expand preview button when collapsed on previewable stage
        if (previewAllowed && previewWindow.isCollapsed()) {
            int expW = this.width >= 760 ? 64 : 22;
            rx -= expW;
            WbUi.button(gfx, regions, this.font, mx, my, rx, 6, expW, 18,
                    this.width >= 760 ? P2SI18n.tr("screen.p2s.wb.preview.expand").getString() : null,
                    WbIcons.Icon.EXPAND, WbUi.ButtonStyle.ACCENT_OUTLINE, true, false,
                    P2SI18n.tr("screen.p2s.wb.preview.expand"), () -> previewWindow.setCollapsed(false));
            rx -= 5;
        }

        // Export Diagnostics
        int expDiagW = this.width >= 860 ? 58 : 20;
        rx -= expDiagW;
        WbUi.button(gfx, regions, this.font, mx, my, rx, 6, expDiagW, 18,
                this.width >= 860 ? P2SI18n.tr("screen.p2s.wb.top.export").getString() : null,
                WbIcons.Icon.EXPORT, WbUi.ButtonStyle.GHOST, ClientSessionState.hasProject(), false,
                P2SI18n.tr("screen.p2s.wb.menu.export"), () -> {
                    ClientDiagnostics.start();
                    setToast(P2SI18n.tr("message.p2s.export.start").getString());
                });
        rx -= 4;

        // Quick Checkpoint
        int cpW = this.width >= 860 ? 58 : 20;
        rx -= cpW;
        WbUi.button(gfx, regions, this.font, mx, my, rx, 6, cpW, 18,
                this.width >= 860 ? P2SI18n.tr("screen.p2s.wb.top.checkpoint").getString() : null,
                WbIcons.Icon.CHECKPOINT, WbUi.ButtonStyle.GHOST, ClientSessionState.hasProject(), false,
                P2SI18n.tr("screen.p2s.wb.checkpoints.create"), () -> {
                    JsonObject payload = new JsonObject();
                    payload.addProperty("label", "manual-" + ClientSessionState.getTurnCount());
                    if (ClientServerBridge.sendSessionAction("create_checkpoint", payload.toString())) {
                        setToast(P2SI18n.tr("screen.p2s.checkpoints.status.creating").getString());
                    }
                });
        rx -= 4;

        // Redo & Undo
        int urW = 20;
        rx -= urW;
        WbUi.button(gfx, regions, this.font, mx, my, rx, 6, urW, 18, null, WbIcons.Icon.REDO,
                WbUi.ButtonStyle.GHOST, ClientSessionState.hasProject(), false,
                P2SI18n.tr("screen.p2s.wb.menu.redo"), () -> ClientServerBridge.sendSessionAction("redo", ""));
        rx -= urW + 3;
        WbUi.button(gfx, regions, this.font, mx, my, rx, 6, urW, 18, null, WbIcons.Icon.UNDO,
                WbUi.ButtonStyle.GHOST, ClientSessionState.hasProject(), false,
                P2SI18n.tr("screen.p2s.wb.menu.undo"), () -> ClientServerBridge.sendSessionAction("undo", ""));
        rx -= 8;

        // Remaining center-left space for Project + Session + Bounds pills
        int availLeft = Math.max(0, rx - cx);
        if (availLeft >= 64) {
            String projName = ClientSessionState.hasProject() && !P2SBackport.isBlank(ClientSessionState.getProjectName())
                    ? ClientSessionState.getProjectName()
                    : P2SI18n.tr("screen.p2s.wb.top.no_project").getString();
            int pMaxW = Math.min(130, availLeft);
            String pClip = WbUi.clip(this.font, projName, pMaxW - 12);
            int pw = this.font.width(pClip) + 12;
            boolean pHov = WbUi.isHovered(mx, my, cx, 6, pw, 18);
            WbUi.box(gfx, cx, 6, pw, 18, pHov ? WbUi.c("raised") : WbUi.c("inset"),
                    stage == Stage.PROJECTS ? WbUi.c("accent") : WbUi.c("line"));
            gfx.drawString(this.font, pClip, cx + 6, 11,
                    ClientSessionState.hasProject() ? WbUi.c("text") : WbUi.c("warning"), false);
            regions.addClick(cx, 6, pw, 18, () -> switchStage(Stage.PROJECTS));
            cx += pw + 5;
        }

        if (rx - cx >= 64) {
            String sessLabel = ClientSessionState.isActive()
                    ? P2SI18n.tr("screen.p2s.wb.top.session_turns", ClientSessionState.getTurnCount()).getString()
                    : P2SI18n.tr("screen.p2s.wb.top.no_session").getString();
            String sClip = WbUi.clip(this.font, sessLabel, Math.min(88, rx - cx - 6));
            int sw = this.font.width(sClip) + 10;
            boolean sHov = WbUi.isHovered(mx, my, cx, 6, sw, 18);
            WbUi.box(gfx, cx, 6, sw, 18, sHov ? WbUi.c("raised") : WbUi.c("inset"),
                    stage == Stage.SESSIONS ? WbUi.c("accent") : WbUi.c("line"));
            gfx.drawString(this.font, sClip, cx + 5, 11, WbUi.c("muted"), false);
            regions.addClick(cx, 6, sw, 18, () -> switchStage(Stage.SESSIONS));
            cx += sw + 5;
        }

        if (rx - cx >= 54 && ClientSessionState.hasProject() && ClientSessionState.hasSize()) {
            String sizeTxt = ClientSessionState.getSizeX() + "×" + ClientSessionState.getSizeY() + "×" + ClientSessionState.getSizeZ();
            int tw = this.font.width(sizeTxt) + 8;
            if (cx + tw <= rx) {
                WbUi.pill(gfx, this.font, cx, 9, sizeTxt, WbUi.c("faint"), WbUi.c("backdrop"), WbUi.c("line"));
            }
        }
    }

    private void renderLeftRail(P2SGfx gfx, int railW, int bodyY, int bodyH, double mx, double my) {
        if (WbUi.isLiquidGlass()) {
            LiquidGlassPainter.drawGlass(
                    gfx, 4, bodyY + 4, Math.max(16, railW - 8), Math.max(20, bodyH - 8), 9,
                    WbUi.glassFill(WbUi.c("inset"), 176, 208),
                    WbUi.glassRim(WbUi.c("line")),
                    LiquidGlassPainter.SurfaceKind.SHELL,
                    WbUi.isCurrentLightTheme()
            );
        } else {
            WbUi.rect(gfx, 0, bodyY, railW, bodyH, WbUi.c("inset"));
            gfx.fill(railW - 1, bodyY, railW, bodyY + bodyH, WbUi.c("line"));
        }

        int y = bodyY + (WbUi.isLiquidGlass() ? 11 : 8);
        int pad = WbUi.isLiquidGlass() ? 9 : 6;
        int itemW = railW - pad * 2 - (WbUi.isLiquidGlass() ? 0 : 1);
        int filesCount = ClientSessionState.getWorkspaceFiles().size();
        int galleryCount = ClientImageStore.galleryCount();

        gfx.drawString(this.font, P2SI18n.tr("screen.p2s.wb.rail.group_work").getString(), pad + 2, y, WbUi.c("faint"), false);
        y += 13;

        for (Stage s : new Stage[]{Stage.CHAT, Stage.IMAGES, Stage.FILES}) {
            String badge = null;
            int badgeCol = WbUi.c("accent");
            if (s == Stage.CHAT && ClientAgentManager.isAgentRunning()) {
                badge = "●";
                badgeCol = WbUi.c("tool-running");
            } else if (s == Stage.IMAGES && galleryCount > 0) {
                badge = Integer.toString(galleryCount);
                badgeCol = WbUi.c("accent");
            } else if (s == Stage.FILES && filesCount > 0) {
                badge = Integer.toString(filesCount);
                badgeCol = WbUi.c("muted");
            }
            renderNavItem(gfx, pad, y, itemW, s, badge, badgeCol, mx, my);
            y += 25;
        }

        y += 4;
        gfx.fill(pad, y, railW - pad - 1, y + 1, WbUi.c("line"));
        y += 8;

        gfx.drawString(this.font, P2SI18n.tr("screen.p2s.wb.rail.group_manage").getString(), pad + 2, y, WbUi.c("faint"), false);
        y += 13;

        for (Stage s : new Stage[]{Stage.PROJECTS, Stage.SESSIONS, Stage.SETTINGS}) {
            renderNavItem(gfx, pad, y, itemW, s, null, 0, mx, my);
            y += 25;
        }

        // Rail Footer: Model & Active Skill telemetry summary
        int footH = 44;
        if (bodyY + bodyH - y >= footH + 10) {
            int fy = bodyY + bodyH - footH - 6;
            WbUi.card(gfx, pad, fy, itemW, footH, "panel", "line");
            String model = P2SClientConfig.getModel();
            if (model == null || P2SBackport.isBlank(model)) {
                model = "model";
            }
            String proto = P2SClientConfig.protocol().label();
            String skill = SkillStore.activeSkillId();
            if (skill == null || P2SBackport.isBlank(skill)) {
                skill = "-";
            }

            gfx.drawString(this.font, WbUi.clip(this.font, model, itemW - 10), pad + 5, fy + 6, WbUi.c("text"), false);
            gfx.drawString(this.font, WbUi.clip(this.font, proto, itemW - 10), pad + 5, fy + 18, WbUi.c("faint"), false);
            gfx.drawString(this.font, WbUi.clip(this.font, "★ " + skill, itemW - 10), pad + 5, fy + 30, WbUi.c("accent"), false);
            regions.addClick(pad, fy, itemW, footH, () -> {
                settingsView.setActiveTab(WbSettingsView.SubTab.LLM);
                switchStage(Stage.SETTINGS);
            });
        }
    }

    private void renderNavItem(
            P2SGfx gfx,
            int x,
            int y,
            int w,
            Stage item,
            String badge,
            int badgeCol,
            double mx,
            double my
    ) {
        int h = 21;
        boolean act = stage == item;
        boolean hov = WbUi.isHovered(mx, my, x, y, w, h);

        if (act) {
            WbUi.accentCard(gfx, x, y, w, h, "selected", "accent");
        } else if (hov) {
            WbUi.box(gfx, x, y, w, h, WbUi.c("raised"), WbUi.c("line"));
        }

        int fg = act ? WbUi.c("accent") : (hov ? WbUi.c("text") : WbUi.c("muted"));
        WbIcons.draw(gfx, item.icon, x + 6, y + 6, fg);

        int badgeSpace = 0;
        if (badge != null && !badge.isEmpty()) {
            badgeSpace = this.font.width(badge) + 12;
            int bx = x + w - badgeSpace + 4;
            WbUi.box(gfx, bx, y + 4, this.font.width(badge) + 6, 13, WbUi.c("panel"), badgeCol);
            gfx.drawString(this.font, badge, bx + 3, y + 7, badgeCol, false);
        }

        String label = P2SI18n.tr(item.langKey).getString();
        gfx.drawString(this.font, WbUi.clip(this.font, label, Math.max(20, w - 22 - badgeSpace)),
                x + 19, y + 7, fg, false);
        regions.addClick(x, y, w, h, () -> switchStage(item));
    }

    private void renderBottomBar(P2SGfx gfx) {
        int by = this.height - BOT_BAR_H;
        if (WbUi.isLiquidGlass()) {
            LiquidGlassPainter.drawGlass(
                    gfx, 0, by, this.width, BOT_BAR_H, 0,
                    WbUi.glassFill(WbUi.c("panel"), 184, 212),
                    WbUi.glassRim(WbUi.c("line")),
                    LiquidGlassPainter.SurfaceKind.SHELL,
                    WbUi.isCurrentLightTheme()
            );
            gfx.fill(0, by, this.width, by + 1,
                    WbUi.withAlpha(0xFFFFFFFF, WbUi.isCurrentLightTheme() ? 155 : 58));
        } else {
            WbUi.rect(gfx, 0, by, this.width, BOT_BAR_H, WbUi.c("panel"));
            gfx.fill(0, by, this.width, by + 1, WbUi.c("line"));
        }

        boolean running = ClientAgentManager.isAgentRunning();
        boolean hasChoice = ClientSessionState.hasPendingChoice();

        int dotCol = running ? WbUi.c("tool-running")
                : (hasChoice ? WbUi.c("info") : WbUi.c("tool-done"));
        if (WbUi.isLiquidGlass()) {
            LiquidGlassPainter.drawKnob(gfx, 8, by + 7, 6, dotCol, WbUi.withAlpha(0xFFFFFFFF, 175), WbUi.isCurrentLightTheme());
        } else {
            WbUi.rect(gfx, 8, by + 7, 6, 6, dotCol);
        }

        String stateTxt;
        if (!quickToast.isEmpty() && System.currentTimeMillis() < quickToastUntil) {
            stateTxt = quickToast;
        } else if (running) {
            stateTxt = P2SI18n.tr("screen.p2s.wb.status.running").getString();
        } else if (hasChoice) {
            stateTxt = P2SI18n.tr("screen.p2s.wb.status.choice").getString();
        } else {
            stateTxt = P2SI18n.tr("screen.p2s.wb.status.ready").getString();
        }

        String metaTxt = ClientSessionState.hasProject()
                ? ("  ·  " + P2SI18n.tr("screen.p2s.wb.status.workspace_meta",
                        ClientSessionState.getWorkspaceFiles().size(), ClientSessionState.getTotalBlocks()).getString())
                : "";

        String hints = P2SI18n.tr("screen.p2s.wb.status.hotkeys").getString();
        int hintsW = this.width >= 620 ? this.font.width(hints) + 12 : 0;
        if (hintsW > 0) {
            gfx.drawString(this.font, hints, this.width - hintsW + 4, by + 6, WbUi.c("faint"), false);
        }
        gfx.drawString(this.font, WbUi.clip(this.font, stateTxt + metaTxt, Math.max(40, this.width - 26 - hintsW)),
                19, by + 6, WbUi.c("muted"), false);
    }

    private void renderThemePopover(P2SGfx gfx, double mx, double my) {
        List<P2STheme> themes = P2STheme.available();
        int cols = themes.size() > 6 ? 2 : 1;
        themePopoverW = cols == 2 ? 256 : 196;
        int rowH = 21;
        int themeRows = Math.max(1, (themes.size() + cols - 1) / cols);
        int toggleH = 22;
        themePopoverH = 22 + toggleH + 4 + themeRows * rowH + 26;
        themePopoverX = Math.max(8, this.width - themePopoverW - 14);
        themePopoverY = TOP_BAR_H + 4;

        gfx.pushPopupLayer();
        WbUi.card(gfx, themePopoverX, themePopoverY, themePopoverW, themePopoverH, "panel", "accent");
        gfx.drawString(this.font, P2SI18n.tr("screen.p2s.wb.menu.appearance").getString(),
                themePopoverX + 8, themePopoverY + 6, WbUi.c("accent"), false);

        int ty = themePopoverY + 20;
        WbUi.drawToggle(
                gfx, regions, this.font, mx, my,
                themePopoverX + 6, ty, themePopoverW - 12, toggleH,
                P2SI18n.tr("screen.p2s.wb.top.liquid_glass").getString(),
                P2SClientConfig.isLiquidGlassEnabled(),
                P2SI18n.tr("screen.p2s.wb.settings.liquid_glass_tip"),
                () -> {
                    P2SClientConfig.setLiquidGlassEnabled(!P2SClientConfig.isLiquidGlassEnabled());
                    LiquidGlassPainter.clearCache();
                }
        );

        String activeId = P2STheme.current().id();
        int startY = ty + toggleH + 4;
        int colGap = 4;
        int cellW = cols == 2 ? (themePopoverW - 12 - colGap) / 2 : (themePopoverW - 12);
        for (int i = 0; i < themes.size(); i++) {
            P2STheme t = themes.get(i);
            int cIdx = i % cols;
            int rIdx = i / cols;
            int cx = themePopoverX + 6 + cIdx * (cellW + colGap);
            int ry = startY + rIdx * rowH;
            boolean act = t.id().equals(activeId);
            boolean hov = WbUi.isHovered(mx, my, cx, ry, cellW, rowH - 2);
            WbUi.box(gfx, cx, ry, cellW, rowH - 2,
                    act ? WbUi.c("selected") : (hov ? WbUi.c("hover") : WbUi.c("inset")),
                    act ? WbUi.c("accent") : WbUi.c("line"));
            WbUi.rect(gfx, cx + 4, ry + 4, 7, 10, t.color("backdrop"));
            WbUi.rect(gfx, cx + 11, ry + 4, 7, 10, t.color("accent"));
            gfx.drawString(this.font, WbUi.clip(this.font, t.name(), Math.max(24, cellW - 34)),
                    cx + 22, ry + 5, act ? WbUi.c("accent") : WbUi.c("text"), false);
            if (act) {
                WbIcons.draw(gfx, WbIcons.Icon.CHECK, cx + cellW - 13, ry + 5, WbUi.c("accent"));
            }
            regions.addClick(cx, ry, cellW, rowH - 2, () -> {
                ClientThemes.select(t.id());
                LiquidGlassPainter.clearCache();
                themePopoverOpen = false;
            });
        }

        int footY = startY + themeRows * rowH + 2;
        WbUi.button(gfx, regions, this.font, mx, my, themePopoverX + 6, footY, themePopoverW - 12, 18,
                P2SI18n.tr("screen.p2s.wb.top.more_appearance").getString(),
                WbIcons.Icon.SETTINGS, WbUi.ButtonStyle.SECONDARY, true, false, null, () -> {
                    themePopoverOpen = false;
                    settingsView.setActiveTab(WbSettingsView.SubTab.GENERAL);
                    switchStage(Stage.SETTINGS);
                });
        gfx.popPopupLayer();
    }

    private void setToast(String text) {
        this.quickToast = text == null ? "" : text;
        this.quickToastUntil = System.currentTimeMillis() + 3500L;
    }

    private void openLightbox(String imageId) {
        if (imageId == null || P2SBackport.isBlank(imageId)) {
            return;
        }
        if (ClientImageStore.get(imageId) == null) {
            return;
        }
        themePopoverOpen = false;
        blurAllEditBoxes();
        lightboxImageId = imageId;
    }

    private void sendImageToChat(String imageId) {
        if (imageId == null || P2SBackport.isBlank(imageId) || chatView == null) {
            return;
        }
        lightboxImageId = "";
        boolean added = chatView.attachImage(imageId);
        switchStage(Stage.CHAT);
        chatView.focusInput();
        setToast(P2SI18n.tr(added ? "screen.p2s.wb.img.toast.sent_to_chat" : "screen.p2s.wb.img.toast.chat_max_images").getString());
    }

    private void openImageInStudioI2i(String imageId) {
        if (imageId == null || P2SBackport.isBlank(imageId) || imageStudioView == null) {
            return;
        }
        lightboxImageId = "";
        imageStudioView.loadForImageToImage(imageId);
        switchStage(Stage.IMAGES);
    }

    private WbImageStudioView.Callbacks imageStudioCallbacks() {
        return new WbImageStudioView.Callbacks() {
            @Override
            public void openInChat(String imageId) {
                sendImageToChat(imageId);
            }

            @Override
            public void openSettings() {
                settingsView.setActiveTab(WbSettingsView.SubTab.LLM);
                switchStage(Stage.SETTINGS);
            }

            @Override
            public void openLightbox(String imageId) {
                P2SWorkbenchScreen.this.openLightbox(imageId);
            }

            @Override
            public void toast(String message) {
                setToast(message);
            }
        };
    }

    private WbChatView.Callbacks chatCallbacks() {
        return new WbChatView.Callbacks() {
            @Override
            public void openProjects() {
                switchStage(Stage.PROJECTS);
            }

            @Override
            public void openLightbox(String imageId) {
                P2SWorkbenchScreen.this.openLightbox(imageId);
            }

            @Override
            public void openInImageStudio(String imageId) {
                openImageInStudioI2i(imageId);
            }

            @Override
            public void toast(String message) {
                setToast(message);
            }
        };
    }

    private void renderLightboxOverlay(P2SGfx gfx, double mx, double my) {
        ClientImageStore.Entry entry = ClientImageStore.get(lightboxImageId);
        if (entry == null) {
            lightboxImageId = "";
            return;
        }
        gfx.pushPopupLayer();
        WbUi.rect(gfx, 0, 0, this.width, this.height, 0xCC090C10);

        lightboxW = Math.min(this.width - 36, Math.max(240, (int) (this.width * 0.84)));
        lightboxH = Math.min(this.height - 32, Math.max(180, (int) (this.height * 0.84)));
        lightboxX = (this.width - lightboxW) / 2;
        lightboxY = (this.height - lightboxH) / 2;

        WbUi.card(gfx, lightboxX, lightboxY, lightboxW, lightboxH, "panel", "accent");
        int hdrH = 24;
        WbUi.hline(gfx, lightboxX + 1, lightboxY + hdrH, lightboxW - 2, WbUi.c("line"));

        String meta = entry.width() + "×" + entry.height()
                + " · " + Math.max(1L, entry.sizeBytes() / 1024L) + " KB"
                + (P2SBackport.isBlank(entry.prompt()) ? "" : " · " + entry.prompt());
        gfx.drawString(this.font, WbUi.clip(this.font, meta, lightboxW - 34),
                lightboxX + 8, lightboxY + 8, WbUi.c("text"), false);
        WbUi.button(gfx, regions, this.font, mx, my, lightboxX + lightboxW - 20, lightboxY + 4, 16, 16,
                "×", null, WbUi.ButtonStyle.GHOST, true, false, null, () -> lightboxImageId = "");

        int footH = 28;
        int imgX = lightboxX + 8;
        int imgY = lightboxY + hdrH + 6;
        int imgW = Math.max(40, lightboxW - 16);
        int imgH = Math.max(40, lightboxH - hdrH - footH - 12);
        WbUi.drawStoredImageFit(gfx, entry.id(), imgX, imgY, imgW, imgH, WbUi.c("inset"));

        int fy = lightboxY + lightboxH - footH + 4;
        WbUi.hline(gfx, lightboxX + 1, lightboxY + lightboxH - footH, lightboxW - 2, WbUi.c("line"));
        int bx = lightboxX + 8;
        WbUi.button(gfx, regions, this.font, mx, my, bx, fy, 108, 20,
                P2SI18n.tr("screen.p2s.wb.img.act.use_in_chat").getString(),
                WbIcons.Icon.CHAT, WbUi.ButtonStyle.PRIMARY, true, false, null,
                () -> sendImageToChat(entry.id()));
        bx += 114;
        WbUi.button(gfx, regions, this.font, mx, my, bx, fy, 98, 20,
                P2SI18n.tr("screen.p2s.wb.img.act.as_base").getString(),
                WbIcons.Icon.IMAGE, WbUi.ButtonStyle.SECONDARY, true, false, null,
                () -> openImageInStudioI2i(entry.id()));
        WbUi.button(gfx, regions, this.font, mx, my, lightboxX + lightboxW - 58, fy, 50, 20,
                P2SI18n.tr("screen.p2s.wb.img.btn.close").getString(),
                null, WbUi.ButtonStyle.GHOST, true, false, null, () -> lightboxImageId = "");
        gfx.popPopupLayer();
    }

    private void blurAllEditBoxes() {
        for (P2SThemedEditBox box : allEditBoxes) {
            P2SWidgetCompat.setFocused(box, false);
        }
        if (imageStudioView != null) {
            imageStudioView.blurEditor();
        }
        setFocused(null);
    }

    private boolean hasAnyFocusedInput() {
        switch (stage) {
            case CHAT:
                return chatView != null && chatView.hasFocusedInput();
            case IMAGES:
                return imageStudioView != null && imageStudioView.isPromptFocused();
            case FILES:
                return filesView != null && filesView.hasFocusedInput();
            case PROJECTS:
                return projectsView != null && projectsView.hasFocusedInput();
            case SESSIONS:
                return sessionsView != null && sessionsView.hasFocusedInput();
            case SETTINGS:
                return settingsView != null && settingsView.hasFocusedInput();
            default:
                return false;
        }
    }

    @Override
    public boolean p2sMouseClicked(double mx, double my, int button) {
        if (!P2SBackport.isBlank(lightboxImageId)) {
            if (mx < lightboxX || mx >= lightboxX + lightboxW
                    || my < lightboxY || my >= lightboxY + lightboxH) {
                lightboxImageId = "";
                return true;
            }
            regions.handleClick(mx, my, button);
            return true;
        }
        if (themePopoverOpen) {
            if (mx < themePopoverX || mx >= themePopoverX + themePopoverW
                    || my < themePopoverY || my >= themePopoverY + themePopoverH) {
                themePopoverOpen = false;
                return true;
            }
            regions.handleClick(mx, my, button);
            return true;
        }

        if (button == P2SInputCompat.MOUSE_LEFT && !previewFullscreen && stage.showsPreview && !previewWindow.isCollapsed()
                && splitterX > 0 && Math.abs(mx - splitterX) <= 4 && my >= splitterTop && my <= splitterBot) {
            long now = System.currentTimeMillis();
            if (now - lastSplitterClickMs < 350) {
                savedPreviewWidthFrac = 0.34f;
                ensureRegionPreviewActive();
                lastSplitterClickMs = 0L;
            } else {
                resizingPreview = true;
                lastSplitterClickMs = now;
            }
            return true;
        }
        if (stage == Stage.IMAGES && !previewFullscreen && imageStudioView.mouseClicked(mx, my, button)) {
            setFocused(null);
            return true;
        }
        if (stage == Stage.FILES && !previewFullscreen && filesView.mouseClicked(mx, my, button)) {
            blurAllEditBoxes();
            return true;
        }
        if (stage == Stage.SETTINGS && !previewFullscreen && settingsView.mouseClicked(mx, my, button)) {
            setFocused(null);
            return true;
        }

        // Let visible EditBoxes capture clicks directly inside their active clip viewport
        for (P2SThemedEditBox box : allEditBoxes) {
            if (P2SWidgetCompat.isVisible(box) && box.isInsideScrollClip(mx, my)
                    && P2SWidgetCompat.mouseClicked(box, mx, my, button)) {
                for (P2SThemedEditBox other : allEditBoxes) {
                    if (other != box) {
                        P2SWidgetCompat.setFocused(other, false);
                    }
                }
                p2sFocusWidget(box);
                return true;
            }
        }

        blurAllEditBoxes();
        if (regions.handleClick(mx, my, button)) {
            return true;
        }
        if (stage.showsPreview && !previewWindow.isCollapsed() && previewWindow.mouseClicked(mx, my, button)) {
            return true;
        }
        return false;
    }

    @Override
    public boolean p2sMouseDragged(double mx, double my, int button, double dx, double dy) {
        if (resizingPreview && button == P2SInputCompat.MOUSE_LEFT) {
            int railW = this.width < 680 ? 102 : 130;
            int availW = Math.max(200, this.width - railW);
            int desiredW = (int) Math.round(this.width - mx);
            int minW = 180;
            int maxW = Math.max(minW, availW - 210);
            int clamped = Math.max(minW, Math.min(maxW, desiredW));
            savedPreviewWidthFrac = Math.max(0.18f, Math.min(0.70f, clamped / (float) availW));
            ensureRegionPreviewActive();
            return true;
        }
        if (stage == Stage.IMAGES && !previewFullscreen && imageStudioView.mouseDragged(mx, my, button)) {
            return true;
        }
        if (stage == Stage.FILES && !previewFullscreen && filesView.mouseDragged(mx, my, button, dx, dy)) {
            return true;
        }
        if (stage == Stage.SETTINGS && !previewFullscreen && settingsView.mouseDragged(mx, my, button, dx, dy)) {
            return true;
        }
        if (stage.showsPreview && !previewWindow.isCollapsed() && previewWindow.mouseDragged(mx, my, button, dx, dy)) {
            return true;
        }
        return p2sSuperMouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean p2sMouseReleased(double mx, double my, int button) {
        if (resizingPreview && button == P2SInputCompat.MOUSE_LEFT) {
            resizingPreview = false;
            return true;
        }
        if (stage == Stage.IMAGES && imageStudioView.mouseReleased(mx, my, button)) {
            return true;
        }
        if (stage == Stage.FILES && filesView.mouseReleased(mx, my, button)) {
            return true;
        }
        if (stage == Stage.SETTINGS && settingsView.mouseReleased(mx, my, button)) {
            return true;
        }
        if (stage.showsPreview && !previewWindow.isCollapsed() && previewWindow.mouseReleased(mx, my, button)) {
            return true;
        }
        return p2sSuperMouseReleased(mx, my, button);
    }

    @Override
    public boolean p2sMouseScrolled(double mx, double my, double scrollX, double scrollY) {
        if (!P2SBackport.isBlank(lightboxImageId)) {
            return true;
        }
        if (stage.showsPreview && !previewWindow.isCollapsed() && previewWindow.mouseScrolled(mx, my, scrollY)) {
            return true;
        }
        if (previewFullscreen) {
            return false;
        }
        boolean handled;
        switch (stage) {
            case CHAT:
                handled = chatView.mouseScrolled(mx, my, scrollY);
                break;
            case IMAGES:
                handled = imageStudioView.mouseScrolled(mx, my, scrollY);
                break;
            case FILES:
                handled = filesView.mouseScrolled(mx, my, scrollY);
                break;
            case PROJECTS:
                handled = projectsView.mouseScrolled(mx, my, scrollY);
                break;
            case SESSIONS:
                handled = sessionsView.mouseScrolled(mx, my, scrollY);
                break;
            case SETTINGS:
                handled = settingsView.mouseScrolled(mx, my, scrollY);
                break;
            default:
                handled = false;
                break;
        }
        return handled || p2sSuperMouseScrolled(mx, my, scrollX, scrollY);
    }

    @Override
    public boolean p2sKeyPressed(int keyCode, int scanCode, int modifiers) {
        if (!P2SBackport.isBlank(lightboxImageId)) {
            if (keyCode == P2SInputCompat.KEY_ESCAPE) {
                lightboxImageId = "";
            }
            return true;
        }
        // Alt + 1..6 quick stage switching
        if ((modifiers & P2SInputCompat.MOD_ALT) != 0) {
            Stage[] values = Stage.values();
            int idx = keyCode - P2SInputCompat.KEY_1;
            if (idx >= 0 && idx < values.length) {
                switchStage(values[idx]);
                return true;
            }
        }
        if (keyCode == P2SInputCompat.KEY_F11 && stage.showsPreview && !previewWindow.isCollapsed()) {
            previewFullscreen = !previewFullscreen;
            if (previewFullscreen) {
                blurAllEditBoxes();
            }
            ensureRegionPreviewActive();
            return true;
        }

        if (themePopoverOpen && keyCode == P2SInputCompat.KEY_ESCAPE) {
            themePopoverOpen = false;
            return true;
        }

        boolean viewHandled = false;
        if (!previewFullscreen) {
            switch (stage) {
                case CHAT:
                    viewHandled = chatView.keyPressed(keyCode, scanCode, modifiers, chatCallbacks());
                    break;
                case IMAGES:
                    viewHandled = imageStudioView.keyPressed(keyCode, scanCode, modifiers, imageStudioCallbacks());
                    break;
                case FILES:
                    viewHandled = filesView.keyPressed(keyCode, scanCode, modifiers);
                    break;
                case PROJECTS:
                    viewHandled = projectsView.keyPressed(keyCode, scanCode, modifiers);
                    break;
                case SESSIONS:
                    viewHandled = sessionsView.keyPressed(keyCode, scanCode, modifiers);
                    break;
                case SETTINGS:
                    viewHandled = settingsView.keyPressed(keyCode, scanCode, modifiers);
                    break;
            }
        }
        if (viewHandled) {
            return true;
        }

        if (keyCode == P2SInputCompat.KEY_ESCAPE) {
            if (previewFullscreen) {
                previewFullscreen = false;
                ensureRegionPreviewActive();
                return true;
            }
            if (hasAnyFocusedInput()) {
                blurAllEditBoxes();
                return true;
            }
            onClose();
            return true;
        }

        if (!hasAnyFocusedInput()
                && P2SInputCompat.matchesKey(ModKeyBindings.OPEN_CHAT, keyCode, scanCode)) {
            onClose();
            return true;
        }

        if (p2sFocusedKeyPressed(keyCode, scanCode, modifiers)) {
            return true;
        }
        return p2sSuperKeyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean p2sCharTyped(char codePoint, int modifiers) {
        if (!P2SBackport.isBlank(lightboxImageId) || previewFullscreen) {
            return false;
        }
        boolean viewHandled;
        switch (stage) {
            case CHAT:
                viewHandled = chatView.charTyped(codePoint, modifiers);
                break;
            case IMAGES:
                viewHandled = imageStudioView.charTyped(codePoint, modifiers);
                break;
            case FILES:
                viewHandled = filesView.charTyped(codePoint, modifiers);
                break;
            case PROJECTS:
                viewHandled = projectsView.charTyped(codePoint, modifiers);
                break;
            case SESSIONS:
                viewHandled = sessionsView.charTyped(codePoint, modifiers);
                break;
            case SETTINGS:
                viewHandled = settingsView.charTyped(codePoint, modifiers);
                break;
            default:
                viewHandled = false;
                break;
        }
        if (viewHandled) {
            return true;
        }
        return p2sSuperCharTyped(codePoint, modifiers);
    }

    /**
     * Exact NDC center + aspect + vertical FOV for CameraMixin to laterally center the detached
     * region camera inside the right-hand preview card without yaw distortion at steep angles.
     */
    public double[] previewViewportParams() {
        if (!stage.showsPreview || previewWindow.isCollapsed() || !previewWindow.hasViewport() || this.width <= 0 || this.height <= 0) {
            return null;
        }
        double vpCenterX = (previewWindow.vx1() + previewWindow.vx2()) * 0.5;
        double vpCenterY = (previewWindow.vy1() + previewWindow.vy2()) * 0.5;
        double ndcX = (vpCenterX - this.width * 0.5) / (this.width * 0.5);
        double ndcY = (this.height * 0.5 - vpCenterY) / (this.height * 0.5);
        double aspect = (double) this.width / Math.max(1.0, this.height);
        return new double[]{ndcX, ndcY, aspect, OrbitCamera.PREVIEW_FOV_DEG};
    }

    public static double[] activePreviewViewportParams() {
        if (BuildViewCaptureManager.isCapturing()) {
            return new double[]{0.0, 0.0, BuildViewCaptureManager.activeCaptureAspect(), OrbitCamera.PREVIEW_FOV_DEG};
        }
        Minecraft mc = Minecraft.getInstance();
        Screen current = P2SClientLifecycleCompat.currentScreen(mc);
        if (current instanceof P2SWorkbenchScreen) {
            return ((P2SWorkbenchScreen) current).previewViewportParams();
        }
        return null;
    }

    /**
     * Yaw & pitch offsets in degrees when the user explicitly toggles back to Player View.
     */
    public float previewYawOffsetDegrees() {
        if (!stage.showsPreview || previewWindow.isCollapsed() || !previewWindow.hasViewport() || this.width <= 0 || this.height <= 0) {
            return 0f;
        }
        double vpCenterX = (previewWindow.vx1() + previewWindow.vx2()) * 0.5;
        double ndcX = (vpCenterX - this.width * 0.5) / (this.width * 0.5);
        double aspect = (double) this.width / Math.max(1.0, this.height);
        double fovY = P2SClientLifecycleCompat.fovDegrees(this.minecraft);
        double halfTan = Math.tan(Math.toRadians(fovY * 0.5)) * aspect;
        return (float) Math.toDegrees(Math.atan(ndcX * halfTan));
    }

    public float previewPitchOffsetDegrees() {
        if (!stage.showsPreview || previewWindow.isCollapsed() || !previewWindow.hasViewport() || this.width <= 0 || this.height <= 0) {
            return 0f;
        }
        double vpCenterY = (previewWindow.vy1() + previewWindow.vy2()) * 0.5;
        double ndcY = (this.height * 0.5 - vpCenterY) / (this.height * 0.5);
        double fovY = P2SClientLifecycleCompat.fovDegrees(this.minecraft);
        double halfTanV = Math.tan(Math.toRadians(fovY * 0.5));
        return (float) Math.toDegrees(Math.atan(ndcY * halfTanV));
    }

    public static float activePreviewYawOffset() {
        Minecraft mc = Minecraft.getInstance();
        Screen current = P2SClientLifecycleCompat.currentScreen(mc);
        if (current instanceof P2SWorkbenchScreen) {
            return ((P2SWorkbenchScreen) current).previewYawOffsetDegrees();
        }
        return 0f;
    }

    public static float activePreviewPitchOffset() {
        Minecraft mc = Minecraft.getInstance();
        Screen current = P2SClientLifecycleCompat.currentScreen(mc);
        if (current instanceof P2SWorkbenchScreen) {
            return ((P2SWorkbenchScreen) current).previewPitchOffsetDegrees();
        }
        return 0f;
    }

    private void restoreHideGui() {
        if (previousHideGui != null && minecraft != null) {
            P2SClientLifecycleCompat.setHideGui(minecraft, previousHideGui.booleanValue());
            previousHideGui = null;
        }
    }

    @Override
    public void removed() {
        OrbitCamera.stop();
        restoreHideGui();
        super.removed();
    }

    @Override
    public void onClose() {
        OrbitCamera.stop();
        restoreHideGui();
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
