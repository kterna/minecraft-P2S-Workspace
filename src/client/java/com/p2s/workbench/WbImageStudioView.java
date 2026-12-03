package com.p2s.workbench;

import com.p2s.P2SBackport;
import com.p2s.P2SClientConfig;
import com.p2s.P2SI18n;
import com.p2s.agent.core.AbortSignal;
import com.p2s.agent.llm.ImageGenClient;
import com.p2s.compat.P2SClientLifecycleCompat;
import com.p2s.compat.P2SGfx;
import com.p2s.compat.P2SInputCompat;
import com.p2s.image.ClientImageStore;
import com.p2s.image.ClipboardImageReader;
import com.p2s.screen.widget.P2SMultiLineTextEditor;
import com.p2s.screen.widget.P2SThemedEditBox;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Studio "Image Studio" stage: standalone Text-to-Image (T2I) and Image-to-Image (I2I) workspace
 * with reference slot, strength slider, side-by-side comparison, lightbox zoom, and filterable gallery.
 */
public final class WbImageStudioView {
    private static final int MAX_REFERENCES = 4;
    private static final String[] ASPECT_RATIOS = {"1:1", "16:9", "4:3", "3:4"};
    private static final String[] STYLE_PRESET_IDS = {"voxel", "orthographic", "concept", ""};
    private static final String[] GALLERY_FILTERS = {"all", "t2i", "i2i", "agent"};

