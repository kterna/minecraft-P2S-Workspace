package com.p2s.workbench;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.p2s.ClientAgentManager;
import com.p2s.ClientSelectionManager;
import com.p2s.ClientSessionState;
import com.p2s.ClientToolBridge;
import com.p2s.P2SBackport;
import com.p2s.P2SI18n;
import com.p2s.compat.P2SClientLifecycleCompat;
import com.p2s.compat.P2SGfx;
import com.p2s.compat.P2SInputCompat;
import com.p2s.compat.P2SWidgetCompat;
import com.p2s.screen.widget.P2SThemedEditBox;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.core.BlockPos;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Studio Stage 4: Projects & Selection Workspace.
 * Combines searchable project management (open, create, rename) with a live 3D isometric
 * selection wireframe preview card on the right.
 */
public final class WbProjectsView {
    private static final class ProjectEntry {
        private final String id;
        private final String name;
        private final String description;
        private final long updatedAt;
        private final int workspaceCount;
        private final int ox;
        private final int oy;
        private final int oz;
        private final int sx;
        private final int sy;
        private final int sz;

        private ProjectEntry(
                String id,
                String name,
                String description,
                long updatedAt,
                int workspaceCount,
                int ox,
                int oy,
                int oz,
                int sx,
                int sy,
                int sz
        ) {
            this.id = id;
            this.name = name;
            this.description = description;
            this.updatedAt = updatedAt;
            this.workspaceCount = workspaceCount;
            this.ox = ox;
            this.oy = oy;
            this.oz = oz;
            this.sx = sx;
            this.sy = sy;
            this.sz = sz;
        }

        public String id() { return id; }
        public String name() { return name; }
        public String description() { return description; }
        public long updatedAt() { return updatedAt; }
        public int workspaceCount() { return workspaceCount; }
        public int ox() { return ox; }
        public int oy() { return oy; }
        public int oz() { return oz; }
        public int sx() { return sx; }
        public int sy() { return sy; }
        public int sz() { return sz; }
    }

    private final Font font;
    private final P2SThemedEditBox searchBox;
    private final P2SThemedEditBox createNameBox;
    private final P2SThemedEditBox createDescBox;
    private final P2SThemedEditBox renameBox;

    private final List<ProjectEntry> projects = new ArrayList<>();
    private String selectedProjectId = "";
    private String renamingId = "";
    private boolean rightCreateMode;
    private boolean loading;
    private boolean fetchedOnce;
    private String statusMsg = "";
    private String statusField = "muted";

    private int listScroll;
    private int listMaxScroll;
    private int listX, listY, listW, listH;

    public WbProjectsView(Font font) {
        this.font = font;
        this.searchBox = new P2SThemedEditBox(font, 0, 0, 120, 18, P2SI18n.tr("screen.p2s.wb.projects.search_hint"));
        this.searchBox.setMaxLength(120);
        P2SWidgetCompat.setHint(this.searchBox, P2SI18n.tr("screen.p2s.wb.projects.search_hint"));

        this.createNameBox = new P2SThemedEditBox(font, 0, 0, 120, 18, P2SI18n.tr("screen.p2s.projects.name_hint"));
        this.createNameBox.setMaxLength(80);
        P2SWidgetCompat.setHint(this.createNameBox, P2SI18n.tr("screen.p2s.projects.name_hint"));

        this.createDescBox = new P2SThemedEditBox(font, 0, 0, 120, 18, P2SI18n.tr("screen.p2s.projects.remark_hint"));
        this.createDescBox.setMaxLength(200);
        P2SWidgetCompat.setHint(this.createDescBox, P2SI18n.tr("screen.p2s.projects.remark_hint"));

        this.renameBox = new P2SThemedEditBox(font, 0, 0, 120, 16, P2SI18n.tr("screen.p2s.projects.name_hint"));
        this.renameBox.setMaxLength(80);
    }

    public List<P2SThemedEditBox> widgets() {
        return P2SBackport.listOf(searchBox, createNameBox, createDescBox, renameBox);
    }

    public boolean hasFocusedInput() {
        return (P2SWidgetCompat.isVisible(searchBox) && P2SWidgetCompat.isFocused(searchBox))
                || (P2SWidgetCompat.isVisible(createNameBox) && P2SWidgetCompat.isFocused(createNameBox))
                || (P2SWidgetCompat.isVisible(createDescBox) && P2SWidgetCompat.isFocused(createDescBox))
                || (P2SWidgetCompat.isVisible(renameBox) && P2SWidgetCompat.isFocused(renameBox));
    }

