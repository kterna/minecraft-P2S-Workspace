package com.p2s.screen.chat;

import com.p2s.ClientSessionState;
import com.p2s.P2SI18n;
import com.p2s.screen.widget.P2SFlatButton;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

public final class P2SChatContextWidgets {
    private P2SChatContextWidgets() {
    }

    public interface Host {
        Font font();

        int screenHeight();

        Button addButton(Button button);

        EditBox addEditBox(EditBox editBox);
    }

    public static final class Config {
        private final int panelX;
        private final int explorerWidth;
        private final int padding;
        private final int inputHeight;
        private final int contextFooterHeight;
        private final int contextRowHeight;
        private final int contextRowGap;
        private final int contextEditorPadding;
        private final int editorMinWidth;
        private final int splitGap;
        private final boolean explorerPanelCollapsed;
        private final boolean contextEditorCollapsed;
        private final boolean workspaceCreateMode;
        private final boolean workspaceCreateFolderMode;
        private final boolean workspaceRenameMode;
        private final boolean inlineDiffMode;
        private final boolean selectedWorkspacePending;
        private final String workspaceCreateDraft;
        private final String workspaceRenameDraft;
        private final String selectedWorkspacePath;
        private final String selectedWorkspaceFolderPath;
        private final List<ClientSessionState.WorkspaceFileInfo> workspaceFiles;
        private final List<String> workspaceFolders;
        private final Set<String> collapsedWorkspaceFolders;
        private final Runnable onEnterWorkspaceCreateFileMode;
        private final Runnable onEnterWorkspaceCreateFolderMode;
        private final Runnable onEnterWorkspaceRenameMode;
        private final Runnable onDeleteSelectedWorkspaceDoc;
        private final Consumer<String> onSwitchWorkspaceDoc;
        private final Consumer<String> onToggleWorkspaceFolder;
        private final Runnable onConfirmWorkspaceCreate;
        private final Runnable onExitWorkspaceCreateMode;
        private final Runnable onConfirmWorkspaceRename;
        private final Runnable onExitWorkspaceRenameMode;
        private final Runnable onLoadWorkspaceDiff;
        private final Runnable onFetchWorkspaceScript;
        private final Runnable onSaveWorkspaceScript;
        private final Runnable onClearContextQueue;
        private final Runnable onFormatContextToml;
        private final Runnable onClearContextEditor;
        private final Runnable onApplyPatch;
        private final Runnable onEnterDiscardReasonMode;
        private final Runnable onNavigateDiffPrev;
        private final Runnable onNavigateDiffNext;

        public Config(int panelX, int explorerWidth, int padding, int inputHeight, int contextFooterHeight, int contextRowHeight, int contextRowGap, int contextEditorPadding, int editorMinWidth, int splitGap, boolean explorerPanelCollapsed, boolean contextEditorCollapsed, boolean workspaceCreateMode, boolean workspaceCreateFolderMode, boolean workspaceRenameMode, boolean inlineDiffMode, boolean selectedWorkspacePending, String workspaceCreateDraft, String workspaceRenameDraft, String selectedWorkspacePath, String selectedWorkspaceFolderPath, List<ClientSessionState.WorkspaceFileInfo> workspaceFiles, List<String> workspaceFolders, Set<String> collapsedWorkspaceFolders, Runnable onEnterWorkspaceCreateFileMode, Runnable onEnterWorkspaceCreateFolderMode, Runnable onEnterWorkspaceRenameMode, Runnable onDeleteSelectedWorkspaceDoc, Consumer<String> onSwitchWorkspaceDoc, Consumer<String> onToggleWorkspaceFolder, Runnable onConfirmWorkspaceCreate, Runnable onExitWorkspaceCreateMode, Runnable onConfirmWorkspaceRename, Runnable onExitWorkspaceRenameMode, Runnable onLoadWorkspaceDiff, Runnable onFetchWorkspaceScript, Runnable onSaveWorkspaceScript, Runnable onClearContextQueue, Runnable onFormatContextToml, Runnable onClearContextEditor, Runnable onApplyPatch, Runnable onEnterDiscardReasonMode, Runnable onNavigateDiffPrev, Runnable onNavigateDiffNext) {
            this.panelX = panelX;
            this.explorerWidth = explorerWidth;
            this.padding = padding;
            this.inputHeight = inputHeight;
            this.contextFooterHeight = contextFooterHeight;
            this.contextRowHeight = contextRowHeight;
            this.contextRowGap = contextRowGap;
            this.contextEditorPadding = contextEditorPadding;
            this.editorMinWidth = editorMinWidth;
            this.splitGap = splitGap;
            this.explorerPanelCollapsed = explorerPanelCollapsed;
            this.contextEditorCollapsed = contextEditorCollapsed;
            this.workspaceCreateMode = workspaceCreateMode;
            this.workspaceCreateFolderMode = workspaceCreateFolderMode;
            this.workspaceRenameMode = workspaceRenameMode;
            this.inlineDiffMode = inlineDiffMode;
            this.selectedWorkspacePending = selectedWorkspacePending;
            this.workspaceCreateDraft = workspaceCreateDraft;
            this.workspaceRenameDraft = workspaceRenameDraft;
            this.selectedWorkspacePath = selectedWorkspacePath;
            this.selectedWorkspaceFolderPath = selectedWorkspaceFolderPath;
            this.workspaceFiles = workspaceFiles;
            this.workspaceFolders = workspaceFolders;
            this.collapsedWorkspaceFolders = collapsedWorkspaceFolders;
            this.onEnterWorkspaceCreateFileMode = onEnterWorkspaceCreateFileMode;
            this.onEnterWorkspaceCreateFolderMode = onEnterWorkspaceCreateFolderMode;
            this.onEnterWorkspaceRenameMode = onEnterWorkspaceRenameMode;
            this.onDeleteSelectedWorkspaceDoc = onDeleteSelectedWorkspaceDoc;
            this.onSwitchWorkspaceDoc = onSwitchWorkspaceDoc;
            this.onToggleWorkspaceFolder = onToggleWorkspaceFolder;
            this.onConfirmWorkspaceCreate = onConfirmWorkspaceCreate;
            this.onExitWorkspaceCreateMode = onExitWorkspaceCreateMode;
            this.onConfirmWorkspaceRename = onConfirmWorkspaceRename;
            this.onExitWorkspaceRenameMode = onExitWorkspaceRenameMode;
            this.onLoadWorkspaceDiff = onLoadWorkspaceDiff;
            this.onFetchWorkspaceScript = onFetchWorkspaceScript;
            this.onSaveWorkspaceScript = onSaveWorkspaceScript;
            this.onClearContextQueue = onClearContextQueue;
            this.onFormatContextToml = onFormatContextToml;
            this.onClearContextEditor = onClearContextEditor;
            this.onApplyPatch = onApplyPatch;
            this.onEnterDiscardReasonMode = onEnterDiscardReasonMode;
            this.onNavigateDiffPrev = onNavigateDiffPrev;
            this.onNavigateDiffNext = onNavigateDiffNext;
        }

