package com.p2s.workbench;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.p2s.ClientAgentManager;
import com.p2s.ClientServerBridge;
import com.p2s.ClientSessionState;
import com.p2s.ClientToolBridge;
import com.p2s.P2SBackport;
import com.p2s.P2SI18n;
import com.p2s.compat.P2SClientLifecycleCompat;
import com.p2s.compat.P2SGfx;
import com.p2s.compat.P2SInputCompat;
import com.p2s.compat.P2SWidgetCompat;
import com.p2s.preview.ClientPreviewStore;
import com.p2s.screen.widget.P2SThemedEditBox;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.world.item.ItemStack;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * Studio Stage 2: Pending Patch Review.
 * Displays pending file tabs with block ItemStack icons, 3-column structural stats, validation
 * warnings, colored unified LineDiff with clickable folded hunks, jump to workspace editor, and
 * sticky Apply / Discard-with-reason / Apply All controls.
 */
public final class WbReviewView {
    private static final class CachedDiff {
        private final String key;
        private final List<LineDiff.Row> rows;
        private final int added;
        private final int removed;
        private final String error;

        private CachedDiff(String key, List<LineDiff.Row> rows, int added, int removed, String error) {
            this.key = key;
            this.rows = rows;
            this.added = added;
            this.removed = removed;
            this.error = error;
        }

        public String key() {
            return key;
        }

        public List<LineDiff.Row> rows() {
            return rows;
        }

        public int added() {
            return added;
        }

        public int removed() {
            return removed;
        }

        public String error() {
            return error;
        }
    }

    private final Font font;
    private final P2SThemedEditBox discardReasonBox;
    private final Map<String, CachedDiff> diffCache = new HashMap<>();
    private final Set<String> loadingKeys = new HashSet<>();
    private final Set<Integer> expandedFolds = new HashSet<>();

    private boolean discardReasonOpen;
    private int scrollOffset;
    private int maxScroll;
    private int diffX, diffY, diffW, diffH;
    private String lastPath = "";

    public WbReviewView(Font font) {
        this.font = font;
        this.discardReasonBox = new P2SThemedEditBox(font, 0, 0, 120, 18, P2SI18n.tr("screen.p2s.wb.discard_reason"));
        this.discardReasonBox.setMaxLength(256);
        P2SWidgetCompat.setHint(this.discardReasonBox, P2SI18n.tr("screen.p2s.wb.discard_reason"));
    }

    public List<P2SThemedEditBox> widgets() {
        return P2SBackport.listOf(discardReasonBox);
    }

    public boolean hasFocusedInput() {
        return discardReasonOpen && P2SWidgetCompat.isVisible(discardReasonBox) && P2SWidgetCompat.isFocused(discardReasonBox);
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
            Runnable onBackToChat,
            Consumer<String> onOpenInFiles
    ) {
        P2SWidgetCompat.setVisible(discardReasonBox, false);

        List<String> pendingPaths = ClientSessionState.getPendingWorkspacePaths();
        if (pendingPaths.isEmpty()) {
            renderEmptyState(gfx, regions, x, y, w, h, mx, my, onBackToChat);
            return;
        }

        String activePath = ClientSessionState.getSelectedWorkspacePath();
        if (activePath == null || !pendingPaths.contains(activePath)) {
            activePath = pendingPaths.get(0);
            ClientSessionState.setSelectedWorkspacePath(activePath);
        }
        final String selectedPath = activePath;
        if (!selectedPath.equals(lastPath)) {
            lastPath = selectedPath;
            scrollOffset = 0;
            expandedFolds.clear();
        }

        int curY = y + 6;
        // File tabs strip
        curY += renderPendingFileTabs(gfx, regions, pendingPaths, selectedPath, x + 8, curY, w - 16, mx, my) + 6;

        ClientPreviewStore.FilePreview fp = ClientPreviewStore.file(selectedPath);
        JsonObject summaryObj = fp == null ? null : fp.summary();
        ClientSessionState.WorkspaceFileInfo wf = findInfo(selectedPath);

        // 3-column metrics summary card
        int metricsH = 42;
        renderMetricsCard(gfx, x + 8, curY, w - 16, metricsH, selectedPath, wf, summaryObj);
        curY += metricsH + 6;

        // Warnings banner if present
        List<String> warnings = extractWarnings(summaryObj);
        if (!warnings.isEmpty()) {
            int warnH = 16 + Math.min(2, warnings.size()) * (font.lineHeight + 1);
            WbUi.accentCard(gfx, x + 8, curY, w - 16, warnH, "inset", "warning");
            WbIcons.draw(gfx, WbIcons.Icon.WARNING, x + 16, curY + 5, WbUi.c("warning"));
            int wy = curY + 5;
            for (int i = 0; i < Math.min(2, warnings.size()); i++) {
                gfx.drawString(font, WbUi.clip(font, warnings.get(i), w - 42), x + 28, wy, WbUi.c("warning"), false);
                wy += font.lineHeight + 2;
            }
            curY += warnH + 6;
        }

        // Bottom sticky action bar height
        int footerH = discardReasonOpen ? 56 : 34;
        int footerY = y + h - footerH;

        // Diff viewer card
        diffX = x + 8;
        diffY = curY;
        diffW = w - 16;
        diffH = Math.max(60, footerY - diffY - 6);
        renderDiffCard(gfx, regions, selectedPath, wf, mx, my, onOpenInFiles);

        // Sticky decision bar
        renderActionFooter(gfx, regions, x + 8, footerY, w - 16, footerH - 4, pendingPaths.size(), selectedPath, mx, my);
    }

