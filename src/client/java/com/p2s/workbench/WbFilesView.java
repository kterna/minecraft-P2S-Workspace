package com.p2s.workbench;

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
import com.p2s.screen.widget.P2SMultiLineTextEditor;
import com.p2s.screen.widget.P2SThemedEditBox;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Studio Stage 3: Workspace File Explorer & In-Place TOML Editor.
 * Groups files by folder, supports creating/renaming/deleting files, and lets users edit TOML
 * directly inside Studio and stage changes as pending patches via stage_workspace_file.
 */
public final class WbFilesView {
    private enum PromptMode { NONE, CREATE_FILE, RENAME_FILE }

    private static final class CachedToml {
        final String text;
        final String serverRevision;
        final String requestedRevision;

        CachedToml(String text, String serverRevision, String requestedRevision) {
            this.text = text;
            this.serverRevision = serverRevision == null ? "" : serverRevision;
            this.requestedRevision = requestedRevision == null ? "" : requestedRevision;
        }

        boolean matchesRevision(String expectedRev) {
            String rev = expectedRev == null ? "" : expectedRev;
            return rev.equals(requestedRevision) || rev.equals(serverRevision);
        }
    }

    private final Font font;
    private final P2SThemedEditBox promptBox;
    private final P2SMultiLineTextEditor inlineEditor;
    private final Set<String> collapsedFolders = new HashSet<>();
    private final Map<String, CachedToml> tomlCache = new HashMap<>();
    private final Set<String> loadingPaths = new HashSet<>();
    private final Map<String, Long> fetchFailedAtMs = new HashMap<>();

    private PromptMode promptMode = PromptMode.NONE;
    private boolean editing;
    private boolean saving;
    private String editingPath = "";
    private String editingBaseRevision = "";
    private String lastProjectId = "";
    private String statusMsg = "";
    private String statusColorField = "muted";
    private long lastCodeClickMs;

    private int treeScroll;
    private int treeMaxScroll;
    private int codeScroll;
    private int codeMaxScroll;

    private int treeX, treeY, treeW, treeH;
    private int codeX, codeY, codeW, codeH;
    private int codeBodyY, codeBodyH;

    private static final int MAX_INLINE_EDITOR_CHARS = 1_048_576;

    public WbFilesView(Font font) {
        this.font = font;
        this.promptBox = new P2SThemedEditBox(font, 0, 0, 120, 18, P2SI18n.tr("screen.p2s.workspace.path"));
        this.promptBox.setMaxLength(160);
        this.inlineEditor = new P2SMultiLineTextEditor(font);
        this.inlineEditor.setMaxLength(MAX_INLINE_EDITOR_CHARS);
    }

    public List<P2SThemedEditBox> widgets() {
        return P2SBackport.listOf(promptBox);
    }

    public boolean hasFocusedInput() {
        return (promptMode != PromptMode.NONE && P2SWidgetCompat.isVisible(promptBox) && P2SWidgetCompat.isFocused(promptBox))
                || (editing && inlineEditor.isFocused());
    }

    public void openPath(String path) {
        if (path == null || P2SBackport.isBlank(path)) {
            return;
        }
        editing = false;
        promptMode = PromptMode.NONE;
        if (ClientSessionState.setSelectedWorkspacePath(path)) {
            ClientServerBridge.sendSessionAction("session_select_workspace", path);
        }
        codeScroll = 0;
        fetchTomlAsync(path, true);
    }

