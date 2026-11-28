package com.p2s.screen.chat;

import com.p2s.ClientSessionState;
import com.p2s.P2SI18n;
import com.p2s.compat.P2SWidgetCompat;
import com.p2s.screen.widget.P2SFlatButton;
import com.p2s.screen.widget.P2SThemedEditBox;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

public final class P2SWorkspaceExplorerComponent {
    private static final int PADDING = 8;
    private static final int EXPLORER_ACTION_GAP = 4;
    private static final int LIST_ROW_HEIGHT = 20;
    private static final int LIST_ROW_GAP = 2;

    private P2SWorkspaceExplorerComponent() {
    }

    static BuildResult build(Host host, Config config) {
        int actionButtonWidth = Math.max(32, (config.explorerWidth() - EXPLORER_ACTION_GAP * 3) / 4);
        int actionX = config.leftX();

        Button createFileButton = host.addButton(new P2SFlatButton(
                actionX,
                config.row1Y(),
                actionButtonWidth,
                config.inputHeight(),
                P2SI18n.tr("screen.p2s.workspace.new_file_short"),
                btn -> config.onEnterCreateFileMode().run(),
                P2SFlatButton.Variant.PRIMARY
        ));
        actionX += actionButtonWidth + EXPLORER_ACTION_GAP;

        Button createFolderButton = host.addButton(new P2SFlatButton(
                actionX,
                config.row1Y(),
                actionButtonWidth,
                config.inputHeight(),
                P2SI18n.tr("screen.p2s.workspace.new_folder_short"),
                btn -> config.onEnterCreateFolderMode().run(),
                P2SFlatButton.Variant.PRIMARY
        ));
        actionX += actionButtonWidth + EXPLORER_ACTION_GAP;

        Button renameButton = host.addButton(new P2SFlatButton(
                actionX,
                config.row1Y(),
                actionButtonWidth,
                config.inputHeight(),
                P2SI18n.tr("screen.p2s.workspace.rename_short"),
                btn -> config.onEnterRename().run(),
                P2SFlatButton.Variant.NORMAL
        ));
        actionX += actionButtonWidth + EXPLORER_ACTION_GAP;

        Button deleteButton = host.addButton(new P2SFlatButton(
                actionX,
                config.row1Y(),
                actionButtonWidth,
                config.inputHeight(),
                P2SI18n.tr("screen.p2s.workspace.delete_short"),
                btn -> config.onDelete().run(),
                P2SFlatButton.Variant.DANGER
        ));

        EditBox createInput = null;
        Button createOkButton = null;
        Button createCancelButton = null;
        EditBox renameInput = null;
        Button renameOkButton = null;
        Button renameCancelButton = null;
        int listY = config.row2Y();

        if (config.createMode()) {
            int inputWidth = config.explorerWidth() - 2 * 22 - EXPLORER_ACTION_GAP * 2;
            int actionWidth = 22;
            createInput = host.addEditBox(new P2SThemedEditBox(
                    host.font(),
                    config.leftX(),
                    config.row2Y(),
                    inputWidth,
                    config.inputHeight(),
                    config.createFolderMode()
                            ? P2SI18n.tr("screen.p2s.workspace.folder_path")
                            : P2SI18n.tr("screen.p2s.workspace.path")
            ));
            P2SWidgetCompat.setHint(createInput, config.createFolderMode()
                    ? P2SI18n.tr("screen.p2s.workspace.folder_hint")
                    : P2SI18n.tr("screen.p2s.workspace.path_hint"));
            createInput.setValue(config.createDraft() == null ? "" : config.createDraft());

            createOkButton = host.addButton(new P2SFlatButton(
                    config.leftX() + inputWidth + EXPLORER_ACTION_GAP,
                    config.row2Y(),
                    actionWidth,
                    config.inputHeight(),
                    P2SI18n.tr("screen.p2s.common.ok"),
                    btn -> config.onConfirmCreate().run(),
                    P2SFlatButton.Variant.PRIMARY
            ));
            createCancelButton = host.addButton(new P2SFlatButton(
                    config.leftX() + inputWidth + EXPLORER_ACTION_GAP + actionWidth + EXPLORER_ACTION_GAP,
                    config.row2Y(),
                    actionWidth,
                    config.inputHeight(),
                    P2SI18n.lit("×"),
                    btn -> config.onCancelCreate().run(),
                    P2SFlatButton.Variant.MUTED
            ));
            listY = config.row2Y() + config.inputHeight() + EXPLORER_ACTION_GAP;
        } else if (config.renameMode()) {
            int inputWidth = config.explorerWidth() - 2 * 22 - EXPLORER_ACTION_GAP * 2;
            int actionWidth = 22;
            renameInput = host.addEditBox(new P2SThemedEditBox(
                    host.font(),
                    config.leftX(),
                    config.row2Y(),
                    inputWidth,
                    config.inputHeight(),
                    P2SI18n.tr("screen.p2s.workspace.path")
            ));
            P2SWidgetCompat.setHint(renameInput, P2SI18n.tr("screen.p2s.workspace.path_hint"));
            renameInput.setValue(config.renameDraft() == null ? "" : config.renameDraft());

            renameOkButton = host.addButton(new P2SFlatButton(
                    config.leftX() + inputWidth + EXPLORER_ACTION_GAP,
                    config.row2Y(),
                    actionWidth,
                    config.inputHeight(),
                    P2SI18n.tr("screen.p2s.common.ok"),
                    btn -> config.onConfirmRename().run(),
                    P2SFlatButton.Variant.PRIMARY
            ));
            renameCancelButton = host.addButton(new P2SFlatButton(
                    config.leftX() + inputWidth + EXPLORER_ACTION_GAP + actionWidth + EXPLORER_ACTION_GAP,
                    config.row2Y(),
                    actionWidth,
                    config.inputHeight(),
                    P2SI18n.lit("×"),
                    btn -> config.onCancelRename().run(),
                    P2SFlatButton.Variant.MUTED
            ));
            listY = config.row2Y() + config.inputHeight() + EXPLORER_ACTION_GAP;
        }

        int listBottom = host.screenHeight() - config.contextFooterHeight() - PADDING;
        int listHeight = Math.max(0, listBottom - listY);
        List<ExplorerRow> rows = buildExplorerRows(
                config.files(),
                config.folders(),
                config.collapsedFolders(),
                config.selectedFolderPath(),
                config.selectedWorkspacePath()
        );

        return new BuildResult(
                createFileButton,
                createFolderButton,
                renameButton,
                deleteButton,
                createInput,
                createOkButton,
                createCancelButton,
                renameInput,
                renameOkButton,
                renameCancelButton,
                com.p2s.P2SBackport.listOf(),
                config.leftX(),
                listY,
                config.explorerWidth(),
                listHeight,
                LIST_ROW_HEIGHT,
                LIST_ROW_GAP,
                rows
        );
    }