    public void onActivated() {
        if (!P2SBackport.isBlank(ClientSessionState.getProjectId())) {
            selectedProjectId = ClientSessionState.getProjectId();
        }
        refreshProjects();
    }

    public void refreshProjects() {
        if (loading) {
            return;
        }
        loading = true;
        fetchedOnce = true;
        ClientToolBridge.call("list_projects", new JsonObject()).thenAccept(res -> P2SClientLifecycleCompat.execute(Minecraft.getInstance(), () -> {
            loading = false;
            projects.clear();
            if (res == null || !res.has("ok") || !res.get("ok").getAsBoolean()) {
                statusMsg = res != null && res.has("error") ? res.get("error").getAsString()
                        : P2SI18n.tr("screen.p2s.projects.status.load_failed", "").getString();
                statusField = "danger";
                return;
            }
            if (res.has("projects") && res.get("projects").isJsonArray()) {
                JsonArray arr = res.getAsJsonArray("projects");
                for (JsonElement el : arr) {
                    if (el == null || !el.isJsonObject()) continue;
                    JsonObject o = el.getAsJsonObject();
                    JsonObject org = o.has("bounds_origin") && o.get("bounds_origin").isJsonObject()
                            ? o.getAsJsonObject("bounds_origin") : new JsonObject();
                    JsonObject sz = o.has("bounds_size") && o.get("bounds_size").isJsonObject()
                            ? o.getAsJsonObject("bounds_size") : new JsonObject();
                    projects.add(new ProjectEntry(
                            str(o, "id"),
                            str(o, "name"),
                            str(o, "description"),
                            numLong(o, "updated_at"),
                            numInt(o, "workspace_count"),
                            numInt(org, "x"), numInt(org, "y"), numInt(org, "z"),
                            numInt(sz, "x"), numInt(sz, "y"), numInt(sz, "z")
                    ));
                }
            }
            if ((selectedProjectId == null || P2SBackport.isBlank(selectedProjectId)
                    || projects.stream().noneMatch(p -> p.id().equals(selectedProjectId))) && !projects.isEmpty()) {
                String activeId = ClientSessionState.getProjectId();
                boolean hasActive = !P2SBackport.isBlank(activeId) && projects.stream().anyMatch(p -> p.id().equals(activeId));
                selectedProjectId = hasActive ? activeId : projects.get(0).id();
            }
        })).exceptionally(ex -> {
            P2SClientLifecycleCompat.execute(Minecraft.getInstance(), () -> {
                loading = false;
                statusMsg = ex.getMessage() == null ? "Failed" : ex.getMessage();
                statusField = "danger";
            });
            return null;
        });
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
            Runnable onOpenedToChat
    ) {
        if (!fetchedOnce) {
            refreshProjects();
        }
        P2SWidgetCompat.setVisible(searchBox, true);
        P2SWidgetCompat.setVisible(createNameBox, false);
        P2SWidgetCompat.setVisible(createDescBox, false);
        P2SWidgetCompat.setVisible(renameBox, false);

        int pad = 10;
        int colGap = 10;
        int rightW = Math.min(280, Math.max(195, (int) (w * 0.38)));
        int leftW = Math.max(160, w - pad * 2 - colGap - rightW);
        int rx = x + pad + leftW + colGap;

        renderListColumn(gfx, regions, x + pad, y + pad, leftW, h - pad * 2, mx, my, onOpenedToChat);
        renderRightColumn(gfx, regions, rx, y + pad, rightW, h - pad * 2, mx, my, onOpenedToChat);
    }