    public void render(
            P2SGfx gfx,
            WbUi.Regions regions,
            int x,
            int y,
            int w,
            int h,
            double mx,
            double my
    ) {
        P2SWidgetCompat.setVisible(promptBox, false);
        String currentProjectId = ClientSessionState.getProjectId() == null ? "" : ClientSessionState.getProjectId();
        if (!currentProjectId.equals(lastProjectId)) {
            tomlCache.clear();
            loadingPaths.clear();
            fetchFailedAtMs.clear();
            editing = false;
            saving = false;
            editingPath = "";
            editingBaseRevision = "";
            lastProjectId = currentProjectId;
        }
        List<ClientSessionState.WorkspaceFileInfo> files = ClientSessionState.getWorkspaceFiles();
        String selectedPath = ClientSessionState.getSelectedWorkspacePath();
        if ((selectedPath == null || P2SBackport.isBlank(selectedPath)) && !files.isEmpty()) {
            selectedPath = files.get(0).path();
            ClientSessionState.setSelectedWorkspacePath(selectedPath);
        }

        int splitW = w < 380 ? Math.max(122, (int) (w * 0.37)) : Math.min(205, (int) (w * 0.36));
        treeX = x + 6;
        treeY = y + 6;
        treeW = splitW - 6;
        treeH = h - 12;

        codeX = x + splitW + 6;
        codeY = y + 6;
        codeW = Math.max(100, w - splitW - 12);
        codeH = h - 12;

        renderTreePane(gfx, regions, files, selectedPath, mx, my);
        renderCodePane(gfx, regions, selectedPath, files, mx, my);
    }