        public int panelX() {
            return panelX;
        }

        public int explorerWidth() {
            return explorerWidth;
        }

        public int padding() {
            return padding;
        }

        public int inputHeight() {
            return inputHeight;
        }

        public int contextFooterHeight() {
            return contextFooterHeight;
        }

        public int contextRowHeight() {
            return contextRowHeight;
        }

        public int contextRowGap() {
            return contextRowGap;
        }

        public int contextEditorPadding() {
            return contextEditorPadding;
        }

        public int editorMinWidth() {
            return editorMinWidth;
        }

        public int splitGap() {
            return splitGap;
        }

        public boolean explorerPanelCollapsed() {
            return explorerPanelCollapsed;
        }

        public boolean contextEditorCollapsed() {
            return contextEditorCollapsed;
        }

        public boolean workspaceCreateMode() {
            return workspaceCreateMode;
        }

        public boolean workspaceCreateFolderMode() {
            return workspaceCreateFolderMode;
        }

        public boolean workspaceRenameMode() {
            return workspaceRenameMode;
        }

        public boolean inlineDiffMode() {
            return inlineDiffMode;
        }

        public boolean selectedWorkspacePending() {
            return selectedWorkspacePending;
        }

        public String workspaceCreateDraft() {
            return workspaceCreateDraft;
        }

        public String workspaceRenameDraft() {
            return workspaceRenameDraft;
        }

        public String selectedWorkspacePath() {
            return selectedWorkspacePath;
        }

        public String selectedWorkspaceFolderPath() {
            return selectedWorkspaceFolderPath;
        }

        public List<ClientSessionState.WorkspaceFileInfo> workspaceFiles() {
            return workspaceFiles;
        }

        public List<String> workspaceFolders() {
            return workspaceFolders;
        }

        public Set<String> collapsedWorkspaceFolders() {
            return collapsedWorkspaceFolders;
        }

        public Runnable onEnterWorkspaceCreateFileMode() {
            return onEnterWorkspaceCreateFileMode;
        }

        public Runnable onEnterWorkspaceCreateFolderMode() {
            return onEnterWorkspaceCreateFolderMode;
        }

        public Runnable onEnterWorkspaceRenameMode() {
            return onEnterWorkspaceRenameMode;
        }

        public Runnable onDeleteSelectedWorkspaceDoc() {
            return onDeleteSelectedWorkspaceDoc;
        }

        public Consumer<String> onSwitchWorkspaceDoc() {
            return onSwitchWorkspaceDoc;
        }

        public Consumer<String> onToggleWorkspaceFolder() {
            return onToggleWorkspaceFolder;
        }

        public Runnable onConfirmWorkspaceCreate() {
            return onConfirmWorkspaceCreate;
        }

        public Runnable onExitWorkspaceCreateMode() {
            return onExitWorkspaceCreateMode;
        }

        public Runnable onConfirmWorkspaceRename() {
            return onConfirmWorkspaceRename;
        }

        public Runnable onExitWorkspaceRenameMode() {
            return onExitWorkspaceRenameMode;
        }

        public Runnable onLoadWorkspaceDiff() {
            return onLoadWorkspaceDiff;
        }

        public Runnable onFetchWorkspaceScript() {
            return onFetchWorkspaceScript;
        }

        public Runnable onSaveWorkspaceScript() {
            return onSaveWorkspaceScript;
        }

        public Runnable onClearContextQueue() {
            return onClearContextQueue;
        }

        public Runnable onFormatContextToml() {
            return onFormatContextToml;
        }

        public Runnable onClearContextEditor() {
            return onClearContextEditor;
        }

        public Runnable onApplyPatch() {
            return onApplyPatch;
        }

        public Runnable onEnterDiscardReasonMode() {
            return onEnterDiscardReasonMode;
        }