    private void renderListColumn(
            P2SGfx gfx,
            WbUi.Regions regions,
            int x,
            int y,
            int w,
            int h,
            double mx,
            double my,
            Runnable onOpenedToChat
    ) {
        WbUi.card(gfx, x, y, w, h, "panel", "line");

        // Header + Refresh
        int hdrH = 26;
        WbUi.rect(gfx, x + 1, y + 1, w - 2, hdrH, WbUi.c("inset"));
        gfx.fill(x + 1, y + hdrH + 1, x + w - 1, y + hdrH + 2, WbUi.c("line"));
        gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.projects.list_title").getString(), x + 8, y + 9, WbUi.c("text"), false);
        WbUi.button(gfx, regions, font, mx, my, x + w - 58, y + 4, 52, 18,
                P2SI18n.tr("screen.p2s.wb.projects.refresh").getString(),
                null, WbUi.ButtonStyle.SECONDARY, !loading, false, null, this::refreshProjects);

        // Search input row
        int sy = y + hdrH + 6;
        WbIcons.draw(gfx, WbIcons.Icon.SEARCH, x + 10, sy + 5, WbUi.c("muted"));
        P2SWidgetCompat.setX(searchBox, x + 24);
        P2SWidgetCompat.setY(searchBox, sy);
        P2SWidgetCompat.setWidth(searchBox, Math.max(40, w - 32));
        searchBox.renderBox(gfx, (int) mx, (int) my, 0f);

        int footH = statusMsg.isEmpty() ? 0 : 18;
        listX = x + 6;
        listY = sy + 24;
        listW = w - 12;
        listH = Math.max(40, y + h - listY - 6 - footH);

        String query = searchBox.getValue().trim().toLowerCase(Locale.ROOT);
        List<ProjectEntry> filtered = new ArrayList<>();
        for (ProjectEntry p : projects) {
            if (query.isEmpty()
                    || p.name().toLowerCase(Locale.ROOT).contains(query)
                    || p.description().toLowerCase(Locale.ROOT).contains(query)
                    || p.id().toLowerCase(Locale.ROOT).contains(query)) {
                filtered.add(p);
            }
        }

        int cardH = 52;
        int gap = 6;
        int totalH = Math.max(1, filtered.size()) * (cardH + gap);
        listMaxScroll = Math.max(0, totalH - listH);
        if (listScroll > listMaxScroll) listScroll = listMaxScroll;

        gfx.enableScissor(listX, listY, listX + listW, listY + listH);
        regions.pushClip(listX, listY, listW, listH);
        if (filtered.isEmpty()) {
            String empty = P2SI18n.tr(loading ? "screen.p2s.wb.review.loading" : "screen.p2s.wb.projects.empty").getString();
            gfx.drawString(font, empty, listX + 6, listY + 12, WbUi.c("faint"), false);
        } else {
            String currentId = ClientSessionState.getProjectId();
            int cy = listY - listScroll;
            for (ProjectEntry entry : filtered) {
                if (cy + cardH >= listY && cy <= listY + listH) {
                    boolean active = entry.id().equals(currentId);
                    boolean inspected = !rightCreateMode && entry.id().equals(selectedProjectId);
                    boolean editingName = entry.id().equals(renamingId);
                    boolean hov = WbUi.isHovered(mx, my, listX, cy, listW - 6, cardH);

                    if (active) {
                        WbUi.accentCard(gfx, listX, cy, listW - 6, cardH, "selected", inspected ? "focus" : "accent");
                    } else if (inspected) {
                        WbUi.accentCard(gfx, listX, cy, listW - 6, cardH, "raised", "focus");
                    } else {
                        WbUi.card(gfx, listX, cy, listW - 6, cardH, hov ? "raised" : "inset", hov ? "focus" : "line");
                    }
                    if (!editingName) {
                        // Clicking card body selects project to inspect details; only explicit Open button opens it.
                        regions.addClick(listX, cy, listW - 6, cardH, () -> {
                            selectedProjectId = entry.id();
                            rightCreateMode = false;
                        });
                    }

                    int rowRight = listX + listW - 12;
                    if (editingName) {
                        P2SWidgetCompat.setVisible(renameBox, true);
                        P2SWidgetCompat.setX(renameBox, listX + 8);
                        P2SWidgetCompat.setY(renameBox, cy + 6);
                        P2SWidgetCompat.setWidth(renameBox, Math.max(50, listW - 116));
                        renameBox.renderBox(gfx, (int) mx, (int) my, 0f);
                        WbUi.button(gfx, regions, font, mx, my, rowRight - 88, cy + 6, 42, 16,
                                P2SI18n.tr("screen.p2s.common.save").getString(),
                                null, WbUi.ButtonStyle.PRIMARY, !renameBox.getValue().trim().isEmpty(), false, null,
                                () -> submitRename(entry));
                        WbUi.button(gfx, regions, font, mx, my, rowRight - 42, cy + 6, 42, 16,
                                P2SI18n.tr("screen.p2s.wb.cancel").getString(),
                                null, WbUi.ButtonStyle.GHOST, true, false, null, () -> renamingId = "");
                    } else {
                        int btnOpenW = 46;
                        int btnRenW = 46;
                        WbUi.button(gfx, regions, font, mx, my, rowRight - btnOpenW, cy + 6, btnOpenW, 18,
                                P2SI18n.tr(active ? "screen.p2s.wb.projects.current" : "screen.p2s.common.open").getString(),
                                null, active ? WbUi.ButtonStyle.ACCENT_OUTLINE : WbUi.ButtonStyle.PRIMARY,
                                !loading, active, null, () -> openProject(entry, onOpenedToChat));
                        WbUi.button(gfx, regions, font, mx, my, rowRight - btnOpenW - 4 - btnRenW, cy + 6, btnRenW, 18,
                                P2SI18n.tr("screen.p2s.common.rename").getString(),
                                null, WbUi.ButtonStyle.GHOST, !loading, false, null, () -> {
                                    renamingId = entry.id();
                                    renameBox.setValue(entry.name());
                                    P2SWidgetCompat.setFocused(renameBox, true);
                                });

                        int nameMax = Math.max(30, (rowRight - btnOpenW - btnRenW - 14) - (listX + 8));
                        gfx.drawString(font, WbUi.clip(font, entry.name(), nameMax), listX + 8, cy + 8,
                                active ? WbUi.c("accent") : WbUi.c("text"), false);
                    }

                    String bbox = entry.sx() + "×" + entry.sy() + "×" + entry.sz()
                            + " @(" + entry.ox() + "," + entry.oy() + "," + entry.oz() + ")"
                            + " · " + entry.workspaceCount() + " files";
                    gfx.drawString(font, WbUi.clip(font, bbox, listW - 22), listX + 8, cy + 25, WbUi.c("muted"), false);

                    String desc = P2SBackport.isBlank(entry.description()) ? formatTime(entry.updatedAt()) : entry.description();
                    gfx.drawString(font, WbUi.clip(font, desc, listW - 22), listX + 8, cy + 37, WbUi.c("faint"), false);
                }
                cy += cardH + gap;
            }
        }
        regions.popClip();
        gfx.disableScissor();
        WbUi.drawScrollbar(gfx, listX + listW - 4, listY, listH, listH, totalH, listScroll);

        if (footH > 0) {
            int fy = y + h - footH;
            WbUi.rect(gfx, x + 1, fy, w - 2, footH - 1, WbUi.c("inset"));
            gfx.drawString(font, WbUi.clip(font, statusMsg, w - 16), x + 8, fy + 5, WbUi.c(statusField), false);
        }
    }