    private void renderTreePane(
            P2SGfx gfx,
            WbUi.Regions regions,
            List<ClientSessionState.WorkspaceFileInfo> files,
            String selectedPath,
            double mx,
            double my
    ) {
        WbUi.card(gfx, treeX, treeY, treeW, treeH, "panel", "line");
        int hdrH = 22;
        WbUi.cardHeader(gfx, treeX, treeY, treeW, hdrH);
        gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.files.tree_title").getString(), treeX + 7, treeY + 7, WbUi.c("text"), false);

        // Toolbar buttons (+, edit-rename, delete)
        int bw = 18;
        int rx = treeX + treeW - 5 - bw;
        boolean hasSel = selectedPath != null && !P2SBackport.isBlank(selectedPath);
        WbUi.button(gfx, regions, font, mx, my, rx, treeY + 3, bw, 16, null, WbIcons.Icon.CROSS,
                WbUi.ButtonStyle.DANGER, hasSel && ClientSessionState.hasProject(), false,
                P2SI18n.tr("screen.p2s.workspace.delete_short"), () -> deleteFile(selectedPath));
        rx -= bw + 3;
        WbUi.button(gfx, regions, font, mx, my, rx, treeY + 3, bw, 16, null, WbIcons.Icon.EDIT,
                WbUi.ButtonStyle.SECONDARY, hasSel && ClientSessionState.hasProject(), promptMode == PromptMode.RENAME_FILE,
                P2SI18n.tr("screen.p2s.workspace.rename_short"), () -> beginPrompt(PromptMode.RENAME_FILE, selectedPath));
        rx -= bw + 3;
        WbUi.button(gfx, regions, font, mx, my, rx, treeY + 3, bw, 16, null, WbIcons.Icon.PLUS,
                WbUi.ButtonStyle.PRIMARY, ClientSessionState.hasProject(), promptMode == PromptMode.CREATE_FILE,
                P2SI18n.tr("screen.p2s.workspace.new_file_short"), () -> beginPrompt(PromptMode.CREATE_FILE, ""));

        int curY = treeY + hdrH + 4;
        if (promptMode != PromptMode.NONE) {
            int pH = 40;
            WbUi.card(gfx, treeX + 4, curY, treeW - 8, pH, "inset", "accent");
            P2SWidgetCompat.setVisible(promptBox, true);
            P2SWidgetCompat.setX(promptBox, treeX + 8);
            P2SWidgetCompat.setY(promptBox, curY + 3);
            P2SWidgetCompat.setWidth(promptBox, Math.max(40, treeW - 16));
            promptBox.renderBox(gfx, (int) mx, (int) my, 0f);
            WbUi.button(gfx, regions, font, mx, my, treeX + 8, curY + 23, 44, 14,
                    P2SI18n.tr("screen.p2s.common.save").getString(),
                    null, WbUi.ButtonStyle.PRIMARY, !promptBox.getValue().trim().isEmpty(), false, null,
                    () -> submitPrompt(selectedPath));
            WbUi.button(gfx, regions, font, mx, my, treeX + 56, curY + 23, 44, 14,
                    P2SI18n.tr("screen.p2s.wb.cancel").getString(),
                    null, WbUi.ButtonStyle.GHOST, true, false, null, () -> promptMode = PromptMode.NONE);
            curY += pH + 4;
        }

        int listTop = curY;
        int listH = Math.max(20, treeY + treeH - listTop - 4);
        if (files.isEmpty()) {
            List<String> lines = WbUi.wrapLines(font, P2SI18n.tr("screen.p2s.wb.files.empty").getString(), treeW - 16);
            int ly = listTop + 8;
            for (String l : lines) {
                gfx.drawString(font, l, treeX + 8, ly, WbUi.c("faint"), false);
                ly += font.lineHeight + 2;
            }
            return;
        }

        List<TreeRow> rows = buildTreeRows(files);
        int rowH = 19;
        int totalH = rows.size() * rowH;
        treeMaxScroll = Math.max(0, totalH - listH);
        if (treeScroll > treeMaxScroll) treeScroll = treeMaxScroll;

        int clipBottom = treeY + treeH - 2;
        gfx.enableScissor(treeX + 1, listTop, treeX + treeW - 1, clipBottom);
        regions.pushClip(treeX + 1, listTop, treeW - 2, Math.max(0, clipBottom - listTop));
        int ry = listTop - treeScroll;
        for (TreeRow row : rows) {
            if (ry + rowH >= listTop && ry <= treeY + treeH) {
                if (row.folder() != null) {
                    boolean collapsed = collapsedFolders.contains(row.folder());
                    boolean hov = WbUi.isHovered(mx, my, treeX + 4, ry, treeW - 10, rowH - 1);
                    if (hov) {
                        WbUi.rect(gfx, treeX + 4, ry, treeW - 10, rowH - 1, WbUi.c("hover"));
                    }
                    String prefix = collapsed ? "▸ " : "▾ ";
                    WbIcons.draw(gfx, WbIcons.Icon.FOLDER, treeX + 6, ry + 5, WbUi.c("accent"));
                    gfx.drawString(font, WbUi.clip(font, prefix + row.folder(), treeW - 26), treeX + 18, ry + 5, WbUi.c("muted"), false);
                    regions.addClick(treeX + 4, ry, treeW - 10, rowH - 1, () -> {
                        if (collapsed) collapsedFolders.remove(row.folder());
                        else collapsedFolders.add(row.folder());
                    });
                } else {
                    ClientSessionState.WorkspaceFileInfo f = row.file();
                    boolean sel = f.path().equals(selectedPath);
                    boolean hov = WbUi.isHovered(mx, my, treeX + 4, ry, treeW - 10, rowH - 1);
                    int bg = sel ? WbUi.c("selected") : (hov ? WbUi.c("hover") : 0);
                    if ((bg >>> 24) != 0) {
                        WbUi.rect(gfx, treeX + 4, ry, treeW - 10, rowH - 1, bg);
                    }
                    if (sel) {
                        WbUi.rect(gfx, treeX + 4, ry + 1, 2, rowH - 3, WbUi.c("accent"));
                    }
                    int indent = f.path().contains("/") ? 16 : 6;
                    ItemStack icon = WbUi.hintBlockItem(f.path() + " " + f.summary());
                    gfx.renderItem(icon, treeX + indent, ry + 1);
                    String name = f.path().contains("/") ? f.path().substring(f.path().lastIndexOf('/') + 1) : f.path();
                    gfx.drawString(font, WbUi.clip(font, name, treeW - indent - 24), treeX + indent + 18, ry + 5,
                            sel ? WbUi.c("accent") : WbUi.c("text"), false);
                    regions.addClick(treeX + 4, ry, treeW - 10, rowH - 1, () -> openPath(f.path()));
                }
            }
            ry += rowH;
        }
        regions.popClip();
        gfx.disableScissor();
        WbUi.drawScrollbar(gfx, treeX + treeW - 4, listTop, listH, listH, totalH, treeScroll);
    }

