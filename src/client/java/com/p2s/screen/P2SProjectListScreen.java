package com.p2s.screen;

import com.p2s.screen.widget.P2SFlatButton;
import com.p2s.screen.widget.P2SThemedEditBox;
import com.p2s.screen.widget.ThemePaint;

import static com.p2s.screen.widget.ThemePaint.color;

import com.p2s.ClientAgentManager;
import com.p2s.ClientSelectionManager;
import com.p2s.ClientToolBridge;
import com.p2s.P2SI18n;
import com.p2s.compat.P2SGfx;
import com.p2s.compat.P2SScreenBase;
import com.p2s.compat.P2SWidgetCompat;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import com.p2s.compat.P2SInputCompat;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

public class P2SProjectListScreen extends P2SScreenBase {
    private static final int MAX_VISIBLE_ROWS = 10;
    private static final int ROW_HEIGHT = 22;
    private static final int BUTTON_WIDTH = 50;
    private static final int INPUT_HEIGHT = 20;
    private static final int INPUT_GAP = 8;

    private final Screen parent;
    private final List<Button> rowButtons = new ArrayList<>();
    private final List<Button> openButtons = new ArrayList<>();
    private List<ProjectEntry> projects = new ArrayList<>();
    private EditBox nameInput;
    private EditBox descriptionInput;
    private Button createButton;
    private Button importButton;
    private Button renameButton;
    private String selectedProjectId = "";
    private int scroll = 0;
    private int visibleRows = MAX_VISIBLE_ROWS;
    private boolean loading = false;
    private Component statusText = P2SI18n.empty();
    private String statusColor = "muted";