    private static final ExecutorService GEN_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "p2s-image-studio");
        t.setDaemon(true);
        return t;
    });

    public interface Callbacks {
        void openInChat(String imageId);
        void openSettings();
        void openLightbox(String imageId);
        void toast(String message);
    }

    private final Font font;
    private final P2SMultiLineTextEditor promptEditor;

    // Mode & parameters
    private boolean i2iMode;
    private String aspectRatio = "1:1";
    private int stylePresetIndex = 0;
    private double strength = 0.55;
    private final List<String> referenceIds = new ArrayList<>();

    // Viewer & gallery state
    private String selectedImageId = "";
    private boolean compareMode;
    private int galleryFilterIndex = 0;
    private int galleryScrollY;
    private int galleryMaxScrollY;
    private int galleryAreaX, galleryAreaY, galleryAreaW, galleryAreaH;

    // Narrow drawer state
    private boolean narrowDrawerOpen;
    private boolean lastNarrowMode;

    // Slider drag state
    private boolean draggingStrength;
    private int sliderX, sliderY, sliderW, sliderH;

    // Generation task state (independent of chat Agent)
    private volatile boolean generating;
    private volatile long generatingStartedAt;
    private volatile AbortSignal activeSignal;
    private String statusBanner = "";
    private boolean statusIsError;
    private boolean pastingClipboard;

    private int viewX, viewY, viewW, viewH;

    public WbImageStudioView(Font font) {
        this.font = font;
        this.promptEditor = new P2SMultiLineTextEditor(font);
        this.promptEditor.setShowLineNumbers(false);
        this.promptEditor.setMaxLength(4000);
        ClientImageStore.ensureInitialized();
    }

    public List<P2SThemedEditBox> widgets() {
        return P2SBackport.listOf();
    }

    public void onActivated() {
        ClientImageStore.ensureInitialized();
        ensureValidSelection();
    }

    public boolean isPromptFocused() {
        return promptEditor.isFocused();
    }

    public void blurEditor() {
        promptEditor.setFocused(false);
    }

    /** Load an existing stored image as reference base and switch into I2I mode. */
    public void loadForImageToImage(String imageId) {
        if (imageId == null || P2SBackport.isBlank(imageId)) {
            return;
        }
        ClientImageStore.Entry entry = ClientImageStore.get(imageId);
        if (entry == null) {
            return;
        }
        i2iMode = true;
        if (!referenceIds.contains(entry.id())) {
            if (referenceIds.size() >= MAX_REFERENCES) {
                referenceIds.remove(0);
            }
            referenceIds.add(entry.id());
        }
        selectedImageId = entry.id();
        compareMode = false;
        narrowDrawerOpen = true;
    }

    public void render(
            P2SGfx gfx,
            WbUi.Regions regions,
            int x,
            int y,
            int w,
            int h,
            double mx,
            double my,
            Callbacks callbacks
    ) {
        this.viewX = x;
        this.viewY = y;
        this.viewW = w;
        this.viewH = h;
        ensureValidSelection();

        boolean narrow = w < 430;
        if (narrow != lastNarrowMode) {
            lastNarrowMode = narrow;
            if (!narrow) {
                narrowDrawerOpen = false;
            }
        }

        // Top header bar
        int hdrH = 28;
        if (WbUi.isLiquidGlass()) {
            WbUi.hline(gfx, x + 8, y + hdrH - 1, Math.max(0, w - 16), WbUi.glassDividerColor());
        } else {
            WbUi.rect(gfx, x, y, w, hdrH, WbUi.c("panel"));
            WbUi.hline(gfx, x, y + hdrH - 1, w, WbUi.c("line"));
        }

        int hx = x + 10;
        WbIcons.draw(gfx, WbIcons.Icon.IMAGE, hx, y + (hdrH - 9) / 2, WbUi.c("accent"));
        hx += 14;
        String title = P2SI18n.tr("screen.p2s.wb.img.title").getString();
        gfx.drawString(font, title, hx, y + (hdrH - font.lineHeight) / 2, WbUi.c("text"), false);
        hx += font.width(title) + 8;

        // Model status pill (clickable to open Settings when unconfigured)
        if (generating) {
            long sec = Math.max(0L, (System.currentTimeMillis() - generatingStartedAt) / 1000L);
            String runBadge = P2SI18n.tr("screen.p2s.wb.img.status.running", sec).getString();
            WbUi.pill(gfx, font, hx, y + 7, runBadge,
                    WbUi.c("accent"), WbPalette.mix(WbUi.c("panel"), WbUi.c("accent"), 0.16f), WbUi.c("accent"));
        } else if (!P2SClientConfig.isImageGenReady()) {
            String uncfg = P2SI18n.tr("screen.p2s.wb.img.status.unconfigured").getString();
            int pw = WbUi.pill(gfx, font, hx, y + 7, uncfg,
                    WbUi.c("warning"), WbPalette.mix(WbUi.c("panel"), WbUi.c("warning"), 0.16f), WbUi.c("warning"));
            regions.addClick(hx, y + 6, pw, 15, callbacks::openSettings);
            regions.addTooltip(hx, y + 6, pw, 15, P2SI18n.tr("screen.p2s.wb.img.tip.go_settings"));
        } else {
            String modelPill = WbUi.clip(font, P2SClientConfig.getImageGenModel(), Math.max(48, w - 280));
            WbUi.pill(gfx, font, hx, y + 7, modelPill, WbUi.c("muted"), WbUi.c("inset"), WbUi.c("line"));
        }

        // Right controls: [文生图 | 图生图] segmented + narrow drawer button
        int rightCursor = x + w - 8;
        if (narrow) {
            int drawerBtnW = 68;
            rightCursor -= drawerBtnW;
            WbUi.button(gfx, regions, font, mx, my, rightCursor, y + 5, drawerBtnW, 18,
                    P2SI18n.tr("screen.p2s.wb.img.params_drawer").getString(),
                    null, WbUi.ButtonStyle.ACCENT_OUTLINE, true, narrowDrawerOpen, null,
                    () -> narrowDrawerOpen = !narrowDrawerOpen);
            rightCursor -= 6;
        }
        int segW = narrow ? 108 : 132;
        rightCursor -= segW;
        List<String> modeLabels = P2SBackport.listOf(
                P2SI18n.tr("screen.p2s.wb.img.mode.t2i").getString(),
                P2SI18n.tr("screen.p2s.wb.img.mode.i2i").getString()
        );
        WbUi.drawSegmented(gfx, regions, font, mx, my, rightCursor, y + 5, segW, 18,
                modeLabels, i2iMode ? 1 : 0, idx -> {
                    i2iMode = idx == 1;
                    if (!i2iMode) {
                        compareMode = false;
                    }
                });

        int bodyY = y + hdrH;
        int bodyH = Math.max(80, h - hdrH);

        if (narrow) {
            if (narrowDrawerOpen) {
                renderParamColumn(gfx, regions, x + 8, bodyY + 6, w - 16, bodyH - 12, mx, my, callbacks, true);
            } else {
                promptEditor.setBounds(-2000, -2000, 24, 28);
                renderStageColumn(gfx, regions, x + 8, bodyY + 6, w - 16, bodyH - 12, mx, my, callbacks);
            }
        } else {
            int paramW = Math.max(168, Math.min(220, (int) (w * 0.34)));
            int gap = 8;
            int pad = 8;
            int stageX = x + pad + paramW + gap;
            int stageW = Math.max(180, w - pad * 2 - paramW - gap);
            renderParamColumn(gfx, regions, x + pad, bodyY + pad, paramW, bodyH - pad * 2, mx, my, callbacks, false);
            renderStageColumn(gfx, regions, stageX, bodyY + pad, stageW, bodyH - pad * 2, mx, my, callbacks);
        }
    }

    private void renderParamColumn(
            P2SGfx gfx,
            WbUi.Regions regions,
            int x,
            int y,
            int w,
            int h,
            double mx,
            double my,
            Callbacks callbacks,
            boolean narrow
    ) {
        WbUi.box(gfx, x, y, w, h, WbUi.c("panel"), WbUi.c("line"));
        int pad = 8;
        int innerX = x + pad;
        int innerW = Math.max(60, w - pad * 2);
        int cy = y + pad;

        // Bottom footer reserved for primary button + optional status
        int footerH = 26 + (P2SBackport.isBlank(statusBanner) ? 0 : 16);
        if (!P2SClientConfig.isImageGenReady()) {
            footerH += 22;
        }
        int contentBottom = y + h - pad - footerH;

        // 1) Reference image slot (only in I2I mode)
        if (i2iMode) {
            String refHdr = P2SI18n.tr("screen.p2s.wb.img.refs_header", referenceIds.size(), MAX_REFERENCES).getString();
            gfx.drawString(font, refHdr, innerX, cy + 2, WbUi.c("muted"), false);

            int btnH = 15;
            int pasteW = 46;
            int pasteX = innerX + innerW - pasteW;
            WbUi.button(gfx, regions, font, mx, my, pasteX, cy, pasteW, btnH,
                    P2SI18n.tr("screen.p2s.wb.img.paste").getString(),
                    null, WbUi.ButtonStyle.SECONDARY, !pastingClipboard && referenceIds.size() < MAX_REFERENCES, false,
                    P2SI18n.tr("screen.p2s.wb.img.tip.paste"),
                    () -> pasteClipboardAsReference(callbacks));
            if (!referenceIds.isEmpty()) {
                int clrW = 34;
                WbUi.button(gfx, regions, font, mx, my, pasteX - clrW - 4, cy, clrW, btnH,
                        P2SI18n.tr("screen.p2s.wb.img.clear").getString(),
                        null, WbUi.ButtonStyle.GHOST, true, false, null,
                        referenceIds::clear);
            }
            cy += 18;

            int slotH = 40;
            WbUi.box(gfx, innerX, cy, innerW, slotH, WbUi.c("inset"), WbUi.c("line"));
            if (referenceIds.isEmpty()) {
                String emptyRef = P2SI18n.tr("screen.p2s.wb.img.refs_empty").getString();
                String clipped = WbUi.clip(font, emptyRef, innerW - 12);
                gfx.drawString(font, clipped, innerX + (innerW - font.width(clipped)) / 2,
                        cy + (slotH - font.lineHeight) / 2, WbUi.c("faint"), false);
                regions.addClick(innerX, cy, innerW, slotH, () -> pasteClipboardAsReference(callbacks));
            } else {
                int thumbSize = 32;
                int tx = innerX + 4;
                int ty = cy + 4;
                for (int i = 0; i < referenceIds.size(); i++) {
                    String refId = referenceIds.get(i);
                    if (tx + thumbSize > innerX + innerW - 4) break;
                    WbUi.box(gfx, tx, ty, thumbSize, thumbSize, WbUi.c("backdrop"), WbUi.c("accent"));
                    WbUi.drawStoredImageFit(gfx, refId, tx + 1, ty + 1, thumbSize - 2, thumbSize - 2, 0);
                    int removeSize = 10;
                    int rx = tx + thumbSize - removeSize;
                    int ry = ty;
                    WbUi.rect(gfx, rx, ry, removeSize, removeSize, WbPalette.fade(WbUi.c("backdrop"), 0.85f));
                    gfx.drawString(font, "×", rx + 2, ry + 1, WbUi.c("danger"), false);
                    final int removeIdx = i;
                    regions.addClick(rx, ry, removeSize, removeSize, () -> {
                        if (removeIdx >= 0 && removeIdx < referenceIds.size()) {
                            referenceIds.remove(removeIdx);
                        }
                    });
                    final String zoomId = refId;
                    regions.addClick(tx, ty, thumbSize - removeSize, thumbSize, () -> callbacks.openLightbox(zoomId));
                    tx += thumbSize + 5;
                }
            }
            cy += slotH + 8;
        }

        // 2) Prompt editor
        gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.img.prompt_label").getString(), innerX, cy, WbUi.c("muted"), false);
        cy += 11;

        // Calculate remaining space for controls below editor (aspect + style/strength)
        int belowEditorH = 11 + 20 + 8 + 11 + 22 + 8;
        int editorH = Math.max(44, Math.min(116, contentBottom - cy - belowEditorH));
        promptEditor.setBounds(innerX, cy, innerW, editorH);
        promptEditor.render(gfx);
        if (P2SBackport.isBlank(promptEditor.getText()) && !promptEditor.isFocused()) {
            String phKey = i2iMode ? "screen.p2s.wb.img.prompt_placeholder_i2i" : "screen.p2s.wb.img.prompt_placeholder_t2i";
            String ph = WbUi.clip(font, P2SI18n.tr(phKey).getString(), innerW - 12);
            gfx.drawString(font, ph, innerX + 6, cy + 6, WbUi.c("faint"), false);
        }
        cy += editorH + 8;

        // 3) Aspect ratio chips
        gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.img.aspect_label").getString(), innerX, cy, WbUi.c("muted"), false);
        cy += 11;
        int chipGap = 4;
        int chipW = (innerW - chipGap * (ASPECT_RATIOS.length - 1)) / ASPECT_RATIOS.length;
        for (int i = 0; i < ASPECT_RATIOS.length; i++) {
            String ratio = ASPECT_RATIOS[i];
            int cx = innerX + i * (chipW + chipGap);
            boolean active = ratio.equals(aspectRatio);
            WbUi.button(gfx, regions, font, mx, my, cx, cy, chipW, 18,
                    ratio, null, WbUi.ButtonStyle.ACCENT_OUTLINE, true, active, null,
                    () -> aspectRatio = ratio);
        }
        cy += 24;

        // 4) Mode-specific control: Style preset (T2I) OR Strength slider (I2I)
        sliderW = 0;
        if (!i2iMode) {
            gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.img.style_label").getString(), innerX, cy, WbUi.c("muted"), false);
            cy += 11;
            List<String> presetLabels = P2SBackport.listOf(
                    P2SI18n.tr("screen.p2s.wb.img.style.voxel").getString(),
                    P2SI18n.tr("screen.p2s.wb.img.style.orthographic").getString(),
                    P2SI18n.tr("screen.p2s.wb.img.style.concept").getString(),
                    P2SI18n.tr("screen.p2s.wb.img.style.none").getString()
            );
            WbUi.drawSegmented(gfx, regions, font, mx, my, innerX, cy, innerW, 18,
                    presetLabels, stylePresetIndex, idx -> stylePresetIndex = idx);
        } else {
            int pct = (int) Math.round(strength * 100.0);
            gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.img.strength_label").getString(), innerX, cy, WbUi.c("muted"), false);
            String pctText = pct + "%";
            gfx.drawString(font, pctText, innerX + innerW - font.width(pctText), cy, WbUi.c("accent"), false);
            cy += 12;
            sliderX = innerX;
            sliderY = cy;
            sliderW = innerW;
            sliderH = 14;
            int trackY = cy + 5;
            WbUi.box(gfx, sliderX, trackY, sliderW, 4, WbUi.c("inset"), WbUi.c("line"));
            int fillW = Math.max(0, Math.min(sliderW - 2, (int) Math.round((sliderW - 2) * strength)));
            if (fillW > 0) {
                WbUi.rect(gfx, sliderX + 1, trackY + 1, fillW, 2, WbUi.c("accent"));
            }
            int knobX = sliderX + Math.max(0, Math.min(sliderW - 8, (int) Math.round((sliderW - 8) * strength)));
            WbUi.box(gfx, knobX, cy + 1, 8, 12, WbUi.c("accent"), WbUi.c("text"));
        }

        // 5) Footer: unconfigured callout + status banner + primary Generate / Cancel button
        int fy = y + h - pad;
        int btnH = 22;
        fy -= btnH;
        boolean ready = P2SClientConfig.isImageGenReady();
        boolean canGenerate = ready && !P2SBackport.isBlank(promptEditor.getText())
                && (!i2iMode || !referenceIds.isEmpty());
        if (generating) {
            WbUi.button(gfx, regions, font, mx, my, innerX, fy, innerW, btnH,
                    P2SI18n.tr("screen.p2s.wb.img.btn.cancel").getString(),
                    WbIcons.Icon.STOP, WbUi.ButtonStyle.DANGER, true, false, null,
                    this::cancelGeneration);
        } else {
            String labelKey = i2iMode ? "screen.p2s.wb.img.btn.generate_i2i" : "screen.p2s.wb.img.btn.generate_t2i";
            WbUi.button(gfx, regions, font, mx, my, innerX, fy, innerW, btnH,
                    P2SI18n.tr(labelKey).getString(),
                    WbIcons.Icon.IMAGE, WbUi.ButtonStyle.PRIMARY, canGenerate, false,
                    ready ? null : P2SI18n.tr("screen.p2s.wb.img.tip.go_settings"),
                    () -> {
                        startGeneration(callbacks);
                        if (narrow) {
                            narrowDrawerOpen = false;
                        }
                    });
        }

        if (!ready) {
            fy -= 22;
            WbUi.button(gfx, regions, font, mx, my, innerX, fy, innerW, 18,
                    P2SI18n.tr("screen.p2s.wb.img.btn.open_settings").getString(),
                    WbIcons.Icon.SETTINGS, WbUi.ButtonStyle.ACCENT_OUTLINE, true, false, null,
                    callbacks::openSettings);
        }

        if (!P2SBackport.isBlank(statusBanner)) {
            fy -= 15;
            int col = statusIsError ? WbUi.c("danger") : WbUi.c("accent");
            String clipped = WbUi.clip(font, statusBanner, innerW);
            gfx.drawString(font, clipped, innerX, fy + 2, col, false);
        }
    }

    private void renderStageColumn(
            P2SGfx gfx,
            WbUi.Regions regions,
            int x,
            int y,
            int w,
            int h,
            double mx,
            double my,
            Callbacks callbacks
    ) {
        int galleryH = Math.max(92, Math.min(126, (int) (h * 0.34)));
        int gap = 8;
        int viewerH = Math.max(110, h - galleryH - gap);

        // --- Viewer card ---
        WbUi.box(gfx, x, y, w, viewerH, WbUi.c("panel"), WbUi.c("line"));
        ClientImageStore.Entry selected = P2SBackport.isBlank(selectedImageId) ? null : ClientImageStore.get(selectedImageId);

        // Viewer micro header
        int vHdrH = 22;
        WbUi.hline(gfx, x + 1, y + vHdrH, w - 2, WbUi.c("line"));
        if (selected != null) {
            String meta = selected.width() + "×" + selected.height()
                    + " · " + formatKb(selected.sizeBytes())
                    + " · " + modeLabel(selected.mode());
            if ("i2i".equals(selected.mode()) && selected.strength() > 0) {
                meta += " · " + selected.strength() + "%";
            }
            int rightX = x + w - 6;
            int zoomW = 46;
            rightX -= zoomW;
            WbUi.button(gfx, regions, font, mx, my, rightX, y + 3, zoomW, 16,
                    P2SI18n.tr("screen.p2s.wb.img.btn.zoom").getString(),
                    null, WbUi.ButtonStyle.GHOST, true, false, null,
                    () -> callbacks.openLightbox(selected.id()));

            boolean hasRefBase = !selected.referenceIds().isEmpty()
                    && ClientImageStore.get(selected.referenceIds().get(0)) != null;
            if (hasRefBase) {
                int cmpW = 54;
                rightX -= cmpW + 4;
                WbUi.button(gfx, regions, font, mx, my, rightX, y + 3, cmpW, 16,
                        P2SI18n.tr("screen.p2s.wb.img.btn.compare").getString(),
                        null, WbUi.ButtonStyle.ACCENT_OUTLINE, true, compareMode, null,
                        () -> compareMode = !compareMode);
            } else {
                compareMode = false;
            }
            int metaMaxW = Math.max(40, rightX - (x + 8) - 6);
            gfx.drawString(font, WbUi.clip(font, meta, metaMaxW), x + 8, y + 7, WbUi.c("muted"), false);
        } else {
            gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.img.preview_title").getString(),
                    x + 8, y + 7, WbUi.c("muted"), false);
        }

        // Action bar at bottom of viewer
        int actionBarH = 26;
        int canvasX = x + 8;
        int canvasY = y + vHdrH + 6;
        int canvasW = Math.max(40, w - 16);
        int canvasH = Math.max(40, viewerH - vHdrH - actionBarH - 12);

        WbUi.box(gfx, canvasX, canvasY, canvasW, canvasH, WbUi.c("inset"), WbUi.c("line"));
        if (selected == null) {
            int midY = canvasY + canvasH / 2 - 14;
            WbIcons.draw(gfx, WbIcons.Icon.IMAGE, canvasX + (canvasW - 18) / 2, midY - 6, 2, WbUi.c("faint"));
            String emptyTitle = P2SI18n.tr("screen.p2s.wb.img.empty_title").getString();
            String emptyHint = P2SI18n.tr("screen.p2s.wb.img.empty_hint").getString();
            String c1 = WbUi.clip(font, emptyTitle, canvasW - 16);
            String c2 = WbUi.clip(font, emptyHint, canvasW - 16);
            gfx.drawString(font, c1, canvasX + (canvasW - font.width(c1)) / 2, midY + 16, WbUi.c("muted"), false);
            gfx.drawString(font, c2, canvasX + (canvasW - font.width(c2)) / 2, midY + 29, WbUi.c("faint"), false);
        } else if (compareMode && !selected.referenceIds().isEmpty()) {
            String baseId = selected.referenceIds().get(0);
            int halfW = (canvasW - 10) / 2;
            int leftX = canvasX + 3;
            int rightBoxX = leftX + halfW + 4;
            int imgY = canvasY + 16;
            int imgH = Math.max(20, canvasH - 19);
            gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.img.compare_before").getString(),
                    leftX + 4, canvasY + 4, WbUi.c("muted"), false);
            gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.img.compare_after").getString(),
                    rightBoxX + 4, canvasY + 4, WbUi.c("accent"), false);
            WbUi.vline(gfx, leftX + halfW + 2, canvasY + 2, canvasH - 4, WbUi.c("line"));
            WbUi.drawStoredImageFit(gfx, baseId, leftX, imgY, halfW, imgH, 0);
            WbUi.drawStoredImageFit(gfx, selected.id(), rightBoxX, imgY, halfW, imgH, 0);
            regions.addClick(leftX, imgY, halfW, imgH, () -> callbacks.openLightbox(baseId));
            regions.addClick(rightBoxX, imgY, halfW, imgH, () -> callbacks.openLightbox(selected.id()));
        } else {
            WbUi.drawStoredImageFit(gfx, selected.id(), canvasX + 2, canvasY + 2, canvasW - 4, canvasH - 4, 0);
            regions.addClick(canvasX + 2, canvasY + 2, canvasW - 4, canvasH - 4,
                    () -> callbacks.openLightbox(selected.id()));
        }

        // Action bar buttons
        int actY = y + viewerH - actionBarH + 3;
        WbUi.hline(gfx, x + 1, y + viewerH - actionBarH, w - 2, WbUi.c("line"));
        boolean hasSel = selected != null;
        int ax = x + 8;
        int sendW = Math.min(118, Math.max(82, (w - 32) / 3));
        WbUi.button(gfx, regions, font, mx, my, ax, actY, sendW, 19,
                P2SI18n.tr("screen.p2s.wb.img.act.use_in_chat").getString(),
                WbIcons.Icon.CHAT, WbUi.ButtonStyle.PRIMARY, hasSel, false, null,
                () -> {
                    if (selected != null) callbacks.openInChat(selected.id());
                });
        ax += sendW + 5;

        int i2iBtnW = Math.min(96, Math.max(66, (w - 32) / 4));
        WbUi.button(gfx, regions, font, mx, my, ax, actY, i2iBtnW, 19,
                P2SI18n.tr("screen.p2s.wb.img.act.as_base").getString(),
                null, WbUi.ButtonStyle.SECONDARY, hasSel, false, null,
                () -> {
                    if (selected != null) {
                        loadForImageToImage(selected.id());
                        callbacks.toast(P2SI18n.tr("screen.p2s.wb.img.toast.set_base").getString());
                    }
                });
        ax += i2iBtnW + 5;

        int delW = 42;
        int delX = x + w - 8 - delW;
        int regenW = Math.max(0, delX - ax - 5);
        if (regenW >= 54) {
            WbUi.button(gfx, regions, font, mx, my, ax, actY, Math.min(92, regenW), 19,
                    P2SI18n.tr("screen.p2s.wb.img.act.regen").getString(),
                    null, WbUi.ButtonStyle.SECONDARY, hasSel && !generating && P2SClientConfig.isImageGenReady(), false, null,
                    () -> {
                        if (selected != null) regenerateFrom(selected, callbacks);
                    });
        }
        WbUi.button(gfx, regions, font, mx, my, delX, actY, delW, 19,
                P2SI18n.tr("screen.p2s.wb.img.act.delete").getString(),
                null, WbUi.ButtonStyle.DANGER, hasSel, false, null,
                () -> {
                    if (selected != null) deleteSelected(selected.id(), callbacks);
                });

        // --- History Gallery card ---
        int gy = y + viewerH + gap;
        WbUi.box(gfx, x, gy, w, galleryH, WbUi.c("panel"), WbUi.c("line"));

        int gHdrH = 22;
        WbUi.hline(gfx, x + 1, gy + gHdrH, w - 2, WbUi.c("line"));
        List<ClientImageStore.Entry> entries = ClientImageStore.listGallery(GALLERY_FILTERS[galleryFilterIndex]);

        String gTitle = P2SI18n.tr("screen.p2s.wb.img.gallery_title", entries.size()).getString();
        gfx.drawString(font, gTitle, x + 8, gy + 7, WbUi.c("text"), false);

        int filterW = Math.min(200, Math.max(124, w - font.width(gTitle) - 24));
        List<String> filterLabels = P2SBackport.listOf(
                P2SI18n.tr("screen.p2s.wb.img.filter.all").getString(),
                P2SI18n.tr("screen.p2s.wb.img.filter.t2i").getString(),
                P2SI18n.tr("screen.p2s.wb.img.filter.i2i").getString(),
                P2SI18n.tr("screen.p2s.wb.img.filter.agent").getString()
        );
        WbUi.drawSegmented(gfx, regions, font, mx, my, x + w - filterW - 6, gy + 3, filterW, 16,
                filterLabels, galleryFilterIndex, idx -> {
                    galleryFilterIndex = idx;
                    galleryScrollY = 0;
                });

        galleryAreaX = x + 6;
        galleryAreaY = gy + gHdrH + 4;
        galleryAreaW = Math.max(40, w - 12);
        galleryAreaH = Math.max(30, galleryH - gHdrH - 8);

        if (entries.isEmpty()) {
            galleryMaxScrollY = 0;
            String emptyGal = P2SI18n.tr("screen.p2s.wb.img.gallery_empty").getString();
            String c = WbUi.clip(font, emptyGal, galleryAreaW - 8);
            gfx.drawString(font, c, galleryAreaX + (galleryAreaW - font.width(c)) / 2,
                    galleryAreaY + (galleryAreaH - font.lineHeight) / 2, WbUi.c("faint"), false);
            return;
        }

        int cardGap = 6;
        int cardW = 72;
        int cardH = 66;
        int cols = Math.max(1, (galleryAreaW - 4 + cardGap) / (cardW + cardGap));
        int rows = (entries.size() + cols - 1) / cols;
        int contentH = rows * cardH + Math.max(0, rows - 1) * cardGap;
        galleryMaxScrollY = Math.max(0, contentH - galleryAreaH);
        galleryScrollY = Math.max(0, Math.min(galleryMaxScrollY, galleryScrollY));

        gfx.enableScissor(galleryAreaX, galleryAreaY, galleryAreaX + galleryAreaW, galleryAreaY + galleryAreaH);
        regions.pushClip(galleryAreaX, galleryAreaY, galleryAreaW, galleryAreaH);
        for (int i = 0; i < entries.size(); i++) {
            ClientImageStore.Entry entry = entries.get(i);
            int row = i / cols;
            int col = i % cols;
            int cx = galleryAreaX + col * (cardW + cardGap);
            int cy = galleryAreaY + row * (cardH + cardGap) - galleryScrollY;
            if (cy + cardH < galleryAreaY || cy > galleryAreaY + galleryAreaH) {
                continue;
            }
            boolean isSelected = entry.id().equals(selectedImageId);
            boolean hov = WbUi.isHovered(mx, my, cx, cy, cardW, cardH);
            int bd = isSelected ? WbUi.c("accent") : (hov ? WbUi.c("focus") : WbUi.c("line"));
            WbUi.box(gfx, cx, cy, cardW, cardH, WbUi.c("inset"), bd);
            WbUi.drawStoredImageFit(gfx, entry.id(), cx + 2, cy + 2, cardW - 4, cardH - 18, WbUi.c("backdrop"));

            // Mode micro badge
            String tag = "capture".equalsIgnoreCase(entry.stylePreset())
                    ? P2SI18n.tr("screen.p2s.wb.img.mode.capture").getString()
                    : shortModeTag(entry.mode());
            int tagW = font.width(tag) + 6;
            WbUi.rect(gfx, cx + 3, cy + 3, tagW, 11, WbPalette.fade(WbUi.c("backdrop"), 0.82f));
            gfx.drawString(font, tag, cx + 6, cy + 4, WbUi.c("accent"), false);

            // Caption line
            String cap = P2SBackport.isBlank(entry.prompt()) ? entry.id() : entry.prompt();
            gfx.drawString(font, WbUi.clip(font, cap, cardW - 6), cx + 3, cy + cardH - 12,
                    isSelected ? WbUi.c("text") : WbUi.c("muted"), false);

            final String entryId = entry.id();
            regions.addClick(cx, cy, cardW, cardH, () -> {
                selectedImageId = entryId;
                compareMode = false;
            });
        }
        regions.popClip();
        gfx.disableScissor();
        WbUi.drawScrollbar(gfx, galleryAreaX + galleryAreaW - 3, galleryAreaY, galleryAreaH,
                galleryAreaH, contentH, galleryScrollY);
    }

    // ------------------------------------------------------------------ Input Events

    public boolean mouseClicked(double mx, double my, int button) {
        if (button == P2SInputCompat.MOUSE_LEFT && sliderW > 0
                && mx >= sliderX && mx <= sliderX + sliderW && my >= sliderY - 2 && my <= sliderY + sliderH + 2) {
            draggingStrength = true;
            updateStrengthFromMouse(mx);
            promptEditor.setFocused(false);
            return true;
        }
        if (promptEditor.contains(mx, my)) {
            return promptEditor.mouseClicked(mx, my, button);
        }
        promptEditor.setFocused(false);
        return false;
    }

    public boolean mouseDragged(double mx, double my, int button) {
        if (draggingStrength && button == P2SInputCompat.MOUSE_LEFT) {
            updateStrengthFromMouse(mx);
            return true;
        }
        if (promptEditor.isFocused()) {
            return promptEditor.mouseDragged(mx, my, button);
        }
        return false;
    }

    public boolean mouseReleased(double mx, double my, int button) {
        if (draggingStrength && button == P2SInputCompat.MOUSE_LEFT) {
            draggingStrength = false;
            return true;
        }
        return promptEditor.mouseReleased(mx, my, button);
    }

    public boolean mouseScrolled(double mx, double my, double delta) {
        if (promptEditor.contains(mx, my)) {
            return promptEditor.mouseScrolled(mx, my, delta);
        }
        if (WbUi.isHovered(mx, my, galleryAreaX, galleryAreaY, galleryAreaW, galleryAreaH) && galleryMaxScrollY > 0) {
            galleryScrollY = Math.max(0, Math.min(galleryMaxScrollY, galleryScrollY - (int) Math.round(delta * 26)));
            return true;
        }
        return false;
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers, Callbacks callbacks) {
        if (P2SInputCompat.hasControlDown() && keyCode == P2SInputCompat.KEY_V) {
            boolean editorFocused = promptEditor.isFocused();
            if (!editorFocused || i2iMode) {
                tryPasteClipboardOrDelegateToEditor(editorFocused, modifiers, callbacks);
                return true;
            }
        }
        if (promptEditor.isFocused()) {
            return promptEditor.keyPressed(keyCode, modifiers);
        }
        return false;
    }

    public boolean charTyped(char codePoint, int modifiers) {
        if (promptEditor.isFocused()) {
            return promptEditor.charTyped(codePoint, modifiers);
        }
        return false;
    }

    // ------------------------------------------------------------------ Actions

    private void tryPasteClipboardOrDelegateToEditor(boolean delegateTextToEditor, int pasteModifiers, Callbacks callbacks) {
        if (pastingClipboard) {
            return;
        }
        pastingClipboard = true;
        ClipboardImageReader.readImageAsync().whenComplete((result, err) -> {
            Minecraft mc = Minecraft.getInstance();
            P2SClientLifecycleCompat.execute(mc, () -> {
                pastingClipboard = false;
                if (err == null && result != null && result.status() == ClipboardImageReader.Status.OK) {
                    addPastedReferenceBytes(result.pngBytes(), callbacks);
                } else if (delegateTextToEditor && promptEditor.isFocused()) {
                    promptEditor.pasteFromClipboard();
                } else if (result != null && result.status() == ClipboardImageReader.Status.ERROR) {
                    setStatus(result.message(), true);
                } else {
                    callbacks.toast(P2SI18n.tr("screen.p2s.wb.img.toast.clipboard_no_image").getString());
                }
            });
        });
    }

    private void pasteClipboardAsReference(Callbacks callbacks) {
        if (pastingClipboard) {
            return;
        }
        if (referenceIds.size() >= MAX_REFERENCES) {
            callbacks.toast(P2SI18n.tr("screen.p2s.wb.img.toast.max_refs", MAX_REFERENCES).getString());
            return;
        }
        pastingClipboard = true;
        setStatus(P2SI18n.tr("screen.p2s.wb.img.status.pasting").getString(), false);
        ClipboardImageReader.readImageAsync().whenComplete((result, err) -> {
            Minecraft mc = Minecraft.getInstance();
            P2SClientLifecycleCompat.execute(mc, () -> {
                pastingClipboard = false;
                if (err != null || result == null) {
                    setStatus(P2SI18n.tr("screen.p2s.wb.img.toast.clipboard_failed").getString(), true);
                    return;
                }
                if (result.status() == ClipboardImageReader.Status.OK) {
                    addPastedReferenceBytes(result.pngBytes(), callbacks);
                } else if (result.status() == ClipboardImageReader.Status.NO_IMAGE) {
                    setStatus("", false);
                    callbacks.toast(P2SI18n.tr("screen.p2s.wb.img.toast.clipboard_no_image").getString());
                } else {
                    setStatus(result.message(), true);
                }
            });
        });
    }

    private void addPastedReferenceBytes(byte[] pngBytes, Callbacks callbacks) {
        if (referenceIds.size() >= MAX_REFERENCES) {
            callbacks.toast(P2SI18n.tr("screen.p2s.wb.img.toast.max_refs", MAX_REFERENCES).getString());
            return;
        }
        try {
            ClientImageStore.Entry saved = ClientImageStore.saveImageBytes(
                    pngBytes, "image/png", "paste", "", "", "", P2SBackport.listOf(), 0.0, "",
                    P2SClientConfig.getImageGenMaxEdge(), false);
            i2iMode = true;
            if (!referenceIds.contains(saved.id())) {
                referenceIds.add(saved.id());
            }
            if (P2SBackport.isBlank(selectedImageId)) {
                selectedImageId = saved.id();
            }
            setStatus("", false);
            callbacks.toast(P2SI18n.tr("screen.p2s.wb.img.toast.ref_added", saved.width(), saved.height()).getString());
        } catch (Exception ex) {
            setStatus(ex.getMessage(), true);
        }
    }

    private void startGeneration(Callbacks callbacks) {
        if (generating) {
            return;
        }
        if (!P2SClientConfig.isImageGenReady()) {
            callbacks.openSettings();
            return;
        }
        String prompt = promptEditor.getText().trim();
        if (P2SBackport.isBlank(prompt)) {
            setStatus(P2SI18n.tr("screen.p2s.wb.img.err.empty_prompt").getString(), true);
            return;
        }
        String mode = i2iMode ? "i2i" : "t2i";
        List<String> refIdsCopy = new ArrayList<>(referenceIds);
        if ("i2i".equals(mode) && refIdsCopy.isEmpty()) {
            setStatus(P2SI18n.tr("screen.p2s.wb.img.err.need_ref").getString(), true);
            return;
        }
        String ratio = aspectRatio;
        String style = i2iMode ? "" : STYLE_PRESET_IDS[Math.max(0, Math.min(STYLE_PRESET_IDS.length - 1, stylePresetIndex))];
        double str = strength;
        ImageGenClient.Config cfg = P2SClientConfig.imageGenClientConfig();
        int maxEdge = P2SClientConfig.getImageGenMaxEdge();

        AbortSignal signal = AbortSignal.create();
        this.activeSignal = signal;
        this.generating = true;
        this.generatingStartedAt = System.currentTimeMillis();
        setStatus(P2SI18n.tr("screen.p2s.wb.img.status.generating").getString(), false);

        GEN_EXECUTOR.execute(() -> {
            try {
                List<ImageGenClient.ReferenceImage> refs = new ArrayList<>();
                if ("i2i".equals(mode)) {
                    for (String id : refIdsCopy) {
                        byte[] bytes = ClientImageStore.readBytes(id);
                        if (bytes == null || bytes.length == 0) continue;
                        ClientImageStore.Entry entry = ClientImageStore.get(id);
                        String mime = entry != null && !P2SBackport.isBlank(entry.mimeType()) ? entry.mimeType() : "image/png";
                        refs.add(new ImageGenClient.ReferenceImage(bytes, mime, id + (mime.contains("jpeg") ? ".jpg" : ".png")));
                    }
                    if (refs.isEmpty()) {
                        finishOnClient(false, null, "Reference image files could not be read", callbacks);
                        return;
                    }
                }
                ImageGenClient.GenRequest req = new ImageGenClient.GenRequest(mode, prompt, ratio, style, str, refs);
                ImageGenClient.Result res = ImageGenClient.generate(cfg, req, signal);
                if (!res.ok()) {
                    finishOnClient(res.cancelled(), null, res.error(), callbacks);
                    return;
                }
                ClientImageStore.Entry saved = ClientImageStore.saveImageBytes(
                        res.imageBytes(), res.mimeType(), mode, prompt, ratio, style,
                        "i2i".equals(mode) ? refIdsCopy : P2SBackport.listOf(),
                        "i2i".equals(mode) ? str : 0.0,
                        cfg.model(), maxEdge, true);
                finishOnClient(false, saved, "", callbacks);
            } catch (Exception ex) {
                finishOnClient(signal.isAborted(), null,
                        ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage(), callbacks);
            }
        });
    }

    private void finishOnClient(boolean cancelled, ClientImageStore.Entry saved, String error, Callbacks callbacks) {
        Minecraft mc = Minecraft.getInstance();
        P2SClientLifecycleCompat.execute(mc, () -> {
            generating = false;
            activeSignal = null;
            if (cancelled) {
                setStatus(P2SI18n.tr("screen.p2s.wb.img.status.cancelled").getString(), false);
            } else if (saved != null) {
                selectedImageId = saved.id();
                compareMode = "i2i".equals(saved.mode()) && !saved.referenceIds().isEmpty();
                setStatus("", false);
                callbacks.toast(P2SI18n.tr("screen.p2s.wb.img.toast.generated", saved.width(), saved.height()).getString());
            } else {
                setStatus(error == null ? "Generation failed" : error, true);
            }
        });
    }

    private void cancelGeneration() {
        AbortSignal sig = activeSignal;
        if (sig != null) {
            sig.abort("Cancelled by user");
        }
    }

    private void regenerateFrom(ClientImageStore.Entry entry, Callbacks callbacks) {
        if (entry == null) return;
        promptEditor.setText(entry.prompt());
        if (!P2SBackport.isBlank(entry.aspectRatio())) {
            aspectRatio = ImageGenClient.normalizeAspectRatio(entry.aspectRatio());
        }
        boolean wasI2i = !entry.referenceIds().isEmpty();
        i2iMode = wasI2i;
        referenceIds.clear();
        if (wasI2i) {
            for (String ref : entry.referenceIds()) {
                if (ClientImageStore.get(ref) != null && referenceIds.size() < MAX_REFERENCES) {
                    referenceIds.add(ref);
                }
            }
            if (entry.strength() > 0) {
                strength = Math.max(0.05, Math.min(1.0, entry.strength() / 100.0));
            }
        } else {
            for (int i = 0; i < STYLE_PRESET_IDS.length; i++) {
                if (STYLE_PRESET_IDS[i].equalsIgnoreCase(entry.stylePreset())) {
                    stylePresetIndex = i;
                    break;
                }
            }
        }
        startGeneration(callbacks);
    }

    private void deleteSelected(String imageId, Callbacks callbacks) {
        if (P2SBackport.isBlank(imageId)) return;
        ClientImageStore.removeFromGallery(imageId);
        if (ClientImageStore.get(imageId) == null) {
            P2SGfx.releaseImage(imageId);
        }
        referenceIds.remove(imageId);
        if (imageId.equals(selectedImageId)) {
            selectedImageId = "";
            compareMode = false;
            ensureValidSelection();
        }
        callbacks.toast(P2SI18n.tr("screen.p2s.wb.img.toast.deleted").getString());
    }

    private void ensureValidSelection() {
        if (!P2SBackport.isBlank(selectedImageId) && ClientImageStore.get(selectedImageId) != null) {
            return;
        }
        List<ClientImageStore.Entry> all = ClientImageStore.listGallery("all");
        selectedImageId = all.isEmpty() ? "" : all.get(0).id();
    }

    private void updateStrengthFromMouse(double mx) {
        if (sliderW <= 4) return;
        double ratio = (mx - sliderX) / (double) sliderW;
        strength = Math.max(0.05, Math.min(1.0, Math.round(ratio * 20.0) / 20.0));
    }

    private void setStatus(String msg, boolean isError) {
        this.statusBanner = msg == null ? "" : msg;
        this.statusIsError = isError;
    }

    private static String formatKb(long bytes) {
        if (bytes < 1024) return bytes + " B";
        return String.format(Locale.ROOT, "%.0f KB", bytes / 1024.0);
    }

    private static String modeLabel(String mode) {
        if ("i2i".equals(mode)) return P2SI18n.tr("screen.p2s.wb.img.mode.i2i").getString();
        if ("agent".equals(mode)) return P2SI18n.tr("screen.p2s.wb.img.filter.agent").getString();
        if ("paste".equals(mode)) return P2SI18n.tr("screen.p2s.wb.img.mode.paste").getString();
        return P2SI18n.tr("screen.p2s.wb.img.mode.t2i").getString();
    }

    private static String shortModeTag(String mode) {
        if ("i2i".equals(mode)) return "图";
        if ("agent".equals(mode)) return "AI";
        return "文";
    }
}