    private void renderCodePane(
            P2SGfx gfx,
            WbUi.Regions regions,
            String selectedPath,
            List<ClientSessionState.WorkspaceFileInfo> files,
            double mx,
            double my
    ) {
        WbUi.card(gfx, codeX, codeY, codeW, codeH, "panel", "line");
        if (selectedPath == null || P2SBackport.isBlank(selectedPath)) {
            String hint = P2SI18n.tr("screen.p2s.wb.files.select_hint").getString();
            gfx.drawString(font, WbUi.clip(font, hint, codeW - 20), codeX + 12, codeY + 14, WbUi.c("faint"), false);
            return;
        }

        ClientSessionState.WorkspaceFileInfo info = null;
        for (ClientSessionState.WorkspaceFileInfo f : files) {
            if (f != null && selectedPath.equals(f.path())) {
                info = f;
                break;
            }
        }

        int hdrH = 26;
        WbUi.cardHeader(gfx, codeX, codeY, codeW, hdrH);

        boolean isEditingThis = editing && selectedPath.equals(editingPath);
        int rightCursor = codeX + codeW - 6;

        if (isEditingThis) {
            int saveW = 104;
            int cancelW = 46;
            rightCursor -= cancelW;
            WbUi.button(gfx, regions, font, mx, my, rightCursor, codeY + 4, cancelW, 18,
                    P2SI18n.tr("screen.p2s.wb.cancel").getString(),
                    null, WbUi.ButtonStyle.GHOST, !saving, false, null, () -> {
                        editing = false;
                        inlineEditor.setFocused(false);
                    });
            rightCursor -= saveW + 4;
            WbUi.button(gfx, regions, font, mx, my, rightCursor, codeY + 4, saveW, 18,
                    P2SI18n.tr("screen.p2s.wb.files.stage_save").getString(),
                    WbIcons.Icon.CHECK, WbUi.ButtonStyle.PRIMARY, !saving && !ClientAgentManager.isAgentRunning(), false, null,
                    () -> saveInlineEdits(selectedPath));
        } else {
            CachedToml cached = resolveCachedOrFetch(selectedPath);
            boolean canEdit = !ClientAgentManager.isAgentRunning() && cached != null;
            int editW = 68;
            rightCursor -= editW;
            WbUi.button(gfx, regions, font, mx, my, rightCursor, codeY + 4, editW, 18,
                    P2SI18n.tr("screen.p2s.wb.files.edit").getString(),
                    WbIcons.Icon.EDIT, WbUi.ButtonStyle.PRIMARY, canEdit, false, null,
                    () -> beginInlineEdit(selectedPath));
        }

        String badge = info != null && info.revision() != null ? info.revision() : "";
        String hdrTxt = selectedPath + (badge.isEmpty() ? "" : (" · " + badge));
        gfx.drawString(font, WbUi.clip(font, hdrTxt, Math.max(30, rightCursor - (codeX + 10) - 6)), codeX + 8, codeY + 9, WbUi.c("text"), false);

        int footH = statusMsg.isEmpty() ? 0 : 18;
        int bodyY = codeY + hdrH + 3;
        int bodyH = Math.max(40, codeH - hdrH - 6 - footH);
        codeBodyY = bodyY;
        codeBodyH = bodyH;

        if (isEditingThis) {
            inlineEditor.setBounds(codeX + 4, bodyY, codeW - 8, bodyH);
            inlineEditor.render(gfx);
        } else {
            CachedToml cached = resolveCachedOrFetch(selectedPath);
            String text = cached == null ? null : cached.text;
            if (text == null) {
                gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.review.loading").getString(), codeX + 10, bodyY + 10, WbUi.c("muted"), false);
            } else {
                String[] lines = text.replace("\r\n", "\n").split("\n", -1);
                int rowH = font.lineHeight + 3;
                int totalH = lines.length * rowH + 6;
                codeMaxScroll = Math.max(0, totalH - bodyH);
                if (codeScroll > codeMaxScroll) codeScroll = codeMaxScroll;

                gfx.enableScissor(codeX + 1, bodyY, codeX + codeW - 1, bodyY + bodyH);
                int ry = bodyY + 2 - codeScroll;
                int gutterW = 32;
                int gutterBg = WbUi.isLiquidGlass() ? WbUi.glassFill(WbUi.c("inset"), 54, 112) : WbUi.c("inset");
                WbUi.rect(gfx, codeX + 1, bodyY, gutterW, bodyH, gutterBg);
                gfx.fill(codeX + gutterW + 1, bodyY, codeX + gutterW + 2, bodyY + bodyH,
                        WbUi.isLiquidGlass() ? WbUi.glassDividerColor() : WbUi.c("line"));
                for (int i = 0; i < lines.length; i++) {
                    if (ry + rowH >= bodyY && ry <= bodyY + bodyH) {
                        gfx.drawString(font, Integer.toString(i + 1), codeX + 6, ry + 1, WbUi.c("faint"), false);
                        gfx.drawString(font, WbUi.clip(font, lines[i], codeW - gutterW - 16), codeX + gutterW + 7, ry + 1,
                                colorTomlLine(lines[i]), false);
                    }
                    ry += rowH;
                }
                gfx.disableScissor();
                WbUi.drawScrollbar(gfx, codeX + codeW - 4, bodyY, bodyH, bodyH, totalH, codeScroll);
                final String pathToEdit = selectedPath;
                regions.addClick(codeX + 2, bodyY, Math.max(0, codeW - 8), bodyH, () -> {
                    long now = System.currentTimeMillis();
                    if (now - lastCodeClickMs <= 420L && !ClientAgentManager.isAgentRunning()) {
                        lastCodeClickMs = 0L;
                        beginInlineEdit(pathToEdit);
                    } else {
                        lastCodeClickMs = now;
                    }
                });
            }
        }

        if (footH > 0) {
            int fy = codeY + codeH - footH;
            WbUi.rect(gfx, codeX + 1, fy, codeW - 2, footH - 1, WbUi.c("inset"));
            gfx.drawString(font, WbUi.clip(font, statusMsg, codeW - 16), codeX + 8, fy + 5, WbUi.c(statusColorField), false);
        }
    }