    private void renderEmptyState(
            P2SGfx gfx,
            WbUi.Regions regions,
            int x,
            int y,
            int w,
            int h,
            double mx,
            double my,
            Runnable onBackToChat
    ) {
        int cardW = Math.min(340, w - 32);
        int cardH = 110;
        int cx = x + (w - cardW) / 2;
        int cy = y + (h - cardH) / 2;
        WbUi.card(gfx, cx, cy, cardW, cardH, "panel", "line");
        WbIcons.draw(gfx, WbIcons.Icon.REVIEW, cx + (cardW - 18) / 2, cy + 16, 2, WbUi.c("muted"));
        String msg = P2SI18n.tr("screen.p2s.wb.review.empty").getString();
        gfx.drawString(font, msg, cx + (cardW - font.width(msg)) / 2, cy + 44, WbUi.c("text"), false);
        WbUi.button(gfx, regions, font, mx, my, cx + (cardW - 130) / 2, cy + 68, 130, 22,
                P2SI18n.tr("screen.p2s.wb.nav.chat").getString(),
                WbIcons.Icon.CHAT, WbUi.ButtonStyle.PRIMARY, true, false, null, onBackToChat);
    }

    private int renderPendingFileTabs(
            P2SGfx gfx,
            WbUi.Regions regions,
            List<String> paths,
            String selected,
            int x,
            int y,
            int w,
            double mx,
            double my
    ) {
        int rowH = 22;
        int cx = x;
        int cy = y;
        for (String p : paths) {
            String shortName = p.contains("/") ? p.substring(p.lastIndexOf('/') + 1) : p;
            ClientSessionState.WorkspaceFileInfo wf = findInfo(p);
            String delta = wf != null && wf.pendingChangedBlocks() > 0 ? " +" + wf.pendingChangedBlocks() : "";
            String txt = shortName + delta;
            int tabW = Math.min(w, Math.max(72, font.width(txt) + 30));
            if (cx + tabW > x + w && cx > x) {
                cx = x;
                cy += rowH + 4;
            }
            boolean act = p.equals(selected);
            boolean hov = WbUi.isHovered(mx, my, cx, cy, tabW, rowH);
            WbUi.box(gfx, cx, cy, tabW, rowH, act ? WbUi.c("selected") : (hov ? WbUi.c("raised") : WbUi.c("inset")),
                    act ? WbUi.c("accent") : WbUi.c("line"));
            ItemStack item = WbUi.hintBlockItem(wf == null ? p : (p + " " + wf.summary()));
            gfx.renderItem(item, cx + 4, cy + 3);
            gfx.drawString(font, WbUi.clip(font, txt, tabW - 26), cx + 22, cy + 7,
                    act ? WbUi.c("accent") : WbUi.c("text"), false);
            regions.addClick(cx, cy, tabW, rowH, () -> {
                if (ClientSessionState.setSelectedWorkspacePath(p)) {
                    ClientServerBridge.sendSessionAction("select_workspace_file", p);
                }
            });
            cx += tabW + 5;
        }
        return (cy - y) + rowH;
    }