    private ProjectEntry findInspectedProject() {
        if (projects.isEmpty()) {
            return null;
        }
        for (ProjectEntry p : projects) {
            if (p.id().equals(selectedProjectId)) {
                return p;
            }
        }
        String currentId = ClientSessionState.getProjectId();
        for (ProjectEntry p : projects) {
            if (p.id().equals(currentId)) {
                return p;
            }
        }
        return projects.get(0);
    }

    private void renderRightColumn(
            P2SGfx gfx,
            WbUi.Regions regions,
            int x,
            int y,
            int w,
            int h,
            double mx,
            double my,
            Runnable onOpenedToChat
    ) {
        WbUi.card(gfx, x, y, w, h, "panel", "line");
        int hdrH = 26;
        WbUi.rect(gfx, x + 1, y + 1, w - 2, hdrH, WbUi.c("inset"));
        gfx.fill(x + 1, y + hdrH + 1, x + w - 1, y + hdrH + 2, WbUi.c("line"));

        ProjectEntry inspected = findInspectedProject();
        boolean showCreate = rightCreateMode || inspected == null;
        List<String> modes = P2SBackport.listOf(
                P2SI18n.tr("screen.p2s.wb.projects.detail_tab").getString(),
                P2SI18n.tr("screen.p2s.wb.projects.create_tab").getString()
        );
        WbUi.drawSegmented(gfx, regions, font, mx, my, x + 6, y + 4, w - 12, 18, modes, showCreate ? 1 : 0, idx -> {
            rightCreateMode = (idx == 1);
            if (!rightCreateMode && P2SBackport.isBlank(selectedProjectId) && inspected != null) {
                selectedProjectId = inspected.id();
            }
        });

        if (showCreate) {
            renderCreateContent(gfx, regions, x, y + hdrH + 8, w, h - hdrH - 8, mx, my, onOpenedToChat);
        } else {
            renderDetailContent(gfx, regions, x, y + hdrH + 8, w, h - hdrH - 8, inspected, mx, my, onOpenedToChat);
        }
    }