    static List<ExplorerRow> buildExplorerRows(
            List<ClientSessionState.WorkspaceFileInfo> files,
            List<String> folders,
            Set<String> collapsedFolders,
            String selectedFolderPath,
            String selectedWorkspacePath
    ) {
        FolderNode root = new FolderNode("", "");
        if (folders != null) {
            for (String folder : folders) {
                insertFolder(root, folder);
            }
        }
        if (files != null) {
            for (ClientSessionState.WorkspaceFileInfo file : files) {
                if (file != null) {
                    insertFile(root, file);
                }
            }
        }

        List<ExplorerRow> rows = new ArrayList<>();
        collectRows(
                root,
                0,
                collapsedFolders,
                normalizeFolderPath(selectedFolderPath),
                normalizeFolderPath(selectedWorkspacePath),
                rows
        );
        if (rows.isEmpty()) {
            rows.add(new ExplorerRow("", P2SI18n.tr("screen.p2s.workspace.empty").getString(), 0, false, false, false, false, 0, 0, true));
        }
        return rows;
    }

    private static void insertFolder(FolderNode root, String folderPath) {
        String normalized = normalizeFolderPath(folderPath);
        if (com.p2s.P2SBackport.isBlank(normalized)) {
            return;
        }
        String[] parts = normalized.split("/");
        FolderNode current = root;
        StringBuilder currentPath = new StringBuilder();
        for (String part : parts) {
            if (part == null || com.p2s.P2SBackport.isBlank(part)) {
                continue;
            }
            if (currentPath.length() > 0) {
                currentPath.append('/');
            }
            currentPath.append(part);
            String folderKey = currentPath.toString();
            current = current.folders.computeIfAbsent(part, key -> new FolderNode(part, folderKey));
        }
    }