    private void renderMetricsCard(
            P2SGfx gfx,
            int x,
            int y,
            int w,
            int h,
            String path,
            ClientSessionState.WorkspaceFileInfo wf,
            JsonObject summaryObj
    ) {
        WbUi.card(gfx, x, y, w, h, "inset", "line");
        int colW = w / 3;
        gfx.fill(x + colW, y + 6, x + colW + 1, y + h - 6, WbUi.c("line"));
        gfx.fill(x + colW * 2, y + 6, x + colW * 2 + 1, y + h - 6, WbUi.c("line"));

        // Col 1: File & Bounds / Summary
        String summaryTxt = ClientSessionState.getPendingSummary();
        if (P2SBackport.isBlank(summaryTxt) && wf != null) {
            summaryTxt = wf.summary();
        }
        gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.review.col_summary").getString(), x + 8, y + 6, WbUi.c("faint"), false);
        gfx.drawString(font, WbUi.clip(font, P2SBackport.isBlank(summaryTxt) ? path : summaryTxt, colW - 16), x + 8, y + 20, WbUi.c("text"), false);

        // Col 2: Changed Blocks
        int c2 = x + colW + 8;
        int changed = wf != null && wf.pendingChangedBlocks() > 0 ? wf.pendingChangedBlocks() : ClientSessionState.getPendingChangedBlocks();
        gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.review.col_blocks").getString(), c2, y + 6, WbUi.c("faint"), false);
        gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.review.blocks_delta", changed).getString(), c2, y + 20, WbUi.c("accent"), false);

        // Col 3: Risk Pill
        int c3 = x + colW * 2 + 8;
        String risk = extractRisk(summaryObj);
        if (P2SBackport.isBlank(risk)) {
            risk = ClientSessionState.getPendingRisk();
        }
        gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.review.col_risk").getString(), c3, y + 6, WbUi.c("faint"), false);
        String riskLabel = P2SBackport.isBlank(risk) ? "low" : risk;
        int riskCol = riskLabel.toLowerCase().contains("high") ? WbUi.c("danger")
                : (riskLabel.toLowerCase().contains("med") ? WbUi.c("warning") : WbUi.c("success"));
        WbUi.pill(gfx, font, c3, y + 19, riskLabel.toUpperCase(), riskCol, WbUi.c("panel"), riskCol);
    }