    private void renderDetailContent(
            P2SGfx gfx,
            WbUi.Regions regions,
            int x,
            int y,
            int w,
            int h,
            ProjectEntry entry,
            double mx,
            double my,
            Runnable onOpenedToChat
    ) {
        String currentId = ClientSessionState.getProjectId();
        boolean active = entry.id().equals(currentId);
        int curY = y;

        // 3D Isometric wireframe preview sized to project bounds
        int cubeBoxH = Math.min(108, Math.max(72, h / 3));
        WbUi.card(gfx, x + 8, curY, w - 16, cubeBoxH, "inset", active ? "accent" : "line");
        int rx = Math.max(22, Math.min((w - 60) / 2, 40));
        int ry = Math.max(10, rx / 2);
        int hz = Math.max(22, Math.min(cubeBoxH - ry * 2 - 20, 44));
        WbUi.drawIsoCube(gfx, x + w / 2, curY + cubeBoxH / 2 + 4, rx, ry, hz, true);

        long volume = (long) Math.max(1, entry.sx()) * Math.max(1, entry.sy()) * Math.max(1, entry.sz());
        String dimTag = entry.sx() + " × " + entry.sy() + " × " + entry.sz() + " (" + volume + " blk)";
        gfx.drawString(font, WbUi.clip(font, dimTag, w - 26), x + 12, curY + cubeBoxH - 13,
                active ? WbUi.c("accent") : WbUi.c("info"), false);
        curY += cubeBoxH + 8;

        // Project Name + Current badge
        int pillW = active ? font.width(P2SI18n.tr("screen.p2s.wb.projects.current").getString()) + 12 : 0;
        gfx.drawString(font, WbUi.clip(font, entry.name(), Math.max(40, w - 20 - pillW)), x + 8, curY,
                active ? WbUi.c("accent") : WbUi.c("text"), false);
        if (active) {
            WbUi.pill(gfx, font, x + w - 8 - pillW, curY - 2,
                    P2SI18n.tr("screen.p2s.wb.projects.current").getString(),
                    WbUi.c("accent"), WbUi.c("selected"), WbUi.c("accent"));
        }
        curY += font.lineHeight + 6;

        // Metadata fields
        String idLine = "ID: " + entry.id();
        String originLine = P2SI18n.tr("screen.p2s.wb.projects.detail_coords",
                entry.ox() + ", " + entry.oy() + ", " + entry.oz(),
                (entry.ox() + entry.sx() - 1) + ", " + (entry.oy() + entry.sy() - 1) + ", " + (entry.oz() + entry.sz() - 1)).getString();
        String wsLine = P2SI18n.tr("screen.p2s.wb.projects.detail_meta",
                entry.workspaceCount(), formatTimeFull(entry.updatedAt())).getString();

        gfx.drawString(font, WbUi.clip(font, idLine, w - 16), x + 8, curY, WbUi.c("faint"), false);
        curY += font.lineHeight + 3;
        gfx.drawString(font, WbUi.clip(font, originLine, w - 16), x + 8, curY, WbUi.c("muted"), false);
        curY += font.lineHeight + 3;
        gfx.drawString(font, WbUi.clip(font, wsLine, w - 16), x + 8, curY, WbUi.c("muted"), false);
        curY += font.lineHeight + 6;

        // Multi-line description box
        int footBtnH = 26;
        int descH = Math.max(28, (y + h - footBtnH - 6) - curY);
        WbUi.card(gfx, x + 8, curY, w - 16, descH, "inset", "line");
        String descText = P2SBackport.isBlank(entry.description())
                ? P2SI18n.tr("screen.p2s.wb.projects.detail_no_desc").getString()
                : entry.description();
        List<String> wrapped = WbUi.wrapLines(font, descText, Math.max(40, w - 26));
        int ty = curY + 5;
        for (String line : wrapped) {
            if (ty + font.lineHeight > curY + descH - 4) break;
            gfx.drawString(font, line, x + 13, ty, P2SBackport.isBlank(entry.description()) ? WbUi.c("faint") : WbUi.c("text"), false);
            ty += font.lineHeight + 2;
        }

        // Explicit Action Buttons (Open button actually opens the project!)
        int by = y + h - 26;
        int renW = 64;
        int openW = Math.max(70, w - 16 - renW - 6);
        String openLabel = P2SI18n.tr(active ? "screen.p2s.wb.projects.enter_chat" : "screen.p2s.wb.projects.open_btn").getString();
        WbUi.button(gfx, regions, font, mx, my, x + 8, by, openW, 20,
                openLabel, WbIcons.Icon.CHECK, active ? WbUi.ButtonStyle.ACCENT_OUTLINE : WbUi.ButtonStyle.PRIMARY,
                !loading, false, null, () -> openProject(entry, onOpenedToChat));
        WbUi.button(gfx, regions, font, mx, my, x + 14 + openW, by, renW, 20,
                P2SI18n.tr("screen.p2s.common.rename").getString(),
                null, WbUi.ButtonStyle.SECONDARY, !loading, false, null, () -> {
                    renamingId = entry.id();
                    renameBox.setValue(entry.name());
                    P2SWidgetCompat.setFocused(renameBox, true);
                });
    }