    private static void insertFile(FolderNode root, ClientSessionState.WorkspaceFileInfo file) {
        String normalizedPath = normalizeFolderPath(file.path());
        if (com.p2s.P2SBackport.isBlank(normalizedPath)) {
            return;
        }
        String[] parts = normalizedPath.split("/");
        FolderNode current = root;
        StringBuilder folderPath = new StringBuilder();
        for (int index = 0; index < parts.length - 1; index++) {
            String part = parts[index];
            if (part == null || com.p2s.P2SBackport.isBlank(part)) {
                continue;
            }
            if (folderPath.length() > 0) {
                folderPath.append('/');
            }
            folderPath.append(part);
            String currentFolderPath = folderPath.toString();
            current = current.folders.computeIfAbsent(part, key -> new FolderNode(part, currentFolderPath));
        }
        current.files.add(file);
    }

    private static void collectRows(
            FolderNode folder,
            int depth,
            Set<String> collapsedFolders,
            String selectedFolderPath,
            String selectedWorkspacePath,
            List<ExplorerRow> rows
    ) {
        List<FolderNode> childFolders = new ArrayList<>(folder.folders.values());
        childFolders.sort(Comparator.comparing(node -> node.name.toLowerCase(Locale.ROOT)));
        for (FolderNode child : childFolders) {
            boolean collapsed = collapsedFolders != null && collapsedFolders.contains(child.path);
            boolean selected = child.path.equals(selectedFolderPath);
            rows.add(new ExplorerRow(
                    child.path,
                    child.name,
                    depth,
                    true,
                    collapsed,
                    selected,
                    false,
                    0,
                    countEntries(child),
                    false
            ));
            if (!collapsed) {
                collectRows(child, depth + 1, collapsedFolders, selectedFolderPath, selectedWorkspacePath, rows);
            }
        }

        List<ClientSessionState.WorkspaceFileInfo> childFiles = new ArrayList<>(folder.files);
        childFiles.sort(Comparator.comparing(file -> normalizeFolderPath(file.path()).toLowerCase(Locale.ROOT)));
        for (ClientSessionState.WorkspaceFileInfo file : childFiles) {
            String normalizedPath = normalizeFolderPath(file.path());
            boolean selected = normalizedPath.equals(selectedWorkspacePath);
            rows.add(new ExplorerRow(
                    file.path(),
                    leafName(file.path()),
                    depth,
                    false,
                    false,
                    selected,
                    file.hasPendingPatch(),
                    file.pendingChangedBlocks(),
                    0,
                    false
            ));
        }
    }

    private static int countEntries(FolderNode node) {
        if (node == null) {
            return 0;
        }
        int count = node.files.size();
        for (FolderNode child : node.folders.values()) {
            count += 1 + countEntries(child);
        }
        return count;
    }

    private static String leafName(String path) {
        String normalized = normalizeFolderPath(path);
        int slash = normalized.lastIndexOf('/');
        return slash >= 0 ? normalized.substring(slash + 1) : normalized;
    }

    private static String normalizeFolderPath(String value) {
        String normalized = value == null ? "" : value.trim().replace('\\', '/');
        while (normalized.startsWith("/")) {
            normalized = normalized.substring(1);
        }
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized.replaceAll("/{2,}", "/");
    }