    private void renderDiffCard(
            P2SGfx gfx,
            WbUi.Regions regions,
            String path,
            ClientSessionState.WorkspaceFileInfo wf,
            double mx,
            double my,
            Consumer<String> onOpenInFiles
    ) {
        WbUi.card(gfx, diffX, diffY, diffW, diffH, "panel", "line");
        int hdrH = 22;
        WbUi.rect(gfx, diffX + 1, diffY + 1, diffW - 2, hdrH, WbUi.c("inset"));
        gfx.fill(diffX + 1, diffY + hdrH + 1, diffX + diffW - 1, diffY + hdrH + 2, WbUi.c("line"));

        String revKey = path + "|" + (wf == null ? "" : wf.revision()) + "|" + (wf == null ? "" : wf.pendingRevision());
        CachedDiff cached = diffCache.get(revKey);
        if (cached == null && !loadingKeys.contains(revKey)) {
            fetchDiffAsync(path, revKey);
        }

        int tx = diffX + 8;
        gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.review.diff").getString(), tx, diffY + 7, WbUi.c("text"), false);
        tx += font.width(P2SI18n.tr("screen.p2s.wb.review.diff").getString()) + 8;
        if (cached != null && cached.error().isEmpty()) {
            String addS = "+" + cached.added();
            String remS = "-" + cached.removed();
            gfx.drawString(font, addS, tx, diffY + 7, WbUi.c("diff-add-text"), false);
            tx += font.width(addS) + 6;
            gfx.drawString(font, remS, tx, diffY + 7, WbUi.c("diff-remove-text"), false);
        }

        int openW = 92;
        WbUi.button(gfx, regions, font, mx, my, diffX + diffW - openW - 6, diffY + 3, openW, 16,
                P2SI18n.tr("screen.p2s.wb.review.open_in_files").getString(),
                WbIcons.Icon.FILES, WbUi.ButtonStyle.GHOST, true, false, null, () -> onOpenInFiles.accept(path));

        int bodyY = diffY + hdrH + 2;
        int bodyH = diffH - hdrH - 3;
        if (cached == null) {
            gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.review.loading").getString(), diffX + 12, bodyY + 12, WbUi.c("muted"), false);
            return;
        }
        if (!cached.error().isEmpty()) {
            gfx.drawString(font, WbUi.clip(font, cached.error(), diffW - 24), diffX + 12, bodyY + 12, WbUi.c("danger"), false);
            return;
        }

        List<LineDiff.Row> rows = cached.rows();
        int rowH = font.lineHeight + 4;
        int displayedRowCount = 0;
        for (int i = 0; i < rows.size(); i++) {
            LineDiff.Row row = rows.get(i);
            displayedRowCount++;
            if (row.kind() == LineDiff.Kind.FOLD && expandedFolds.contains(i)) {
                displayedRowCount += row.hiddenRows().size();
            }
        }
        int totalH = displayedRowCount * rowH + 6;
        maxScroll = Math.max(0, totalH - bodyH);
        if (scrollOffset > maxScroll) {
            scrollOffset = maxScroll;
        }

        int clipBottom = diffY + diffH - 1;
        gfx.enableScissor(diffX + 1, bodyY, diffX + diffW - 1, clipBottom);
        regions.pushClip(diffX + 1, bodyY, diffW - 2, Math.max(0, clipBottom - bodyY));
        int ry = bodyY + 2 - scrollOffset;
        int gutterW = 48;
        for (int i = 0; i < rows.size(); i++) {
            LineDiff.Row row = rows.get(i);
            if (row.kind() == LineDiff.Kind.FOLD) {
                boolean expanded = expandedFolds.contains(i);
                if (ry + rowH >= bodyY && ry <= bodyY + bodyH) {
                    WbUi.rect(gfx, diffX + 1, ry, diffW - 6, rowH, WbUi.c("inset"));
                    String fTxt = (expanded ? "▾ " : "▸ ") + P2SI18n.tr("screen.p2s.wb.review.folded", row.folded()).getString();
                    gfx.drawString(font, fTxt, diffX + gutterW + 10, ry + 2, WbUi.c("faint"), false);
                    final int foldIdx = i;
                    regions.addClick(diffX + 1, ry, diffW - 6, rowH, () -> {
                        if (expanded) {
                            expandedFolds.remove(foldIdx);
                        } else {
                            expandedFolds.add(foldIdx);
                        }
                    });
                }
                ry += rowH;
                if (expanded) {
                    for (LineDiff.Row hidden : row.hiddenRows()) {
                        if (ry + rowH >= bodyY && ry <= bodyY + bodyH) {
                            renderDiffLine(gfx, hidden, ry, rowH, gutterW);
                        }
                        ry += rowH;
                    }
                }
            } else {
                if (ry + rowH >= bodyY && ry <= bodyY + bodyH) {
                    renderDiffLine(gfx, row, ry, rowH, gutterW);
                }
                ry += rowH;
            }
        }
        regions.popClip();
        gfx.disableScissor();
        WbUi.drawScrollbar(gfx, diffX + diffW - 4, bodyY + 1, bodyH - 2, bodyH, totalH, scrollOffset);
    }

    private void renderDiffLine(P2SGfx gfx, LineDiff.Row row, int ry, int rowH, int gutterW) {
        int rowBg;
        switch (row.kind()) {
            case ADD:
                rowBg = WbUi.c("diff-add-bg");
                break;
            case REMOVE:
                rowBg = WbUi.c("diff-remove-bg");
                break;
            default:
                rowBg = 0;
                break;
        }
        if ((rowBg >>> 24) != 0) {
            WbUi.rect(gfx, diffX + 1, ry, diffW - 6, rowH, rowBg);
        }
        String oldStr = row.oldLine() > 0 ? Integer.toString(row.oldLine()) : "";
        String newStr = row.newLine() > 0 ? Integer.toString(row.newLine()) : "";
        gfx.drawString(font, oldStr, diffX + 6, ry + 2, WbUi.c("faint"), false);
        gfx.drawString(font, newStr, diffX + 27, ry + 2, WbUi.c("faint"), false);
        gfx.fill(diffX + gutterW, ry, diffX + gutterW + 1, ry + rowH, WbUi.c("line"));

        String sign = row.kind() == LineDiff.Kind.ADD ? "+" : (row.kind() == LineDiff.Kind.REMOVE ? "-" : " ");
        int txtCol;
        switch (row.kind()) {
            case ADD:
                txtCol = WbUi.c("diff-add-text");
                break;
            case REMOVE:
                txtCol = WbUi.c("diff-remove-text");
                break;
            default:
                txtCol = WbUi.c("text");
                break;
        }
        gfx.drawString(font, sign, diffX + gutterW + 5, ry + 2, txtCol, false);
        gfx.drawString(font, WbUi.clip(font, row.text(), diffW - gutterW - 22), diffX + gutterW + 14, ry + 2, txtCol, false);
    }