    private int colorTomlLine(String line) {
        String s = line.trim();
        if (s.startsWith("#")) return WbUi.c("faint");
        if (s.startsWith("[")) return WbUi.c("accent");
        if (s.contains("=")) return WbUi.c("info");
        return WbUi.c("text");
    }

    private void beginInlineEdit(String path) {
        CachedToml cached = resolveCachedOrFetch(path);
        String initial = cached == null ? null : cached.text;
        if (initial == null) {
            statusMsg = P2SI18n.tr("screen.p2s.wb.review.loading").getString();
            statusColorField = "warning";
            return;
        }
        if (initial.length() > MAX_INLINE_EDITOR_CHARS) {
            statusMsg = P2SI18n.tr("screen.p2s.wb.files.too_large", initial.length(), MAX_INLINE_EDITOR_CHARS).getString();
            statusColorField = "danger";
            return;
        }
        editingPath = path;
        editingBaseRevision = !P2SBackport.isBlank(cached.serverRevision) ? cached.serverRevision : effectiveRevision(path);
        editing = true;
        if (codeW > 12 && codeBodyH > 28) {
            inlineEditor.setBounds(codeX + 4, codeBodyY, codeW - 8, codeBodyH);
        }
        inlineEditor.setText(initial);
        inlineEditor.setFocused(true);
        statusMsg = P2SI18n.tr("screen.p2s.wb.files.editing_hint").getString();
        statusColorField = "info";
    }

    private void saveInlineEdits(String path) {
        if (saving) {
            return;
        }
        String baseRev = !P2SBackport.isBlank(editingBaseRevision) ? editingBaseRevision : effectiveRevision(path);
        String edited = inlineEditor.getText();
        JsonObject args = new JsonObject();
        args.addProperty("path", path);
        args.addProperty("workspace_toml", edited);
        if (!P2SBackport.isBlank(baseRev)) {
            args.addProperty("base_revision", baseRev);
        }
        args.addProperty("intent", "Inline edit in Studio Files");
        saving = true;
        statusMsg = P2SI18n.tr("screen.p2s.chat.context.status.saving_workspace").getString();
        statusColorField = "muted";

        ClientToolBridge.call("stage_workspace_file", args).whenComplete((res, ex) -> P2SClientLifecycleCompat.execute(Minecraft.getInstance(), () -> {
            saving = false;
            if (ex != null) {
                Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                statusMsg = cause.getMessage() == null ? "Save failed" : cause.getMessage();
                statusColorField = "danger";
                return;
            }
            if (res == null || !res.has("ok") || !res.get("ok").getAsBoolean()) {
                String err = res != null && res.has("error") ? res.get("error").getAsString() : "Save failed";
                statusMsg = err;
                statusColorField = "danger";
                return;
            }
            evictCacheForPath(path);
            String nextRev = res.has("staged_revision") && res.get("staged_revision").isJsonPrimitive()
                    && !P2SBackport.isBlank(res.get("staged_revision").getAsString())
                    ? res.get("staged_revision").getAsString()
                    : (res.has("revision") && res.get("revision").isJsonPrimitive()
                            ? res.get("revision").getAsString()
                            : effectiveRevision(path));
            tomlCache.put(pathKey(path), new CachedToml(edited, nextRev, nextRev));
            ClientSessionState.setWorkspaceFileToml(path, edited);
            editing = false;
            editingBaseRevision = "";
            inlineEditor.setFocused(false);
            statusMsg = P2SI18n.tr("screen.p2s.wb.files.staged_ok").getString();
            statusColorField = "success";
            ClientServerBridge.sendSessionAction("session_select_workspace", path);
        }));
    }