    interface Host {
        Font font();

        int screenHeight();

        Button addButton(Button button);

        EditBox addEditBox(EditBox editBox);
    }

    static final class Config {
        private final int leftX;
        private final int row1Y;
        private final int row2Y;
        private final int explorerWidth;
        private final int inputHeight;
        private final int contextFooterHeight;
        private final boolean createMode;
        private final boolean createFolderMode;
        private final boolean renameMode;
        private final String createDraft;
        private final String renameDraft;
        private final String selectedWorkspacePath;
        private final String selectedFolderPath;
        private final List<ClientSessionState.WorkspaceFileInfo> files;
        private final List<String> folders;
        private final Set<String> collapsedFolders;
        private final Runnable onEnterCreateFileMode;
        private final Runnable onEnterCreateFolderMode;
        private final Runnable onEnterRename;
        private final Runnable onDelete;
        private final Consumer<String> onSwitch;
        private final Consumer<String> onToggleFolder;
        private final Runnable onConfirmCreate;
        private final Runnable onCancelCreate;
        private final Runnable onConfirmRename;
        private final Runnable onCancelRename;

        public Config(int leftX, int row1Y, int row2Y, int explorerWidth, int inputHeight, int contextFooterHeight, boolean createMode, boolean createFolderMode, boolean renameMode, String createDraft, String renameDraft, String selectedWorkspacePath, String selectedFolderPath, List<ClientSessionState.WorkspaceFileInfo> files, List<String> folders, Set<String> collapsedFolders, Runnable onEnterCreateFileMode, Runnable onEnterCreateFolderMode, Runnable onEnterRename, Runnable onDelete, Consumer<String> onSwitch, Consumer<String> onToggleFolder, Runnable onConfirmCreate, Runnable onCancelCreate, Runnable onConfirmRename, Runnable onCancelRename) {
            this.leftX = leftX;
            this.row1Y = row1Y;
            this.row2Y = row2Y;
            this.explorerWidth = explorerWidth;
            this.inputHeight = inputHeight;
            this.contextFooterHeight = contextFooterHeight;
            this.createMode = createMode;
            this.createFolderMode = createFolderMode;
            this.renameMode = renameMode;
            this.createDraft = createDraft;
            this.renameDraft = renameDraft;
            this.selectedWorkspacePath = selectedWorkspacePath;
            this.selectedFolderPath = selectedFolderPath;
            this.files = files;
            this.folders = folders;
            this.collapsedFolders = collapsedFolders;
            this.onEnterCreateFileMode = onEnterCreateFileMode;
            this.onEnterCreateFolderMode = onEnterCreateFolderMode;
            this.onEnterRename = onEnterRename;
            this.onDelete = onDelete;
            this.onSwitch = onSwitch;
            this.onToggleFolder = onToggleFolder;
            this.onConfirmCreate = onConfirmCreate;
            this.onCancelCreate = onCancelCreate;
            this.onConfirmRename = onConfirmRename;
            this.onCancelRename = onCancelRename;
        }

        public int leftX() {
            return leftX;
        }

        public int row1Y() {
            return row1Y;
        }

        public int row2Y() {
            return row2Y;
        }

        public int explorerWidth() {
            return explorerWidth;
        }

        public int inputHeight() {
            return inputHeight;
        }

        public int contextFooterHeight() {
            return contextFooterHeight;
        }

        public boolean createMode() {
            return createMode;
        }

        public boolean createFolderMode() {
            return createFolderMode;
        }

        public boolean renameMode() {
            return renameMode;
        }

        public String createDraft() {
            return createDraft;
        }

        public String renameDraft() {
            return renameDraft;
        }

        public String selectedWorkspacePath() {
            return selectedWorkspacePath;
        }

        public String selectedFolderPath() {
            return selectedFolderPath;
        }

        public List<ClientSessionState.WorkspaceFileInfo> files() {
            return files;
        }