    private void renderActionFooter(
            P2SGfx gfx,
            WbUi.Regions regions,
            int x,
            int y,
            int w,
            int h,
            int pendingCount,
            String selectedPath,
            double mx,
            double my
    ) {
        WbUi.card(gfx, x, y, w, h, "panel", "line");
        int btnY = y + h - 24;
        boolean busy = ClientAgentManager.isAgentRunning();

        if (discardReasonOpen) {
            P2SWidgetCompat.setVisible(discardReasonBox, true);
            P2SWidgetCompat.setX(discardReasonBox, x + 8);
            P2SWidgetCompat.setY(discardReasonBox, y + 5);
            P2SWidgetCompat.setWidth(discardReasonBox, Math.max(80, w - 16));
            discardReasonBox.renderBox(gfx, (int) mx, (int) my, 0f);

            String shortFile = selectedPath.contains("/") ? selectedPath.substring(selectedPath.lastIndexOf('/') + 1) : selectedPath;
            int confW = Math.min(w / 2, 130);
            WbUi.button(gfx, regions, font, mx, my, x + 8, btnY, confW, 19,
                    P2SI18n.tr("screen.p2s.wb.discard_confirm", shortFile).getString(),
                    WbIcons.Icon.CROSS, WbUi.ButtonStyle.DANGER, !busy, false, null, () -> {
                        String reason = discardReasonBox.getValue().trim();
                        discardReasonOpen = false;
                        discardReasonBox.setValue("");
                        P2SWidgetCompat.setFocused(discardReasonBox, false);
                        ClientAgentManager.submitPatchDiscard(reason);
                    });
            WbUi.button(gfx, regions, font, mx, my, x + 12 + confW, btnY, 56, 19,
                    P2SI18n.tr("screen.p2s.wb.cancel").getString(),
                    null, WbUi.ButtonStyle.SECONDARY, true, false, null, () -> {
                        discardReasonOpen = false;
                        P2SWidgetCompat.setFocused(discardReasonBox, false);
                    });
            return;
        }

        int applyW = Math.min(110, Math.max(76, w / 3));
        WbUi.button(gfx, regions, font, mx, my, x + 8, btnY, applyW, 20,
                P2SI18n.tr("screen.p2s.wb.apply").getString(),
                WbIcons.Icon.CHECK, WbUi.ButtonStyle.PRIMARY, !busy, false, null, ClientAgentManager::submitPatchApply);

        int discW = 64;
        WbUi.button(gfx, regions, font, mx, my, x + 12 + applyW, btnY, discW, 20,
                P2SI18n.tr("screen.p2s.wb.discard").getString(),
                WbIcons.Icon.CROSS, WbUi.ButtonStyle.DANGER, !busy, false, null, () -> {
                    discardReasonOpen = true;
                    P2SWidgetCompat.setFocused(discardReasonBox, true);
                });

        if (pendingCount > 1) {
            int allW = Math.min(126, w - 24 - applyW - discW);
            if (allW >= 64) {
                WbUi.button(gfx, regions, font, mx, my, x + w - allW - 8, btnY, allW, 20,
                        P2SI18n.tr("screen.p2s.wb.apply_all", pendingCount).getString(),
                        null, WbUi.ButtonStyle.ACCENT_OUTLINE, !busy, false, null, ClientAgentManager::submitPatchApplyAll);
            }
        }
    }