        public Runnable onNavigateDiffPrev() {
            return onNavigateDiffPrev;
        }

        public Runnable onNavigateDiffNext() {
            return onNavigateDiffNext;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Config)) return false;
            Config other = (Config) o;
            return this.panelX == other.panelX && this.explorerWidth == other.explorerWidth && this.padding == other.padding && this.inputHeight == other.inputHeight && this.contextFooterHeight == other.contextFooterHeight && this.contextRowHeight == other.contextRowHeight && this.contextRowGap == other.contextRowGap && this.contextEditorPadding == other.contextEditorPadding && this.editorMinWidth == other.editorMinWidth && this.splitGap == other.splitGap && this.explorerPanelCollapsed == other.explorerPanelCollapsed && this.contextEditorCollapsed == other.contextEditorCollapsed && this.workspaceCreateMode == other.workspaceCreateMode && this.workspaceCreateFolderMode == other.workspaceCreateFolderMode && this.workspaceRenameMode == other.workspaceRenameMode && this.inlineDiffMode == other.inlineDiffMode && this.selectedWorkspacePending == other.selectedWorkspacePending && java.util.Objects.equals(this.workspaceCreateDraft, other.workspaceCreateDraft) && java.util.Objects.equals(this.workspaceRenameDraft, other.workspaceRenameDraft) && java.util.Objects.equals(this.selectedWorkspacePath, other.selectedWorkspacePath) && java.util.Objects.equals(this.selectedWorkspaceFolderPath, other.selectedWorkspaceFolderPath) && java.util.Objects.equals(this.workspaceFiles, other.workspaceFiles) && java.util.Objects.equals(this.workspaceFolders, other.workspaceFolders) && java.util.Objects.equals(this.collapsedWorkspaceFolders, other.collapsedWorkspaceFolders) && java.util.Objects.equals(this.onEnterWorkspaceCreateFileMode, other.onEnterWorkspaceCreateFileMode) && java.util.Objects.equals(this.onEnterWorkspaceCreateFolderMode, other.onEnterWorkspaceCreateFolderMode) && java.util.Objects.equals(this.onEnterWorkspaceRenameMode, other.onEnterWorkspaceRenameMode) && java.util.Objects.equals(this.onDeleteSelectedWorkspaceDoc, other.onDeleteSelectedWorkspaceDoc) && java.util.Objects.equals(this.onSwitchWorkspaceDoc, other.onSwitchWorkspaceDoc) && java.util.Objects.equals(this.onToggleWorkspaceFolder, other.onToggleWorkspaceFolder) && java.util.Objects.equals(this.onConfirmWorkspaceCreate, other.onConfirmWorkspaceCreate) && java.util.Objects.equals(this.onExitWorkspaceCreateMode, other.onExitWorkspaceCreateMode) && java.util.Objects.equals(this.onConfirmWorkspaceRename, other.onConfirmWorkspaceRename) && java.util.Objects.equals(this.onExitWorkspaceRenameMode, other.onExitWorkspaceRenameMode) && java.util.Objects.equals(this.onLoadWorkspaceDiff, other.onLoadWorkspaceDiff) && java.util.Objects.equals(this.onFetchWorkspaceScript, other.onFetchWorkspaceScript) && java.util.Objects.equals(this.onSaveWorkspaceScript, other.onSaveWorkspaceScript) && java.util.Objects.equals(this.onClearContextQueue, other.onClearContextQueue) && java.util.Objects.equals(this.onFormatContextToml, other.onFormatContextToml) && java.util.Objects.equals(this.onClearContextEditor, other.onClearContextEditor) && java.util.Objects.equals(this.onApplyPatch, other.onApplyPatch) && java.util.Objects.equals(this.onEnterDiscardReasonMode, other.onEnterDiscardReasonMode) && java.util.Objects.equals(this.onNavigateDiffPrev, other.onNavigateDiffPrev) && java.util.Objects.equals(this.onNavigateDiffNext, other.onNavigateDiffNext);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(panelX, explorerWidth, padding, inputHeight, contextFooterHeight, contextRowHeight, contextRowGap, contextEditorPadding, editorMinWidth, splitGap, explorerPanelCollapsed, contextEditorCollapsed, workspaceCreateMode, workspaceCreateFolderMode, workspaceRenameMode, inlineDiffMode, selectedWorkspacePending, workspaceCreateDraft, workspaceRenameDraft, selectedWorkspacePath, selectedWorkspaceFolderPath, workspaceFiles, workspaceFolders, collapsedWorkspaceFolders, onEnterWorkspaceCreateFileMode, onEnterWorkspaceCreateFolderMode, onEnterWorkspaceRenameMode, onDeleteSelectedWorkspaceDoc, onSwitchWorkspaceDoc, onToggleWorkspaceFolder, onConfirmWorkspaceCreate, onExitWorkspaceCreateMode, onConfirmWorkspaceRename, onExitWorkspaceRenameMode, onLoadWorkspaceDiff, onFetchWorkspaceScript, onSaveWorkspaceScript, onClearContextQueue, onFormatContextToml, onClearContextEditor, onApplyPatch, onEnterDiscardReasonMode, onNavigateDiffPrev, onNavigateDiffNext);
        }

        @Override
        public String toString() {
            return "Config[panelX=" + this.panelX + ", explorerWidth=" + this.explorerWidth + ", padding=" + this.padding + ", inputHeight=" + this.inputHeight + ", contextFooterHeight=" + this.contextFooterHeight + ", contextRowHeight=" + this.contextRowHeight + ", contextRowGap=" + this.contextRowGap + ", contextEditorPadding=" + this.contextEditorPadding + ", editorMinWidth=" + this.editorMinWidth + ", splitGap=" + this.splitGap + ", explorerPanelCollapsed=" + this.explorerPanelCollapsed + ", contextEditorCollapsed=" + this.contextEditorCollapsed + ", workspaceCreateMode=" + this.workspaceCreateMode + ", workspaceCreateFolderMode=" + this.workspaceCreateFolderMode + ", workspaceRenameMode=" + this.workspaceRenameMode + ", inlineDiffMode=" + this.inlineDiffMode + ", selectedWorkspacePending=" + this.selectedWorkspacePending + ", workspaceCreateDraft=" + this.workspaceCreateDraft + ", workspaceRenameDraft=" + this.workspaceRenameDraft + ", selectedWorkspacePath=" + this.selectedWorkspacePath + ", selectedWorkspaceFolderPath=" + this.selectedWorkspaceFolderPath + ", workspaceFiles=" + this.workspaceFiles + ", workspaceFolders=" + this.workspaceFolders + ", collapsedWorkspaceFolders=" + this.collapsedWorkspaceFolders + ", onEnterWorkspaceCreateFileMode=" + this.onEnterWorkspaceCreateFileMode + ", onEnterWorkspaceCreateFolderMode=" + this.onEnterWorkspaceCreateFolderMode + ", onEnterWorkspaceRenameMode=" + this.onEnterWorkspaceRenameMode + ", onDeleteSelectedWorkspaceDoc=" + this.onDeleteSelectedWorkspaceDoc + ", onSwitchWorkspaceDoc=" + this.onSwitchWorkspaceDoc + ", onToggleWorkspaceFolder=" + this.onToggleWorkspaceFolder + ", onConfirmWorkspaceCreate=" + this.onConfirmWorkspaceCreate + ", onExitWorkspaceCreateMode=" + this.onExitWorkspaceCreateMode + ", onConfirmWorkspaceRename=" + this.onConfirmWorkspaceRename + ", onExitWorkspaceRenameMode=" + this.onExitWorkspaceRenameMode + ", onLoadWorkspaceDiff=" + this.onLoadWorkspaceDiff + ", onFetchWorkspaceScript=" + this.onFetchWorkspaceScript + ", onSaveWorkspaceScript=" + this.onSaveWorkspaceScript + ", onClearContextQueue=" + this.onClearContextQueue + ", onFormatContextToml=" + this.onFormatContextToml + ", onClearContextEditor=" + this.onClearContextEditor + ", onApplyPatch=" + this.onApplyPatch + ", onEnterDiscardReasonMode=" + this.onEnterDiscardReasonMode + ", onNavigateDiffPrev=" + this.onNavigateDiffPrev + ", onNavigateDiffNext=" + this.onNavigateDiffNext + "]";
        }
    }

    public static final class BuildResult {
        private final int currentExplorerSplitterX;
        private final int contextVisibleRows;
        private final int contextEditorX;
        private final int contextEditorY;
        private final int contextEditorWidth;
        private final int contextEditorHeight;
        private final int contextQueueTopY;
        private final Button workspaceDocCreateButton;
        private final Button workspaceFolderCreateButton;
        private final Button workspaceRenameButton;
        private final Button workspaceDeleteButton;
        private final EditBox workspaceCreateInput;
        private final Button workspaceCreateOkButton;
        private final Button workspaceCreateCancelButton;
        private final EditBox workspaceRenameInput;
        private final Button workspaceRenameOkButton;
        private final Button workspaceRenameCancelButton;
        private final List<Button> workspaceDocButtons;
        private final int explorerListX;
        private final int explorerListY;
        private final int explorerListWidth;
        private final int explorerListHeight;
        private final int explorerRowHeight;
        private final int explorerRowGap;
        private final List<P2SWorkspaceExplorerComponent.ExplorerRow> explorerRows;
        private final Button contextLoadButton;
        private final Button contextSaveButton;
        private final Button contextClearQueueButton;
        private final Button contextFormatButton;
        private final Button contextClearButton;
        private final Button contextApplyButton;
        private final Button contextDiscardButton;
        private final Button contextDiffPrevButton;
        private final Button contextDiffNextButton;

        public BuildResult(int currentExplorerSplitterX, int contextVisibleRows, int contextEditorX, int contextEditorY, int contextEditorWidth, int contextEditorHeight, int contextQueueTopY, Button workspaceDocCreateButton, Button workspaceFolderCreateButton, Button workspaceRenameButton, Button workspaceDeleteButton, EditBox workspaceCreateInput, Button workspaceCreateOkButton, Button workspaceCreateCancelButton, EditBox workspaceRenameInput, Button workspaceRenameOkButton, Button workspaceRenameCancelButton, List<Button> workspaceDocButtons, int explorerListX, int explorerListY, int explorerListWidth, int explorerListHeight, int explorerRowHeight, int explorerRowGap, List<P2SWorkspaceExplorerComponent.ExplorerRow> explorerRows, Button contextLoadButton, Button contextSaveButton, Button contextClearQueueButton, Button contextFormatButton, Button contextClearButton, Button contextApplyButton, Button contextDiscardButton, Button contextDiffPrevButton, Button contextDiffNextButton) {
            this.currentExplorerSplitterX = currentExplorerSplitterX;
            this.contextVisibleRows = contextVisibleRows;
            this.contextEditorX = contextEditorX;
            this.contextEditorY = contextEditorY;
            this.contextEditorWidth = contextEditorWidth;
            this.contextEditorHeight = contextEditorHeight;
            this.contextQueueTopY = contextQueueTopY;
            this.workspaceDocCreateButton = workspaceDocCreateButton;
            this.workspaceFolderCreateButton = workspaceFolderCreateButton;
            this.workspaceRenameButton = workspaceRenameButton;
            this.workspaceDeleteButton = workspaceDeleteButton;
            this.workspaceCreateInput = workspaceCreateInput;
            this.workspaceCreateOkButton = workspaceCreateOkButton;
            this.workspaceCreateCancelButton = workspaceCreateCancelButton;
            this.workspaceRenameInput = workspaceRenameInput;
            this.workspaceRenameOkButton = workspaceRenameOkButton;
            this.workspaceRenameCancelButton = workspaceRenameCancelButton;
            this.workspaceDocButtons = workspaceDocButtons;
            this.explorerListX = explorerListX;
            this.explorerListY = explorerListY;
            this.explorerListWidth = explorerListWidth;
            this.explorerListHeight = explorerListHeight;
            this.explorerRowHeight = explorerRowHeight;
            this.explorerRowGap = explorerRowGap;
            this.explorerRows = explorerRows;
            this.contextLoadButton = contextLoadButton;
            this.contextSaveButton = contextSaveButton;
            this.contextClearQueueButton = contextClearQueueButton;
            this.contextFormatButton = contextFormatButton;
            this.contextClearButton = contextClearButton;
            this.contextApplyButton = contextApplyButton;
            this.contextDiscardButton = contextDiscardButton;
            this.contextDiffPrevButton = contextDiffPrevButton;
            this.contextDiffNextButton = contextDiffNextButton;
        }

        public int currentExplorerSplitterX() {
            return currentExplorerSplitterX;
        }

        public int contextVisibleRows() {
            return contextVisibleRows;
        }

        public int contextEditorX() {
            return contextEditorX;
        }

        public int contextEditorY() {
            return contextEditorY;
        }

        public int contextEditorWidth() {
            return contextEditorWidth;
        }

        public int contextEditorHeight() {
            return contextEditorHeight;
        }

        public int contextQueueTopY() {
            return contextQueueTopY;
        }

        public Button workspaceDocCreateButton() {
            return workspaceDocCreateButton;
        }

        public Button workspaceFolderCreateButton() {
            return workspaceFolderCreateButton;
        }

        public Button workspaceRenameButton() {
            return workspaceRenameButton;
        }

        public Button workspaceDeleteButton() {
            return workspaceDeleteButton;
        }

        public EditBox workspaceCreateInput() {
            return workspaceCreateInput;
        }

        public Button workspaceCreateOkButton() {
            return workspaceCreateOkButton;
        }

        public Button workspaceCreateCancelButton() {
            return workspaceCreateCancelButton;
        }

        public EditBox workspaceRenameInput() {
            return workspaceRenameInput;
        }

        public Button workspaceRenameOkButton() {
            return workspaceRenameOkButton;
        }

        public Button workspaceRenameCancelButton() {
            return workspaceRenameCancelButton;
        }

        public List<Button> workspaceDocButtons() {
            return workspaceDocButtons;
        }

        public int explorerListX() {
            return explorerListX;
        }

        public int explorerListY() {
            return explorerListY;
        }

        public int explorerListWidth() {
            return explorerListWidth;
        }

        public int explorerListHeight() {
            return explorerListHeight;
        }

        public int explorerRowHeight() {
            return explorerRowHeight;
        }

        public int explorerRowGap() {
            return explorerRowGap;
        }

        public List<P2SWorkspaceExplorerComponent.ExplorerRow> explorerRows() {
            return explorerRows;
        }

        public Button contextLoadButton() {
            return contextLoadButton;
        }

        public Button contextSaveButton() {
            return contextSaveButton;
        }

        public Button contextClearQueueButton() {
            return contextClearQueueButton;
        }

        public Button contextFormatButton() {
            return contextFormatButton;
        }

        public Button contextClearButton() {
            return contextClearButton;
        }

        public Button contextApplyButton() {
            return contextApplyButton;
        }

        public Button contextDiscardButton() {
            return contextDiscardButton;
        }

        public Button contextDiffPrevButton() {
            return contextDiffPrevButton;
        }

        public Button contextDiffNextButton() {
            return contextDiffNextButton;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof BuildResult)) return false;
            BuildResult other = (BuildResult) o;
            return this.currentExplorerSplitterX == other.currentExplorerSplitterX && this.contextVisibleRows == other.contextVisibleRows && this.contextEditorX == other.contextEditorX && this.contextEditorY == other.contextEditorY && this.contextEditorWidth == other.contextEditorWidth && this.contextEditorHeight == other.contextEditorHeight && this.contextQueueTopY == other.contextQueueTopY && java.util.Objects.equals(this.workspaceDocCreateButton, other.workspaceDocCreateButton) && java.util.Objects.equals(this.workspaceFolderCreateButton, other.workspaceFolderCreateButton) && java.util.Objects.equals(this.workspaceRenameButton, other.workspaceRenameButton) && java.util.Objects.equals(this.workspaceDeleteButton, other.workspaceDeleteButton) && java.util.Objects.equals(this.workspaceCreateInput, other.workspaceCreateInput) && java.util.Objects.equals(this.workspaceCreateOkButton, other.workspaceCreateOkButton) && java.util.Objects.equals(this.workspaceCreateCancelButton, other.workspaceCreateCancelButton) && java.util.Objects.equals(this.workspaceRenameInput, other.workspaceRenameInput) && java.util.Objects.equals(this.workspaceRenameOkButton, other.workspaceRenameOkButton) && java.util.Objects.equals(this.workspaceRenameCancelButton, other.workspaceRenameCancelButton) && java.util.Objects.equals(this.workspaceDocButtons, other.workspaceDocButtons) && this.explorerListX == other.explorerListX && this.explorerListY == other.explorerListY && this.explorerListWidth == other.explorerListWidth && this.explorerListHeight == other.explorerListHeight && this.explorerRowHeight == other.explorerRowHeight && this.explorerRowGap == other.explorerRowGap && java.util.Objects.equals(this.explorerRows, other.explorerRows) && java.util.Objects.equals(this.contextLoadButton, other.contextLoadButton) && java.util.Objects.equals(this.contextSaveButton, other.contextSaveButton) && java.util.Objects.equals(this.contextClearQueueButton, other.contextClearQueueButton) && java.util.Objects.equals(this.contextFormatButton, other.contextFormatButton) && java.util.Objects.equals(this.contextClearButton, other.contextClearButton) && java.util.Objects.equals(this.contextApplyButton, other.contextApplyButton) && java.util.Objects.equals(this.contextDiscardButton, other.contextDiscardButton) && java.util.Objects.equals(this.contextDiffPrevButton, other.contextDiffPrevButton) && java.util.Objects.equals(this.contextDiffNextButton, other.contextDiffNextButton);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(currentExplorerSplitterX, contextVisibleRows, contextEditorX, contextEditorY, contextEditorWidth, contextEditorHeight, contextQueueTopY, workspaceDocCreateButton, workspaceFolderCreateButton, workspaceRenameButton, workspaceDeleteButton, workspaceCreateInput, workspaceCreateOkButton, workspaceCreateCancelButton, workspaceRenameInput, workspaceRenameOkButton, workspaceRenameCancelButton, workspaceDocButtons, explorerListX, explorerListY, explorerListWidth, explorerListHeight, explorerRowHeight, explorerRowGap, explorerRows, contextLoadButton, contextSaveButton, contextClearQueueButton, contextFormatButton, contextClearButton, contextApplyButton, contextDiscardButton, contextDiffPrevButton, contextDiffNextButton);
        }

        @Override
        public String toString() {
            return "BuildResult[currentExplorerSplitterX=" + this.currentExplorerSplitterX + ", contextVisibleRows=" + this.contextVisibleRows + ", contextEditorX=" + this.contextEditorX + ", contextEditorY=" + this.contextEditorY + ", contextEditorWidth=" + this.contextEditorWidth + ", contextEditorHeight=" + this.contextEditorHeight + ", contextQueueTopY=" + this.contextQueueTopY + ", workspaceDocCreateButton=" + this.workspaceDocCreateButton + ", workspaceFolderCreateButton=" + this.workspaceFolderCreateButton + ", workspaceRenameButton=" + this.workspaceRenameButton + ", workspaceDeleteButton=" + this.workspaceDeleteButton + ", workspaceCreateInput=" + this.workspaceCreateInput + ", workspaceCreateOkButton=" + this.workspaceCreateOkButton + ", workspaceCreateCancelButton=" + this.workspaceCreateCancelButton + ", workspaceRenameInput=" + this.workspaceRenameInput + ", workspaceRenameOkButton=" + this.workspaceRenameOkButton + ", workspaceRenameCancelButton=" + this.workspaceRenameCancelButton + ", workspaceDocButtons=" + this.workspaceDocButtons + ", explorerListX=" + this.explorerListX + ", explorerListY=" + this.explorerListY + ", explorerListWidth=" + this.explorerListWidth + ", explorerListHeight=" + this.explorerListHeight + ", explorerRowHeight=" + this.explorerRowHeight + ", explorerRowGap=" + this.explorerRowGap + ", explorerRows=" + this.explorerRows + ", contextLoadButton=" + this.contextLoadButton + ", contextSaveButton=" + this.contextSaveButton + ", contextClearQueueButton=" + this.contextClearQueueButton + ", contextFormatButton=" + this.contextFormatButton + ", contextClearButton=" + this.contextClearButton + ", contextApplyButton=" + this.contextApplyButton + ", contextDiscardButton=" + this.contextDiscardButton + ", contextDiffPrevButton=" + this.contextDiffPrevButton + ", contextDiffNextButton=" + this.contextDiffNextButton + "]";
        }
    }

    public static BuildResult build(Host host, Config config) {
        int leftX = config.padding();
        int leftWidth = Math.max(100, config.panelX() - config.padding() * 2);
        int currentExplorerSplitterX = leftX + config.explorerWidth();
        int editorXBase = leftX + config.explorerWidth() + config.splitGap();
        int editorWidth = Math.max(config.editorMinWidth(), leftWidth - config.explorerWidth() - config.splitGap());
        int reservedFooterHeight = config.contextEditorCollapsed() ? 24 : config.contextFooterHeight();
        int rowGap = 4;
        int row1Y = config.padding();
        int row2Y = row1Y + config.inputHeight() + rowGap;
        int explorerHeaderHeight = config.explorerPanelCollapsed() ? 0 : 28;
        int explorerRow1Y = row1Y + explorerHeaderHeight;
        int explorerRow2Y = explorerRow1Y + config.inputHeight() + rowGap;

        Button workspaceDocCreateButton = null;
        Button workspaceFolderCreateButton = null;
        Button workspaceRenameButton = null;
        Button workspaceDeleteButton = null;
        EditBox workspaceCreateInput = null;
        Button workspaceCreateOkButton = null;
        Button workspaceCreateCancelButton = null;
        EditBox workspaceRenameInput = null;
        Button workspaceRenameOkButton = null;
        Button workspaceRenameCancelButton = null;
        List<Button> workspaceDocButtons = com.p2s.P2SBackport.listOf();
        int explorerListX = leftX;
        int explorerListY = explorerRow2Y;
        int explorerListWidth = config.explorerWidth();
        int explorerListHeight = 0;
        int explorerRowHeight = 20;
        int explorerRowGap = 2;
        List<P2SWorkspaceExplorerComponent.ExplorerRow> explorerRows = com.p2s.P2SBackport.listOf();

        if (!config.explorerPanelCollapsed()) {
            P2SWorkspaceExplorerComponent.BuildResult explorer = P2SWorkspaceExplorerComponent.build(
                    new P2SWorkspaceExplorerComponent.Host() {
                        @Override
                        public Font font() {
                            return host.font();
                        }

                        @Override
                        public int screenHeight() {
                            return host.screenHeight();
                        }

                        @Override
                        public Button addButton(Button button) {
                            return host.addButton(button);
                        }

                        @Override
                        public EditBox addEditBox(EditBox editBox) {
                            return host.addEditBox(editBox);
                        }
                    },
                    new P2SWorkspaceExplorerComponent.Config(
                            leftX,
                            explorerRow1Y,
                            explorerRow2Y,
                            config.explorerWidth(),
                            config.inputHeight(),
                            reservedFooterHeight,
                            config.workspaceCreateMode(),
                            config.workspaceCreateFolderMode(),
                            config.workspaceRenameMode(),
                            config.workspaceCreateDraft(),
                            config.workspaceRenameDraft(),
                            config.selectedWorkspacePath(),
                            config.selectedWorkspaceFolderPath(),
                            config.workspaceFiles(),
                            config.workspaceFolders(),
                            config.collapsedWorkspaceFolders(),
                            config.onEnterWorkspaceCreateFileMode(),
                            config.onEnterWorkspaceCreateFolderMode(),
                            config.onEnterWorkspaceRenameMode(),
                            config.onDeleteSelectedWorkspaceDoc(),
                            config.onSwitchWorkspaceDoc(),
                            config.onToggleWorkspaceFolder(),
                            config.onConfirmWorkspaceCreate(),
                            config.onExitWorkspaceCreateMode(),
                            config.onConfirmWorkspaceRename(),
                            config.onExitWorkspaceRenameMode()
                    )
            );
            workspaceDocCreateButton = explorer.createFileButton();
            workspaceFolderCreateButton = explorer.createFolderButton();
            workspaceRenameButton = explorer.renameButton();
            workspaceDeleteButton = explorer.deleteButton();
            workspaceCreateInput = explorer.createInput();
            workspaceCreateOkButton = explorer.createOkButton();
            workspaceCreateCancelButton = explorer.createCancelButton();
            workspaceRenameInput = explorer.renameInput();
            workspaceRenameOkButton = explorer.renameOkButton();
            workspaceRenameCancelButton = explorer.renameCancelButton();
            workspaceDocButtons = explorer.fileButtons();
            explorerListX = explorer.listX();
            explorerListY = explorer.listY();
            explorerListWidth = explorer.listWidth();
            explorerListHeight = explorer.listHeight();
            explorerRowHeight = explorer.rowHeight();
            explorerRowGap = explorer.rowGap();
            explorerRows = explorer.rows();
        }

        Button contextLoadButton = null;
        Button contextSaveButton = null;
        Button contextClearQueueButton = null;
        Button contextFormatButton = null;
        Button contextClearButton = null;
        Button contextApplyButton = null;
        Button contextDiscardButton = null;
        Button contextDiffPrevButton = null;
        Button contextDiffNextButton = null;

        int contextVisibleRows = 0;
        int contextEditorX = editorXBase;
        int contextEditorY = row2Y + config.inputHeight() + 4;
        int contextEditorWidth = 0;
        int contextEditorHeight = 0;
        int contextQueueTopY = host.screenHeight() - reservedFooterHeight;

        if (!config.contextEditorCollapsed()) {
            int row1ButtonCount = 5;
            int row1ButtonWidth = Math.max(40, (editorWidth - rowGap * (row1ButtonCount - 1)) / row1ButtonCount);
            int row1X = editorXBase;

            contextLoadButton = host.addButton(new P2SFlatButton(
                    row1X,
                    row1Y,
                    row1ButtonWidth,
                    config.inputHeight(),
                    P2SI18n.tr(config.selectedWorkspacePending() || config.inlineDiffMode()
                            ? "screen.p2s.common.refresh"
                            : "screen.p2s.chat.context.fetch"),
                    btn -> {
                        if (config.selectedWorkspacePending() || config.inlineDiffMode()) {
                            config.onLoadWorkspaceDiff().run();
                        } else {
                            config.onFetchWorkspaceScript().run();
                        }
                    },
                    P2SFlatButton.Variant.MUTED
            ));
            row1X += row1ButtonWidth + rowGap;

            contextSaveButton = host.addButton(new P2SFlatButton(
                    row1X,
                    row1Y,
                    row1ButtonWidth,
                    config.inputHeight(),
                    P2SI18n.tr("screen.p2s.common.save"),
                    btn -> config.onSaveWorkspaceScript().run(),
                    P2SFlatButton.Variant.PRIMARY
            ));
            row1X += row1ButtonWidth + rowGap;

            contextFormatButton = host.addButton(new P2SFlatButton(
                    row1X,
                    row1Y,
                    row1ButtonWidth,
                    config.inputHeight(),
                    P2SI18n.tr("screen.p2s.chat.context.format"),
                    btn -> config.onFormatContextToml().run(),
                    P2SFlatButton.Variant.NORMAL
            ));
            row1X += row1ButtonWidth + rowGap;

            contextClearButton = host.addButton(new P2SFlatButton(
                    row1X,
                    row1Y,
                    row1ButtonWidth,
                    config.inputHeight(),
                    P2SI18n.tr("screen.p2s.chat.context.clear"),
                    btn -> config.onClearContextEditor().run(),
                    P2SFlatButton.Variant.NORMAL
            ));
            row1X += row1ButtonWidth + rowGap;

            contextClearQueueButton = host.addButton(new P2SFlatButton(
                    row1X,
                    row1Y,
                    row1ButtonWidth,
                    config.inputHeight(),
                    P2SI18n.tr("screen.p2s.chat.context.clear_queue"),
                    btn -> config.onClearContextQueue().run(),
                    P2SFlatButton.Variant.NORMAL
            ));

            int row2ButtonCount = 4;
            int row2ButtonWidth = Math.max(40, (editorWidth - rowGap * (row2ButtonCount - 1)) / row2ButtonCount);
            int row2X = editorXBase;

            contextApplyButton = host.addButton(new P2SFlatButton(
                    row2X,
                    row2Y,
                    row2ButtonWidth,
                    config.inputHeight(),
                    P2SI18n.tr("screen.p2s.chat.apply"),
                    btn -> config.onApplyPatch().run(),
                    P2SFlatButton.Variant.PRIMARY
            ));
            row2X += row2ButtonWidth + rowGap;

            contextDiscardButton = host.addButton(new P2SFlatButton(
                    row2X,
                    row2Y,
                    row2ButtonWidth,
                    config.inputHeight(),
                    P2SI18n.tr("screen.p2s.chat.discard"),
                    btn -> config.onEnterDiscardReasonMode().run(),
                    P2SFlatButton.Variant.DANGER
            ));
            row2X += row2ButtonWidth + rowGap;

            contextDiffPrevButton = host.addButton(new P2SFlatButton(
                    row2X,
                    row2Y,
                    row2ButtonWidth,
                    config.inputHeight(),
                    P2SI18n.lit("<D"),
                    btn -> config.onNavigateDiffPrev().run(),
                    P2SFlatButton.Variant.MUTED
            ));
            row2X += row2ButtonWidth + rowGap;

            contextDiffNextButton = host.addButton(new P2SFlatButton(
                    row2X,
                    row2Y,
                    row2ButtonWidth,
                    config.inputHeight(),
                    P2SI18n.lit("D>"),
                    btn -> config.onNavigateDiffNext().run(),
                    P2SFlatButton.Variant.MUTED
            ));

            int editorTop = row2Y + config.inputHeight() + 4;
            int editorBottom = host.screenHeight() - config.contextFooterHeight();
            int available = Math.max(0, editorBottom - editorTop);
            int rowStep = config.contextRowHeight() + config.contextRowGap();
            contextVisibleRows = Math.max(4, Math.min(40, available / rowStep));
            int renderedRows = Math.max(1, contextVisibleRows);
            contextEditorX = editorXBase;
            contextEditorY = editorTop;
            contextEditorWidth = editorWidth;
            contextEditorHeight = renderedRows * rowStep - config.contextRowGap() + config.contextEditorPadding() * 2;
            contextQueueTopY = contextEditorY + contextEditorHeight + 6;
        }

        return new BuildResult(
                currentExplorerSplitterX,
                contextVisibleRows,
                contextEditorX,
                contextEditorY,
                contextEditorWidth,
                contextEditorHeight,
                contextQueueTopY,
                workspaceDocCreateButton,
                workspaceFolderCreateButton,
                workspaceRenameButton,
                workspaceDeleteButton,
                workspaceCreateInput,
                workspaceCreateOkButton,
                workspaceCreateCancelButton,
                workspaceRenameInput,
                workspaceRenameOkButton,
                workspaceRenameCancelButton,
                workspaceDocButtons,
                explorerListX,
                explorerListY,
                explorerListWidth,
                explorerListHeight,
                explorerRowHeight,
                explorerRowGap,
                explorerRows,
                contextLoadButton,
                contextSaveButton,
                contextClearQueueButton,
                contextFormatButton,
                contextClearButton,
                contextApplyButton,
                contextDiscardButton,
                contextDiffPrevButton,
                contextDiffNextButton
        );
    }
}