    private void beginPrompt(PromptMode mode, String selectedPath) {
        promptMode = mode;
        promptBox.setValue(mode == PromptMode.RENAME_FILE && selectedPath != null ? selectedPath : "parts/new_part.toml");
        P2SWidgetCompat.setFocused(promptBox, true);
    }

    private void submitPrompt(String selectedPath) {
        String val = promptBox.getValue().trim();
        if (val.isEmpty()) {
            return;
        }
        PromptMode mode = promptMode;
        promptMode = PromptMode.NONE;
        P2SWidgetCompat.setFocused(promptBox, false);
        if (mode == PromptMode.CREATE_FILE) {
            JsonObject args = new JsonObject();
            args.addProperty("path", val);
            args.addProperty("switchToNew", true);
            ClientToolBridge.call("create_workspace_file", args).thenAccept(res -> P2SClientLifecycleCompat.execute(Minecraft.getInstance(), () -> {
                if (res != null && res.has("ok") && res.get("ok").getAsBoolean()) {
                    statusMsg = P2SI18n.tr("screen.p2s.status.saved").getString();
                    statusColorField = "success";
                    openPath(val);
                } else {
                    statusMsg = res != null && res.has("error") ? res.get("error").getAsString() : "Create failed";
                    statusColorField = "danger";
                }
            }));
        } else if (mode == PromptMode.RENAME_FILE && selectedPath != null && !P2SBackport.isBlank(selectedPath)) {
            JsonObject args = new JsonObject();
            args.addProperty("path", selectedPath);
            args.addProperty("new_path", val);
            ClientToolBridge.call("rename_workspace_file", args).thenAccept(res -> P2SClientLifecycleCompat.execute(Minecraft.getInstance(), () -> {
                if (res != null && res.has("ok") && res.get("ok").getAsBoolean()) {
                    evictCacheForPath(selectedPath);
                    openPath(val);
                } else {
                    statusMsg = res != null && res.has("error") ? res.get("error").getAsString() : "Rename failed";
                    statusColorField = "danger";
                }
            }));
        }
    }

    private void deleteFile(String path) {
        if (path == null || P2SBackport.isBlank(path)) {
            return;
        }
        JsonObject args = new JsonObject();
        args.addProperty("path", path);
        ClientToolBridge.call("delete_workspace_file", args).thenAccept(res -> P2SClientLifecycleCompat.execute(Minecraft.getInstance(), () -> {
            if (res != null && res.has("ok") && res.get("ok").getAsBoolean()) {
                evictCacheForPath(path);
                if (path.equals(editingPath)) {
                    editing = false;
                    editingBaseRevision = "";
                }
                statusMsg = P2SI18n.tr("screen.p2s.wb.files.deleted").getString();
                statusColorField = "success";
            } else {
                statusMsg = res != null && res.has("error") ? res.get("error").getAsString() : "Delete failed";
                statusColorField = "danger";
            }
        }));
    }

    private String effectiveRevision(String path) {
        ClientSessionState.WorkspaceFileInfo wf = findInfo(path);
        if (wf == null) {
            return "";
        }
        return !P2SBackport.isBlank(wf.pendingRevision()) ? wf.pendingRevision() : (wf.revision() == null ? "" : wf.revision());
    }