        public List<String> folders() {
            return folders;
        }

        public Set<String> collapsedFolders() {
            return collapsedFolders;
        }

        public Runnable onEnterCreateFileMode() {
            return onEnterCreateFileMode;
        }

        public Runnable onEnterCreateFolderMode() {
            return onEnterCreateFolderMode;
        }

        public Runnable onEnterRename() {
            return onEnterRename;
        }

        public Runnable onDelete() {
            return onDelete;
        }

        public Consumer<String> onSwitch() {
            return onSwitch;
        }

        public Consumer<String> onToggleFolder() {
            return onToggleFolder;
        }

        public Runnable onConfirmCreate() {
            return onConfirmCreate;
        }

        public Runnable onCancelCreate() {
            return onCancelCreate;
        }

        public Runnable onConfirmRename() {
            return onConfirmRename;
        }

        public Runnable onCancelRename() {
            return onCancelRename;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Config)) return false;
            Config other = (Config) o;
            return this.leftX == other.leftX && this.row1Y == other.row1Y && this.row2Y == other.row2Y && this.explorerWidth == other.explorerWidth && this.inputHeight == other.inputHeight && this.contextFooterHeight == other.contextFooterHeight && this.createMode == other.createMode && this.createFolderMode == other.createFolderMode && this.renameMode == other.renameMode && java.util.Objects.equals(this.createDraft, other.createDraft) && java.util.Objects.equals(this.renameDraft, other.renameDraft) && java.util.Objects.equals(this.selectedWorkspacePath, other.selectedWorkspacePath) && java.util.Objects.equals(this.selectedFolderPath, other.selectedFolderPath) && java.util.Objects.equals(this.files, other.files) && java.util.Objects.equals(this.folders, other.folders) && java.util.Objects.equals(this.collapsedFolders, other.collapsedFolders) && java.util.Objects.equals(this.onEnterCreateFileMode, other.onEnterCreateFileMode) && java.util.Objects.equals(this.onEnterCreateFolderMode, other.onEnterCreateFolderMode) && java.util.Objects.equals(this.onEnterRename, other.onEnterRename) && java.util.Objects.equals(this.onDelete, other.onDelete) && java.util.Objects.equals(this.onSwitch, other.onSwitch) && java.util.Objects.equals(this.onToggleFolder, other.onToggleFolder) && java.util.Objects.equals(this.onConfirmCreate, other.onConfirmCreate) && java.util.Objects.equals(this.onCancelCreate, other.onCancelCreate) && java.util.Objects.equals(this.onConfirmRename, other.onConfirmRename) && java.util.Objects.equals(this.onCancelRename, other.onCancelRename);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(leftX, row1Y, row2Y, explorerWidth, inputHeight, contextFooterHeight, createMode, createFolderMode, renameMode, createDraft, renameDraft, selectedWorkspacePath, selectedFolderPath, files, folders, collapsedFolders, onEnterCreateFileMode, onEnterCreateFolderMode, onEnterRename, onDelete, onSwitch, onToggleFolder, onConfirmCreate, onCancelCreate, onConfirmRename, onCancelRename);
        }

        @Override
        public String toString() {
            return "Config[leftX=" + this.leftX + ", row1Y=" + this.row1Y + ", row2Y=" + this.row2Y + ", explorerWidth=" + this.explorerWidth + ", inputHeight=" + this.inputHeight + ", contextFooterHeight=" + this.contextFooterHeight + ", createMode=" + this.createMode + ", createFolderMode=" + this.createFolderMode + ", renameMode=" + this.renameMode + ", createDraft=" + this.createDraft + ", renameDraft=" + this.renameDraft + ", selectedWorkspacePath=" + this.selectedWorkspacePath + ", selectedFolderPath=" + this.selectedFolderPath + ", files=" + this.files + ", folders=" + this.folders + ", collapsedFolders=" + this.collapsedFolders + ", onEnterCreateFileMode=" + this.onEnterCreateFileMode + ", onEnterCreateFolderMode=" + this.onEnterCreateFolderMode + ", onEnterRename=" + this.onEnterRename + ", onDelete=" + this.onDelete + ", onSwitch=" + this.onSwitch + ", onToggleFolder=" + this.onToggleFolder + ", onConfirmCreate=" + this.onConfirmCreate + ", onCancelCreate=" + this.onCancelCreate + ", onConfirmRename=" + this.onConfirmRename + ", onCancelRename=" + this.onCancelRename + "]";
        }
    }

    static final class BuildResult {
        private final Button createFileButton;
        private final Button createFolderButton;
        private final Button renameButton;
        private final Button deleteButton;
        private final EditBox createInput;
        private final Button createOkButton;
        private final Button createCancelButton;
        private final EditBox renameInput;
        private final Button renameOkButton;
        private final Button renameCancelButton;
        private final List<Button> fileButtons;
        private final int listX;
        private final int listY;
        private final int listWidth;
        private final int listHeight;
        private final int rowHeight;
        private final int rowGap;
        private final List<ExplorerRow> rows;

        public BuildResult(Button createFileButton, Button createFolderButton, Button renameButton, Button deleteButton, EditBox createInput, Button createOkButton, Button createCancelButton, EditBox renameInput, Button renameOkButton, Button renameCancelButton, List<Button> fileButtons, int listX, int listY, int listWidth, int listHeight, int rowHeight, int rowGap, List<ExplorerRow> rows) {
            this.createFileButton = createFileButton;
            this.createFolderButton = createFolderButton;
            this.renameButton = renameButton;
            this.deleteButton = deleteButton;
            this.createInput = createInput;
            this.createOkButton = createOkButton;
            this.createCancelButton = createCancelButton;
            this.renameInput = renameInput;
            this.renameOkButton = renameOkButton;
            this.renameCancelButton = renameCancelButton;
            this.fileButtons = fileButtons;
            this.listX = listX;
            this.listY = listY;
            this.listWidth = listWidth;
            this.listHeight = listHeight;
            this.rowHeight = rowHeight;
            this.rowGap = rowGap;
            this.rows = rows;
        }

        public Button createFileButton() {
            return createFileButton;
        }

        public Button createFolderButton() {
            return createFolderButton;
        }

        public Button renameButton() {
            return renameButton;
        }

        public Button deleteButton() {
            return deleteButton;
        }

        public EditBox createInput() {
            return createInput;
        }

        public Button createOkButton() {
            return createOkButton;
        }

        public Button createCancelButton() {
            return createCancelButton;
        }

        public EditBox renameInput() {
            return renameInput;
        }

        public Button renameOkButton() {
            return renameOkButton;
        }

        public Button renameCancelButton() {
            return renameCancelButton;
        }

        public List<Button> fileButtons() {
            return fileButtons;
        }

        public int listX() {
            return listX;
        }

        public int listY() {
            return listY;
        }

        public int listWidth() {
            return listWidth;
        }

        public int listHeight() {
            return listHeight;
        }

        public int rowHeight() {
            return rowHeight;
        }

        public int rowGap() {
            return rowGap;
        }

        public List<ExplorerRow> rows() {
            return rows;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof BuildResult)) return false;
            BuildResult other = (BuildResult) o;
            return java.util.Objects.equals(this.createFileButton, other.createFileButton) && java.util.Objects.equals(this.createFolderButton, other.createFolderButton) && java.util.Objects.equals(this.renameButton, other.renameButton) && java.util.Objects.equals(this.deleteButton, other.deleteButton) && java.util.Objects.equals(this.createInput, other.createInput) && java.util.Objects.equals(this.createOkButton, other.createOkButton) && java.util.Objects.equals(this.createCancelButton, other.createCancelButton) && java.util.Objects.equals(this.renameInput, other.renameInput) && java.util.Objects.equals(this.renameOkButton, other.renameOkButton) && java.util.Objects.equals(this.renameCancelButton, other.renameCancelButton) && java.util.Objects.equals(this.fileButtons, other.fileButtons) && this.listX == other.listX && this.listY == other.listY && this.listWidth == other.listWidth && this.listHeight == other.listHeight && this.rowHeight == other.rowHeight && this.rowGap == other.rowGap && java.util.Objects.equals(this.rows, other.rows);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(createFileButton, createFolderButton, renameButton, deleteButton, createInput, createOkButton, createCancelButton, renameInput, renameOkButton, renameCancelButton, fileButtons, listX, listY, listWidth, listHeight, rowHeight, rowGap, rows);
        }

        @Override
        public String toString() {
            return "BuildResult[createFileButton=" + this.createFileButton + ", createFolderButton=" + this.createFolderButton + ", renameButton=" + this.renameButton + ", deleteButton=" + this.deleteButton + ", createInput=" + this.createInput + ", createOkButton=" + this.createOkButton + ", createCancelButton=" + this.createCancelButton + ", renameInput=" + this.renameInput + ", renameOkButton=" + this.renameOkButton + ", renameCancelButton=" + this.renameCancelButton + ", fileButtons=" + this.fileButtons + ", listX=" + this.listX + ", listY=" + this.listY + ", listWidth=" + this.listWidth + ", listHeight=" + this.listHeight + ", rowHeight=" + this.rowHeight + ", rowGap=" + this.rowGap + ", rows=" + this.rows + "]";
        }
    }

    public static final class ExplorerRow {
        private final String path;
        private final String name;
        private final int depth;
        private final boolean folder;
        private final boolean collapsed;
        private final boolean selected;
        private final boolean pending;
        private final int changedBlocks;
        private final int itemCount;
        private final boolean placeholder;

        public ExplorerRow(String path, String name, int depth, boolean folder, boolean collapsed, boolean selected, boolean pending, int changedBlocks, int itemCount, boolean placeholder) {
            this.path = path;
            this.name = name;
            this.depth = depth;
            this.folder = folder;
            this.collapsed = collapsed;
            this.selected = selected;
            this.pending = pending;
            this.changedBlocks = changedBlocks;
            this.itemCount = itemCount;
            this.placeholder = placeholder;
        }

        public String path() {
            return path;
        }

        public String name() {
            return name;
        }

        public int depth() {
            return depth;
        }

        public boolean folder() {
            return folder;
        }

        public boolean collapsed() {
            return collapsed;
        }

        public boolean selected() {
            return selected;
        }

        public boolean pending() {
            return pending;
        }

        public int changedBlocks() {
            return changedBlocks;
        }

        public int itemCount() {
            return itemCount;
        }

        public boolean placeholder() {
            return placeholder;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ExplorerRow)) return false;
            ExplorerRow other = (ExplorerRow) o;
            return java.util.Objects.equals(this.path, other.path) && java.util.Objects.equals(this.name, other.name) && this.depth == other.depth && this.folder == other.folder && this.collapsed == other.collapsed && this.selected == other.selected && this.pending == other.pending && this.changedBlocks == other.changedBlocks && this.itemCount == other.itemCount && this.placeholder == other.placeholder;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(path, name, depth, folder, collapsed, selected, pending, changedBlocks, itemCount, placeholder);
        }

        @Override
        public String toString() {
            return "ExplorerRow[path=" + this.path + ", name=" + this.name + ", depth=" + this.depth + ", folder=" + this.folder + ", collapsed=" + this.collapsed + ", selected=" + this.selected + ", pending=" + this.pending + ", changedBlocks=" + this.changedBlocks + ", itemCount=" + this.itemCount + ", placeholder=" + this.placeholder + "]";
        }
    }

    private static final class FolderNode {
        private final String name;
        private final String path;
        private final Map<String, FolderNode> folders = new LinkedHashMap<>();
        private final List<ClientSessionState.WorkspaceFileInfo> files = new ArrayList<>();

        private FolderNode(String name, String path) {
            this.name = name;
            this.path = path;
        }
    }
}