    private void renderCreateContent(
            P2SGfx gfx,
            WbUi.Regions regions,
            int x,
            int y,
            int w,
            int h,
            double mx,
            double my,
            Runnable onOpenedToChat
    ) {
        P2SWidgetCompat.setVisible(createNameBox, true);
        P2SWidgetCompat.setVisible(createDescBox, true);

        BlockPos p1 = ClientSelectionManager.getPos1();
        BlockPos p2 = ClientSelectionManager.getPos2();
        boolean complete = p1 != null && p2 != null;

        int curY = y;
        // 3D Isometric selection wireframe canvas
        int cubeBoxH = Math.min(110, Math.max(76, h / 3));
        WbUi.card(gfx, x + 8, curY, w - 16, cubeBoxH, "inset", complete ? "accent" : "line");

        int sx = complete ? Math.abs(p1.getX() - p2.getX()) + 1 : 0;
        int sy = complete ? Math.abs(p1.getY() - p2.getY()) + 1 : 0;
        int sz = complete ? Math.abs(p1.getZ() - p2.getZ()) + 1 : 0;
        int rx = Math.max(22, Math.min((w - 60) / 2, 40));
        int ry = Math.max(10, rx / 2);
        int hz = Math.max(22, Math.min(cubeBoxH - ry * 2 - 20, 44));
        WbUi.drawIsoCube(gfx, x + w / 2, curY + cubeBoxH / 2 + 4, rx, ry, hz, complete);

        String tag = complete
                ? (sx + " × " + sy + " × " + sz + " (" + ((long) sx * sy * sz) + " blk)")
                : P2SI18n.tr("screen.p2s.wb.projects.no_selection").getString();
        gfx.drawString(font, WbUi.clip(font, tag, w - 26), x + 12, curY + cubeBoxH - 13,
                complete ? WbUi.c("accent") : WbUi.c("faint"), false);
        curY += cubeBoxH + 8;

        // Coordinates summary
        String pos1Str = "Pos1: " + (p1 == null ? "-" : (p1.getX() + ", " + p1.getY() + ", " + p1.getZ()));
        String pos2Str = "Pos2: " + (p2 == null ? "-" : (p2.getX() + ", " + p2.getY() + ", " + p2.getZ()));
        gfx.drawString(font, WbUi.clip(font, pos1Str, w - 16), x + 8, curY, WbUi.c("muted"), false);
        curY += font.lineHeight + 2;
        gfx.drawString(font, WbUi.clip(font, pos2Str, w - 16), x + 8, curY, WbUi.c("muted"), false);
        curY += font.lineHeight + 8;

        // Name & Description form
        gfx.drawString(font, P2SI18n.tr("screen.p2s.projects.name").getString(), x + 8, curY, WbUi.c("faint"), false);
        curY += font.lineHeight + 3;
        P2SWidgetCompat.setX(createNameBox, x + 8);
        P2SWidgetCompat.setY(createNameBox, curY);
        P2SWidgetCompat.setWidth(createNameBox, Math.max(40, w - 16));
        createNameBox.renderBox(gfx, (int) mx, (int) my, 0f);
        curY += 24;

        gfx.drawString(font, P2SI18n.tr("screen.p2s.projects.remark").getString(), x + 8, curY, WbUi.c("faint"), false);
        curY += font.lineHeight + 3;
        P2SWidgetCompat.setX(createDescBox, x + 8);
        P2SWidgetCompat.setY(createDescBox, curY);
        P2SWidgetCompat.setWidth(createDescBox, Math.max(40, w - 16));
        createDescBox.renderBox(gfx, (int) mx, (int) my, 0f);
        curY += 26;

        int clearW = 54;
        int gap = 4;
        int actionW = Math.max(58, (w - 16 - clearW - gap * 2) / 2);
        WbUi.button(gfx, regions, font, mx, my, x + 8, curY, actionW, 20,
                P2SI18n.tr("screen.p2s.projects.create").getString(),
                WbIcons.Icon.PLUS, WbUi.ButtonStyle.PRIMARY, complete && !loading, false, null,
                () -> createProject(onOpenedToChat, false));
        WbUi.button(gfx, regions, font, mx, my, x + 8 + actionW + gap, curY, actionW, 20,
                P2SI18n.tr("screen.p2s.projects.import_area").getString(),
                WbIcons.Icon.FOLDER, WbUi.ButtonStyle.SECONDARY, complete && !loading, false,
                P2SI18n.tr("screen.p2s.projects.import_area_tip"),
                () -> createProject(onOpenedToChat, true));
        WbUi.button(gfx, regions, font, mx, my, x + 8 + (actionW + gap) * 2, curY, clearW, 20,
                P2SI18n.tr("screen.p2s.wb.projects.clear_sel").getString(),
                null, WbUi.ButtonStyle.SECONDARY, p1 != null || p2 != null, false, null,
                ClientSelectionManager::clearSelection);
    }