    private String pathKey(String path) {
        String pid = ClientSessionState.getProjectId() == null ? "" : ClientSessionState.getProjectId();
        return pid + "|" + (path == null ? "" : path);
    }

    private void evictCacheForPath(String path) {
        if (path == null) {
            return;
        }
        String pKey = pathKey(path);
        tomlCache.remove(pKey);
        loadingPaths.remove(pKey);
        fetchFailedAtMs.remove(pKey);
    }

    private CachedToml resolveCachedOrFetch(String path) {
        String rev = effectiveRevision(path);
        String pKey = pathKey(path);
        CachedToml cached = tomlCache.get(pKey);
        if (cached != null && cached.matchesRevision(rev)) {
            return cached;
        }
        Long failedAt = fetchFailedAtMs.get(pKey);
        if (failedAt == null || (System.currentTimeMillis() - failedAt) > 1500L) {
            fetchTomlAsync(path, false);
        }
        return cached;
    }

    private void fetchTomlAsync(String path, boolean force) {
        if (path == null || P2SBackport.isBlank(path)) {
            return;
        }
        String expectedRev = effectiveRevision(path);
        String pKey = pathKey(path);
        if (!force && loadingPaths.contains(pKey)) {
            return;
        }
        loadingPaths.add(pKey);
        fetchFailedAtMs.remove(pKey);
        JsonObject args = new JsonObject();
        args.addProperty("path", path);
        args.addProperty("committed", false);
        // Use workspace_text (full untruncated TOML + exact staged_revision) instead of read_workspace_file's 12k preview.
        ClientToolBridge.call("workspace_text", args).whenComplete((res, ex) -> P2SClientLifecycleCompat.execute(Minecraft.getInstance(), () -> {
            loadingPaths.remove(pKey);
            if (ex != null) {
                fetchFailedAtMs.put(pKey, System.currentTimeMillis());
                Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                statusMsg = cause.getMessage() == null ? "Failed loading workspace file" : cause.getMessage();
                statusColorField = "danger";
                return;
            }
            if (res == null || (res.has("ok") && !res.get("ok").getAsBoolean())) {
                fetchFailedAtMs.put(pKey, System.currentTimeMillis());
                if (res != null && res.has("error") && res.get("error").isJsonPrimitive()) {
                    statusMsg = res.get("error").getAsString();
                    statusColorField = "danger";
                }
                return;
            }
            String toml = res.has("workspace_toml") && res.get("workspace_toml").isJsonPrimitive()
                    ? res.get("workspace_toml").getAsString()
                    : null;
            if (toml != null) {
                String returnedRev = "";
                if (res.has("staged_revision") && res.get("staged_revision").isJsonPrimitive()
                        && !P2SBackport.isBlank(res.get("staged_revision").getAsString())) {
                    returnedRev = res.get("staged_revision").getAsString();
                } else if (res.has("pending_revision") && res.get("pending_revision").isJsonPrimitive()
                        && !P2SBackport.isBlank(res.get("pending_revision").getAsString())) {
                    returnedRev = res.get("pending_revision").getAsString();
                } else if (res.has("revision") && res.get("revision").isJsonPrimitive()
                        && !P2SBackport.isBlank(res.get("revision").getAsString())) {
                    returnedRev = res.get("revision").getAsString();
                } else {
                    returnedRev = expectedRev;
                }
                tomlCache.put(pKey, new CachedToml(toml, returnedRev, expectedRev));
                ClientSessionState.setWorkspaceFileToml(path, toml);
            }
        }));
    }

    private ClientSessionState.WorkspaceFileInfo findInfo(String path) {
        for (ClientSessionState.WorkspaceFileInfo f : ClientSessionState.getWorkspaceFiles()) {
            if (f != null && path.equals(f.path())) return f;
        }
        return null;
    }

