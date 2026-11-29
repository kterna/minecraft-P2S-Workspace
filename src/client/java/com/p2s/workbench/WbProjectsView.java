package com.p2s.workbench;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.p2s.ClientAgentManager;
import com.p2s.ClientSelectionManager;
import com.p2s.ClientSessionState;
import com.p2s.ClientToolBridge;
import com.p2s.P2SI18n;
import com.p2s.screen.widget.P2SThemedEditBox;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import org.lwjgl.glfw.GLFW;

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
    private record ProjectEntry(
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
    }

    private final Font font;
    private final P2SThemedEditBox searchBox;
    private final P2SThemedEditBox createNameBox;
    private final P2SThemedEditBox createDescBox;
    private final P2SThemedEditBox renameBox;

    private final List<ProjectEntry> projects = new ArrayList<>();
    private String renamingId = "";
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
        this.searchBox.setHint(P2SI18n.tr("screen.p2s.wb.projects.search_hint"));

        this.createNameBox = new P2SThemedEditBox(font, 0, 0, 120, 18, P2SI18n.tr("screen.p2s.projects.name_hint"));
        this.createNameBox.setMaxLength(80);
        this.createNameBox.setHint(P2SI18n.tr("screen.p2s.projects.name_hint"));

        this.createDescBox = new P2SThemedEditBox(font, 0, 0, 120, 18, P2SI18n.tr("screen.p2s.projects.remark_hint"));
        this.createDescBox.setMaxLength(200);
        this.createDescBox.setHint(P2SI18n.tr("screen.p2s.projects.remark_hint"));

        this.renameBox = new P2SThemedEditBox(font, 0, 0, 120, 16, P2SI18n.tr("screen.p2s.projects.name_hint"));
        this.renameBox.setMaxLength(80);
    }

    public List<P2SThemedEditBox> widgets() {
        return List.of(searchBox, createNameBox, createDescBox, renameBox);
    }

    public boolean hasFocusedInput() {
        return searchBox.isFocused() || createNameBox.isFocused() || createDescBox.isFocused() || renameBox.isFocused();
    }

    public void onActivated() {
        refreshProjects();
    }

    public void refreshProjects() {
        if (loading) {
            return;
        }
        loading = true;
        fetchedOnce = true;
        ClientToolBridge.call("list_projects", new JsonObject()).thenAccept(res -> Minecraft.getInstance().execute(() -> {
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
        })).exceptionally(ex -> {
            Minecraft.getInstance().execute(() -> {
                loading = false;
                statusMsg = ex.getMessage() == null ? "Failed" : ex.getMessage();
                statusField = "danger";
            });
            return null;
        });
    }

    public void render(
            GuiGraphics gfx,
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
        searchBox.setVisible(true);
        createNameBox.setVisible(true);
        createDescBox.setVisible(true);
        renameBox.setVisible(false);

        int pad = 10;
        int colGap = 10;
        int rightW = Math.min(280, Math.max(195, (int) (w * 0.38)));
        int leftW = Math.max(160, w - pad * 2 - colGap - rightW);
        int rx = x + pad + leftW + colGap;

        renderListColumn(gfx, regions, x + pad, y + pad, leftW, h - pad * 2, mx, my, onOpenedToChat);
        renderCreateColumn(gfx, regions, rx, y + pad, rightW, h - pad * 2, mx, my, onOpenedToChat);
    }

    private void renderListColumn(
            GuiGraphics gfx,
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
        searchBox.setX(x + 24);
        searchBox.setY(sy);
        searchBox.setWidth(Math.max(40, w - 32));
        searchBox.render(gfx, (int) mx, (int) my, 0f);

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
        if (filtered.isEmpty()) {
            String empty = P2SI18n.tr(loading ? "screen.p2s.wb.review.loading" : "screen.p2s.wb.projects.empty").getString();
            gfx.drawString(font, empty, listX + 6, listY + 12, WbUi.c("faint"), false);
        } else {
            String currentId = ClientSessionState.getProjectId();
            int cy = listY - listScroll;
            for (ProjectEntry entry : filtered) {
                if (cy + cardH >= listY && cy <= listY + listH) {
                    boolean active = entry.id().equals(currentId);
                    boolean editingName = entry.id().equals(renamingId);
                    boolean hov = WbUi.isHovered(mx, my, listX, cy, listW - 6, cardH);

                    if (active) {
                        WbUi.accentCard(gfx, listX, cy, listW - 6, cardH, "selected", "accent");
                    } else {
                        WbUi.card(gfx, listX, cy, listW - 6, cardH, hov ? "raised" : "inset", hov ? "focus" : "line");
                    }
                    if (!editingName) {
                        // Add row click BEFORE child buttons so inner buttons take priority in reverse Z-order hit testing.
                        regions.addClick(listX, cy, listW - 6, cardH, () -> {
                            if (!loading) {
                                openProject(entry, onOpenedToChat);
                            }
                        });
                    }

                    int rowRight = listX + listW - 12;
                    if (editingName) {
                        renameBox.setVisible(true);
                        renameBox.setX(listX + 8);
                        renameBox.setY(cy + 6);
                        renameBox.setWidth(Math.max(50, listW - 116));
                        renameBox.render(gfx, (int) mx, (int) my, 0f);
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
                                    renameBox.setFocused(true);
                                });

                        int nameMax = Math.max(30, (rowRight - btnOpenW - btnRenW - 14) - (listX + 8));
                        gfx.drawString(font, WbUi.clip(font, entry.name(), nameMax), listX + 8, cy + 8,
                                active ? WbUi.c("accent") : WbUi.c("text"), false);
                    }

                    String bbox = entry.sx() + "×" + entry.sy() + "×" + entry.sz()
                            + " @(" + entry.ox() + "," + entry.oy() + "," + entry.oz() + ")"
                            + " · " + entry.workspaceCount() + " files";
                    gfx.drawString(font, WbUi.clip(font, bbox, listW - 22), listX + 8, cy + 25, WbUi.c("muted"), false);

                    String desc = entry.description().isBlank() ? formatTime(entry.updatedAt()) : entry.description();
                    gfx.drawString(font, WbUi.clip(font, desc, listW - 22), listX + 8, cy + 37, WbUi.c("faint"), false);
                }
                cy += cardH + gap;
            }
        }
        gfx.disableScissor();
        WbUi.drawScrollbar(gfx, listX + listW - 4, listY, listH, listH, totalH, listScroll);

        if (footH > 0) {
            int fy = y + h - footH;
            WbUi.rect(gfx, x + 1, fy, w - 2, footH - 1, WbUi.c("inset"));
            gfx.drawString(font, WbUi.clip(font, statusMsg, w - 16), x + 8, fy + 5, WbUi.c(statusField), false);
        }
    }

    private void renderCreateColumn(
            GuiGraphics gfx,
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
        gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.projects.create_title").getString(), x + 8, y + 9, WbUi.c("text"), false);

        BlockPos p1 = ClientSelectionManager.getPos1();
        BlockPos p2 = ClientSelectionManager.getPos2();
        boolean complete = p1 != null && p2 != null;

        int curY = y + hdrH + 8;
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
        createNameBox.setX(x + 8);
        createNameBox.setY(curY);
        createNameBox.setWidth(Math.max(40, w - 16));
        createNameBox.render(gfx, (int) mx, (int) my, 0f);
        curY += 24;

        gfx.drawString(font, P2SI18n.tr("screen.p2s.projects.remark").getString(), x + 8, curY, WbUi.c("faint"), false);
        curY += font.lineHeight + 3;
        createDescBox.setX(x + 8);
        createDescBox.setY(curY);
        createDescBox.setWidth(Math.max(40, w - 16));
        createDescBox.render(gfx, (int) mx, (int) my, 0f);
        curY += 26;

        int clearW = 68;
        int createW = Math.max(70, w - 16 - clearW - 6);
        WbUi.button(gfx, regions, font, mx, my, x + 8, curY, createW, 20,
                P2SI18n.tr("screen.p2s.projects.create").getString(),
                WbIcons.Icon.PLUS, WbUi.ButtonStyle.PRIMARY, complete && !loading, false, null,
                () -> createProject(onOpenedToChat));
        WbUi.button(gfx, regions, font, mx, my, x + 14 + createW, curY, clearW, 20,
                P2SI18n.tr("screen.p2s.wb.projects.clear_sel").getString(),
                null, WbUi.ButtonStyle.SECONDARY, p1 != null || p2 != null, false, null,
                ClientSelectionManager::clearSelection);
    }

    private void createProject(Runnable onOpenedToChat) {
        if (ClientSelectionManager.getPos1() == null || ClientSelectionManager.getPos2() == null) {
            statusMsg = P2SI18n.tr("screen.p2s.projects.status.selection_required").getString();
            statusField = "warning";
            return;
        }
        JsonObject args = new JsonObject();
        String name = createNameBox.getValue().trim();
        String desc = createDescBox.getValue().trim();
        if (!name.isBlank()) args.addProperty("name", name);
        if (!desc.isBlank()) args.addProperty("description", desc);
        loading = true;
        ClientToolBridge.call("create_project", args).thenAccept(res -> Minecraft.getInstance().execute(() -> {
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
        ClientToolBridge.call("open_project", args).thenAccept(res -> Minecraft.getInstance().execute(() -> {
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
        JsonObject args = new JsonObject();
        args.addProperty("id", entry.id());
        args.addProperty("name", nextName);
        args.addProperty("description", entry.description());
        loading = true;
        ClientToolBridge.call("rename_project", args).thenAccept(res -> Minecraft.getInstance().execute(() -> {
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
        if (renameBox.isFocused()) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                renamingId = "";
                return true;
            }
            return renameBox.keyPressed(keyCode, scanCode, modifiers);
        }
        if (searchBox.isFocused()) return searchBox.keyPressed(keyCode, scanCode, modifiers);
        if (createNameBox.isFocused()) return createNameBox.keyPressed(keyCode, scanCode, modifiers);
        if (createDescBox.isFocused()) return createDescBox.keyPressed(keyCode, scanCode, modifiers);
        return false;
    }

    public boolean charTyped(char ch, int modifiers) {
        if (renameBox.isFocused()) return renameBox.charTyped(ch, modifiers);
        if (searchBox.isFocused()) return searchBox.charTyped(ch, modifiers);
        if (createNameBox.isFocused()) return createNameBox.charTyped(ch, modifiers);
        if (createDescBox.isFocused()) return createDescBox.charTyped(ch, modifiers);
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
}