    public P2SProjectListScreen(Screen parent) {
        super(P2SI18n.tr("screen.p2s.projects.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        super.init();
        String nameDraft = nameInput == null ? "" : nameInput.getValue();
        String descriptionDraft = descriptionInput == null ? "" : descriptionInput.getValue();

        p2sClearWidgets();
        rowButtons.clear();
        openButtons.clear();

        int panelWidth = getPanelWidth();
        int left = (this.width - panelWidth) / 2;
        int labelY = 72;
        int inputY = 84;
        int inputWidth = (panelWidth - INPUT_GAP) / 2;
        int listTop = 116;
        visibleRows = Math.max(4, Math.min(MAX_VISIBLE_ROWS, (this.height - listTop - 56) / (ROW_HEIGHT + 2)));
        int listWidth = panelWidth - BUTTON_WIDTH - 12;

        nameInput = new P2SThemedEditBox(this.font, left, inputY, inputWidth, INPUT_HEIGHT, P2SI18n.tr("screen.p2s.projects.name"));
        nameInput.setMaxLength(120);
        nameInput.setValue(nameDraft);
        P2SWidgetCompat.setHint(nameInput, P2SI18n.tr("screen.p2s.projects.name_hint"));
        p2sAddRenderableWidget(nameInput);

        descriptionInput = new P2SThemedEditBox(this.font, left + inputWidth + INPUT_GAP, inputY, panelWidth - inputWidth - INPUT_GAP, INPUT_HEIGHT, P2SI18n.tr("screen.p2s.projects.remark"));
        descriptionInput.setMaxLength(240);
        descriptionInput.setValue(descriptionDraft);
        P2SWidgetCompat.setHint(descriptionInput, P2SI18n.tr("screen.p2s.projects.remark_hint"));
        p2sAddRenderableWidget(descriptionInput);

        for (int i = 0; i < visibleRows; i++) {
            int rowY = listTop + i * (ROW_HEIGHT + 2);
            final int row = i;

            Button rowBtn = P2SFlatButton.themed(P2SI18n.empty(), btn -> selectProject(row))
                    .bounds(left, rowY, listWidth, ROW_HEIGHT)
                    .build();
            rowButtons.add(rowBtn);
            p2sAddRenderableWidget(rowBtn);

            Button openBtn = P2SFlatButton.themed(P2SI18n.tr("screen.p2s.common.open"), btn -> openProject(row))
                    .bounds(left + listWidth + 4, rowY, BUTTON_WIDTH, ROW_HEIGHT)
                    .build();
            openButtons.add(openBtn);
            p2sAddRenderableWidget(openBtn);
        }

        int bottomY = listTop + visibleRows * (ROW_HEIGHT + 2) + 4;
        p2sAddRenderableWidget(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.common.up"), btn -> {
            if (scroll > 0) {
                scroll--;
                refreshRows();
            }
        }).bounds(left, bottomY, 50, 20).build());

        p2sAddRenderableWidget(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.common.down"), btn -> {
            int maxScroll = maxScroll();
            if (scroll < maxScroll) {
                scroll++;
                refreshRows();
            }
        }).bounds(left + 56, bottomY, 60, 20).build());

        createButton = p2sAddRenderableWidget(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.projects.create"), btn -> createProject(false))
                .bounds(left + 122, bottomY, 80, 20).build());

        importButton = p2sAddRenderableWidget(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.projects.import_area"), btn -> createProject(true))
                .bounds(left + 206, bottomY, 88, 20).build());

        renameButton = p2sAddRenderableWidget(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.common.rename"), btn -> renameProject())
                .bounds(left + 298, bottomY, 72, 20).build());

        p2sAddRenderableWidget(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.common.refresh"), btn -> loadProjects())
                .bounds(left + 374, bottomY, 56, 20).build());

        p2sAddRenderableWidget(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.common.back"), btn -> onClose())
                .bounds(left + panelWidth - 60, bottomY, 60, 20).build());

        refreshRows();
        loadProjects();
        setInitialFocus(nameInput);

        com.p2s.compat.P2SWidgetCompat.setFocused(nameInput, true);
    }

    private int getPanelWidth() {
        return Math.min(720, this.width - 40);
    }

    private int maxScroll() {
        return Math.max(0, projects.size() - visibleRows);
    }

    private void loadProjects() {
        loading = true;
        statusText = P2SI18n.tr("screen.p2s.projects.status.loading");
        statusColor = "muted";
        refreshRows();
        ClientToolBridge.call("list_projects", new JsonObject())
                .thenAccept(result -> {
                    List<ProjectEntry> loaded = new ArrayList<>();
                    JsonArray items = result.has("projects") && result.get("projects").isJsonArray()
                            ? result.getAsJsonArray("projects")
                            : new JsonArray();
                    for (JsonElement element : items) {
                        if (element == null || !element.isJsonObject()) {
                            continue;
                        }
                        JsonObject obj = element.getAsJsonObject();
                        JsonObject origin = obj.has("bounds_origin") && obj.get("bounds_origin").isJsonObject()
                                ? obj.get("bounds_origin").getAsJsonObject()
                                : new JsonObject();
                        JsonObject size = obj.has("bounds_size") && obj.get("bounds_size").isJsonObject()
                                ? obj.get("bounds_size").getAsJsonObject()
                                : new JsonObject();
                        loaded.add(new ProjectEntry(
                                getString(obj, "id"),
                                getString(obj, "name"),
                                getString(obj, "description"),
                                getLong(obj, "updated_at"),
                                getInt(obj, "workspace_count"),
                                getInt(origin, "x"),
                                getInt(origin, "y"),
                                getInt(origin, "z"),
                                getInt(size, "x"),
                                getInt(size, "y"),
                                getInt(size, "z")
                        ));
                    }
                    Minecraft mc = this.minecraft;
                    if (mc != null) {
                        com.p2s.compat.P2SClientLifecycleCompat.execute(mc, () -> {
                            projects = loaded;
                            loading = false;
                            scroll = Math.min(scroll, maxScroll());
                            ProjectEntry selected = findSelectedProject();
                            if (selected == null) {
                                selectedProjectId = "";
                            } else {
                                if (nameInput != null) {
                                    nameInput.setValue(selected.name());
                                }
                                if (descriptionInput != null) {
                                    descriptionInput.setValue(selected.description());
                                }
                            }
                            statusText = result.has("warning_key") || result.has("warning")
                                    ? P2SI18n.resolvePayload(result, "warning_key", "warning_args", "warning")
                                    : P2SI18n.empty();
                            statusColor = result.has("warning_key") || result.has("warning") ? "warning" : "muted";
                            refreshRows();
                        });
                    }
                })
                .exceptionally(ex -> {
                    Minecraft mc = this.minecraft;
                    if (mc != null) {
                        com.p2s.compat.P2SClientLifecycleCompat.execute(mc, () -> {
                            loading = false;
                            statusText = P2SI18n.tr("screen.p2s.projects.status.load_failed", shortError(ex.getMessage()));
                            statusColor = "danger";
                            refreshRows();
                        });
                    }
                    return null;
                });
    }

    private void selectProject(int row) {
        int idx = scroll + row;
        if (idx < 0 || idx >= projects.size()) {
            return;
        }
        ProjectEntry entry = projects.get(idx);
        selectedProjectId = entry.id();
        if (nameInput != null) {
            nameInput.setValue(entry.name());
            com.p2s.compat.P2SWidgetCompat.setFocused(nameInput, true);
        }
        if (descriptionInput != null) {
            descriptionInput.setValue(entry.description());
        }
        refreshRows();
    }

    private void renameProject() {
        ProjectEntry entry = findSelectedProject();
        if (entry == null) {
            return;
        }
        JsonObject args = new JsonObject();
        args.addProperty("id", entry.id());
        args.addProperty("name", nameInput == null ? "" : nameInput.getValue().trim());
        args.addProperty("description", descriptionInput == null ? "" : descriptionInput.getValue().trim());

        loading = true;
        statusText = P2SI18n.tr("screen.p2s.projects.status.renaming", entry.name());
        statusColor = "muted";
        refreshRows();

        ClientToolBridge.call("rename_project", args)
                .thenAccept(result -> {
                    Minecraft mc = this.minecraft;
                    if (mc != null) {
                        com.p2s.compat.P2SClientLifecycleCompat.execute(mc, () -> {
                            loading = false;
                            if (!isToolOk(result)) {
                                statusText = resolveToolError(result, "screen.p2s.projects.status.rename_failed");
                                statusColor = "danger";
                                refreshRows();
                                return;
                            }
                            String updatedName = getString(result, "name");
                            String updatedDescription = getString(result, "description");
                            if (nameInput != null) {
                                nameInput.setValue(updatedName);
                            }
                            if (descriptionInput != null) {
                                descriptionInput.setValue(updatedDescription);
                            }
                            List<ProjectEntry> updated = new ArrayList<>();
                            for (ProjectEntry project : projects) {
                                if (project != null && project.id().equals(entry.id())) {
                                    updated.add(new ProjectEntry(
                                            project.id(),
                                            updatedName,
                                            updatedDescription,
                                            System.currentTimeMillis(),
                                            project.workspaceCount(),
                                            project.originX(),
                                            project.originY(),
                                            project.originZ(),
                                            project.sizeX(),
                                            project.sizeY(),
                                            project.sizeZ()
                                    ));
                                } else {
                                    updated.add(project);
                                }
                            }
                            projects = updated;
                            statusText = P2SI18n.tr("screen.p2s.projects.status.renamed", updatedName);
                            statusColor = "success";
                            refreshRows();
                        });
                    }
                })
                .exceptionally(ex -> {
                    Minecraft mc = this.minecraft;
                    if (mc != null) {
                        com.p2s.compat.P2SClientLifecycleCompat.execute(mc, () -> {
                            loading = false;
                            statusText = P2SI18n.tr("screen.p2s.projects.status.rename_failed", shortError(ex.getMessage()));
                            statusColor = "danger";
                            refreshRows();
                        });
                    }
                    return null;
                });
    }

    private ProjectEntry findSelectedProject() {
        if (selectedProjectId == null || com.p2s.P2SBackport.isBlank(selectedProjectId)) {
            return null;
        }
        for (ProjectEntry entry : projects) {
            if (entry != null && selectedProjectId.equals(entry.id())) {
                return entry;
            }
        }
        return null;
    }

    private void createProject(boolean importWorld) {
        SelectionSnapshot selection = currentSelection();
        if (!selection.complete()) {
            statusText = P2SI18n.tr("screen.p2s.projects.status.selection_required");
            statusColor = "warning";
            return;
        }

        JsonObject args = new JsonObject();
        String name = nameInput == null ? "" : nameInput.getValue().trim();
        String description = descriptionInput == null ? "" : descriptionInput.getValue().trim();
        if (!com.p2s.P2SBackport.isBlank(name)) {
            args.addProperty("name", name);
        }
        if (!com.p2s.P2SBackport.isBlank(description)) {
            args.addProperty("description", description);
        }
        if (importWorld) {
            args.addProperty("import_world", true);
        }

        loading = true;
        statusText = P2SI18n.tr("screen.p2s.projects.status.creating");
        statusColor = "muted";
        refreshRows();

        ClientToolBridge.call("create_project", args)
                .thenAccept(result -> {
                    Minecraft mc = this.minecraft;
                    if (mc != null) {
                        com.p2s.compat.P2SClientLifecycleCompat.execute(mc, () -> {
                            loading = false;
                            if (!isToolOk(result)) {
                                statusText = resolveToolError(result, "screen.p2s.projects.status.create_failed");
                                statusColor = "danger";
                                refreshRows();
                                return;
                            }
                            ClientAgentManager.onProjectChanged();
                            statusText = P2SI18n.tr("screen.p2s.projects.status.created", getString(result, "name"));
                            statusColor = "success";
                            onClose();
                        });
                    }
                })
                .exceptionally(ex -> {
                    Minecraft mc = this.minecraft;
                    if (mc != null) {
                        com.p2s.compat.P2SClientLifecycleCompat.execute(mc, () -> {
                            loading = false;
                            statusText = P2SI18n.tr("screen.p2s.projects.status.create_failed", shortError(ex.getMessage()));
                            statusColor = "danger";
                            refreshRows();
                        });
                    }
                    return null;
                });
    }

    private void openProject(int row) {
        int idx = scroll + row;
        if (idx < 0 || idx >= projects.size()) {
            return;
        }
        ProjectEntry entry = projects.get(idx);
        JsonObject args = new JsonObject();
        args.addProperty("id", entry.id());
        loading = true;
        statusText = P2SI18n.tr("screen.p2s.projects.status.opening", entry.name());
        statusColor = "muted";
        refreshRows();
        ClientToolBridge.call("open_project", args)
                .thenAccept(result -> {
                    Minecraft mc = this.minecraft;
                    if (mc != null) {
                        com.p2s.compat.P2SClientLifecycleCompat.execute(mc, () -> {
                            loading = false;
                            if (!isToolOk(result)) {
                                statusText = resolveToolError(result, "screen.p2s.projects.status.open_failed");
                                statusColor = "danger";
                                refreshRows();
                                return;
                            }
                            ClientAgentManager.onProjectChanged();
                            statusText = P2SI18n.tr("screen.p2s.projects.status.opened", entry.name());
                            statusColor = "success";
                            onClose();
                        });
                    }
                })
                .exceptionally(ex -> {
                    Minecraft mc = this.minecraft;
                    if (mc != null) {
                        com.p2s.compat.P2SClientLifecycleCompat.execute(mc, () -> {
                            loading = false;
                            statusText = P2SI18n.tr("screen.p2s.projects.status.open_failed", shortError(ex.getMessage()));
                            statusColor = "danger";
                            refreshRows();
                        });
                    }
                    return null;
                });
    }

    private void refreshRows() {
        if (createButton != null) {
            createButton.active = !loading && currentSelection().complete();
        }
        if (importButton != null) {
            importButton.active = !loading && currentSelection().complete();
        }
        if (renameButton != null) {
            renameButton.active = !loading && findSelectedProject() != null;
        }
        for (int i = 0; i < visibleRows; i++) {
            int idx = scroll + i;
            Button rowBtn = rowButtons.get(i);
            Button openBtn = openButtons.get(i);
            if (idx >= 0 && idx < projects.size()) {
                ProjectEntry entry = projects.get(idx);
                String title = entry.name();
                if (title.length() > 28) {
                    title = title.substring(0, 25) + "...";
                }
                P2SFlatButton.setSelected(rowBtn, entry.id().equals(selectedProjectId));
                if (entry.id().equals(selectedProjectId)) {
                    title = "▶ " + title;
                }
                String bbox = "@(" + entry.originX() + "," + entry.originY() + "," + entry.originZ() + ") "
                        + entry.sizeX() + "x" + entry.sizeY() + "x" + entry.sizeZ();
                P2SWidgetCompat.setMessage(rowBtn, P2SI18n.tr("screen.p2s.projects.row", title, entry.workspaceCount(), bbox, formatTime(entry.updatedAt())));
                rowBtn.visible = true;
                rowBtn.active = !loading;
                openBtn.visible = true;
                openBtn.active = !loading;
            } else {
                P2SWidgetCompat.setMessage(rowBtn, P2SI18n.empty());
                rowBtn.visible = false;
                rowBtn.active = false;
                openBtn.visible = false;
                openBtn.active = false;
            }
        }
    }

    private SelectionSnapshot currentSelection() {
        BlockPos pos1 = ClientSelectionManager.getPos1();
        BlockPos pos2 = ClientSelectionManager.getPos2();
        if (pos1 == null || pos2 == null) {
            return new SelectionSnapshot(false, pos1, pos2, null, null, 0, 0, 0);
        }
        BlockPos min = new BlockPos(
                Math.min(pos1.getX(), pos2.getX()),
                Math.min(pos1.getY(), pos2.getY()),
                Math.min(pos1.getZ(), pos2.getZ())
        );
        BlockPos max = new BlockPos(
                Math.max(pos1.getX(), pos2.getX()),
                Math.max(pos1.getY(), pos2.getY()),
                Math.max(pos1.getZ(), pos2.getZ())
        );
        return new SelectionSnapshot(
                true,
                pos1,
                pos2,
                min,
                max,
                max.getX() - min.getX() + 1,
                max.getY() - min.getY() + 1,
                max.getZ() - min.getZ() + 1
        );
    }

    private static boolean isToolOk(JsonObject result) {
        if (result == null || !result.has("ok")) {
            return false;
        }
        try {
            return result.get("ok").getAsBoolean();
        } catch (Exception ignored) {
            return false;
        }
    }

    private static String formatPos(BlockPos pos) {
        if (pos == null) {
            return "-";
        }
        return "(" + pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + ")";
    }

    private static String shortError(String raw) {
        if (raw == null || com.p2s.P2SBackport.isBlank(raw)) {
            return P2SI18n.tr("screen.p2s.common.unknown").getString();
        }
        return raw.length() > 80 ? raw.substring(0, 77) + "..." : raw;
    }

    private Component resolveToolError(JsonObject result, String fallbackKey) {
        if (result == null) {
            return P2SI18n.tr(fallbackKey, P2SI18n.tr("screen.p2s.common.unknown"));
        }
        if (result.has("error_key") || result.has("error")) {
            Component detail = P2SI18n.resolvePayload(result, "error_key", "error_args", "error");
            return P2SI18n.tr(fallbackKey, detail.getString());
        }
        return P2SI18n.tr(fallbackKey, P2SI18n.tr("screen.p2s.common.unknown").getString());
    }

    private static String formatTime(long millis) {
        if (millis <= 0) {
            return "?";
        }
        try {
            return new SimpleDateFormat("MM-dd HH:mm").format(new Date(millis));
        } catch (Exception e) {
            return "?";
        }
    }

    private static String getString(JsonObject obj, String key) {
        if (obj == null || key == null || !obj.has(key) || !obj.get(key).isJsonPrimitive()) {
            return "";
        }
        try {
            return obj.get(key).getAsString();
        } catch (Exception ignored) {
            return "";
        }
    }

    private static int getInt(JsonObject obj, String key) {
        if (obj == null || key == null || !obj.has(key) || !obj.get(key).isJsonPrimitive()) {
            return 0;
        }
        try {
            return obj.get(key).getAsInt();
        } catch (Exception ignored) {
            return 0;
        }
    }

    private static long getLong(JsonObject obj, String key) {
        if (obj == null || key == null || !obj.has(key) || !obj.get(key).isJsonPrimitive()) {
            return 0L;
        }
        try {
            return obj.get(key).getAsLong();
        } catch (Exception ignored) {
            return 0L;
        }
    }

    @Override
    public void p2sRenderBackground(P2SGfx gfx, int mouseX, int mouseY, float delta) {
        gfx.fill(0, 0, this.width, this.height, color("backdrop"));
    }

    @Override
    public void p2sRender(P2SGfx gfx, int mouseX, int mouseY, float delta) {
        p2sSuperRender(gfx, mouseX, mouseY, delta);

        int panelWidth = getPanelWidth();
        int left = (this.width - panelWidth) / 2;
        int inputWidth = (panelWidth - INPUT_GAP) / 2;
        int labelY = 72;
        SelectionSnapshot selection = currentSelection();

        ThemePaint.text(gfx, this.font, P2SI18n.tr("screen.p2s.projects.header", projects.size()), left, 24, color("text"), true);
        if (selection.complete()) {
            ThemePaint.text(gfx, this.font,
                    P2SI18n.tr("screen.p2s.projects.selection", formatPos(selection.pos1()), formatPos(selection.pos2())),
                    left,
                    44,
                    color("info"),
                    false);
            ThemePaint.text(gfx, this.font,
                    P2SI18n.tr("screen.p2s.projects.bounds", formatPos(selection.min()), selection.sizeX(), selection.sizeY(), selection.sizeZ()),
                    left,
                    56,
                    color("muted"),
                    false);
        } else {
            ThemePaint.text(gfx, this.font,
                    P2SI18n.tr("screen.p2s.projects.selection_incomplete"),
                    left,
                    44,
                    color("warning"),
                    false);
            ThemePaint.text(gfx, this.font,
                    P2SI18n.tr("screen.p2s.projects.selection_points", formatPos(selection.pos1()), formatPos(selection.pos2())),
                    left,
                    56,
                    color("faint"),
                    false);
        }
        ThemePaint.text(gfx, this.font, P2SI18n.tr("screen.p2s.projects.name"), left, labelY, color("muted"), false);
        ThemePaint.text(gfx, this.font, P2SI18n.tr("screen.p2s.projects.remark"), left + inputWidth + INPUT_GAP, labelY, color("muted"), false);
        if (createButton != null) {
            createButton.active = !loading && selection.complete();
        }
        if (importButton != null) {
            importButton.active = !loading && selection.complete();
        }

        if (statusText != null && !com.p2s.P2SBackport.isBlank(statusText.getString())) {
            ThemePaint.text(gfx, this.font, statusText, left, this.height - 20, color(statusColor), false);
        }
    }

    @Override
    public boolean p2sKeyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == P2SInputCompat.KEY_ESCAPE) {
            onClose();
            return true;
        }
        if ((keyCode == P2SInputCompat.KEY_ENTER || keyCode == P2SInputCompat.KEY_KP_ENTER)
                && ((nameInput != null && nameInput.isFocused()) || (descriptionInput != null && descriptionInput.isFocused()))) {
            if (findSelectedProject() != null) {
                renameProject();
            } else {
                createProject(false);
            }
            return true;
        }
        return p2sSuperKeyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            com.p2s.compat.P2SClientLifecycleCompat.setScreen(this.minecraft, parent);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static final class SelectionSnapshot {
        private final boolean complete;
        private final BlockPos pos1;
        private final BlockPos pos2;
        private final BlockPos min;
        private final BlockPos max;
        private final int sizeX;
        private final int sizeY;
        private final int sizeZ;

        private SelectionSnapshot(boolean complete, BlockPos pos1, BlockPos pos2, BlockPos min, BlockPos max, int sizeX, int sizeY, int sizeZ) {
            this.complete = complete;
            this.pos1 = pos1;
            this.pos2 = pos2;
            this.min = min;
            this.max = max;
            this.sizeX = sizeX;
            this.sizeY = sizeY;
            this.sizeZ = sizeZ;
        }

        public boolean complete() {
            return complete;
        }

        public BlockPos pos1() {
            return pos1;
        }

        public BlockPos pos2() {
            return pos2;
        }

        public BlockPos min() {
            return min;
        }

        public BlockPos max() {
            return max;
        }

        public int sizeX() {
            return sizeX;
        }

        public int sizeY() {
            return sizeY;
        }

        public int sizeZ() {
            return sizeZ;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof SelectionSnapshot)) return false;
            SelectionSnapshot other = (SelectionSnapshot) o;
            return this.complete == other.complete && java.util.Objects.equals(this.pos1, other.pos1) && java.util.Objects.equals(this.pos2, other.pos2) && java.util.Objects.equals(this.min, other.min) && java.util.Objects.equals(this.max, other.max) && this.sizeX == other.sizeX && this.sizeY == other.sizeY && this.sizeZ == other.sizeZ;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(complete, pos1, pos2, min, max, sizeX, sizeY, sizeZ);
        }

        @Override
        public String toString() {
            return "SelectionSnapshot[complete=" + this.complete + ", pos1=" + this.pos1 + ", pos2=" + this.pos2 + ", min=" + this.min + ", max=" + this.max + ", sizeX=" + this.sizeX + ", sizeY=" + this.sizeY + ", sizeZ=" + this.sizeZ + "]";
        }
    }

    private static final class ProjectEntry {
        private final String id;
        private final String name;
        private final String description;
        private final long updatedAt;
        private final int workspaceCount;
        private final int originX;
        private final int originY;
        private final int originZ;
        private final int sizeX;
        private final int sizeY;
        private final int sizeZ;

        private ProjectEntry(String id, String name, String description, long updatedAt, int workspaceCount, int originX, int originY, int originZ, int sizeX, int sizeY, int sizeZ) {
            this.id = id;
            this.name = name;
            this.description = description;
            this.updatedAt = updatedAt;
            this.workspaceCount = workspaceCount;
            this.originX = originX;
            this.originY = originY;
            this.originZ = originZ;
            this.sizeX = sizeX;
            this.sizeY = sizeY;
            this.sizeZ = sizeZ;
        }

        public String id() {
            return id;
        }

        public String name() {
            return name;
        }

        public String description() {
            return description;
        }

        public long updatedAt() {
            return updatedAt;
        }

        public int workspaceCount() {
            return workspaceCount;
        }

        public int originX() {
            return originX;
        }

        public int originY() {
            return originY;
        }

        public int originZ() {
            return originZ;
        }

        public int sizeX() {
            return sizeX;
        }

        public int sizeY() {
            return sizeY;
        }

        public int sizeZ() {
            return sizeZ;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ProjectEntry)) return false;
            ProjectEntry other = (ProjectEntry) o;
            return java.util.Objects.equals(this.id, other.id) && java.util.Objects.equals(this.name, other.name) && java.util.Objects.equals(this.description, other.description) && this.updatedAt == other.updatedAt && this.workspaceCount == other.workspaceCount && this.originX == other.originX && this.originY == other.originY && this.originZ == other.originZ && this.sizeX == other.sizeX && this.sizeY == other.sizeY && this.sizeZ == other.sizeZ;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(id, name, description, updatedAt, workspaceCount, originX, originY, originZ, sizeX, sizeY, sizeZ);
        }

        @Override
        public String toString() {
            return "ProjectEntry[id=" + this.id + ", name=" + this.name + ", description=" + this.description + ", updatedAt=" + this.updatedAt + ", workspaceCount=" + this.workspaceCount + ", originX=" + this.originX + ", originY=" + this.originY + ", originZ=" + this.originZ + ", sizeX=" + this.sizeX + ", sizeY=" + this.sizeY + ", sizeZ=" + this.sizeZ + "]";
        }
    }
}