    private List<TreeRow> buildTreeRows(List<ClientSessionState.WorkspaceFileInfo> files) {
        List<ClientSessionState.WorkspaceFileInfo> rootFiles = new ArrayList<>();
        Map<String, List<ClientSessionState.WorkspaceFileInfo>> folders = new TreeMap<>();
        for (ClientSessionState.WorkspaceFileInfo f : files) {
            if (f == null || f.path() == null || P2SBackport.isBlank(f.path())) continue;
            int slash = f.path().lastIndexOf('/');
            if (slash < 0) {
                rootFiles.add(f);
            } else {
                String folder = f.path().substring(0, slash);
                folders.computeIfAbsent(folder, k -> new ArrayList<>()).add(f);
            }
        }
        List<TreeRow> rows = new ArrayList<>();
        for (Map.Entry<String, List<ClientSessionState.WorkspaceFileInfo>> entry : folders.entrySet()) {
            rows.add(new TreeRow(entry.getKey(), null));
            if (!collapsedFolders.contains(entry.getKey())) {
                for (ClientSessionState.WorkspaceFileInfo f : entry.getValue()) {
                    rows.add(new TreeRow(null, f));
                }
            }
        }
        for (ClientSessionState.WorkspaceFileInfo rf : rootFiles) {
            rows.add(new TreeRow(null, rf));
        }
        return rows;
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (promptMode != PromptMode.NONE) {
            if (keyCode == P2SInputCompat.KEY_ESCAPE) {
                promptMode = PromptMode.NONE;
                P2SWidgetCompat.setFocused(promptBox, false);
                return true;
            }
            if (P2SWidgetCompat.isFocused(promptBox)) {
                if (keyCode == P2SInputCompat.KEY_ENTER || keyCode == P2SInputCompat.KEY_KP_ENTER) {
                    submitPrompt(ClientSessionState.getSelectedWorkspacePath());
                    return true;
                }
                return P2SWidgetCompat.keyPressed(promptBox, keyCode, scanCode, modifiers);
            }
        }
        if (editing && inlineEditor.isFocused()) {
            if (P2SInputCompat.hasControlDown() && keyCode == 83) { // GLFW_KEY_S
                if (!saving && !ClientAgentManager.isAgentRunning() && !P2SBackport.isBlank(editingPath)) {
                    saveInlineEdits(editingPath);
                }
                return true;
            }
            if (keyCode == P2SInputCompat.KEY_ESCAPE) {
                editing = false;
                inlineEditor.setFocused(false);
                return true;
            }
            return inlineEditor.keyPressed(keyCode, modifiers);
        }
        return false;
    }

    public boolean charTyped(char ch, int modifiers) {
        if (promptMode != PromptMode.NONE && P2SWidgetCompat.isFocused(promptBox)) {
            return P2SWidgetCompat.charTyped(promptBox, ch, modifiers);
        }
        if (editing && inlineEditor.isFocused()) {
            return inlineEditor.charTyped(ch, modifiers);
        }
        return false;
    }

    public boolean mouseClicked(double mx, double my, int button) {
        if (editing && inlineEditor.mouseClicked(mx, my, button)) {
            P2SWidgetCompat.setFocused(promptBox, false);
            return true;
        }
        if (editing && button == P2SInputCompat.MOUSE_LEFT) {
            inlineEditor.setFocused(false);
        }
        return false;
    }

    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        return editing && inlineEditor.mouseDragged(mx, my, button);
    }

    public boolean mouseReleased(double mx, double my, int button) {
        return editing && inlineEditor.mouseReleased(mx, my, button);
    }

    public boolean mouseScrolled(double mx, double my, double deltaY) {
        if (mx >= treeX && mx < treeX + treeW && my >= treeY && my < treeY + treeH) {
            treeScroll = Math.max(0, Math.min(treeMaxScroll, treeScroll - (int) Math.round(deltaY * 18)));
            return true;
        }
        if (mx >= codeX && mx < codeX + codeW && my >= codeY && my < codeY + codeH) {
            if (editing) {
                return inlineEditor.mouseScrolled(mx, my, deltaY);
            }
            codeScroll = Math.max(0, Math.min(codeMaxScroll, codeScroll - (int) Math.round(deltaY * 22)));
            return true;
        }
        return false;
    }

    private static final class TreeRow {
        private final String folder;
        private final ClientSessionState.WorkspaceFileInfo file;

        private TreeRow(String folder, ClientSessionState.WorkspaceFileInfo file) {
            this.folder = folder;
            this.file = file;
        }

        public String folder() {
            return folder;
        }

        public ClientSessionState.WorkspaceFileInfo file() {
            return file;
        }
    }
}