    private void createProject(Runnable onOpenedToChat, boolean importWorld) {
        if (ClientSelectionManager.getPos1() == null || ClientSelectionManager.getPos2() == null) {
            statusMsg = P2SI18n.tr("screen.p2s.projects.status.selection_required").getString();
            statusField = "warning";
            return;
        }
        JsonObject args = new JsonObject();
        String name = createNameBox.getValue().trim();
        String desc = createDescBox.getValue().trim();
        if (!P2SBackport.isBlank(name)) args.addProperty("name", name);
        if (!P2SBackport.isBlank(desc)) args.addProperty("description", desc);
        if (importWorld) args.addProperty("import_world", true);
        loading = true;
        ClientToolBridge.call("create_project", args).thenAccept(res -> P2SClientLifecycleCompat.execute(Minecraft.getInstance(), () -> {
            loading = false;
            if (res == null || !res.has("ok") || !res.get("ok").getAsBoolean()) {
                statusMsg = res != null && res.has("error") ? res.get("error").getAsString() : "Create failed";
                statusField = "danger";
                return;
            }
            createNameBox.setValue("");
            createDescBox.setValue("");
            ClientAgentManager.onProjectChanged();
            refreshProjects();
            if (onOpenedToChat != null) onOpenedToChat.run();
        }));
    }

    private void openProject(ProjectEntry entry, Runnable onOpenedToChat) {
        JsonObject args = new JsonObject();
        args.addProperty("id", entry.id());
        loading = true;
        ClientToolBridge.call("open_project", args).thenAccept(res -> P2SClientLifecycleCompat.execute(Minecraft.getInstance(), () -> {
            loading = false;
            if (res == null || !res.has("ok") || !res.get("ok").getAsBoolean()) {
                statusMsg = res != null && res.has("error") ? res.get("error").getAsString() : "Open failed";
                statusField = "danger";
                return;
            }
            ClientAgentManager.onProjectChanged();
            statusMsg = P2SI18n.tr("screen.p2s.projects.status.opened", entry.name()).getString();
            statusField = "success";
            if (onOpenedToChat != null) onOpenedToChat.run();
        }));
    }