    private void fetchDiffAsync(String path, String cacheKey) {
        loadingKeys.add(cacheKey);
        JsonObject cArgs = new JsonObject();
        cArgs.addProperty("path", path);
        cArgs.addProperty("committed", true);

        JsonObject sArgs = new JsonObject();
        sArgs.addProperty("path", path);
        sArgs.addProperty("committed", false);

        // Use workspace_text (full untruncated TOML) so large files (>12KB) produce accurate diffs.
        CompletableFuture<JsonObject> committedFut = ClientToolBridge.call("workspace_text", cArgs);
        CompletableFuture<JsonObject> stagedFut = ClientToolBridge.call("workspace_text", sArgs);
        committedFut.thenCombine(stagedFut, (cRes, sRes) -> {
            String cToml = extractToml(cRes);
            String sToml = extractToml(sRes);
            List<LineDiff.Row> rows = LineDiff.diff(cToml, sToml, 3);
            int add = 0;
            int rem = 0;
            for (LineDiff.Row r : rows) {
                if (r.kind() == LineDiff.Kind.ADD) add++;
                else if (r.kind() == LineDiff.Kind.REMOVE) rem++;
            }
            return new CachedDiff(cacheKey, rows, add, rem, "");
        }).exceptionally(ex -> new CachedDiff(cacheKey, Collections.emptyList(), 0, 0, ex.getMessage()))
                .thenAccept(diff -> P2SClientLifecycleCompat.execute(Minecraft.getInstance(), () -> {
                    loadingKeys.remove(cacheKey);
                    diffCache.put(cacheKey, diff);
                }));
    }

    private static String extractToml(JsonObject payload) {
        if (payload == null) {
            return "";
        }
        if (payload.has("workspace_toml")) {
            return payload.get("workspace_toml").getAsString();
        }
        if (payload.has("state") && payload.get("state").isJsonObject()) {
            JsonObject st = payload.getAsJsonObject("state");
            if (st.has("workspace_toml")) {
                return st.get("workspace_toml").getAsString();
            }
        }
        return "";
    }

    private static ClientSessionState.WorkspaceFileInfo findInfo(String path) {
        for (ClientSessionState.WorkspaceFileInfo info : ClientSessionState.getWorkspaceFiles()) {
            if (info != null && path.equals(info.path())) {
                return info;
            }
        }
        return null;
    }

    private static String extractRisk(JsonObject summary) {
        if (summary != null && summary.has("risk")) {
            return summary.get("risk").getAsString();
        }
        return "";
    }

    private static List<String> extractWarnings(JsonObject summary) {
        if (summary == null || !summary.has("warnings") || !summary.get("warnings").isJsonArray()) {
            return Collections.emptyList();
        }
        java.util.ArrayList<String> out = new java.util.ArrayList<>();
        for (JsonElement e : summary.getAsJsonArray("warnings")) {
            if (e != null && e.isJsonPrimitive()) {
                out.add(e.getAsString());
            }
        }
        return out;
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (discardReasonOpen) {
            if (keyCode == P2SInputCompat.KEY_ESCAPE) {
                discardReasonOpen = false;
                P2SWidgetCompat.setFocused(discardReasonBox, false);
                return true;
            }
            if (P2SWidgetCompat.isFocused(discardReasonBox)) {
                if ((keyCode == P2SInputCompat.KEY_ENTER || keyCode == P2SInputCompat.KEY_KP_ENTER)
                        && !ClientAgentManager.isAgentRunning()) {
                    String reason = discardReasonBox.getValue().trim();
                    discardReasonOpen = false;
                    discardReasonBox.setValue("");
                    P2SWidgetCompat.setFocused(discardReasonBox, false);
                    ClientAgentManager.submitPatchDiscard(reason);
                    return true;
                }
                return P2SWidgetCompat.keyPressed(discardReasonBox, keyCode, scanCode, modifiers);
            }
        }
        return false;
    }

    public boolean charTyped(char ch, int modifiers) {
        return discardReasonOpen && P2SWidgetCompat.isFocused(discardReasonBox) && P2SWidgetCompat.charTyped(discardReasonBox, ch, modifiers);
    }

    public boolean mouseScrolled(double mx, double my, double deltaY) {
        if (mx < diffX || mx >= diffX + diffW || my < diffY || my >= diffY + diffH) {
            return false;
        }
        scrollOffset = Math.max(0, Math.min(maxScroll, scrollOffset - (int) Math.round(deltaY * 22)));
        return true;
    }
}