    private void submitRename(ProjectEntry entry) {
        String nextName = renameBox.getValue().trim();
        if (nextName.isEmpty()) return;
        renamingId = "";
        P2SWidgetCompat.setFocused(renameBox, false);
        JsonObject args = new JsonObject();
        args.addProperty("id", entry.id());
        args.addProperty("name", nextName);
        args.addProperty("description", entry.description());
        loading = true;
        ClientToolBridge.call("rename_project", args).thenAccept(res -> P2SClientLifecycleCompat.execute(Minecraft.getInstance(), () -> {
            loading = false;
            if (res == null || !res.has("ok") || !res.get("ok").getAsBoolean()) {
                statusMsg = res != null && res.has("error") ? res.get("error").getAsString() : "Rename failed";
                statusField = "danger";
                return;
            }
            statusMsg = P2SI18n.tr("screen.p2s.projects.status.renamed", nextName).getString();
            statusField = "success";
            refreshProjects();
        }));
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!P2SBackport.isBlank(renamingId) && P2SWidgetCompat.isVisible(renameBox) && P2SWidgetCompat.isFocused(renameBox)) {
            if (keyCode == P2SInputCompat.KEY_ESCAPE) {
                renamingId = "";
                P2SWidgetCompat.setFocused(renameBox, false);
                return true;
            }
            return P2SWidgetCompat.keyPressed(renameBox, keyCode, scanCode, modifiers);
        }
        if (P2SWidgetCompat.isVisible(searchBox) && P2SWidgetCompat.isFocused(searchBox)) return P2SWidgetCompat.keyPressed(searchBox, keyCode, scanCode, modifiers);
        if (P2SWidgetCompat.isVisible(createNameBox) && P2SWidgetCompat.isFocused(createNameBox)) return P2SWidgetCompat.keyPressed(createNameBox, keyCode, scanCode, modifiers);
        if (P2SWidgetCompat.isVisible(createDescBox) && P2SWidgetCompat.isFocused(createDescBox)) return P2SWidgetCompat.keyPressed(createDescBox, keyCode, scanCode, modifiers);
        return false;
    }

    public boolean charTyped(char ch, int modifiers) {
        if (!P2SBackport.isBlank(renamingId) && P2SWidgetCompat.isVisible(renameBox) && P2SWidgetCompat.isFocused(renameBox)) return P2SWidgetCompat.charTyped(renameBox, ch, modifiers);
        if (P2SWidgetCompat.isVisible(searchBox) && P2SWidgetCompat.isFocused(searchBox)) return P2SWidgetCompat.charTyped(searchBox, ch, modifiers);
        if (P2SWidgetCompat.isVisible(createNameBox) && P2SWidgetCompat.isFocused(createNameBox)) return P2SWidgetCompat.charTyped(createNameBox, ch, modifiers);
        if (P2SWidgetCompat.isVisible(createDescBox) && P2SWidgetCompat.isFocused(createDescBox)) return P2SWidgetCompat.charTyped(createDescBox, ch, modifiers);
        return false;
    }

    public boolean mouseScrolled(double mx, double my, double deltaY) {
        if (mx < listX || mx >= listX + listW || my < listY || my >= listY + listH) {
            return false;
        }
        listScroll = Math.max(0, Math.min(listMaxScroll, listScroll - (int) Math.round(deltaY * 22)));
        return true;
    }

    private static String str(JsonObject o, String key) {
        JsonElement el = o.get(key);
        return el != null && el.isJsonPrimitive() ? el.getAsString() : "";
    }

    private static int numInt(JsonObject o, String key) {
        JsonElement el = o.get(key);
        return el != null && el.isJsonPrimitive() ? el.getAsInt() : 0;
    }

    private static long numLong(JsonObject o, String key) {
        JsonElement el = o.get(key);
        return el != null && el.isJsonPrimitive() ? el.getAsLong() : 0L;
    }

    private static String formatTime(long ms) {
        if (ms <= 0) return "";
        try {
            return new SimpleDateFormat("MM-dd HH:mm").format(new Date(ms));
        } catch (Exception e) {
            return "";
        }
    }

    private static String formatTimeFull(long ms) {
        if (ms <= 0) return "-";
        try {
            return new SimpleDateFormat("yyyy-MM-dd HH:mm").format(new Date(ms));
        } catch (Exception e) {
            return "-";
        }
    }
}
