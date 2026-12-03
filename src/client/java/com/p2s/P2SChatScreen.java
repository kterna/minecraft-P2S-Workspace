package com.p2s;

import com.google.gson.JsonObject;
import com.p2s.screen.P2SConfigScreen;
import com.p2s.screen.P2SCheckpointListScreen;
import com.p2s.screen.P2SProjectListScreen;
import com.p2s.screen.P2SSessionListScreen;
import com.p2s.screen.chat.P2SChatContextWidgets;
import com.p2s.screen.chat.P2SChatSessionWidgets;
import com.p2s.screen.chat.P2SWorkspaceExplorerComponent;
import com.p2s.compat.P2SGfx;
import com.p2s.compat.P2SInputCompat;
import com.p2s.compat.P2SScreenBase;
import com.p2s.compat.P2STextLine;
import com.p2s.compat.P2SWidgetCompat;
import com.p2s.screen.widget.P2SFlatButton;
import com.p2s.screen.widget.ThemePaint;

import static com.p2s.screen.widget.ThemePaint.color;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class P2SChatScreen extends P2SScreenBase {
    private static DockLayoutState retainedDockLayout = new DockLayoutState(false, false, false, -1, -1, -1, -1);
    private static final int PADDING = 8;
    private static final int INPUT_HEIGHT = 20;
    private static final int BUTTON_WIDTH = 22;
    private static final int LINE_SPACING = 2;
    private static final int PANEL_MIN_WIDTH = 320;
    private static final int TOP_BUTTON_HEIGHT = 20;
    private static final int SMALL_BUTTON_WIDTH = 52;
    private static final int CHOICE_BUTTON_COUNT = 3;

    private static final int CONTEXT_ROW_HEIGHT = 18;
    private static final int CONTEXT_ROW_GAP = 2;
    private static final int CONTEXT_EDITOR_GUTTER = 38;
    private static final int CONTEXT_DIFF_GUTTER = 84;
    private static final int CONTEXT_EDITOR_PADDING = 4;
    private static final int CONTEXT_FOOTER_HEIGHT = 110;
    private static final int CONTEXT_MAX_SNIPPETS = 8;
    private static final int CONTEXT_MAX_SNIPPET_CHARS = 4000;
    private static final int CONTEXT_MAX_TOTAL_CHARS = 12000;
    private static final int CONTEXT_DIFF_MAX_SOURCE_LINES = 1400;
    private static final int CONTEXT_DIFF_EQUAL_CONTEXT_LINES = 3;
    private static final int CONTEXT_SELECTION_CONFIRM_WIDTH = 196;
    private static final int CONTEXT_SELECTION_CONFIRM_HEIGHT = 54;
    private static final int CONTEXT_SELECTION_CONFIRM_BUTTON_WIDTH = 56;
    private static final int CONTEXT_SELECTION_CONFIRM_BUTTON_HEIGHT = 18;
    private static final int CONTEXT_COLLAPSED_FOOTER_HEIGHT = 24;
    private static final int DOCK_SPLITTER_WIDTH = 4;
    private static final int DOCK_COLLAPSED_WIDTH = 22;
    private static final int DOCK_TOGGLE_BUTTON_SIZE = 18;
    private static final int EXPLORER_MIN_WIDTH = 130;
    private static final int EDITOR_MIN_WIDTH = 180;
    private static final int EXPLORER_HEADER_HEIGHT = 28;
    private static final int CHAT_HEADER_META_HEIGHT = 14;
    private static final int TOOL_LOG_PADDING_X = 6;
    private static final int TOOL_LOG_PADDING_Y = 4;
    private static final int TOOL_LOG_DETAIL_GAP = 4;

    private EditBox input;
    private Button sendButton;
    private Button compactButton;
    private Button configButton;
    private Button applyButton;
    private int lastPendingFileCount = -1;
    private Button discardButton;
    private Button undoButton;
    private Button redoButton;
    private Button checkpointCreateButton;
    private Button checkpointListButton;
    private Button checkpointPrevButton;
    private Button checkpointNextButton;
    private Button checkpointRollbackButton;
    private Button checkpointModeButton;
    private EditBox checkpointNameInput;
    private Button checkpointRenameButton;
    private Button choiceToggleButton;
    private EditBox choiceCustomInput;
    private Button choiceCustomSubmitButton;
    private Button choicePopupCloseButton;
    private final List<Button> choiceButtons = new ArrayList<>();
    private boolean choicePopupVisible = false;
    private String choiceCustomDraft = "";
    private String activeChoiceRequestId = "";
    private int choicePopupX = 0;
    private int choicePopupY = 0;
    private int choicePopupWidth = 0;
    private int choicePopupHeight = 0;
    private double scrollOffset;
    private final Set<String> expandedToolLogIds = new LinkedHashSet<>();
    private final List<ToolLogToggleArea> toolLogToggleAreas = new ArrayList<>();

    private boolean infoOverlayVisible = false;
    private double infoOverlayScroll = 0;
    private Button infoButton;

    private boolean discardReasonMode = false;
    private EditBox discardReasonInput;
    private Button discardOkButton;
    private Button discardCancelButton;
    private boolean workspaceCreateMode = false;
    private boolean workspaceCreateFolderMode = false;
    private String workspaceCreateDraft = "";
    private EditBox workspaceCreateInput;
    private boolean workspaceRenameMode = false;
    private String workspaceRenameDraft = "";
    private EditBox workspaceRenameInput;
    private Button workspaceFolderCreateButton;
    private Button workspaceRenameButton;
    private Button workspaceDeleteButton;
    private Button workspaceRenameOkButton;
    private Button workspaceRenameCancelButton;

    // Left context editor
    private final List<String> contextEditorLines = new ArrayList<>();
    private final List<ContextSnippet> queuedContexts = new ArrayList<>();
    private Button contextLoadButton;
    private Button contextSaveButton;
    private Button contextFormatButton;
    private Button contextClearButton;
    private Button contextClearQueueButton;
    private Button contextEditorToggleButton;
    private Button contextApplyButton;
    private Button contextDiscardButton;
    private Button contextDiffPrevButton;
    private Button contextDiffNextButton;
    private Button workspaceDocCreateButton;
    private final List<Button> workspaceDocButtons = new ArrayList<>();
    private final List<P2SWorkspaceExplorerComponent.ExplorerRow> explorerRows = new ArrayList<>();
    private final Map<String, ExplorerHighlight> explorerHighlights = new HashMap<>();
    private final ThemePaint.Transition scrollHover = new ThemePaint.Transition();
    private final List<ExplorerHitArea> explorerHitAreas = new ArrayList<>();
    private int explorerListX = 0;
    private int explorerListY = 0;
    private int explorerListWidth = 0;
    private int explorerListHeight = 0;
    private int explorerRowHeight = 20;
    private int explorerRowGap = 2;
    private double explorerScrollOffset = 0;
    private ContextTab activeContextTab = ContextTab.SCRIPT;
    private final List<String> workspaceTomlLines = new ArrayList<>();
    private int scriptCursorLine = 0;
    private int scriptCursorColumn = 0;
    private int scriptScroll = 0;
    private boolean scriptLoading = false;
    private boolean contextDiffLoading = false;
    private String contextLoadedDocId = "";
    private String contextDiffLoadedPath = "";
    private String contextDiffLoadedSignature = "";
    private String workspaceUiSignature = "";
    private int contextVisibleRows = 0;
    private int contextScroll = 0;
    private int contextEditorX = 0;
    private int contextEditorY = 0;
    private int contextEditorWidth = 0;
    private int contextEditorHeight = 0;
    private boolean contextEditorFocused = false;
    private int contextCursorLine = 0;
    private int contextCursorColumn = 0;
    private int contextPreferredColumn = -1;
    private boolean contextSelectionActive = false;
    private int contextSelectionAnchorLine = 0;
    private int contextSelectionAnchorColumn = 0;
    private boolean contextMouseSelecting = false;
    private int contextQueueTopY = 0;
    private boolean contextSelectionConfirmVisible = false;
    private int contextSelectionConfirmStartLine = 1;
    private int contextSelectionConfirmEndLine = 1;
    private int contextSelectionConfirmX = 0;
    private int contextSelectionConfirmY = 0;
    private int sessionPanelWidth = -1;
    private int explorerPanelWidth = -1;
    private int lastSessionPanelWidth = -1;
    private int lastExplorerPanelWidth = -1;
    private int currentSessionPanelX = 0;
    private int currentExplorerSplitterX = 0;
    private boolean sessionPanelCollapsed = false;
    private boolean explorerPanelCollapsed = false;
    private boolean contextEditorCollapsed = false;
    private boolean draggingSessionSplitter = false;
    private boolean draggingExplorerSplitter = false;
    private boolean gameplayInputActive = false;
    private boolean contextDiffMode = false;
    private final List<DiffViewLine> contextDiffLines = new ArrayList<>();
    private final List<Integer> contextDiffChangeRows = new ArrayList<>();
    private int contextDiffNavIndex = -1;
    private Component contextStatus = P2SI18n.empty();
    private String contextStatusColor = "muted";
    private String inputDraft = "";
    private String discardReasonDraft = "";
    private String checkpointNameDraft = "";
    private String checkpointNameSourceId = "";
    private String pendingWorkspaceJumpPath = "";
    private final Set<String> collapsedWorkspaceFolders = new LinkedHashSet<>();
    private String workspaceExpandedSelectionPath = "";
    private String selectedExplorerFolderPath = "";

    private PanelFocus collapsedPanelFocus = PanelFocus.NONE;

    public P2SChatScreen() {
        super(P2SI18n.tr("screen.p2s.chat.title"));
        restoreRetainedDockLayout();
    }

    private void restoreRetainedDockLayout() {
        DockLayoutState state = retainedDockLayout;
        sessionPanelCollapsed = state.sessionPanelCollapsed();
        explorerPanelCollapsed = state.explorerPanelCollapsed();
        contextEditorCollapsed = state.contextEditorCollapsed();
        sessionPanelWidth = state.sessionPanelWidth();
        explorerPanelWidth = state.explorerPanelWidth();
        lastSessionPanelWidth = state.lastSessionPanelWidth();
        lastExplorerPanelWidth = state.lastExplorerPanelWidth();
        collapsedPanelFocus = contextEditorCollapsed ? PanelFocus.LEFT : PanelFocus.NONE;
    }

    private void rememberRetainedDockLayout() {
        retainedDockLayout = new DockLayoutState(
                sessionPanelCollapsed,
                explorerPanelCollapsed,
                contextEditorCollapsed,
                sessionPanelWidth,
                explorerPanelWidth,
                lastSessionPanelWidth,
                lastExplorerPanelWidth
        );
    }

    @Override
    protected void init() {
        super.init();
        createWidgets();
    }

    @Override
    public void removed() {
        com.p2s.preview.OrbitCamera.stop();
        rememberRetainedDockLayout();
        super.removed();
    }

    @Override
    public void p2sResize(Minecraft client, int width, int height) {
        p2sSuperResize(client, width, height);
        createWidgets();
        clampExplorerScroll();
        clampScroll();
    }

    private void ensureDockLayoutState() {
        int maxSessionWidth = Math.max(PANEL_MIN_WIDTH, this.width - EDITOR_MIN_WIDTH - DOCK_COLLAPSED_WIDTH - PADDING * 3);
        if (sessionPanelWidth <= 0) {
            sessionPanelWidth = Math.max(PANEL_MIN_WIDTH, this.width * 2 / 5);
        }
        sessionPanelWidth = Math.max(PANEL_MIN_WIDTH, Math.min(sessionPanelWidth, maxSessionWidth));
        if (lastSessionPanelWidth <= 0) {
            lastSessionPanelWidth = sessionPanelWidth;
        }

        int sessionVisibleWidth = sessionPanelCollapsed ? DOCK_COLLAPSED_WIDTH : sessionPanelWidth;
        int leftWidth = Math.max(100, this.width - sessionVisibleWidth - PADDING * 2);
        int maxExplorerWidth = Math.max(EXPLORER_MIN_WIDTH, leftWidth - EDITOR_MIN_WIDTH - DOCK_SPLITTER_WIDTH - DOCK_COLLAPSED_WIDTH);
        if (explorerPanelWidth <= 0) {
            explorerPanelWidth = Math.min(220, Math.max(EXPLORER_MIN_WIDTH, leftWidth / 3));
        }
        explorerPanelWidth = Math.max(EXPLORER_MIN_WIDTH, Math.min(explorerPanelWidth, maxExplorerWidth));
        if (lastExplorerPanelWidth <= 0) {
            lastExplorerPanelWidth = explorerPanelWidth;
        }
    }

    private int getSessionVisibleWidth() {
        ensureDockLayoutState();
        return sessionPanelCollapsed ? DOCK_COLLAPSED_WIDTH : sessionPanelWidth;
    }

    private int getExplorerVisibleWidth(int leftWidth) {
        ensureDockLayoutState();
        if (explorerPanelCollapsed) {
            return DOCK_COLLAPSED_WIDTH;
        }
        int maxExplorerWidth = Math.max(EXPLORER_MIN_WIDTH, leftWidth - EDITOR_MIN_WIDTH - DOCK_SPLITTER_WIDTH);
        explorerPanelWidth = Math.max(EXPLORER_MIN_WIDTH, Math.min(explorerPanelWidth, maxExplorerWidth));
        return explorerPanelWidth;
    }

    private void toggleSessionPanel() {
        if (sessionPanelCollapsed) {
            sessionPanelCollapsed = false;
            sessionPanelWidth = lastSessionPanelWidth > 0 ? lastSessionPanelWidth : Math.max(PANEL_MIN_WIDTH, this.width * 2 / 5);
        } else {
            lastSessionPanelWidth = Math.max(PANEL_MIN_WIDTH, sessionPanelWidth);
            sessionPanelCollapsed = true;
            infoOverlayVisible = false;
            discardReasonMode = false;
        }
        createWidgets();
    }

    private void toggleExplorerPanel() {
        if (explorerPanelCollapsed) {
            explorerPanelCollapsed = false;
            explorerPanelWidth = lastExplorerPanelWidth > 0 ? lastExplorerPanelWidth : 180;
        } else {
            lastExplorerPanelWidth = Math.max(EXPLORER_MIN_WIDTH, explorerPanelWidth);
            explorerPanelCollapsed = true;
            workspaceRenameMode = false;
            workspaceRenameDraft = "";
        }
        createWidgets();
    }

    private void toggleContextEditor() {
        contextEditorCollapsed = !contextEditorCollapsed;
        if (contextEditorCollapsed) {
            contextEditorFocused = false;
            contextMouseSelecting = false;
            hideContextSelectionConfirm();
            collapsedPanelFocus = PanelFocus.LEFT;
        } else {
            collapsedPanelFocus = PanelFocus.LEFT;
            setContextEditorFocused(true);
        }
        createWidgets();
    }

    private PanelFocus effectiveCollapsedPanelFocus() {
        if (!contextEditorCollapsed) {
            return PanelFocus.NONE;
        }
        if (workspaceCreateMode || workspaceRenameMode) {
            return PanelFocus.LEFT;
        }
        if (discardReasonMode || choicePopupVisible || infoOverlayVisible) {
            return PanelFocus.RIGHT;
        }
        return collapsedPanelFocus;
    }

    private boolean hasPinnedCollapsedPanelFocus() {
        return workspaceCreateMode || workspaceRenameMode || discardReasonMode || choicePopupVisible || infoOverlayVisible;
    }

    private boolean shouldUseGameplayInput() {
        return false;
    }

    private boolean isGameplayInputActive() {
        return gameplayInputActive && shouldUseGameplayInput();
    }

    private void syncGameplayInputMode() {
        boolean next = shouldUseGameplayInput();
        if (this.minecraft == null || gameplayInputActive == next) {
            if (next) {
                P2SInputCompat.setAllKeyStates();
            }
            gameplayInputActive = next;
            return;
        }
        if (next) {
            P2SInputCompat.grabMouse(this.minecraft);
            P2SInputCompat.setAllKeyStates();
        } else {
            P2SInputCompat.releaseMouse(this.minecraft);
            P2SInputCompat.releaseAllKeys();
        }
        gameplayInputActive = next;
    }

    private void clearAllPanelTextFocus() {
        P2SWidgetCompat.setFocused(input, false);
        P2SWidgetCompat.setFocused(workspaceCreateInput, false);
        P2SWidgetCompat.setFocused(workspaceRenameInput, false);
        P2SWidgetCompat.setFocused(checkpointNameInput, false);
        P2SWidgetCompat.setFocused(choiceCustomInput, false);
        P2SWidgetCompat.setFocused(discardReasonInput, false);
    }

    private void applyCollapsedPanelFocusState() {
        if (!contextEditorCollapsed) {
            syncGameplayInputMode();
            return;
        }
        clearAllPanelTextFocus();
        switch (effectiveCollapsedPanelFocus()) {
            case LEFT:
                {
                if (workspaceCreateMode) {
                    P2SWidgetCompat.setFocused(workspaceCreateInput, true);
                } else {
                    P2SWidgetCompat.setFocused(workspaceRenameInput, true);
                }
            }
                break;
            case RIGHT:
                {
                if (discardReasonMode) {
                    P2SWidgetCompat.setFocused(discardReasonInput, true);
                } else if (choicePopupVisible) {
                    P2SWidgetCompat.setFocused(choiceCustomInput, true);
                } else if (!infoOverlayVisible) {
                    P2SWidgetCompat.setFocused(input, true);
                }
            }
                break;
            case NONE:
                {
            }
                break;
        }
        syncGameplayInputMode();
    }

    private void setCollapsedPanelFocus(PanelFocus focus) {
        collapsedPanelFocus = focus == null ? PanelFocus.NONE : focus;
        if (collapsedPanelFocus == PanelFocus.NONE) {
            contextEditorFocused = false;
            contextMouseSelecting = false;
        }
        applyCollapsedPanelFocusState();
    }

    private void cycleCollapsedPanelFocus(int direction) {
        PanelFocus[] order = {PanelFocus.NONE, PanelFocus.LEFT, PanelFocus.RIGHT};
        int currentIndex = 0;
        for (int index = 0; index < order.length; index++) {
            if (order[index] == collapsedPanelFocus) {
                currentIndex = index;
                break;
            }
        }
        int nextIndex = Math.floorMod(currentIndex + direction, order.length);
        setCollapsedPanelFocus(order[nextIndex]);
    }

    private int getContextDockRight(int panelX) {
        return contextEditorCollapsed ? currentExplorerSplitterX : panelX;
    }

    private boolean isInsideLeftDock(double mouseX, double mouseY, int panelX) {
        int right = getContextDockRight(panelX);
        return mouseX >= 0 && mouseX < right && mouseY >= 0 && mouseY < this.height;
    }

    private boolean isInsideSessionPanel(double mouseX, double mouseY, int panelX, int panelWidth) {
        return mouseX >= panelX && mouseX < panelX + panelWidth && mouseY >= 0 && mouseY < this.height;
    }

    private boolean isInsideSessionSplitter(double mouseX, double mouseY) {
        if (sessionPanelCollapsed) {
            return false;
        }
        return mouseX >= currentSessionPanelX - DOCK_SPLITTER_WIDTH
                && mouseX <= currentSessionPanelX + DOCK_SPLITTER_WIDTH
                && mouseY >= 0 && mouseY < this.height;
    }

    private boolean isInsideExplorerSplitter(double mouseX, double mouseY) {
        if (explorerPanelCollapsed) {
            return false;
        }
        return mouseX >= currentExplorerSplitterX - DOCK_SPLITTER_WIDTH
                && mouseX <= currentExplorerSplitterX + DOCK_SPLITTER_WIDTH
                && mouseY >= 0 && mouseY < this.height;
    }

    private void updateSessionWidthFromMouse(double mouseX) {
        int nextWidth = this.width - (int) mouseX;
        int maxSessionWidth = Math.max(PANEL_MIN_WIDTH, this.width - EDITOR_MIN_WIDTH - DOCK_COLLAPSED_WIDTH - PADDING * 3);
        sessionPanelWidth = Math.max(PANEL_MIN_WIDTH, Math.min(nextWidth, maxSessionWidth));
        lastSessionPanelWidth = sessionPanelWidth;
    }

    private void updateExplorerWidthFromMouse(double mouseX) {
        int leftX = PADDING;
        int leftWidth = Math.max(100, currentSessionPanelX - PADDING * 2);
        int nextWidth = (int) mouseX - leftX;
        int maxExplorerWidth = Math.max(EXPLORER_MIN_WIDTH, leftWidth - EDITOR_MIN_WIDTH - DOCK_SPLITTER_WIDTH);
        explorerPanelWidth = Math.max(EXPLORER_MIN_WIDTH, Math.min(nextWidth, maxExplorerWidth));
        lastExplorerPanelWidth = explorerPanelWidth;
    }

    private void createWidgets() {
        ensureDockLayoutState();
        if (input != null) {
            inputDraft = input.getValue();
        }
        if (discardReasonInput != null) {
            discardReasonDraft = discardReasonInput.getValue();
        }
        if (choiceCustomInput != null) {
            choiceCustomDraft = choiceCustomInput.getValue();
        }
        if (checkpointNameInput != null) {
            checkpointNameDraft = checkpointNameInput.getValue();
        }
        captureContextControlState();
        hideContextSelectionConfirm();
        p2sClearWidgets();

        int panelWidth = getPanelWidth();
        int panelX = getPanelX(panelWidth);
        currentSessionPanelX = panelX;
        initContextWidgets(panelX);

        int explorerToggleX = explorerPanelCollapsed
                ? PADDING + 2
                : Math.max(PADDING + 2, currentExplorerSplitterX - DOCK_TOGGLE_BUTTON_SIZE - DOCK_SPLITTER_WIDTH - 2);
        Button explorerToggle = p2sAddRenderableWidget(new P2SFlatButton(
                explorerToggleX,
                PADDING,
                DOCK_TOGGLE_BUTTON_SIZE,
                DOCK_TOGGLE_BUTTON_SIZE,
                P2SI18n.lit(explorerPanelCollapsed ? ">" : "<"),
                btn -> toggleExplorerPanel(),
                P2SFlatButton.Variant.MUTED
        ));

        int contextEditorToggleX = contextEditorCollapsed
                ? Math.max(PADDING + 2, currentExplorerSplitterX + DOCK_SPLITTER_WIDTH + 2)
                : Math.max(PADDING + 2, currentExplorerSplitterX + DOCK_SPLITTER_WIDTH + 2);
        contextEditorToggleButton = p2sAddRenderableWidget(new P2SFlatButton(
                contextEditorToggleX,
                PADDING,
                DOCK_TOGGLE_BUTTON_SIZE,
                DOCK_TOGGLE_BUTTON_SIZE,
                P2SI18n.lit(contextEditorCollapsed ? ">" : "<"),
                btn -> toggleContextEditor(),
                P2SFlatButton.Variant.MUTED
        ));

        int sessionToggleX = sessionPanelCollapsed ? panelX + 2 : Math.max(panelX - DOCK_TOGGLE_BUTTON_SIZE - DOCK_SPLITTER_WIDTH - 2, PADDING + 2);
        Button sessionToggle = p2sAddRenderableWidget(new P2SFlatButton(
                sessionToggleX,
                PADDING,
                DOCK_TOGGLE_BUTTON_SIZE,
                DOCK_TOGGLE_BUTTON_SIZE,
                P2SI18n.lit(sessionPanelCollapsed ? "<" : ">"),
                btn -> toggleSessionPanel(),
                P2SFlatButton.Variant.MUTED
        ));

        if (sessionPanelCollapsed) {
            input = null;
            sendButton = null;
            compactButton = null;
            configButton = null;
            applyButton = null;
            discardButton = null;
            undoButton = null;
            redoButton = null;
            checkpointCreateButton = null;
            checkpointListButton = null;
            checkpointPrevButton = null;
            checkpointNextButton = null;
            checkpointRollbackButton = null;
            checkpointModeButton = null;
            checkpointNameInput = null;
            checkpointRenameButton = null;
            infoButton = null;
            choiceToggleButton = null;
            choiceCustomInput = null;
            choiceCustomSubmitButton = null;
            choicePopupCloseButton = null;
            choiceButtons.clear();
            choicePopupX = 0;
            choicePopupY = 0;
            choicePopupWidth = 0;
            choicePopupHeight = 0;
            discardReasonInput = null;
            discardOkButton = null;
            discardCancelButton = null;
            applyCollapsedPanelFocusState();
            return;
        }

        syncCheckpointNameDraftFromSelection();
        P2SChatSessionWidgets.BuildResult sessionWidgets = P2SChatSessionWidgets.build(
                new P2SChatSessionWidgets.Host() {
                    @Override
                    public net.minecraft.client.gui.Font font() {
                        return P2SChatScreen.this.font;
                    }

                    @Override
                    public Button addButton(Button button) {
                        return P2SChatScreen.this.p2sAddRenderableWidget(button);
                    }

                    @Override
                    public EditBox addEditBox(EditBox editBox) {
                        P2SChatScreen.this.p2sAddRenderableWidget(editBox);
                        return editBox;
                    }
                },
                new P2SChatSessionWidgets.Config(
                        panelX,
                        panelWidth,
                        PADDING,
                        INPUT_HEIGHT,
                        BUTTON_WIDTH,
                        TOP_BUTTON_HEIGHT,
                        SMALL_BUTTON_WIDTH,
                        CHOICE_BUTTON_COUNT,
                        getInputY(),
                        contextEditorFocused,
                        choicePopupVisible,
                        inputDraft,
                        discardReasonDraft,
                        checkpointNameDraft,
                        choiceCustomDraft,
                        modeLabel(),
                        this::onSendButton,
                        () -> com.p2s.compat.P2SClientLifecycleCompat.setScreen(this.minecraft, new P2SProjectListScreen(this)),
                        () -> com.p2s.compat.P2SClientLifecycleCompat.setScreen(this.minecraft, new P2SSessionListScreen(this)),
                        ClientAgentManager::newSession,
                        ClientAgentManager::submitManualCompact,
                        () -> {
                            infoOverlayVisible = !infoOverlayVisible;
                            infoOverlayScroll = 0;
                            if (infoOverlayVisible && choicePopupVisible) {
                                closeChoicePopup();
                            }
                        },
                        () -> com.p2s.compat.P2SClientLifecycleCompat.setScreen(this.minecraft, new P2SConfigScreen(this)),
                        ClientDiagnostics::start,
                        () -> com.p2s.compat.P2SClientLifecycleCompat.setScreen(this.minecraft, new P2SCheckpointListScreen(this)),
                        ClientAgentManager::submitPatchApply,
                        this::enterDiscardReasonMode,
                        () -> sendSessionAction("undo", ""),
                        () -> sendSessionAction("redo", ""),
                        this::createCheckpoint,
                        ClientSessionState::selectPreviousCheckpoint,
                        ClientSessionState::selectNextCheckpoint,
                        this::rollbackSelectedCheckpoint,
                        this::renameSelectedCheckpoint,
                        ClientSessionState::toggleRollbackMode,
                        this::toggleChoicePopup,
                        this::submitChoice,
                        this::submitCustomChoice,
                        this::closeChoicePopup,
                        this::confirmDiscard,
                        this::exitDiscardReasonMode
                )
        );

        input = sessionWidgets.input();
        sendButton = sessionWidgets.sendButton();
        compactButton = sessionWidgets.compactButton();
        configButton = sessionWidgets.configButton();
        applyButton = sessionWidgets.applyButton();
        discardButton = sessionWidgets.discardButton();
        undoButton = sessionWidgets.undoButton();
        redoButton = sessionWidgets.redoButton();
        checkpointCreateButton = sessionWidgets.checkpointCreateButton();
        checkpointListButton = sessionWidgets.checkpointListButton();
        checkpointPrevButton = sessionWidgets.checkpointPrevButton();
        checkpointNextButton = sessionWidgets.checkpointNextButton();
        checkpointRollbackButton = sessionWidgets.checkpointRollbackButton();
        checkpointModeButton = sessionWidgets.checkpointModeButton();
        checkpointNameInput = sessionWidgets.checkpointNameInput();
        checkpointRenameButton = sessionWidgets.checkpointRenameButton();
        infoButton = sessionWidgets.infoButton();
        choiceToggleButton = sessionWidgets.choiceToggleButton();
        choiceCustomInput = sessionWidgets.choiceCustomInput();
        choiceCustomSubmitButton = sessionWidgets.choiceCustomSubmitButton();
        choicePopupCloseButton = sessionWidgets.choicePopupCloseButton();
        choicePopupX = sessionWidgets.choicePopupX();
        choicePopupY = sessionWidgets.choicePopupY();
        choicePopupWidth = sessionWidgets.choicePopupWidth();
        choicePopupHeight = sessionWidgets.choicePopupHeight();
        discardReasonInput = sessionWidgets.discardReasonInput();
        discardOkButton = sessionWidgets.discardOkButton();
        discardCancelButton = sessionWidgets.discardCancelButton();
        choiceButtons.clear();
        choiceButtons.addAll(sessionWidgets.choiceButtons());
        if (choicePopupVisible && choiceCustomInput != null) {
            P2SWidgetCompat.setFocused(choiceCustomInput, true);
            P2SWidgetCompat.setFocused(input, false);
        }
        applyCollapsedPanelFocusState();
    }

    private void initContextWidgets(int panelX) {
        if (activeContextTab == ContextTab.SCRIPT && contextEditorLines.isEmpty()) {
            String selectedWorkspacePath = ClientSessionState.getSelectedWorkspacePath();
            String current = ClientSessionState.getWorkspaceFileToml(selectedWorkspacePath);
            if ((current == null || P2SBackport.isBlank(current)) && selectedWorkspacePath != null && !P2SBackport.isBlank(selectedWorkspacePath)) {
                current = ClientSessionState.getCurrentWorkspaceToml();
            }
            if (current != null && !P2SBackport.isBlank(current)) {
                setContextEditorText(current);
                contextLoadedDocId = selectedWorkspacePath == null ? "" : selectedWorkspacePath;
            } else {
                setContextEditorText(defaultWorkspaceToml(selectedWorkspacePath));
            }
        }
        contextScroll = Math.max(0, contextScroll);

        int leftWidth = Math.max(100, panelX - PADDING * 2);
        int explorerWidth = getExplorerVisibleWidth(leftWidth);
        if (workspaceRenameMode && (workspaceRenameDraft == null || P2SBackport.isBlank(workspaceRenameDraft))) {
            String selectedName = ClientSessionState.getSelectedWorkspaceLabel();
            workspaceRenameDraft = selectedName == null ? "" : selectedName;
        }
        if (workspaceCreateMode && (workspaceCreateDraft == null || P2SBackport.isBlank(workspaceCreateDraft))) {
            workspaceCreateDraft = workspaceCreateFolderMode ? defaultNewWorkspaceFolderPath() : defaultNewWorkspaceFilePath();
        }
        pruneCollapsedWorkspaceFolders();
        syncWorkspaceSelectionExpansion();

        P2SChatContextWidgets.BuildResult contextWidgets = P2SChatContextWidgets.build(
                new P2SChatContextWidgets.Host() {
                    @Override
                    public net.minecraft.client.gui.Font font() {
                        return P2SChatScreen.this.font;
                    }

                    @Override
                    public int screenHeight() {
                        return P2SChatScreen.this.height;
                    }

                    @Override
                    public Button addButton(Button button) {
                        return P2SChatScreen.this.p2sAddRenderableWidget(button);
                    }

                    @Override
                    public EditBox addEditBox(EditBox editBox) {
                        P2SChatScreen.this.p2sAddRenderableWidget(editBox);
                        return editBox;
                    }
                },
                new P2SChatContextWidgets.Config(
                        panelX,
                        explorerWidth,
                        PADDING,
                        INPUT_HEIGHT,
                        CONTEXT_FOOTER_HEIGHT,
                        CONTEXT_ROW_HEIGHT,
                        CONTEXT_ROW_GAP,
                        CONTEXT_EDITOR_PADDING,
                        EDITOR_MIN_WIDTH,
                        DOCK_TOGGLE_BUTTON_SIZE + DOCK_SPLITTER_WIDTH + 4,
                        explorerPanelCollapsed,
                        contextEditorCollapsed,
                        workspaceCreateMode,
                        workspaceCreateFolderMode,
                        workspaceRenameMode,
                        contextDiffMode,
                        selectedWorkspaceHasPendingPatch(),
                        workspaceCreateDraft,
                        workspaceRenameDraft,
                        ClientSessionState.getSelectedWorkspacePath(),
                        selectedExplorerFolderPath,
                        ClientSessionState.getWorkspaceFiles(),
                        workspaceFolders(),
                        P2SBackport.setCopyOf(collapsedWorkspaceFolders),
                        this::enterWorkspaceCreateFileMode,
                        this::enterWorkspaceCreateFolderMode,
                        this::enterWorkspaceRenameMode,
                        this::deleteSelectedWorkspaceDoc,
                        this::switchWorkspaceDoc,
                        this::toggleWorkspaceFolder,
                        this::confirmWorkspaceCreate,
                        this::exitWorkspaceCreateMode,
                        this::confirmWorkspaceRename,
                        this::exitWorkspaceRenameMode,
                        this::loadWorkspaceDiff,
                        this::fetchWorkspaceScript,
                        this::saveWorkspaceDoc,
                        this::clearContextQueue,
                        this::formatContextToml,
                        this::clearContextEditorText,
                        this::applySelectedPendingPatch,
                        this::enterDiscardReasonMode,
                        () -> navigateContextDiffChange(-1),
                        () -> navigateContextDiffChange(1)
                )
        );

        currentExplorerSplitterX = contextWidgets.currentExplorerSplitterX();
        contextVisibleRows = contextWidgets.contextVisibleRows();
        contextEditorX = contextWidgets.contextEditorX();
        contextEditorY = contextWidgets.contextEditorY();
        contextEditorWidth = contextWidgets.contextEditorWidth();
        contextEditorHeight = contextWidgets.contextEditorHeight();
        contextQueueTopY = contextWidgets.contextQueueTopY();
        workspaceDocCreateButton = contextWidgets.workspaceDocCreateButton();
        workspaceFolderCreateButton = contextWidgets.workspaceFolderCreateButton();
        workspaceRenameButton = contextWidgets.workspaceRenameButton();
        workspaceDeleteButton = contextWidgets.workspaceDeleteButton();
        workspaceCreateInput = contextWidgets.workspaceCreateInput();
        workspaceRenameInput = contextWidgets.workspaceRenameInput();
        workspaceRenameOkButton = contextWidgets.workspaceRenameOkButton();
        workspaceRenameCancelButton = contextWidgets.workspaceRenameCancelButton();
        workspaceDocButtons.clear();
        workspaceDocButtons.addAll(contextWidgets.workspaceDocButtons());
        explorerListX = contextWidgets.explorerListX();
        explorerListY = contextWidgets.explorerListY();
        explorerListWidth = contextWidgets.explorerListWidth();
        explorerListHeight = contextWidgets.explorerListHeight();
        explorerRowHeight = contextWidgets.explorerRowHeight();
        explorerRowGap = contextWidgets.explorerRowGap();
        explorerRows.clear();
        explorerRows.addAll(contextWidgets.explorerRows());
        Set<String> pathsInTree = new LinkedHashSet<>();
        for (P2SWorkspaceExplorerComponent.ExplorerRow row : explorerRows) {
            pathsInTree.add(row.path());
        }
        explorerHighlights.keySet().retainAll(pathsInTree);
        clampExplorerScroll();
        contextLoadButton = contextWidgets.contextLoadButton();
        contextSaveButton = contextWidgets.contextSaveButton();
        contextClearQueueButton = contextWidgets.contextClearQueueButton();
        contextFormatButton = contextWidgets.contextFormatButton();
        contextClearButton = contextWidgets.contextClearButton();
        contextApplyButton = contextWidgets.contextApplyButton();
        lastPendingFileCount = -1;
        contextDiscardButton = contextWidgets.contextDiscardButton();
        contextDiffPrevButton = contextWidgets.contextDiffPrevButton();
        contextDiffNextButton = contextWidgets.contextDiffNextButton();
        if (workspaceCreateMode) {
            P2SWidgetCompat.setFocused(workspaceCreateInput, true);
        } else {
            P2SWidgetCompat.setFocused(workspaceRenameInput, true);
        }

        if (contextDiffMode) {
            clampContextScroll();
        } else {
            clampContextCursor();
            clampContextScroll();
            ensureContextCursorVisible();
        }
    }

    private void captureContextControlState() {
        saveCurrentTabEditorState();
        if (workspaceCreateMode && workspaceCreateInput != null) {
            workspaceCreateDraft = workspaceCreateInput.getValue();
        }
        if (workspaceRenameMode && workspaceRenameInput != null) {
            workspaceRenameDraft = workspaceRenameInput.getValue();
        }
    }

    private void createWorkspaceDoc() {
        enterWorkspaceCreateFileMode();
    }

    private void enterWorkspaceCreateFileMode() {
        workspaceCreateMode = true;
        workspaceCreateFolderMode = false;
        workspaceRenameMode = false;
        collapsedPanelFocus = PanelFocus.LEFT;
        workspaceCreateDraft = defaultNewWorkspaceFilePath();
        createWidgets();
        P2SWidgetCompat.setFocused(workspaceCreateInput, true);
        if (!contextEditorCollapsed) {
            P2SWidgetCompat.setFocused(input, false);
        }
        setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.create_workspace_file"), "info");
    }

    private void enterWorkspaceCreateFolderMode() {
        workspaceCreateMode = true;
        workspaceCreateFolderMode = true;
        workspaceRenameMode = false;
        collapsedPanelFocus = PanelFocus.LEFT;
        workspaceCreateDraft = defaultNewWorkspaceFolderPath();
        createWidgets();
        P2SWidgetCompat.setFocused(workspaceCreateInput, true);
        if (!contextEditorCollapsed) {
            P2SWidgetCompat.setFocused(input, false);
        }
        setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.create_workspace_folder"), "info");
    }

    private void exitWorkspaceCreateMode() {
        workspaceCreateMode = false;
        workspaceCreateFolderMode = false;
        workspaceCreateDraft = "";
        createWidgets();
        if (!contextEditorCollapsed) {
            P2SWidgetCompat.setFocused(input, true);
        }
    }

    private void confirmWorkspaceCreate() {
        String rawValue = workspaceCreateInput != null ? workspaceCreateInput.getValue() : workspaceCreateDraft;
        String normalized = normalizeWorkspaceFolderPath(rawValue);
        if (P2SBackport.isBlank(normalized)) {
            setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.workspace_name_empty"), "danger");
            return;
        }
        if (workspaceCreateFolderMode) {
            if (workspaceFolderExists(normalized) || workspaceFileExists(normalized)) {
                setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.workspace_create_failed", normalized), "danger");
                return;
            }
            rememberWorkspaceFolder(normalized);
            selectedExplorerFolderPath = normalized;
            collapsedWorkspaceFolders.remove(normalized);
            workspaceExpandedSelectionPath = "";
            exitWorkspaceCreateMode();
            setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.folder_created", normalized), "success");
            return;
        }
        String rawPath = rawValue == null ? "" : rawValue.trim().replace('\\', '/');
        if (rawPath.endsWith("/")) {
            setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.workspace_create_failed", rawPath), "danger");
            return;
        }
        if (workspaceFileExists(normalized) || workspaceFolderExists(normalized)) {
            setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.workspace_create_failed", normalized), "danger");
            return;
        }
        submitCreateWorkspaceDoc(normalized);
    }

    private void submitCreateWorkspaceDoc(String pathValue) {
        JsonObject payload = new JsonObject();
        payload.addProperty("name", pathValue);
        payload.addProperty("path", pathValue);
        payload.addProperty("type", "manual");
        payload.addProperty("switchToNew", true);
        boolean hasSelection = ClientSelectionManager.getPos1() != null && ClientSelectionManager.getPos2() != null;
        payload.addProperty("from_selection", hasSelection);
        activeContextTab = ContextTab.SCRIPT;
        contextLoadedDocId = "";
        workspaceCreateMode = false;
        workspaceCreateFolderMode = false;
        workspaceCreateDraft = "";
        workspaceRenameMode = false;
        workspaceRenameDraft = "";
        clearContextDiffView();
        setContextStatus(P2SI18n.tr(hasSelection
                ? "screen.p2s.chat.context.status.creating_from_selection"
                : "screen.p2s.chat.context.status.creating_empty"), "muted");
        createWidgets();
        ClientToolBridge.call("create_workspace_file", payload)
                .thenAccept(result -> {
                    Minecraft mc = this.minecraft;
                    if (mc != null) {
                        com.p2s.compat.P2SClientLifecycleCompat.execute(mc, () -> {
                            if (!isToolOk(result)) {
                                setContextStatus(resolveToolError(result, "screen.p2s.chat.context.status.workspace_create_failed"), "danger");
                                return;
                            }
                            String createdPath = P2SI18n.getString(result, "path");
                            rememberWorkspaceFoldersForPath(createdPath);
                            selectedExplorerFolderPath = parentFolderOfWorkspacePath(createdPath);
                            workspaceExpandedSelectionPath = "";
                            ClientSessionState.setSelectedWorkspacePath(createdPath);
                            String workspaceToml = defaultWorkspaceToml(createdPath);
                            ClientSessionState.setWorkspaceFileToml(createdPath, workspaceToml);
                            setContextEditorText(workspaceToml);
                            contextLoadedDocId = createdPath == null ? "" : createdPath;
                            setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.workspace_created", createdPath), "success");
                            createWidgets();
                        });
                    }
                })
                .exceptionally(ex -> {
                    Minecraft mc = this.minecraft;
                    if (mc != null) {
                        com.p2s.compat.P2SClientLifecycleCompat.execute(mc, () -> setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.workspace_create_failed", shortError(ex.getMessage())), "danger"));
                    }
                    return null;
                });
    }

    private void saveWorkspaceDoc() {
        if (contextDiffMode) {
            setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.diff_read_only"), "warning");
            return;
        }
        String selectedWorkspacePath = ClientSessionState.getSelectedWorkspacePath();
        if (selectedWorkspacePath == null || P2SBackport.isBlank(selectedWorkspacePath)) {
            setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.no_workspace_selected"), "warning");
            return;
        }
        JsonObject args = new JsonObject();
        args.addProperty("path", selectedWorkspacePath);
        args.addProperty("workspace_toml", contextLinesToText());
        setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.saving_workspace"), "muted");
        ClientToolBridge.call("save_workspace_file", args)
                .thenAccept(result -> {
                    Minecraft mc = this.minecraft;
                    if (mc != null) {
                        com.p2s.compat.P2SClientLifecycleCompat.execute(mc, () -> {
                            if (!isToolOk(result)) {
                                setContextStatus(resolveToolError(result, "screen.p2s.chat.context.status.workspace_save_failed"), "danger");
                                return;
                            }
                            String workspaceToml = contextLinesToText();
                            ClientSessionState.setWorkspaceFileToml(selectedWorkspacePath, workspaceToml);
                            contextLoadedDocId = selectedWorkspacePath;
                            setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.workspace_saved", selectedWorkspacePath), "success");
                        });
                    }
                })
                .exceptionally(ex -> {
                    Minecraft mc = this.minecraft;
                    if (mc != null) {
                        com.p2s.compat.P2SClientLifecycleCompat.execute(mc, () -> setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.workspace_save_failed", shortError(ex.getMessage())), "danger"));
                    }
                    return null;
                });
    }

    private void switchWorkspaceDoc(String pathValue) {
        openWorkspaceDoc(pathValue, false);
    }

    private void openWorkspaceDoc(String pathValue, boolean preservePendingJump) {
        if (pathValue == null || P2SBackport.isBlank(pathValue)) {
            return;
        }
        if (ClientSessionState.isActive() && !ClientServerBridge.canSendSessionAction()) {
            ClientServerBridge.notifyMissingServer();
            return;
        }
        if (!preservePendingJump) {
            pendingWorkspaceJumpPath = "";
        }
        if (!ClientSessionState.setSelectedWorkspacePath(pathValue)) {
            return;
        }
        selectedExplorerFolderPath = parentFolderOfWorkspacePath(pathValue);
        if (ClientSessionState.isActive()) {
            JsonObject payload = new JsonObject();
            payload.addProperty("path", pathValue);
            sendSessionAction("session_select_workspace", payload.toString());
        }
        if (workspaceRenameMode) {
            workspaceRenameDraft = "";
        }
        activeContextTab = ContextTab.SCRIPT;
        contextLoadedDocId = "";
        clearContextDiffView();
        setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.switched_file"), "success");
        createWidgets();
    }

    private JsonObject workspaceReadArgs(boolean committed) {
        JsonObject args = new JsonObject();
        args.addProperty("committed", committed);
        String selectedWorkspacePath = ClientSessionState.getSelectedWorkspacePath();
        if (selectedWorkspacePath != null && !P2SBackport.isBlank(selectedWorkspacePath)) {
            args.addProperty("path", selectedWorkspacePath);
        }
        return args;
    }

    private String currentProjectId() {
        String projectId = ClientSessionState.getProjectId();
        return projectId == null ? "" : projectId.trim();
    }

    private List<String> workspaceFolders() {
        LinkedHashSet<String> folders = new LinkedHashSet<>(P2SClientConfig.getWorkspaceFolders(currentProjectId()));
        folders.addAll(collectWorkspaceFolderPathsFromFiles());
        return new ArrayList<>(folders);
    }

    private Set<String> collectWorkspaceFolderPathsFromFiles() {
        Set<String> folders = new LinkedHashSet<>();
        for (ClientSessionState.WorkspaceFileInfo file : ClientSessionState.getWorkspaceFiles()) {
            if (file == null || file.path() == null || P2SBackport.isBlank(file.path())) {
                continue;
            }
            String normalized = normalizeWorkspaceFolderPath(file.path());
            int slash = normalized.indexOf('/');
            while (slash >= 0) {
                folders.add(normalized.substring(0, slash));
                slash = normalized.indexOf('/', slash + 1);
            }
        }
        return folders;
    }

    private void pruneCollapsedWorkspaceFolders() {
        collapsedWorkspaceFolders.retainAll(new LinkedHashSet<>(workspaceFolders()));
    }

    private void syncWorkspaceSelectionExpansion() {
        String targetPath = ClientSessionState.getSelectedWorkspacePath();
        if (targetPath == null || P2SBackport.isBlank(targetPath)) {
            targetPath = selectedExplorerFolderPath;
        }
        String normalized = normalizeWorkspaceFolderPath(targetPath);
        if (normalized.equals(workspaceExpandedSelectionPath)) {
            return;
        }
        expandWorkspaceAncestors(normalized);
        workspaceExpandedSelectionPath = normalized;
    }

    private void expandWorkspaceAncestors(String workspacePath) {
        String normalized = normalizeWorkspaceFolderPath(workspacePath);
        int slash = normalized.lastIndexOf('/');
        while (slash > 0) {
            collapsedWorkspaceFolders.remove(normalized.substring(0, slash));
            slash = normalized.lastIndexOf('/', slash - 1);
        }
    }

    private void selectWorkspaceFolder(String folderPath) {
        String normalized = normalizeWorkspaceFolderPath(folderPath);
        if (P2SBackport.isBlank(normalized)) {
            return;
        }
        selectedExplorerFolderPath = normalized;
        workspaceExpandedSelectionPath = "";
        createWidgets();
    }

    private void toggleWorkspaceFolder(String folderPath) {
        String normalized = normalizeWorkspaceFolderPath(folderPath);
        if (P2SBackport.isBlank(normalized)) {
            return;
        }
        selectedExplorerFolderPath = normalized;
        if (!collapsedWorkspaceFolders.add(normalized)) {
            collapsedWorkspaceFolders.remove(normalized);
        }
        workspaceExpandedSelectionPath = "";
        createWidgets();
    }

    private int getExplorerRowStep() {
        return Math.max(1, explorerRowHeight + explorerRowGap);
    }

    private int getExplorerMaxScroll() {
        int contentHeight = Math.max(0, explorerRows.size() * getExplorerRowStep() - explorerRowGap);
        return Math.max(0, contentHeight - explorerListHeight);
    }

    private void clampExplorerScroll() {
        explorerScrollOffset = clamp(explorerScrollOffset, 0, getExplorerMaxScroll());
    }

    private boolean isInsideExplorerList(double mouseX, double mouseY) {
        return !explorerPanelCollapsed
                && explorerListWidth > 0
                && explorerListHeight > 0
                && mouseX >= explorerListX
                && mouseX <= explorerListX + explorerListWidth
                && mouseY >= explorerListY
                && mouseY <= explorerListY + explorerListHeight;
    }

    private String trimEndToWidth(String text, int maxWidth) {
        if (text == null || P2SBackport.isBlank(text) || this.font == null || maxWidth <= 0) {
            return text == null ? "" : text;
        }
        if (this.font.width(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "...";
        int maxChars = text.length();
        while (maxChars > 1) {
            String candidate = text.substring(0, maxChars) + ellipsis;
            if (this.font.width(candidate) <= maxWidth) {
                return candidate;
            }
            maxChars--;
        }
        return ellipsis;
    }

    private String explorerFolderMeta(P2SWorkspaceExplorerComponent.ExplorerRow row) {
        if (row == null || row.itemCount() <= 0) {
            return "";
        }
        return Integer.toString(row.itemCount());
    }

    private String explorerFileBadge(P2SWorkspaceExplorerComponent.ExplorerRow row) {
        if (row == null || !row.pending()) {
            return "";
        }
        return row.changedBlocks() > 0 ? "M" + row.changedBlocks() : "M";
    }

    private boolean handleExplorerClick(double mouseX, double mouseY) {
        if (!isInsideExplorerList(mouseX, mouseY)) {
            return false;
        }
        for (int index = explorerHitAreas.size() - 1; index >= 0; index--) {
            ExplorerHitArea area = explorerHitAreas.get(index);
            if (!area.contains(mouseX, mouseY)) {
                continue;
            }
            if (area.toggle()) {
                toggleWorkspaceFolder(area.path());
            } else if (area.folder()) {
                selectWorkspaceFolder(area.path());
            } else {
                openWorkspaceDoc(area.path(), false);
            }
            return true;
        }
        return true;
    }

    private String defaultNewWorkspaceFilePath() {
        String baseFolder = selectedCreateBaseFolder();
        int next = Math.max(1, ClientSessionState.getWorkspaceFiles().size() + 1);
        String prefix = baseFolder == null || P2SBackport.isBlank(baseFolder) ? "workspace" : baseFolder;
        String candidate = prefix + "/file-" + next + ".toml";
        while (workspaceFileExists(candidate) || workspaceFolderExists(candidate)) {
            next++;
            candidate = prefix + "/file-" + next + ".toml";
        }
        return candidate;
    }

    private String defaultNewWorkspaceFolderPath() {
        String baseFolder = selectedCreateBaseFolder();
        int next = Math.max(1, workspaceFolders().size() + 1);
        String prefix = baseFolder == null || P2SBackport.isBlank(baseFolder) ? "workspace" : baseFolder;
        String candidate = prefix + "/folder-" + next;
        while (workspaceFolderExists(candidate) || workspaceFileExists(candidate)) {
            next++;
            candidate = prefix + "/folder-" + next;
        }
        return candidate;
    }

    private String selectedCreateBaseFolder() {
        if (selectedExplorerFolderPath != null && !P2SBackport.isBlank(selectedExplorerFolderPath)) {
            return selectedExplorerFolderPath;
        }
        return parentFolderOfWorkspacePath(ClientSessionState.getSelectedWorkspacePath());
    }

    private String parentFolderOfWorkspacePath(String pathValue) {
        String normalized = normalizeWorkspaceFolderPath(pathValue);
        int slash = normalized.lastIndexOf('/');
        return slash > 0 ? normalized.substring(0, slash) : "";
    }

    private boolean workspaceFileExists(String pathValue) {
        String normalized = normalizeWorkspaceFolderPath(pathValue);
        if (P2SBackport.isBlank(normalized)) {
            return false;
        }
        for (ClientSessionState.WorkspaceFileInfo file : ClientSessionState.getWorkspaceFiles()) {
            if (file != null && normalized.equals(file.path())) {
                return true;
            }
        }
        return false;
    }

    private boolean workspaceFolderExists(String folderPath) {
        String normalized = normalizeWorkspaceFolderPath(folderPath);
        return !P2SBackport.isBlank(normalized) && workspaceFolders().contains(normalized);
    }

    private void rememberWorkspaceFolder(String folderPath) {
        P2SClientConfig.addWorkspaceFolder(currentProjectId(), folderPath, true);
    }

    private void rememberWorkspaceFoldersForPath(String pathValue) {
        P2SClientConfig.ensureWorkspaceFoldersForPath(currentProjectId(), pathValue, true);
    }

    private String normalizeWorkspaceFolderPath(String value) {
        String normalized = value == null ? "" : value.trim().replace('\\', '/');
        while (normalized.startsWith("/")) {
            normalized = normalized.substring(1);
        }
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized.replaceAll("/{2,}", "/");
    }

    private void syncActiveDocScriptIfNeeded() {
        if (activeContextTab != ContextTab.SCRIPT || contextDiffMode) {
            return;
        }
        String selectedWorkspacePath = ClientSessionState.getSelectedWorkspacePath();
        if (selectedWorkspacePath == null || P2SBackport.isBlank(selectedWorkspacePath)) {
            return;
        }
        if (selectedWorkspacePath.equals(contextLoadedDocId)) {
            return;
        }
        String script = ClientSessionState.getWorkspaceFileToml(selectedWorkspacePath);
        if ((script == null || P2SBackport.isBlank(script)) && selectedWorkspacePath != null && !P2SBackport.isBlank(selectedWorkspacePath)) {
            script = ClientSessionState.getCurrentWorkspaceToml();
        }
        if (script == null || P2SBackport.isBlank(script)) {
            setContextEditorText(defaultWorkspaceToml(selectedWorkspacePath));
            contextLoadedDocId = selectedWorkspacePath;
            return;
        }
        setContextEditorText(script);
        contextLoadedDocId = selectedWorkspacePath;
    }

    private ClientSessionState.WorkspaceFileInfo selectedWorkspaceFile() {
        String selectedWorkspacePath = ClientSessionState.getSelectedWorkspacePath();
        if (selectedWorkspacePath == null || P2SBackport.isBlank(selectedWorkspacePath)) {
            return null;
        }
        for (ClientSessionState.WorkspaceFileInfo file : ClientSessionState.getWorkspaceFiles()) {
            if (file != null && selectedWorkspacePath.equals(file.path())) {
                return file;
            }
        }
        return null;
    }

    private boolean selectedWorkspaceHasPendingPatch() {
        ClientSessionState.WorkspaceFileInfo file = selectedWorkspaceFile();
        return file != null && file.hasPendingPatch();
    }

    private String selectedWorkspacePendingSignature() {
        ClientSessionState.WorkspaceFileInfo file = selectedWorkspaceFile();
        if (file == null || !file.hasPendingPatch()) {
            return "";
        }
        String summary = file.path().equals(ClientSessionState.getPendingPath()) ? ClientSessionState.getPendingSummary() : "";
        return file.path() + "|" + file.revision() + "|" + file.pendingChangedBlocks() + "|" + summary;
    }

    /**
     * The visible Apply button lives in the context panel; show "n/N" and the Shift+click hint
     * there when more than one file has staged changes.
     */
    private void updateApplyButtonCount() {
        if (contextApplyButton == null) return;
        List<String> pending = ClientSessionState.getPendingWorkspacePaths();
        int total = pending.size();
        String selected = ClientSessionState.getPendingPath();
        int index = 0;
        if (ClientSessionState.hasPendingPatch() && pending.contains(selected)) {
            index = 1;
            for (String path : pending) {
                if (path.compareTo(selected) < 0) index++;
            }
        }
        int key = total * 10_000 + index;
        if (key == lastPendingFileCount) return;
        lastPendingFileCount = key;
        Component label = P2SI18n.tr("screen.p2s.chat.apply");
        if (total > 1 && index > 0) label = P2SI18n.append(label, P2SI18n.lit(" " + index + "/" + total));
        P2SWidgetCompat.setMessage(contextApplyButton, label);
        P2SWidgetCompat.setTooltip(contextApplyButton, total > 1 ? P2SI18n.tr("screen.p2s.chat.apply_all_hint", total) : null);
    }

    private boolean canActOnSelectedPendingPatch() {
        String selectedWorkspacePath = ClientSessionState.getSelectedWorkspacePath();
        String pendingPath = ClientSessionState.getPendingPath();
        return ClientSessionState.hasPendingPatch()
                && selectedWorkspacePath != null
                && !P2SBackport.isBlank(selectedWorkspacePath)
                && selectedWorkspacePath.equals(pendingPath);
    }

    private void syncInlineDiffIfNeeded() {
        if (activeContextTab != ContextTab.SCRIPT) {
            return;
        }
        String selectedWorkspacePath = ClientSessionState.getSelectedWorkspacePath();
        if (selectedWorkspacePath == null || P2SBackport.isBlank(selectedWorkspacePath)) {
            if (contextDiffMode) {
                clearContextDiffView();
            }
            return;
        }
        String pendingSignature = selectedWorkspacePendingSignature();
        if (!P2SBackport.isBlank(pendingSignature)) {
            if ((!contextDiffMode || !pendingSignature.equals(contextDiffLoadedSignature)) && !contextDiffLoading) {
                loadWorkspaceDiff();
            }
            return;
        }
        if (contextDiffMode) {
            clearContextDiffView();
        }
    }

    private void queueNextPendingWorkspaceJump() {
        if (!canActOnSelectedPendingPatch()) {
            pendingWorkspaceJumpPath = "";
            return;
        }
        String currentPath = ClientSessionState.getPendingPath();
        List<ClientSessionState.WorkspaceFileInfo> files = ClientSessionState.getWorkspaceFiles();
        if (files.isEmpty()) {
            pendingWorkspaceJumpPath = "";
            return;
        }
        int startIndex = -1;
        for (int i = 0; i < files.size(); i++) {
            ClientSessionState.WorkspaceFileInfo file = files.get(i);
            if (file != null && currentPath.equals(file.path())) {
                startIndex = i;
                break;
            }
        }
        String nextPath = "";
        for (int offset = 1; offset <= files.size(); offset++) {
            int index = startIndex >= 0 ? (startIndex + offset) % files.size() : offset - 1;
            ClientSessionState.WorkspaceFileInfo file = files.get(index);
            if (file != null && file.hasPendingPatch() && !currentPath.equals(file.path())) {
                nextPath = file.path();
                break;
            }
        }
        pendingWorkspaceJumpPath = nextPath;
    }

    private void processPendingWorkspaceJumpIfReady() {
        if (pendingWorkspaceJumpPath == null || P2SBackport.isBlank(pendingWorkspaceJumpPath)) {
            return;
        }
        ClientSessionState.WorkspaceFileInfo selected = selectedWorkspaceFile();
        if (selected != null && selected.hasPendingPatch()) {
            return;
        }
        String targetPath = pendingWorkspaceJumpPath;
        pendingWorkspaceJumpPath = "";
        if (!P2SBackport.isBlank(targetPath)) {
            openWorkspaceDoc(targetPath, true);
        }
    }

    private void refreshWorkspaceExplorerIfNeeded() {
        StringBuilder sb = new StringBuilder();
        sb.append(ClientSessionState.getSelectedWorkspacePath()).append('|');
        List<ClientSessionState.WorkspaceFileInfo> docs = ClientSessionState.getWorkspaceFiles();
        sb.append(docs.size());
        for (ClientSessionState.WorkspaceFileInfo doc : docs) {
            if (doc == null) {
                continue;
            }
            sb.append('|').append(doc.path())
                    .append(':').append(doc.name())
                    .append(':').append(doc.path())
                    .append(':').append(doc.type())
                    .append(':').append(doc.hasPendingPatch())
                    .append(':').append(doc.revision());
        }
        String signature = sb.toString();
        if (signature.equals(workspaceUiSignature)) {
            return;
        }
        workspaceUiSignature = signature;
        createWidgets();
    }

    private String activeContextFileName() {
        String selectedWorkspaceLabel = ClientSessionState.getSelectedWorkspaceLabel();
        if (selectedWorkspaceLabel == null || P2SBackport.isBlank(selectedWorkspaceLabel)) {
            String fallbackWorkspacePath = ClientSessionState.getSelectedWorkspacePath();
            selectedWorkspaceLabel = (fallbackWorkspacePath == null || P2SBackport.isBlank(fallbackWorkspacePath)) ? "workspace/main.toml" : fallbackWorkspacePath;
        }
        switch (activeContextTab) {
            case SCRIPT:
                return selectedWorkspaceLabel;
            case DIFF:
                return selectedWorkspaceLabel + ".diff";
            default:
                throw new AssertionError("Unreachable switch branch");
        }
    }

    private void saveCurrentTabEditorState() {
        switch (activeContextTab) {
            case SCRIPT:
                {
                workspaceTomlLines.clear();
                workspaceTomlLines.addAll(contextEditorLines);
                scriptCursorLine = contextCursorLine;
                scriptCursorColumn = contextCursorColumn;
                scriptScroll = contextScroll;
            }
                break;
            case DIFF:
                {
                // Diff view uses contextDiffLines, no editor state to save
            }
                break;
        }
    }

    private void restoreTabEditorState(ContextTab tab) {
        switch (tab) {
            case SCRIPT:
                {
                contextDiffMode = false;
                contextEditorLines.clear();
                if (workspaceTomlLines.isEmpty()) {
                    contextEditorLines.add("");
                } else {
                    contextEditorLines.addAll(workspaceTomlLines);
                }
                contextCursorLine = scriptCursorLine;
                contextCursorColumn = scriptCursorColumn;
                contextScroll = scriptScroll;
            }
                break;
            case DIFF:
                {
                contextDiffMode = true;
                contextScroll = 0;
            }
                break;
        }
        contextPreferredColumn = -1;
        clearContextSelection();
        contextMouseSelecting = false;
        hideContextSelectionConfirm();
    }

    private void switchContextTab(ContextTab newTab) {
        if (newTab == activeContextTab) {
            return;
        }
        saveCurrentTabEditorState();
        activeContextTab = newTab;
        restoreTabEditorState(newTab);
        createWidgets();
    }

    private void fetchWorkspaceScript() {
        if (scriptLoading) {
            setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.already_fetching"), "warning");
            return;
        }
        scriptLoading = true;
        setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.fetching_script"), "muted");

        String selectedWorkspacePath = ClientSessionState.getSelectedWorkspacePath();
        ClientToolBridge.call("read_workspace_file", workspaceReadArgs(true))
                .thenAccept(result -> {
                    Minecraft mc = this.minecraft;
                    if (mc != null) {
                        com.p2s.compat.P2SClientLifecycleCompat.execute(mc, () -> {
                            scriptLoading = false;
                            String scriptText = extractWorkspaceTomlText(result);
                            if (P2SBackport.isBlank(scriptText)) {
                                scriptText = defaultWorkspaceToml(selectedWorkspacePath);
                                setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.no_script_data"), "warning");
                            } else {
                                setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.script_loaded"), "success");
                            }
                            if (selectedWorkspacePath != null && !P2SBackport.isBlank(selectedWorkspacePath)) {
                                ClientSessionState.setWorkspaceFileToml(selectedWorkspacePath, scriptText);
                            }
                            if (activeContextTab == ContextTab.SCRIPT) {
                                setContextEditorText(scriptText);
                                contextLoadedDocId = selectedWorkspacePath == null ? "" : selectedWorkspacePath;
                            } else {
                                // Update cache only
                                workspaceTomlLines.clear();
                                String[] lines = scriptText.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
                                for (String line : lines) {
                                    workspaceTomlLines.add(line == null ? "" : line);
                                }
                                if (workspaceTomlLines.isEmpty()) {
                                    workspaceTomlLines.add("");
                                }
                                scriptCursorLine = 0;
                                scriptCursorColumn = 0;
                                scriptScroll = 0;
                                contextLoadedDocId = selectedWorkspacePath == null ? "" : selectedWorkspacePath;
                            }
                        });
                    }
                })
                .exceptionally(ex -> {
                    Minecraft mc = this.minecraft;
                    if (mc != null) {
                        com.p2s.compat.P2SClientLifecycleCompat.execute(mc, () -> {
                            scriptLoading = false;
                            setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.script_fetch_failed", shortError(ex.getMessage())), "danger");
                        });
                    }
                    return null;
                });
    }


    private void loadWorkspaceDiff() {
        String selectedWorkspacePath = ClientSessionState.getSelectedWorkspacePath();
        if (selectedWorkspacePath == null || P2SBackport.isBlank(selectedWorkspacePath)) {
            return;
        }
        if (contextDiffLoading) {
            return;
        }
        String diffSignature = selectedWorkspacePendingSignature();
        contextDiffLoading = true;
        contextDiffLoadedPath = selectedWorkspacePath;
        setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.loading_diff"), "muted");

        JsonObject committedArgs = workspaceReadArgs(true);
        JsonObject stagedArgs = workspaceReadArgs(false);

        ClientToolBridge.call("read_workspace_file", committedArgs)
                .thenCombine(ClientToolBridge.call("read_workspace_file", stagedArgs), (committed, staged) -> {
                    String committedText = extractWorkspaceTomlText(committed);
                    String stagedText = extractWorkspaceTomlText(staged);
                    return buildContextDiffView(committedText, stagedText);
                })
                .thenAccept(diff -> {
                    Minecraft mc = this.minecraft;
                    if (mc != null) {
                        com.p2s.compat.P2SClientLifecycleCompat.execute(mc, () -> {
                            contextDiffLoading = false;
                            if (!selectedWorkspacePath.equals(ClientSessionState.getSelectedWorkspacePath())) {
                                if (selectedWorkspacePath.equals(contextDiffLoadedPath)) {
                                    contextDiffLoadedPath = "";
                                    contextDiffLoadedSignature = "";
                                }
                                return;
                            }
                            contextDiffLoadedPath = selectedWorkspacePath;
                            contextDiffLoadedSignature = diffSignature;
                            applyContextDiffView(diff);
                        });
                    }
                })
                .exceptionally(ex -> {
                    Minecraft mc = this.minecraft;
                    if (mc != null) {
                        com.p2s.compat.P2SClientLifecycleCompat.execute(mc, () -> {
                            contextDiffLoading = false;
                            if (selectedWorkspacePath.equals(contextDiffLoadedPath)) {
                                contextDiffLoadedPath = "";
                                contextDiffLoadedSignature = "";
                            }
                            setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.diff_failed", shortError(ex.getMessage())), "danger");
                        });
                    }
                    return null;
                });
    }

    private String extractWorkspaceTomlText(JsonObject toolPayload) {
        if (toolPayload == null || !toolPayload.has("state") || !toolPayload.get("state").isJsonObject()) {
            return "";
        }
        JsonObject state = toolPayload.getAsJsonObject("state");
        if (state.has("workspace_toml") && state.get("workspace_toml").isJsonPrimitive()) {
            return state.get("workspace_toml").getAsString();
        }
        return "";
    }

    private String[] normalizeLines(String text) {
        if (text == null) {
            return new String[0];
        }
        return text.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
    }

    private DiffBuildResult buildContextDiffView(String committedText, String stagedText) {
        String[] committedAll = normalizeLines(committedText);
        String[] stagedAll = normalizeLines(stagedText);
        int committedTotal = committedAll.length;
        int stagedTotal = stagedAll.length;

        boolean truncated = false;
        String[] committed = committedAll;
        String[] staged = stagedAll;
        if (committed.length > CONTEXT_DIFF_MAX_SOURCE_LINES) {
            committed = Arrays.copyOf(committed, CONTEXT_DIFF_MAX_SOURCE_LINES);
            truncated = true;
        }
        if (staged.length > CONTEXT_DIFF_MAX_SOURCE_LINES) {
            staged = Arrays.copyOf(staged, CONTEXT_DIFF_MAX_SOURCE_LINES);
            truncated = true;
        }

        List<DiffOp> ops = buildDiffOps(committed, staged);
        List<DiffViewLine> lines = new ArrayList<>();
        List<Integer> changeRows = new ArrayList<>();

        int oldLineNo = 1;
        int newLineNo = 1;
        int i = 0;
        while (i < ops.size()) {
            DiffOp op = ops.get(i);
            if (op.type() == DiffOpType.SAME) {
                int runStart = i;
                while (i < ops.size() && ops.get(i).type() == DiffOpType.SAME) {
                    i++;
                }
                int runLength = i - runStart;
                int collapseThreshold = CONTEXT_DIFF_EQUAL_CONTEXT_LINES * 2 + 2;
                if (runLength <= collapseThreshold) {
                    for (int j = runStart; j < i; j++) {
                        lines.add(new DiffViewLine(DiffLineType.SAME, oldLineNo, newLineNo, ops.get(j).text()));
                        oldLineNo++;
                        newLineNo++;
                    }
                } else {
                    int context = CONTEXT_DIFF_EQUAL_CONTEXT_LINES;
                    for (int j = 0; j < context; j++) {
                        lines.add(new DiffViewLine(DiffLineType.SAME, oldLineNo, newLineNo, ops.get(runStart + j).text()));
                        oldLineNo++;
                        newLineNo++;
                    }

                    int hidden = runLength - context * 2;
                    lines.add(new DiffViewLine(DiffLineType.SKIP, -1, -1, "... " + hidden + " unchanged lines ..."));
                    oldLineNo += hidden;
                    newLineNo += hidden;

                    for (int j = i - context; j < i; j++) {
                        lines.add(new DiffViewLine(DiffLineType.SAME, oldLineNo, newLineNo, ops.get(j).text()));
                        oldLineNo++;
                        newLineNo++;
                    }
                }
                continue;
            }

            if (op.type() == DiffOpType.REMOVE) {
                lines.add(new DiffViewLine(DiffLineType.REMOVED, oldLineNo, -1, op.text()));
                changeRows.add(lines.size() - 1);
                oldLineNo++;
                i++;
                continue;
            }

            lines.add(new DiffViewLine(DiffLineType.ADDED, -1, newLineNo, op.text()));
            changeRows.add(lines.size() - 1);
            newLineNo++;
            i++;
        }

        if (truncated) {
            lines.add(new DiffViewLine(
                    DiffLineType.SKIP,
                    -1,
                    -1,
                    "... diff source truncated at " + CONTEXT_DIFF_MAX_SOURCE_LINES + " lines per side ..."
            ));
        }

        return new DiffBuildResult(lines, changeRows, committedTotal, stagedTotal, truncated);
    }

    private List<DiffOp> buildDiffOps(String[] committed, String[] staged) {
        int n = committed.length;
        int m = staged.length;
        int[][] lcs = new int[n + 1][m + 1];
        for (int i = n - 1; i >= 0; i--) {
            for (int j = m - 1; j >= 0; j--) {
                if (committed[i].equals(staged[j])) {
                    lcs[i][j] = lcs[i + 1][j + 1] + 1;
                } else {
                    lcs[i][j] = Math.max(lcs[i + 1][j], lcs[i][j + 1]);
                }
            }
        }

        List<DiffOp> ops = new ArrayList<>();
        int i = 0;
        int j = 0;
        while (i < n || j < m) {
            if (i < n && j < m && committed[i].equals(staged[j])) {
                ops.add(new DiffOp(DiffOpType.SAME, committed[i]));
                i++;
                j++;
                continue;
            }
            if (j < m && (i == n || lcs[i][j + 1] >= lcs[i + 1][j])) {
                ops.add(new DiffOp(DiffOpType.ADD, staged[j]));
                j++;
                continue;
            }
            if (i < n) {
                ops.add(new DiffOp(DiffOpType.REMOVE, committed[i]));
                i++;
            }
        }
        return ops;
    }

    private void clearContextDiffView() {
        exitDiffViewMode();
        clearDiffData();
        contextDiffLoading = false;
        contextDiffLoadedPath = "";
        contextDiffLoadedSignature = "";
    }

    private void exitDiffViewMode() {
        contextDiffMode = false;
    }

    private void clearDiffData() {
        contextDiffLines.clear();
        contextDiffChangeRows.clear();
        contextDiffNavIndex = -1;
    }

    private void applyContextDiffView(DiffBuildResult diff) {
        if (diff == null) {
            setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.diff_failed_empty"), "danger");
            return;
        }
        contextDiffMode = true;
        contextDiffLines.clear();
        contextDiffLines.addAll(diff.lines());
        contextDiffChangeRows.clear();
        contextDiffChangeRows.addAll(diff.changeRows());
        contextDiffNavIndex = contextDiffChangeRows.isEmpty() ? -1 : 0;

        contextCursorLine = 0;
        contextCursorColumn = 0;
        contextPreferredColumn = -1;
        clearContextSelection();
        contextMouseSelecting = false;
        hideContextSelectionConfirm();

        if (!contextDiffChangeRows.isEmpty()) {
            int target = contextDiffChangeRows.get(contextDiffNavIndex);
            contextScroll = Math.max(0, target - Math.max(1, contextVisibleRows) / 2);
        } else {
            contextScroll = 0;
        }
        clampContextScroll();
        setContextEditorFocused(true);

        setContextStatus(P2SI18n.tr(diff.truncated()
                ? "screen.p2s.chat.context.status.diff_loaded_truncated"
                : "screen.p2s.chat.context.status.diff_loaded",
                diff.committedLineCount(), diff.stagedLineCount(), diff.changeRows().size()), "success");
    }

    private void navigateContextDiffChange(int direction) {
        if (!contextDiffMode) {
            setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.diff_not_active"), "warning");
            return;
        }
        if (contextDiffChangeRows.isEmpty()) {
            setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.diff_no_changes"), "warning");
            return;
        }
        int size = contextDiffChangeRows.size();
        if (contextDiffNavIndex < 0 || contextDiffNavIndex >= size) {
            contextDiffNavIndex = direction >= 0 ? 0 : size - 1;
        } else {
            contextDiffNavIndex = (contextDiffNavIndex + (direction >= 0 ? 1 : -1) + size) % size;
        }
        int row = contextDiffChangeRows.get(contextDiffNavIndex);
        contextScroll = Math.max(0, row - Math.max(1, contextVisibleRows) / 2);
        clampContextScroll();
        setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.diff_change", contextDiffNavIndex + 1, size), "info");
    }

    private void focusNearestDiffChange(int rowIndex) {
        if (!contextDiffMode || contextDiffChangeRows.isEmpty()) {
            return;
        }
        int bestIndex = 0;
        int bestDist = Integer.MAX_VALUE;
        for (int i = 0; i < contextDiffChangeRows.size(); i++) {
            int dist = Math.abs(contextDiffChangeRows.get(i) - rowIndex);
            if (dist < bestDist) {
                bestDist = dist;
                bestIndex = i;
            }
        }
        contextDiffNavIndex = bestIndex;
        int row = contextDiffChangeRows.get(bestIndex);
        contextScroll = Math.max(0, row - Math.max(1, contextVisibleRows) / 2);
        clampContextScroll();
    }

    private void formatContextToml() {
        if (contextDiffMode) {
            setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.diff_read_only"), "warning");
            return;
        }
        String raw = contextLinesToText();
        if (P2SBackport.isBlank(raw)) {
            setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.nothing_to_format"), "warning");
            return;
        }
        try {
            String formatted = WorkspaceTomlCodec.format(raw);
            setContextEditorText(formatted);
            setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.workspace_toml_formatted"), "success");
        } catch (Exception e) {
            setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.invalid_workspace_toml", shortError(e.getMessage())), "danger");
        }
    }

    private void clearContextEditorText() {
        setContextEditorText(defaultWorkspaceToml(ClientSessionState.getSelectedWorkspacePath()));
        setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.workspace_cleared"), "success");
    }

    private void clearContextQueue() {
        queuedContexts.clear();
        setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.queue_cleared"), "success");
    }

    private void setContextEditorText(String text) {
        exitDiffViewMode();
        contextEditorLines.clear();
        String normalized = text == null ? "" : text;
        String[] lines = normalized.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        if (lines.length == 0) {
            contextEditorLines.add("");
        } else {
            for (String line : lines) {
                contextEditorLines.add(line == null ? "" : line);
            }
        }
        if (contextEditorLines.isEmpty()) {
            contextEditorLines.add("");
        }
        contextScroll = 0;
        contextCursorLine = 0;
        contextCursorColumn = 0;
        contextPreferredColumn = -1;
        clearContextSelection();
        contextMouseSelecting = false;
        hideContextSelectionConfirm();
        clampContextScroll();
        clampContextCursor();
        ensureContextCursorVisible();
    }

    private String defaultWorkspaceToml(String workspacePath) {
        ClientSessionState.WorkspaceFileInfo info = null;
        String normalizedPath = workspacePath == null ? "" : workspacePath.trim();
        for (ClientSessionState.WorkspaceFileInfo file : ClientSessionState.getWorkspaceFiles()) {
            if (file != null && normalizedPath.equals(file.path())) {
                info = file;
                break;
            }
        }
        if (info == null) {
            info = selectedWorkspaceFile();
        }

        ProjectPersistence.Vec3Data origin = null;
        if (info != null) {
            origin = new ProjectPersistence.Vec3Data();
            origin.x = info.originX();
            origin.y = info.originY();
            origin.z = info.originZ();
        }

        ProjectPersistence.Vec3Data size = null;
        if (info != null && info.hasSize()) {
            size = new ProjectPersistence.Vec3Data();
            size.x = info.sizeX();
            size.y = info.sizeY();
            size.z = info.sizeZ();
        }

        String resolvedPath = P2SBackport.isBlank(normalizedPath)
                ? (info == null ? "workspace/main.toml" : info.path())
                : normalizedPath;
        String type = info == null ? "manual" : info.type();
        return WorkspaceTomlCodec.emptyWorkspaceToml(resolvedPath, type, origin, size);
    }

    private void clampContextCursor() {
        if (contextEditorLines.isEmpty()) {
            contextEditorLines.add("");
        }
        contextCursorLine = Math.max(0, Math.min(contextCursorLine, contextEditorLines.size() - 1));
        String line = contextEditorLines.get(contextCursorLine);
        int maxColumn = line == null ? 0 : line.length();
        contextCursorColumn = Math.max(0, Math.min(contextCursorColumn, maxColumn));
        clampContextSelectionAnchor();
    }

    private void clampContextSelectionAnchor() {
        if (!contextSelectionActive) {
            return;
        }
        if (contextEditorLines.isEmpty()) {
            clearContextSelection();
            return;
        }
        contextSelectionAnchorLine = Math.max(0, Math.min(contextSelectionAnchorLine, contextEditorLines.size() - 1));
        String line = getContextLine(contextSelectionAnchorLine);
        contextSelectionAnchorColumn = Math.max(0, Math.min(contextSelectionAnchorColumn, line.length()));
    }

    private void ensureContextCursorVisible() {
        if (contextDiffMode) {
            clampContextScroll();
            return;
        }
        clampContextCursor();
        int visibleRows = Math.max(1, contextVisibleRows);
        if (contextCursorLine < contextScroll) {
            contextScroll = contextCursorLine;
        } else if (contextCursorLine >= contextScroll + visibleRows) {
            contextScroll = contextCursorLine - visibleRows + 1;
        }
        clampContextScroll();
    }

    private void setContextCursor(int line, int column, boolean keepPreferredColumn) {
        if (contextDiffMode) {
            return;
        }
        contextCursorLine = line;
        contextCursorColumn = column;
        if (!keepPreferredColumn) {
            contextPreferredColumn = -1;
        }
        ensureContextCursorVisible();
    }

    private String getContextLine(int lineIndex) {
        if (lineIndex < 0 || lineIndex >= contextEditorLines.size()) {
            return "";
        }
        String value = contextEditorLines.get(lineIndex);
        return value == null ? "" : value;
    }

    private void setContextLine(int lineIndex, String value) {
        if (lineIndex < 0 || lineIndex >= contextEditorLines.size()) {
            return;
        }
        contextEditorLines.set(lineIndex, value == null ? "" : value);
    }

    private void clearContextSelection() {
        contextSelectionActive = false;
        hideContextSelectionConfirm();
    }

    private boolean hasContextSelection() {
        if (!contextSelectionActive) {
            return false;
        }
        clampContextSelectionAnchor();
        return contextSelectionAnchorLine != contextCursorLine || contextSelectionAnchorColumn != contextCursorColumn;
    }

    private void ensureSelectionAnchor() {
        if (contextSelectionActive) {
            return;
        }
        contextSelectionActive = true;
        contextSelectionAnchorLine = contextCursorLine;
        contextSelectionAnchorColumn = contextCursorColumn;
    }

    private void updateContextSelectionForCursorMove(boolean selecting) {
        if (selecting) {
            ensureSelectionAnchor();
            return;
        }
        clearContextSelection();
    }

    private int compareContextPosition(int line1, int col1, int line2, int col2) {
        if (line1 != line2) {
            return Integer.compare(line1, line2);
        }
        return Integer.compare(col1, col2);
    }

    private ContextSelectionRange getContextSelectionRange() {
        if (!hasContextSelection()) {
            return null;
        }
        int anchorLine = contextSelectionAnchorLine;
        int anchorColumn = contextSelectionAnchorColumn;
        int cursorLine = contextCursorLine;
        int cursorColumn = contextCursorColumn;
        if (compareContextPosition(anchorLine, anchorColumn, cursorLine, cursorColumn) <= 0) {
            return new ContextSelectionRange(anchorLine, anchorColumn, cursorLine, cursorColumn);
        }
        return new ContextSelectionRange(cursorLine, cursorColumn, anchorLine, anchorColumn);
    }

    private boolean deleteContextSelection() {
        ContextSelectionRange range = getContextSelectionRange();
        if (range == null) {
            return false;
        }
        String startLineText = getContextLine(range.startLine());
        String endLineText = getContextLine(range.endLine());
        int startColumn = Math.min(range.startColumn(), startLineText.length());
        int endColumn = Math.min(range.endColumn(), endLineText.length());

        if (range.startLine() == range.endLine()) {
            String merged = startLineText.substring(0, startColumn) + startLineText.substring(endColumn);
            setContextLine(range.startLine(), merged);
        } else {
            String merged = startLineText.substring(0, startColumn) + endLineText.substring(endColumn);
            setContextLine(range.startLine(), merged);
            for (int line = range.endLine(); line > range.startLine(); line--) {
                contextEditorLines.remove(line);
            }
        }

        setContextCursor(range.startLine(), startColumn, false);
        clearContextSelection();
        return true;
    }

    private String getContextSelectionText() {
        ContextSelectionRange range = getContextSelectionRange();
        if (range == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int lineIndex = range.startLine(); lineIndex <= range.endLine(); lineIndex++) {
            String line = getContextLine(lineIndex);
            int from = 0;
            int to = line.length();
            if (lineIndex == range.startLine()) {
                from = Math.min(range.startColumn(), line.length());
            }
            if (lineIndex == range.endLine()) {
                to = Math.min(range.endColumn(), line.length());
            }
            if (lineIndex > range.startLine()) {
                sb.append('\n');
            }
            sb.append(line, from, Math.max(from, to));
        }
        return sb.toString();
    }

    private void copyContextSelectionToClipboard() {
        if (this.minecraft == null) {
            return;
        }
        String text = getContextSelectionText();
        if (!text.isEmpty()) {
            P2SInputCompat.setClipboard(this.minecraft, text);
        }
    }

    private void selectAllContextText() {
        if (contextEditorLines.isEmpty()) {
            contextEditorLines.add("");
        }
        contextSelectionActive = true;
        contextSelectionAnchorLine = 0;
        contextSelectionAnchorColumn = 0;
        int lastLine = contextEditorLines.size() - 1;
        setContextCursor(lastLine, getContextLine(lastLine).length(), false);
    }

    private void insertContextText(String text) {
        if (text == null || text.isEmpty()) {
            return;
        }
        if (contextEditorLines.isEmpty()) {
            contextEditorLines.add("");
        }
        deleteContextSelection();
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n');
        String current = getContextLine(contextCursorLine);
        String before = current.substring(0, Math.min(contextCursorColumn, current.length()));
        String after = current.substring(Math.min(contextCursorColumn, current.length()));
        String[] parts = normalized.split("\n", -1);

        if (parts.length == 1) {
            setContextLine(contextCursorLine, before + parts[0] + after);
            setContextCursor(contextCursorLine, before.length() + parts[0].length(), false);
            return;
        }

        setContextLine(contextCursorLine, before + parts[0]);
        int insertAt = contextCursorLine + 1;
        for (int i = 1; i < parts.length; i++) {
            contextEditorLines.add(insertAt, parts[i]);
            insertAt++;
        }

        int lastLine = contextCursorLine + parts.length - 1;
        setContextLine(lastLine, getContextLine(lastLine) + after);
        setContextCursor(lastLine, parts[parts.length - 1].length(), false);
    }

    private void backspaceContextChar() {
        if (deleteContextSelection()) {
            return;
        }
        if (contextEditorLines.isEmpty()) {
            contextEditorLines.add("");
            setContextCursor(0, 0, false);
            return;
        }
        String line = getContextLine(contextCursorLine);
        if (contextCursorColumn > 0) {
            int removeIndex = contextCursorColumn - 1;
            setContextLine(contextCursorLine, line.substring(0, removeIndex) + line.substring(contextCursorColumn));
            setContextCursor(contextCursorLine, removeIndex, false);
            return;
        }

        if (contextCursorLine <= 0) {
            return;
        }

        String prevLine = getContextLine(contextCursorLine - 1);
        String currentLine = getContextLine(contextCursorLine);
        int newColumn = prevLine.length();
        setContextLine(contextCursorLine - 1, prevLine + currentLine);
        contextEditorLines.remove(contextCursorLine);
        setContextCursor(contextCursorLine - 1, newColumn, false);
    }

    private void deleteContextChar() {
        if (deleteContextSelection()) {
            return;
        }
        if (contextEditorLines.isEmpty()) {
            contextEditorLines.add("");
            setContextCursor(0, 0, false);
            return;
        }
        String line = getContextLine(contextCursorLine);
        if (contextCursorColumn < line.length()) {
            setContextLine(contextCursorLine, line.substring(0, contextCursorColumn) + line.substring(contextCursorColumn + 1));
            return;
        }

        if (contextCursorLine >= contextEditorLines.size() - 1) {
            return;
        }

        String nextLine = getContextLine(contextCursorLine + 1);
        setContextLine(contextCursorLine, line + nextLine);
        contextEditorLines.remove(contextCursorLine + 1);
        setContextCursor(contextCursorLine, contextCursorColumn, false);
    }

    private void moveContextCursorHorizontal(int delta, boolean selecting) {
        if (delta == 0 || contextEditorLines.isEmpty()) {
            return;
        }
        if (!selecting && hasContextSelection()) {
            ContextSelectionRange range = getContextSelectionRange();
            if (range != null) {
                if (delta < 0) {
                    setContextCursor(range.startLine(), range.startColumn(), false);
                } else {
                    setContextCursor(range.endLine(), range.endColumn(), false);
                }
                clearContextSelection();
                return;
            }
        }
        int line = contextCursorLine;
        int column = contextCursorColumn;
        updateContextSelectionForCursorMove(selecting);
        if (delta < 0) {
            if (column > 0) {
                setContextCursor(line, column - 1, false);
            } else if (line > 0) {
                setContextCursor(line - 1, getContextLine(line - 1).length(), false);
            }
            return;
        }

        String current = getContextLine(line);
        if (column < current.length()) {
            setContextCursor(line, column + 1, false);
        } else if (line < contextEditorLines.size() - 1) {
            setContextCursor(line + 1, 0, false);
        }
    }

    private void moveContextCursorVertical(int deltaRows, boolean selecting) {
        if (deltaRows == 0 || contextEditorLines.isEmpty()) {
            return;
        }
        updateContextSelectionForCursorMove(selecting);
        int preferred = contextPreferredColumn >= 0 ? contextPreferredColumn : contextCursorColumn;
        int targetLine = Math.max(0, Math.min(contextCursorLine + deltaRows, contextEditorLines.size() - 1));
        int targetColumn = Math.min(preferred, getContextLine(targetLine).length());
        contextPreferredColumn = preferred;
        setContextCursor(targetLine, targetColumn, true);
    }

    private void moveContextCursorToLineStart(boolean selecting) {
        updateContextSelectionForCursorMove(selecting);
        setContextCursor(contextCursorLine, 0, false);
    }

    private void moveContextCursorToLineEnd(boolean selecting) {
        updateContextSelectionForCursorMove(selecting);
        setContextCursor(contextCursorLine, getContextLine(contextCursorLine).length(), false);
    }

    private void clampContextScroll() {
        int totalLines = contextDiffMode ? contextDiffLines.size() : contextEditorLines.size();
        int max = Math.max(0, totalLines - Math.max(1, contextVisibleRows));
        contextScroll = Math.max(0, Math.min(contextScroll, max));
    }

    private void scrollContextEditor(int deltaRows) {
        if (deltaRows == 0) {
            return;
        }
        contextScroll += deltaRows;
        clampContextScroll();
    }

    private boolean queueContextRange(int start, int end) {
        if (contextDiffMode) {
            setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.range_disabled_in_diff"), "warning");
            return false;
        }
        if (queuedContexts.size() >= CONTEXT_MAX_SNIPPETS) {
            setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.too_many_snippets", CONTEXT_MAX_SNIPPETS), "danger");
            return false;
        }
        if (contextEditorLines.isEmpty()) {
            setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.no_context_lines"), "danger");
            return false;
        }

        int maxLine = contextEditorLines.size();
        start = Math.max(1, Math.min(start, maxLine));
        end = Math.max(1, Math.min(end, maxLine));
        if (start > end) {
            int tmp = start;
            start = end;
            end = tmp;
        }

        String snippetText = buildContextRangeText(start, end);
        if (P2SBackport.isBlank(snippetText)) {
            setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.empty_range"), "danger");
            return false;
        }
        if (snippetText.length() > CONTEXT_MAX_SNIPPET_CHARS) {
            setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.selection_too_large", snippetText.length()), "danger");
            return false;
        }
        if (totalQueuedContextChars() + snippetText.length() > CONTEXT_MAX_TOTAL_CHARS) {
            setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.queue_too_large", CONTEXT_MAX_TOTAL_CHARS), "danger");
            return false;
        }

        String fileName = activeContextFileName();
        String label = fileName + ":" + start + "-" + end;
        queuedContexts.add(new ContextSnippet(label, snippetText));
        setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.added_context", label), "success");
        return true;
    }

    private void confirmSelectionAsContext() {
        if (!contextSelectionConfirmVisible) {
            return;
        }
        if (queueContextRange(contextSelectionConfirmStartLine, contextSelectionConfirmEndLine)) {
            clearContextSelection();
        }
        hideContextSelectionConfirm();
    }

    private String buildContextRangeText(int startLine, int endLine) {
        if (contextEditorLines.isEmpty()) {
            return "";
        }
        int start = Math.max(1, startLine);
        int end = Math.max(start, endLine);
        StringBuilder sb = new StringBuilder();
        for (int line = start; line <= end && line <= contextEditorLines.size(); line++) {
            if (line > start) {
                sb.append('\n');
            }
            String value = contextEditorLines.get(line - 1);
            sb.append(value == null ? "" : value);
        }
        return sb.toString();
    }

    private String contextLinesToText() {
        if (contextEditorLines.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < contextEditorLines.size(); i++) {
            if (i > 0) {
                sb.append('\n');
            }
            sb.append(contextEditorLines.get(i) == null ? "" : contextEditorLines.get(i));
        }
        return sb.toString();
    }

    private int totalQueuedContextChars() {
        int total = 0;
        for (ContextSnippet snippet : queuedContexts) {
            total += snippet.content().length();
        }
        return total;
    }

    private String buildMessageWithQueuedContext(String userText) {
        if (queuedContexts.isEmpty()) {
            return userText.trim();
        }
        StringBuilder sb = new StringBuilder();
        sb.append(userText.trim());
        sb.append("\n\nAttached context snippets:\n");
        for (ContextSnippet snippet : queuedContexts) {
            sb.append("- ").append(snippet.label()).append('\n');
        }
        for (ContextSnippet snippet : queuedContexts) {
            sb.append("\n### ").append(snippet.label()).append("\n");
            sb.append("```").append(contextSnippetFenceLanguage(snippet.label())).append('\n');
            sb.append(snippet.content());
            sb.append("\n```\n");
        }
        return sb.toString().trim();
    }

    private String contextSnippetFenceLanguage(String label) {
        if (label == null || P2SBackport.isBlank(label)) {
            return "text";
        }
        int colon = label.indexOf(':');
        String fileName = colon >= 0 ? label.substring(0, colon) : label;
        String normalized = fileName.trim().toLowerCase();
        if (normalized.endsWith(".toml")) {
            return "toml";
        }
        if (normalized.endsWith(".diff")) {
            return "diff";
        }
        return "text";
    }

    private String buildVisibleMessageText(String userText) {
        String text = userText == null ? "" : userText.trim();
        if (P2SBackport.isBlank(text)) {
            return text;
        }
        if (queuedContexts.isEmpty()) {
            return text;
        }
        StringBuilder sb = new StringBuilder(text);
        sb.append(" [ctx: ");
        int max = Math.min(queuedContexts.size(), 3);
        for (int i = 0; i < max; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(shortContextLabel(queuedContexts.get(i).label()));
        }
        if (queuedContexts.size() > max) {
            sb.append(", +").append(queuedContexts.size() - max);
        }
        sb.append("]");
        return sb.toString();
    }

    private String shortContextLabel(String label) {
        if (label == null) {
            return "";
        }
        String trimmed = label.trim();
        int max = 28;
        if (trimmed.length() <= max) {
            return trimmed;
        }
        return trimmed.substring(0, max - 3) + "...";
    }

    private String shortError(String message) {
        if (message == null || P2SBackport.isBlank(message)) {
            return P2SI18n.tr("screen.p2s.common.unknown").getString();
        }
        String text = message.trim();
        return text.length() <= 80 ? text : text.substring(0, 77) + "...";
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

    private void syncCheckpointNameDraftFromSelection() {
        ClientSessionState.CheckpointInfo selected = ClientSessionState.getSelectedCheckpoint();
        String selectedId = selected == null || selected.id() == null ? "" : selected.id().trim();
        if (selectedId.equals(checkpointNameSourceId)) {
            return;
        }
        checkpointNameSourceId = selectedId;
        checkpointNameDraft = selected == null || selected.label() == null ? "" : selected.label();
        if (checkpointNameInput != null) {
            checkpointNameInput.setValue(checkpointNameDraft);
        }
    }

    private void setContextStatus(Component text, String color) {
        contextStatus = text == null ? P2SI18n.empty() : text;
        contextStatusColor = color;
    }

    private void hideContextSelectionConfirm() {
        contextSelectionConfirmVisible = false;
    }

    private void showContextSelectionConfirm(double mouseX, double mouseY) {
        if (contextDiffMode) {
            return;
        }
        ContextSelectionRange selection = getContextSelectionRange();
        if (selection == null) {
            return;
        }
        contextSelectionConfirmStartLine = selection.startLine() + 1;
        contextSelectionConfirmEndLine = selection.endLine() + 1;
        int popupWidth = CONTEXT_SELECTION_CONFIRM_WIDTH;
        int popupHeight = CONTEXT_SELECTION_CONFIRM_HEIGHT;
        int minX = contextEditorX + 4;
        int maxX = Math.max(minX, contextEditorX + contextEditorWidth - popupWidth - 4);
        int minY = contextEditorY + 4;
        int maxY = Math.max(minY, contextEditorY + contextEditorHeight - popupHeight - 4);
        contextSelectionConfirmX = Math.max(minX, Math.min((int) mouseX + 8, maxX));
        contextSelectionConfirmY = Math.max(minY, Math.min((int) mouseY + 8, maxY));
        contextSelectionConfirmVisible = true;
    }

    private boolean isInsideContextSelectionConfirm(double mouseX, double mouseY) {
        if (!contextSelectionConfirmVisible) {
            return false;
        }
        return mouseX >= contextSelectionConfirmX
                && mouseX < contextSelectionConfirmX + CONTEXT_SELECTION_CONFIRM_WIDTH
                && mouseY >= contextSelectionConfirmY
                && mouseY < contextSelectionConfirmY + CONTEXT_SELECTION_CONFIRM_HEIGHT;
    }

    private boolean isInsideContextSelectionConfirmOk(double mouseX, double mouseY) {
        int buttonY = contextSelectionConfirmY + CONTEXT_SELECTION_CONFIRM_HEIGHT - CONTEXT_SELECTION_CONFIRM_BUTTON_HEIGHT - 6;
        int okX = contextSelectionConfirmX + CONTEXT_SELECTION_CONFIRM_WIDTH - CONTEXT_SELECTION_CONFIRM_BUTTON_WIDTH * 2 - 10;
        return mouseX >= okX
                && mouseX < okX + CONTEXT_SELECTION_CONFIRM_BUTTON_WIDTH
                && mouseY >= buttonY
                && mouseY < buttonY + CONTEXT_SELECTION_CONFIRM_BUTTON_HEIGHT;
    }

    private boolean isInsideContextSelectionConfirmCancel(double mouseX, double mouseY) {
        int buttonY = contextSelectionConfirmY + CONTEXT_SELECTION_CONFIRM_HEIGHT - CONTEXT_SELECTION_CONFIRM_BUTTON_HEIGHT - 6;
        int cancelX = contextSelectionConfirmX + CONTEXT_SELECTION_CONFIRM_WIDTH - CONTEXT_SELECTION_CONFIRM_BUTTON_WIDTH - 6;
        return mouseX >= cancelX
                && mouseX < cancelX + CONTEXT_SELECTION_CONFIRM_BUTTON_WIDTH
                && mouseY >= buttonY
                && mouseY < buttonY + CONTEXT_SELECTION_CONFIRM_BUTTON_HEIGHT;
    }

    private void refreshContextDiffControls() {
        boolean hasChanges = contextDiffMode && !contextDiffChangeRows.isEmpty();
        if (contextDiffPrevButton != null) {
            contextDiffPrevButton.active = hasChanges;
        }
        if (contextDiffNextButton != null) {
            contextDiffNextButton.active = hasChanges;
        }
    }

    private void setContextEditorFocused(boolean focused) {
        if (contextEditorCollapsed) {
            contextEditorFocused = false;
            return;
        }
        contextEditorFocused = focused;
        if (!focused) {
            return;
        }
        P2SWidgetCompat.setFocused(input, false);
    }

    private boolean isInsideContextEditor(double mouseX, double mouseY) {
        if (contextEditorCollapsed || contextEditorWidth <= 0 || contextEditorHeight <= 0) {
            return false;
        }
        return mouseX >= contextEditorX && mouseX < contextEditorX + contextEditorWidth
                && mouseY >= contextEditorY && mouseY < contextEditorY + contextEditorHeight;
    }

    private void placeContextCursorFromMouse(double mouseX, double mouseY) {
        if (contextEditorLines.isEmpty()) {
            contextEditorLines.add("");
        }
        int rowStep = CONTEXT_ROW_HEIGHT + CONTEXT_ROW_GAP;
        int row = (int) ((mouseY - (contextEditorY + CONTEXT_EDITOR_PADDING)) / rowStep);
        row = Math.max(0, Math.min(row, Math.max(0, contextVisibleRows - 1)));
        int line = Math.max(0, Math.min(contextScroll + row, contextEditorLines.size() - 1));

        int textX = contextEditorX + CONTEXT_EDITOR_GUTTER;
        int targetX = (int) (mouseX - textX);
        int column = columnAtPixel(getContextLine(line), targetX);
        setContextCursor(line, column, false);
    }

    private int columnAtPixel(String text, int pixelX) {
        if (text == null || text.isEmpty() || pixelX <= 0) {
            return 0;
        }
        int width = 0;
        for (int i = 0; i < text.length(); i++) {
            int charWidth = this.font.width(String.valueOf(text.charAt(i)));
            int mid = width + charWidth / 2;
            if (pixelX <= mid) {
                return i;
            }
            width += charWidth;
        }
        return text.length();
    }

    private boolean handleContextEditorKeyPressed(int keyCode, int modifiers) {
        if (!contextEditorFocused) {
            return false;
        }
        if (contextDiffMode) {
            switch (keyCode) {
                case P2SInputCompat.KEY_UP:
                {

                    scrollContextEditor(-1);
                    return true;
                                }
                case P2SInputCompat.KEY_DOWN:
                {

                    scrollContextEditor(1);
                    return true;
                                }
                case P2SInputCompat.KEY_PAGE_UP:
                {

                    scrollContextEditor(-Math.max(1, contextVisibleRows - 1));
                    return true;
                                }
                case P2SInputCompat.KEY_PAGE_DOWN:
                {

                    scrollContextEditor(Math.max(1, contextVisibleRows - 1));
                    return true;
                                }
                case P2SInputCompat.KEY_HOME:
                {

                    contextScroll = 0;
                    clampContextScroll();
                    return true;
                                }
                case P2SInputCompat.KEY_END:
                {

                    contextScroll = Integer.MAX_VALUE;
                    clampContextScroll();
                    return true;
                                }
                case P2SInputCompat.KEY_F7:
                {

                    navigateContextDiffChange(hasShiftDown() ? -1 : 1);
                    return true;
                                }
                case P2SInputCompat.KEY_LEFT:
                {

                    navigateContextDiffChange(-1);
                    return true;
                                }
                case P2SInputCompat.KEY_RIGHT:
                case P2SInputCompat.KEY_ENTER:
                case P2SInputCompat.KEY_KP_ENTER:
                {

                    navigateContextDiffChange(1);
                    return true;
                                }
                default:
                    return false;
            }
        }
        if (hasControlDown()) {
            if (keyCode == P2SInputCompat.KEY_A) {
                selectAllContextText();
                return true;
            }
            if (keyCode == P2SInputCompat.KEY_C) {
                copyContextSelectionToClipboard();
                return true;
            }
            if (keyCode == P2SInputCompat.KEY_X) {
                copyContextSelectionToClipboard();
                deleteContextSelection();
                return true;
            }
            if (keyCode == P2SInputCompat.KEY_V) {
                String clipboard = P2SInputCompat.getClipboard(this.minecraft);
                if (clipboard != null && !clipboard.isEmpty()) {
                    insertContextText(clipboard);
                }
                return true;
            }
        }
        boolean selecting = hasShiftDown();
        switch (keyCode) {
            case P2SInputCompat.KEY_ENTER:
            case P2SInputCompat.KEY_KP_ENTER:
            {

                insertContextText("\n");
                return true;
                        }
            case P2SInputCompat.KEY_BACKSPACE:
            {

                backspaceContextChar();
                return true;
                        }
            case P2SInputCompat.KEY_DELETE:
            {

                deleteContextChar();
                return true;
                        }
            case P2SInputCompat.KEY_LEFT:
            {

                moveContextCursorHorizontal(-1, selecting);
                return true;
                        }
            case P2SInputCompat.KEY_RIGHT:
            {

                moveContextCursorHorizontal(1, selecting);
                return true;
                        }
            case P2SInputCompat.KEY_UP:
            {

                moveContextCursorVertical(-1, selecting);
                return true;
                        }
            case P2SInputCompat.KEY_DOWN:
            {

                moveContextCursorVertical(1, selecting);
                return true;
                        }
            case P2SInputCompat.KEY_HOME:
            {

                moveContextCursorToLineStart(selecting);
                return true;
                        }
            case P2SInputCompat.KEY_END:
            {

                moveContextCursorToLineEnd(selecting);
                return true;
                        }
            case P2SInputCompat.KEY_PAGE_UP:
            {

                moveContextCursorVertical(-Math.max(1, contextVisibleRows - 1), selecting);
                return true;
                        }
            case P2SInputCompat.KEY_PAGE_DOWN:
            {

                moveContextCursorVertical(Math.max(1, contextVisibleRows - 1), selecting);
                return true;
                        }
            case P2SInputCompat.KEY_TAB:
            {

                insertContextText("    ");
                return true;
                        }
            default:
                return false;
        }
    }

    private boolean handleContextEditorCharTyped(char codePoint, int modifiers) {
        if (!contextEditorFocused || hasControlDown() || contextDiffMode) {
            return false;
        }
        if (Character.isISOControl(codePoint)) {
            return false;
        }
        insertContextText(Character.toString(codePoint));
        return true;
    }

    @Override
    public boolean p2sKeyPressed(int keyCode, int scanCode, int modifiers) {
        if (workspaceCreateMode) {
            if (keyCode == P2SInputCompat.KEY_ESCAPE) {
                exitWorkspaceCreateMode();
                return true;
            }
            if (keyCode == P2SInputCompat.KEY_ENTER || keyCode == P2SInputCompat.KEY_KP_ENTER) {
                confirmWorkspaceCreate();
                return true;
            }
            if (P2SWidgetCompat.keyPressed(workspaceCreateInput, keyCode, scanCode, modifiers)) {
                return true;
            }
            return p2sSuperKeyPressed(keyCode, scanCode, modifiers);
        }

        if (workspaceRenameMode) {
            if (keyCode == P2SInputCompat.KEY_ESCAPE) {
                exitWorkspaceRenameMode();
                return true;
            }
            if (keyCode == P2SInputCompat.KEY_ENTER || keyCode == P2SInputCompat.KEY_KP_ENTER) {
                confirmWorkspaceRename();
                return true;
            }
            if (P2SWidgetCompat.keyPressed(workspaceRenameInput, keyCode, scanCode, modifiers)) {
                return true;
            }
            return p2sSuperKeyPressed(keyCode, scanCode, modifiers);
        }

        if (discardReasonMode) {
            if (keyCode == P2SInputCompat.KEY_ESCAPE) {
                exitDiscardReasonMode();
                return true;
            }
            if (keyCode == P2SInputCompat.KEY_ENTER || keyCode == P2SInputCompat.KEY_KP_ENTER) {
                confirmDiscard();
                return true;
            }
            if (P2SWidgetCompat.keyPressed(discardReasonInput, keyCode, scanCode, modifiers)) {
                return true;
            }
            return p2sSuperKeyPressed(keyCode, scanCode, modifiers);
        }

        if (choicePopupVisible) {
            if (keyCode == P2SInputCompat.KEY_ESCAPE) {
                closeChoicePopup();
                return true;
            }
            if ((keyCode == P2SInputCompat.KEY_ENTER || keyCode == P2SInputCompat.KEY_KP_ENTER)
                    && choiceCustomInput != null && choiceCustomInput.isFocused()) {
                submitCustomChoice();
                return true;
            }
            if (P2SWidgetCompat.keyPressed(choiceCustomInput, keyCode, scanCode, modifiers)) {
                return true;
            }
        }

        if (contextSelectionConfirmVisible) {
            if (keyCode == P2SInputCompat.KEY_ESCAPE) {
                hideContextSelectionConfirm();
                return true;
            }
            if (keyCode == P2SInputCompat.KEY_ENTER || keyCode == P2SInputCompat.KEY_KP_ENTER) {
                confirmSelectionAsContext();
                return true;
            }
            hideContextSelectionConfirm();
        }

        if (contextEditorCollapsed && !hasPinnedCollapsedPanelFocus()) {
            if (keyCode == P2SInputCompat.KEY_TAB) {
                cycleCollapsedPanelFocus(hasShiftDown() ? -1 : 1);
                return true;
            }
            if (keyCode == P2SInputCompat.KEY_ESCAPE && collapsedPanelFocus != PanelFocus.NONE) {
                setCollapsedPanelFocus(PanelFocus.NONE);
                return true;
            }
        }

        if (isGameplayInputActive()) {
            return false;
        }

        if (keyCode == P2SInputCompat.KEY_ESCAPE) {
            onClose();
            return true;
        }

        if ((keyCode == P2SInputCompat.KEY_ENTER || keyCode == P2SInputCompat.KEY_KP_ENTER)
                && input != null && input.isFocused()) {
            sendMessage();
            return true;
        }

        if (handleContextEditorKeyPressed(keyCode, modifiers)) {
            return true;
        }

        for (EditBox box : collectEditableBoxes()) {
            if (P2SWidgetCompat.keyPressed(box, keyCode, scanCode, modifiers)) {
                return true;
            }
        }

        return p2sSuperKeyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean p2sCharTyped(char codePoint, int modifiers) {
        if (workspaceCreateMode) {
            if (P2SWidgetCompat.charTyped(workspaceCreateInput, codePoint, modifiers)) {
                return true;
            }
            return p2sSuperCharTyped(codePoint, modifiers);
        }
        if (workspaceRenameMode) {
            if (P2SWidgetCompat.charTyped(workspaceRenameInput, codePoint, modifiers)) {
                return true;
            }
            return p2sSuperCharTyped(codePoint, modifiers);
        }
        if (discardReasonMode) {
            if (P2SWidgetCompat.charTyped(discardReasonInput, codePoint, modifiers)) {
                return true;
            }
            return p2sSuperCharTyped(codePoint, modifiers);
        }
        if (choicePopupVisible && P2SWidgetCompat.charTyped(choiceCustomInput, codePoint, modifiers)) {
            return true;
        }
        if (isGameplayInputActive()) {
            return false;
        }
        if (handleContextEditorCharTyped(codePoint, modifiers)) {
            return true;
        }
        for (EditBox box : collectEditableBoxes()) {
            if (P2SWidgetCompat.charTyped(box, codePoint, modifiers)) {
                return true;
            }
        }
        return p2sSuperCharTyped(codePoint, modifiers);
    }

    @Override
    public boolean p2sMouseClicked(double mouseX, double mouseY, int button) {
        if (isGameplayInputActive()) {
            return false;
        }
        // World preview: right-drag orbits the build, middle-click returns to the player's view.
        if (button == P2SInputCompat.MOUSE_RIGHT) {
            com.p2s.preview.OrbitCamera.beginDrag();
            return true;
        }
        if (button == P2SInputCompat.MOUSE_MIDDLE && com.p2s.preview.OrbitCamera.active()) {
            com.p2s.preview.OrbitCamera.stop();
            return true;
        }

        int panelWidth = getPanelWidth();
        int panelX = getPanelX(panelWidth);
        boolean insideLeftDock = isInsideLeftDock(mouseX, mouseY, panelX);
        boolean insideSessionPanel = isInsideSessionPanel(mouseX, mouseY, panelX, panelWidth);

        if (button == P2SInputCompat.MOUSE_LEFT && isInsideSessionSplitter(mouseX, mouseY)) {
            draggingSessionSplitter = true;
            return true;
        }
        if (button == P2SInputCompat.MOUSE_LEFT && isInsideExplorerSplitter(mouseX, mouseY)) {
            draggingExplorerSplitter = true;
            return true;
        }

        // Handle info overlay clicks
        if (button == P2SInputCompat.MOUSE_LEFT && infoOverlayVisible) {
            int overlayLeft = panelX + PADDING;
            int overlayTop = getMessageTop(panelWidth);
            int overlayBottom = getMessageBottom();
            int overlayRight = panelX + panelWidth - PADDING;

            // Check close button [X]
            int closeBtnX = overlayRight - PADDING - this.font.width("[X]");
            int closeBtnY = overlayTop + 4;
            if (mouseX >= closeBtnX && mouseX <= overlayRight - PADDING && mouseY >= closeBtnY && mouseY <= closeBtnY + this.font.lineHeight) {
                infoOverlayVisible = false;
                return true;
            }

            // Click inside overlay area -> consume event
            if (mouseX >= overlayLeft && mouseX <= overlayRight && mouseY >= overlayTop && mouseY <= overlayBottom) {
                return true;
            }

            // Click outside overlay -> close it
            infoOverlayVisible = false;
        }

        if (button == P2SInputCompat.MOUSE_LEFT && contextSelectionConfirmVisible) {
            if (isInsideContextSelectionConfirmOk(mouseX, mouseY)) {
                confirmSelectionAsContext();
                return true;
            }
            if (isInsideContextSelectionConfirmCancel(mouseX, mouseY)) {
                hideContextSelectionConfirm();
                return true;
            }
            if (isInsideContextSelectionConfirm(mouseX, mouseY)) {
                return true;
            }
            hideContextSelectionConfirm();
        }

        if (button == P2SInputCompat.MOUSE_LEFT && choicePopupVisible) {
            if (isInsideChoicePopup(mouseX, mouseY)) {
                if (!isInsideChoicePopupWidget(mouseX, mouseY)) {
                    return true;
                }
            } else if (!isInsideWidget(choiceToggleButton, mouseX, mouseY)) {
                closeChoicePopup();
                return true;
            }
        }

        if (button == P2SInputCompat.MOUSE_LEFT && contextEditorCollapsed) {
            if (insideLeftDock) {
                setCollapsedPanelFocus(PanelFocus.LEFT);
            } else if (insideSessionPanel) {
                setCollapsedPanelFocus(PanelFocus.RIGHT);
            }
        }

        if (button == P2SInputCompat.MOUSE_LEFT && !sessionPanelCollapsed && !infoOverlayVisible && toggleToolLogAt(mouseX, mouseY)) {
            return true;
        }

        if (button == P2SInputCompat.MOUSE_LEFT && handleExplorerClick(mouseX, mouseY)) {
            if (contextEditorCollapsed) {
                setCollapsedPanelFocus(PanelFocus.LEFT);
            }
            contextEditorFocused = false;
            contextMouseSelecting = false;
            return true;
        }

        if (button == P2SInputCompat.MOUSE_LEFT && isInsideContextEditor(mouseX, mouseY)) {
            setContextEditorFocused(true);
            if (contextDiffMode) {
                int rowStep = CONTEXT_ROW_HEIGHT + CONTEXT_ROW_GAP;
                int row = (int) ((mouseY - (contextEditorY + CONTEXT_EDITOR_PADDING)) / rowStep);
                row = Math.max(0, Math.min(row, Math.max(0, contextVisibleRows - 1)));
                int line = Math.max(0, Math.min(contextScroll + row, Math.max(0, contextDiffLines.size() - 1)));
                focusNearestDiffChange(line);
                contextMouseSelecting = false;
                return true;
            }
            if (hasShiftDown()) {
                ensureSelectionAnchor();
            } else {
                clearContextSelection();
            }
            placeContextCursorFromMouse(mouseX, mouseY);
            if (!hasShiftDown()) {
                contextSelectionActive = true;
                contextSelectionAnchorLine = contextCursorLine;
                contextSelectionAnchorColumn = contextCursorColumn;
            }
            contextMouseSelecting = true;
            return true;
        }
        if (button == P2SInputCompat.MOUSE_LEFT) {
            contextMouseSelecting = false;
        }
        if (contextEditorFocused) {
            contextEditorFocused = false;
        }
        boolean handled = p2sSuperMouseClicked(mouseX, mouseY, button);
        if (handled) {
            return true;
        }
        if (button == P2SInputCompat.MOUSE_LEFT && contextEditorCollapsed) {
            if (insideLeftDock || insideSessionPanel) {
                return true;
            }
            if (!hasPinnedCollapsedPanelFocus() && effectiveCollapsedPanelFocus() != PanelFocus.NONE) {
                setCollapsedPanelFocus(PanelFocus.NONE);
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean p2sMouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (isGameplayInputActive()) {
            return false;
        }
        if (button == P2SInputCompat.MOUSE_RIGHT && com.p2s.preview.OrbitCamera.dragging()) {
            com.p2s.preview.OrbitCamera.drag(dragX, dragY);
            return true;
        }
        if (button == P2SInputCompat.MOUSE_LEFT && draggingSessionSplitter) {
            updateSessionWidthFromMouse(mouseX);
            createWidgets();
            return true;
        }
        if (button == P2SInputCompat.MOUSE_LEFT && draggingExplorerSplitter) {
            updateExplorerWidthFromMouse(mouseX);
            createWidgets();
            return true;
        }
        if (contextDiffMode) {
            return p2sSuperMouseDragged(mouseX, mouseY, button, dragX, dragY);
        }
        if (button == P2SInputCompat.MOUSE_LEFT && contextMouseSelecting && contextEditorFocused) {
            ensureSelectionAnchor();
            placeContextCursorFromMouse(mouseX, mouseY);
            return true;
        }
        return p2sSuperMouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean p2sMouseReleased(double mouseX, double mouseY, int button) {
        if (isGameplayInputActive()) {
            return false;
        }
        if (button == P2SInputCompat.MOUSE_RIGHT && com.p2s.preview.OrbitCamera.dragging()) {
            com.p2s.preview.OrbitCamera.endDrag();
            return true;
        }
        if (button == P2SInputCompat.MOUSE_LEFT) {
            boolean releasedSplitter = draggingSessionSplitter || draggingExplorerSplitter;
            draggingSessionSplitter = false;
            draggingExplorerSplitter = false;
            if (releasedSplitter) {
                return true;
            }
            if (contextMouseSelecting && hasContextSelection() && !contextDiffMode) {
                showContextSelectionConfirm(mouseX, mouseY);
            }
            contextMouseSelecting = false;
        }
        return p2sSuperMouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean p2sMouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (isGameplayInputActive()) {
            return false;
        }
        if (com.p2s.preview.OrbitCamera.dragging()) {
            com.p2s.preview.OrbitCamera.zoom(verticalAmount);
            return true;
        }
        if (choicePopupVisible && isInsideChoicePopup(mouseX, mouseY)) {
            return true;
        }

        // Handle info overlay scrolling
        if (infoOverlayVisible) {
            int panelWidth = getPanelWidth();
            int panelX = getPanelX(panelWidth);
            int overlayLeft = panelX + PADDING;
            int overlayTop = getMessageTop(panelWidth);
            int overlayBottom = getMessageBottom();
            int overlayRight = panelX + panelWidth - PADDING;
            if (mouseX >= overlayLeft && mouseX <= overlayRight && mouseY >= overlayTop && mouseY <= overlayBottom) {
                int step = (this.font.lineHeight + LINE_SPACING) * 3;
                infoOverlayScroll -= verticalAmount * step;
                return true;
            }
        }

        int panelWidth = getPanelWidth();
        int panelX = getPanelX(panelWidth);
        if (isInsideExplorerList(mouseX, mouseY)) {
            int step = getExplorerRowStep() * 3;
            int delta = verticalAmount > 0 ? -step : verticalAmount < 0 ? step : 0;
            explorerScrollOffset = clamp(explorerScrollOffset + delta, 0, getExplorerMaxScroll());
            return true;
        }
        if (contextEditorCollapsed && mouseX < panelX) {
            return p2sSuperMouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
        }
        if (mouseX < panelX) {
            int delta = verticalAmount > 0 ? -3 : 3;
            if (delta != 0) {
                int before = contextScroll;
                scrollContextEditor(delta);
                if (before != contextScroll) {
                    return true;
                }
            }
            return p2sSuperMouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
        }

        if (sessionPanelCollapsed) {
            return p2sSuperMouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
        }

        int maxScroll = getMaxScroll();
        if (maxScroll <= 0) {
            return p2sSuperMouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
        }
        int step = (this.font.lineHeight + LINE_SPACING) * 3;
        scrollOffset = clamp(scrollOffset + verticalAmount * step, 0, maxScroll);
        return true;
    }

    @Override
    public void p2sRender(P2SGfx gfx, int mouseX, int mouseY, float delta) {
        if (com.p2s.preview.BuildViewCaptureManager.shouldSuppressScreenOverlay()) {
            return;
        }
        syncChoicePopupRequestState();
        refreshChoiceButtons();
        syncCheckpointNameDraftFromSelection();
        if (checkpointModeButton != null) { P2SWidgetCompat.setMessage(checkpointModeButton, P2SI18n.lit(modeLabel())); }
        if (workspaceRenameMode) {
            String selectedWorkspacePath = ClientSessionState.getSelectedWorkspacePath();
            if (selectedWorkspacePath == null || P2SBackport.isBlank(selectedWorkspacePath)) {
                exitWorkspaceRenameMode();
            }
        }
        processPendingWorkspaceJumpIfReady();
        syncInlineDiffIfNeeded();
        if (discardReasonMode && !ClientSessionState.hasPendingPatch()) {
            exitDiscardReasonMode();
        }
        if (discardReasonMode && choicePopupVisible) {
            closeChoicePopup();
        }
        boolean selectedPending = canActOnSelectedPendingPatch();
        if (contextApplyButton != null) {
            contextApplyButton.active = false;
            contextApplyButton.visible = false;
        }
        if (contextDiscardButton != null) {
            contextDiscardButton.active = false;
            contextDiscardButton.visible = false;
        }
        if (discardReasonInput != null) {
            P2SWidgetCompat.setVisible(discardReasonInput, discardReasonMode);
            discardOkButton.visible = discardReasonMode;
            discardCancelButton.visible = discardReasonMode;
        }
        if (undoButton != null) {
            boolean active = ClientSessionState.isActive();
            undoButton.active = active;
            redoButton.active = active;
        }
        if (compactButton != null) {
            compactButton.active = ClientAgentManager.canManualCompact();
        }
        updateApplyButtonCount();
        if (sendButton != null) {
            boolean stopMode = isStopMode();
            Component label = P2SI18n.lit(stopMode ? "\u25A0" : ">");
            if (!label.getString().equals(P2SWidgetCompat.getMessageString(sendButton))) {
                P2SWidgetCompat.setMessage(sendButton, label);
                P2SWidgetCompat.setTooltip(sendButton, stopMode ? P2SI18n.tr("screen.p2s.chat.stop") : null);
            }
        }
        boolean sessionActive = ClientSessionState.isActive();
        boolean hasCheckpoint = ClientSessionState.getSelectedCheckpoint() != null;
        if (checkpointCreateButton != null) {
            checkpointCreateButton.active = sessionActive;
        }
        if (checkpointListButton != null) {
            checkpointListButton.active = sessionActive;
        }
        if (checkpointPrevButton != null) {
            checkpointPrevButton.active = sessionActive && !ClientSessionState.getCheckpoints().isEmpty();
        }
        if (checkpointNextButton != null) {
            checkpointNextButton.active = sessionActive && !ClientSessionState.getCheckpoints().isEmpty();
        }
        if (checkpointRollbackButton != null) {
            checkpointRollbackButton.active = sessionActive && hasCheckpoint;
        }
        if (checkpointModeButton != null) {
            checkpointModeButton.active = sessionActive && hasCheckpoint;
        }
        if (checkpointRenameButton != null) {
            String checkpointName = checkpointNameInput == null ? checkpointNameDraft : checkpointNameInput.getValue();
            checkpointRenameButton.active = sessionActive && hasCheckpoint && checkpointName != null && !checkpointName.trim().isEmpty();
        }
        boolean contextReadOnly = contextDiffMode || contextDiffLoading || selectedWorkspaceHasPendingPatch();
        String selectedWorkspacePath = ClientSessionState.getSelectedWorkspacePath();
        boolean hasSelectedWorkspace = selectedWorkspacePath != null && !P2SBackport.isBlank(selectedWorkspacePath);
        if (workspaceRenameButton != null) {
            workspaceRenameButton.active = hasSelectedWorkspace;
        }
        if (workspaceDeleteButton != null) {
            workspaceDeleteButton.active = hasSelectedWorkspace;
        }
        if (contextLoadButton != null) {
            contextLoadButton.active = hasSelectedWorkspace;
        }
        if (contextSaveButton != null) {
            contextSaveButton.active = !contextReadOnly && hasSelectedWorkspace;
        }
        if (contextFormatButton != null) {
            contextFormatButton.active = !contextReadOnly;
        }
        if (contextClearButton != null) {
            contextClearButton.active = !contextReadOnly;
        }
        refreshContextDiffControls();
        refreshWorkspaceExplorerIfNeeded();
        syncActiveDocScriptIfNeeded();
        toolLogToggleAreas.clear();

        int panelWidth = getPanelWidth();
        int panelX = getPanelX(panelWidth);
        drawContextPanel(gfx, panelX, mouseX, mouseY);

        if (!sessionPanelCollapsed) {
            int panelLeft = panelX;
            int panelRight = this.width;
            int panelTop = 0;
            int panelBottom = this.height;
            gfx.fill(panelLeft, panelTop, panelRight, panelBottom, color("panel"));

            drawHeader(gfx, panelX, panelWidth);
            if (!infoOverlayVisible) {
                drawMessages(gfx, panelX, panelWidth);
            }
            drawInfoOverlay(gfx, panelX, panelWidth);
            drawStatus(gfx, panelX);
        } else {
            drawCollapsedSessionRail(gfx, panelX, panelWidth);
        }

        drawDockChrome(gfx, panelX);
        drawChoicePopup(gfx);

        // Update info button label
        if (infoButton != null) {
            P2SFlatButton.setSelected(infoButton, infoOverlayVisible);
            int infoCount = countInfoSections(panelWidth - PADDING * 2);
            if (infoCount > 0) {
                P2SWidgetCompat.setMessage(infoButton, P2SI18n.lit("[i " + infoCount + "]"));
                infoButton.active = true;
            } else {
                P2SWidgetCompat.setMessage(infoButton, P2SI18n.lit("[i]"));
                infoButton.active = false;
            }
        }

        applyCollapsedPanelFocusState();

        p2sSuperRender(gfx, mouseX, mouseY, delta);
    }

    @Override
    public void p2sRenderBackground(P2SGfx gfx, int mouseX, int mouseY, float delta) {
        // No full-screen dimming. Panels draw their own backgrounds.
    }

    private void drawContextPanel(P2SGfx gfx, int panelX, int mouseX, int mouseY) {
        int contextPanelRight = getContextDockRight(panelX);
        if (contextPanelRight <= 0) {
            return;
        }
        gfx.fill(0, 0, contextPanelRight, this.height, color("panel"));
        gfx.fill(contextPanelRight - 1, 0, contextPanelRight, this.height, color("line"));
        explorerHitAreas.clear();
        if (explorerPanelCollapsed) {
            drawCollapsedExplorerRail(gfx);
        } else {
            drawExplorerHeader(gfx);
            drawWorkspaceExplorer(gfx, mouseX, mouseY);
        }

        if (contextEditorCollapsed) {
            if (contextStatus != null && !P2SBackport.isBlank(contextStatus.getString())) {
                String status = trimEndToWidth(contextStatus.getString(), Math.max(40, contextPanelRight - PADDING * 2));
                ThemePaint.text(gfx, this.font, status, PADDING, this.height - CONTEXT_COLLAPSED_FOOTER_HEIGHT + 6, color(contextStatusColor), false);
            }
            return;
        }

        int x = PADDING;
        drawContextEditor(gfx);

        int infoY = contextQueueTopY;
        ThemePaint.text(gfx, this.font, P2SI18n.tr("screen.p2s.chat.context.next_message", queuedContexts.size(), CONTEXT_MAX_SNIPPETS), x, infoY, color("text"), true);
        infoY += this.font.lineHeight + 2;

        if (queuedContexts.isEmpty()) {
            ThemePaint.text(gfx, this.font, "-", x, infoY, color("faint"), false);
            infoY += this.font.lineHeight + 2;
        } else {
            int maxRows = 6;
            for (int i = 0; i < queuedContexts.size() && i < maxRows; i++) {
                ContextSnippet snippet = queuedContexts.get(i);
                String line = P2SI18n.tr("screen.p2s.chat.context.snippet", i + 1, snippet.label(), snippet.content().length()).getString();
                List<P2STextLine> wrapped = P2STextLine.split(this.font, P2SI18n.lit(line), Math.max(100, panelX - PADDING * 3));
                for (P2STextLine text : wrapped) {
                    ThemePaint.text(gfx, this.font, text, x, infoY, color("muted"), false);
                    infoY += this.font.lineHeight + 1;
                }
                if (infoY > this.height - 48) {
                    break;
                }
            }
            if (queuedContexts.size() > maxRows) {
                ThemePaint.text(gfx, this.font, P2SI18n.tr("screen.p2s.common.more", queuedContexts.size() - maxRows), x, infoY, color("faint"), false);
                infoY += this.font.lineHeight + 1;
            }
        }

        if (contextStatus != null && !P2SBackport.isBlank(contextStatus.getString())) {
            ThemePaint.text(gfx, this.font, contextStatus, x, this.height - 14, color(contextStatusColor), false);
        }

        drawContextSelectionConfirm(gfx);
    }

    private static final class ExplorerHighlight {
        private final ThemePaint.Transition selected = new ThemePaint.Transition();
        private final ThemePaint.Transition hover = new ThemePaint.Transition();
        private final ThemePaint.Transition press = new ThemePaint.Transition();
    }

    private void drawWorkspaceExplorer(P2SGfx gfx, int mouseX, int mouseY) {
        if (explorerListWidth <= 0 || explorerListHeight <= 0) {
            return;
        }
        clampExplorerScroll();

        int left = explorerListX;
        int top = explorerListY;
        int right = explorerListX + explorerListWidth;
        int bottom = explorerListY + explorerListHeight;
        int contentHeight = Math.max(0, explorerRows.size() * getExplorerRowStep() - explorerRowGap);
        boolean showScrollbar = contentHeight > explorerListHeight;
        int scrollbarReserved = showScrollbar ? 8 : 0;
        int rowLeft = left + 2;
        int rowRight = right - 2 - scrollbarReserved;

        gfx.fill(left, top, right, bottom, color("inset"));
        gfx.fill(left, top, right, top + 1, color("line"));
        gfx.fill(left, bottom - 1, right, bottom, color("line"));
        gfx.fill(left, top, left + 1, bottom, color("line"));
        gfx.fill(right - 1, top, right, bottom, color("line"));

        int rowStep = getExplorerRowStep();
        boolean mouseDown = P2SInputCompat.isLeftMouseDown(minecraft);
        gfx.enableScissor(left + 1, top + 1, right - 1, bottom - 1);
        try {
            for (int index = 0; index < explorerRows.size(); index++) {
                P2SWorkspaceExplorerComponent.ExplorerRow row = explorerRows.get(index);
                int rowTop = top + 2 + index * rowStep - (int) explorerScrollOffset;
                int rowBottom = rowTop + explorerRowHeight;
                if (rowBottom < top + 1) {
                    continue;
                }
                if (rowTop > bottom - 1) {
                    break;
                }

                boolean hovered = mouseX >= rowLeft && mouseX <= rowRight && mouseY >= rowTop && mouseY <= rowBottom;
                if (row.placeholder()) {
                    int textY = rowTop + Math.max(0, (explorerRowHeight - this.font.lineHeight) / 2);
                    ThemePaint.text(gfx, this.font, trimEndToWidth(row.name(), Math.max(20, rowRight - rowLeft - 8)), rowLeft + 6, textY, color("faint"), false);
                    continue;
                }

                ExplorerHighlight highlight = explorerHighlights.computeIfAbsent(row.path(), path -> new ExplorerHighlight());
                float selection = highlight.selected.value(row.selected());
                if (selection > 0) {
                    gfx.fill(rowLeft, rowTop, rowRight, rowBottom, ThemePaint.alpha(color("selected"), selection));
                    gfx.fill(rowLeft, rowTop, rowLeft + 2, rowBottom, ThemePaint.alpha(color("accent"), selection));
                }
                float hover = highlight.hover.value(hovered);
                if (hover > 0) {
                    gfx.fill(rowLeft, rowTop, rowRight, rowBottom, ThemePaint.alpha(color("hover"), hover));
                }
                float press = highlight.press.value(hovered && mouseDown);
                if (press > 0) {
                    gfx.fill(rowLeft, rowTop, rowRight, rowBottom, ThemePaint.alpha(color("pressed"), press));
                }

                for (int depth = 0; depth < row.depth(); depth++) {
                    int guideX = rowLeft + 11 + depth * 12;
                    gfx.fill(guideX, rowTop + 4, guideX + 1, rowBottom - 4, color("line"));
                }

                int textY = rowTop + Math.max(0, (explorerRowHeight - this.font.lineHeight) / 2);
                int baseX = rowLeft + 8 + row.depth() * 12;

                if (row.folder()) {
                    explorerHitAreas.add(new ExplorerHitArea(row.path(), true, false, rowLeft, rowTop, rowRight, rowBottom));
                    int arrowX = baseX;
                    ThemePaint.text(gfx, this.font, row.collapsed() ? P2SI18n.lit("▸") : P2SI18n.lit("▾"), arrowX, textY, color("muted"), false);
                    explorerHitAreas.add(new ExplorerHitArea(row.path(), true, true, arrowX - 2, rowTop, arrowX + 10, rowBottom));

                    String meta = explorerFolderMeta(row);
                    int metaWidth = P2SBackport.isBlank(meta) ? 0 : this.font.width(meta);
                    int labelX = arrowX + 12;
                    int maxLabelWidth = Math.max(20, rowRight - labelX - (metaWidth > 0 ? metaWidth + 10 : 0));
                    String label = trimEndToWidth(row.name(), maxLabelWidth);
                    int labelColor = color(row.selected() ? "accent" : "text");
                    ThemePaint.text(gfx, this.font, label, labelX, textY, labelColor, false);
                    if (!P2SBackport.isBlank(meta)) {
                        ThemePaint.text(gfx, this.font, meta, rowRight - metaWidth - 4, textY, color("faint"), false);
                    }
                    continue;
                }

                explorerHitAreas.add(new ExplorerHitArea(row.path(), false, false, rowLeft, rowTop, rowRight, rowBottom));
                ThemePaint.text(gfx, this.font, P2SI18n.lit("•"), baseX + 1, textY, color(row.pending() ? "warning" : "faint"), false);
                String badge = explorerFileBadge(row);
                int badgeWidth = P2SBackport.isBlank(badge) ? 0 : this.font.width(badge) + 10;
                int labelX = baseX + 12;
                int maxLabelWidth = Math.max(20, rowRight - labelX - (badgeWidth > 0 ? badgeWidth + 8 : 0));
                String label = trimEndToWidth(row.name(), maxLabelWidth);
                int labelColor = color(row.selected() ? "accent" : "text");
                ThemePaint.text(gfx, this.font, label, labelX, textY, labelColor, false);
                if (!P2SBackport.isBlank(badge)) {
                    int badgeLeft = rowRight - badgeWidth - 4;
                    int badgeTop = rowTop + 3;
                    int badgeBottom = rowBottom - 3;
                    gfx.fill(badgeLeft, badgeTop, badgeLeft + badgeWidth, badgeBottom, color("raised"));
                    gfx.fill(badgeLeft, badgeTop, badgeLeft + badgeWidth, badgeTop + 1, color("warning"));
                    gfx.fill(badgeLeft, badgeBottom - 1, badgeLeft + badgeWidth, badgeBottom, color("warning"));
                    ThemePaint.text(gfx, this.font, badge, badgeLeft + 5, textY, color("warning"), false);
                }
            }
        } finally {
            gfx.disableScissor();
        }

        if (showScrollbar) {
            boolean scrollbarHovered = mouseX >= right - 8 && mouseX <= right && mouseY >= top && mouseY <= bottom;
            int trackLeft = right - 5;
            int trackTop = top + 3;
            int trackBottom = bottom - 3;
            gfx.fill(trackLeft, trackTop, trackLeft + 3, trackBottom, color("backdrop"));
            int trackHeight = Math.max(1, trackBottom - trackTop);
            int thumbHeight = Math.max(18, (int) ((explorerListHeight / (double) contentHeight) * trackHeight));
            int thumbTravel = Math.max(0, trackHeight - thumbHeight);
            int maxScroll = Math.max(1, getExplorerMaxScroll());
            int thumbTop = trackTop + (int) ((explorerScrollOffset / maxScroll) * thumbTravel);
            gfx.fill(trackLeft, thumbTop, trackLeft + 3, thumbTop + thumbHeight, ThemePaint.alpha(color("scrollbar"), 0.75f + 0.25f * scrollHover.value(scrollbarHovered)));
        }
    }

    private void drawExplorerHeader(P2SGfx gfx) {
        int left = PADDING + 2;
        int right = Math.max(left + 24, currentExplorerSplitterX - DOCK_SPLITTER_WIDTH - 4);
        int titleY = 6;
        ThemePaint.text(gfx, this.font, P2SI18n.tr("screen.p2s.workspace.section"), left, titleY, color("muted"), false);

        String breadcrumb = buildExplorerBreadcrumb();
        if (!P2SBackport.isBlank(breadcrumb)) {
            ThemePaint.text(gfx, this.font, trimMiddleToWidth(breadcrumb, Math.max(40, right - left)), left, titleY + this.font.lineHeight + 2, color("text"), false);
        }

        int dividerY = titleY + this.font.lineHeight * 2 + 5;
        gfx.fill(left, dividerY, right, dividerY + 1, color("line"));
    }

    private String buildExplorerBreadcrumb() {
        String selectedPath = ClientSessionState.getSelectedWorkspaceLabel();
        if (selectedPath != null && !P2SBackport.isBlank(selectedPath)) {
            return selectedPath.replace("/", " › ");
        }
        if (selectedExplorerFolderPath != null && !P2SBackport.isBlank(selectedExplorerFolderPath)) {
            return selectedExplorerFolderPath.replace("/", " › ");
        }
        return P2SI18n.tr("screen.p2s.workspace.empty").getString();
    }

    private String buildSessionHeaderMeta() {
        List<String> parts = new ArrayList<>();
        String projectName = ClientSessionState.getProjectName();
        if (projectName != null && !P2SBackport.isBlank(projectName)) {
            parts.add(P2SI18n.tr("screen.p2s.chat.project", projectName).getString());
        }
        if (ClientSessionState.isActive()) {
            parts.add(P2SI18n.tr("screen.p2s.chat.session_info", shortId(ClientSessionState.getSessionId()), ClientSessionState.getTurnCount()).getString());
        }
        String selectedPath = ClientSessionState.getSelectedWorkspaceLabel();
        if (selectedPath != null && !P2SBackport.isBlank(selectedPath)) {
            parts.add(selectedPath.replace("/", " › "));
        }
        return String.join(" · ", parts);
    }

    private String trimMiddleToWidth(String text, int maxWidth) {
        if (text == null || P2SBackport.isBlank(text) || this.font == null || maxWidth <= 0) {
            return text == null ? "" : text;
        }
        if (this.font.width(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "...";
        if (this.font.width(ellipsis) >= maxWidth) {
            return ellipsis;
        }
        int leftChars = Math.max(1, (text.length() - 3) / 2);
        int rightChars = Math.max(1, text.length() - 3 - leftChars);
        String candidate = text;
        while (leftChars > 1 || rightChars > 1) {
            candidate = text.substring(0, leftChars) + ellipsis + text.substring(text.length() - rightChars);
            if (this.font.width(candidate) <= maxWidth) {
                return candidate;
            }
            if (leftChars >= rightChars && leftChars > 1) {
                leftChars--;
            } else if (rightChars > 1) {
                rightChars--;
            } else {
                leftChars--;
            }
        }
        return candidate;
    }

    private void drawCollapsedExplorerRail(P2SGfx gfx) {
        int right = Math.max(DOCK_COLLAPSED_WIDTH, currentExplorerSplitterX);
        gfx.fill(0, 0, right, this.height, color("inset"));
        gfx.fill(right - 1, 0, right, this.height, color("line"));
    }

    private void drawCollapsedSessionRail(P2SGfx gfx, int panelX, int panelWidth) {
        int left = panelX;
        int right = panelX + panelWidth;
        gfx.fill(left, 0, right, this.height, color("inset"));
        gfx.fill(left, 0, left + 1, this.height, color("line"));
    }

    private void drawDockChrome(P2SGfx gfx, int panelX) {
        int splitterColor = color("line");
        int activeColor = color("focus");
        int explorerColor = (explorerPanelCollapsed || draggingExplorerSplitter) ? activeColor : splitterColor;
        int sessionColor = (sessionPanelCollapsed || draggingSessionSplitter) ? activeColor : splitterColor;
        gfx.fill(currentExplorerSplitterX - 1, 0, currentExplorerSplitterX + 1, this.height, explorerColor);
        gfx.fill(panelX - 1, 0, panelX + 1, this.height, sessionColor);
    }

    private void drawContextEditor(P2SGfx gfx) {
        if (contextEditorCollapsed) {
            return;
        }
        if (contextDiffMode) {
            drawContextDiffEditor(gfx);
            return;
        }
        drawContextTextEditor(gfx);
    }

    private void drawContextTextEditor(P2SGfx gfx) {
        if (contextEditorLines.isEmpty()) {
            contextEditorLines.add("");
        }
        clampContextCursor();
        clampContextScroll();

        int left = contextEditorX;
        int top = contextEditorY;
        int right = contextEditorX + contextEditorWidth;
        int bottom = contextEditorY + contextEditorHeight;
        int border = color(contextEditorFocused ? "focus" : "input-border");
        gfx.fill(left, top, right, bottom, color("input-bg"));
        gfx.fill(left, top, right, top + 1, border);
        gfx.fill(left, bottom - 1, right, bottom, border);
        gfx.fill(left, top, left + 1, bottom, border);
        gfx.fill(right - 1, top, right, bottom, border);

        int rowStep = CONTEXT_ROW_HEIGHT + CONTEXT_ROW_GAP;
        int baseY = top + CONTEXT_EDITOR_PADDING;
        int textX = left + CONTEXT_EDITOR_GUTTER;
        int textWidth = Math.max(24, right - textX - CONTEXT_EDITOR_PADDING);
        int maxTextX = right - CONTEXT_EDITOR_PADDING - 1;
        ContextSelectionRange selection = getContextSelectionRange();

        int firstLine = contextScroll;
        int visibleRows = Math.max(1, contextVisibleRows);
        int lastLineExclusive = Math.min(contextEditorLines.size(), firstLine + visibleRows);
        for (int lineIndex = firstLine; lineIndex < lastLineExclusive; lineIndex++) {
            int row = lineIndex - firstLine;
            int rowY = baseY + row * rowStep;
            int rowBottom = rowY + CONTEXT_ROW_HEIGHT;
            int lineNo = lineIndex + 1;
            String fullLine = getContextLine(lineIndex);
            if (selection != null && lineIndex >= selection.startLine() && lineIndex <= selection.endLine()) {
                int selStart = 0;
                int selEnd = fullLine.length();
                if (lineIndex == selection.startLine()) {
                    selStart = Math.min(selection.startColumn(), fullLine.length());
                }
                if (lineIndex == selection.endLine()) {
                    selEnd = Math.min(selection.endColumn(), fullLine.length());
                }
                if (selEnd > selStart) {
                    int selX1 = textX + this.font.width(fullLine.substring(0, selStart));
                    int selX2 = textX + this.font.width(fullLine.substring(0, selEnd));
                    int drawSelX1 = Math.max(textX, Math.min(selX1, maxTextX));
                    int drawSelX2 = Math.max(textX, Math.min(selX2, maxTextX));
                    if (drawSelX2 <= drawSelX1) {
                        drawSelX2 = Math.min(maxTextX, drawSelX1 + 1);
                    }
                    if (drawSelX2 > drawSelX1) {
                        gfx.fill(drawSelX1, rowY + 2, drawSelX2, rowBottom - 2, color("selected"));
                    }
                }
            }
            ThemePaint.text(gfx, this.font, Integer.toString(lineNo), left + 4, rowY + 5, color("faint"), false);
            String lineText = clipTextToWidth(fullLine, textWidth);
            ThemePaint.text(gfx, this.font, lineText, textX, rowY + 5, color("text"), false);
        }

        if (contextEditorFocused && (System.currentTimeMillis() / 500L) % 2L == 0L) {
            if (contextCursorLine >= firstLine && contextCursorLine < lastLineExclusive) {
                int row = contextCursorLine - firstLine;
                int caretY = baseY + row * rowStep + 3;
                int caretHeight = Math.max(4, CONTEXT_ROW_HEIGHT - 6);
                String line = getContextLine(contextCursorLine);
                int cursor = Math.min(contextCursorColumn, line.length());
                int caretX = textX + this.font.width(line.substring(0, cursor));
                int minCaretX = textX;
                int maxCaretX = maxTextX;
                caretX = Math.max(minCaretX, Math.min(caretX, maxCaretX));
                gfx.fill(caretX, caretY, caretX + 1, caretY + caretHeight, color("focus"));
            }
        }
    }

    private void drawContextSelectionConfirm(P2SGfx gfx) {
        if (!contextSelectionConfirmVisible) {
            return;
        }
        int left = contextSelectionConfirmX;
        int top = contextSelectionConfirmY;
        int right = left + CONTEXT_SELECTION_CONFIRM_WIDTH;
        int bottom = top + CONTEXT_SELECTION_CONFIRM_HEIGHT;
        gfx.fill(left, top, right, bottom, color("overlay"));
        gfx.fill(left, top, right, top + 1, color("focus"));
        gfx.fill(left, bottom - 1, right, bottom, color("focus"));
        gfx.fill(left, top, left + 1, bottom, color("focus"));
        gfx.fill(right - 1, top, right, bottom, color("focus"));

        ThemePaint.text(gfx, this.font, P2SI18n.tr("screen.p2s.chat.context.confirm_add_selection"), left + 6, top + 6, color("on-overlay"), false);
        String label = activeContextFileName() + ":" + contextSelectionConfirmStartLine + "-" + contextSelectionConfirmEndLine;
        int chars = buildContextRangeText(contextSelectionConfirmStartLine, contextSelectionConfirmEndLine).length();
        String preview = P2SI18n.tr("screen.p2s.chat.context.confirm_selection_preview", label, chars).getString();
        ThemePaint.text(gfx, this.font, clipTextToWidth(preview, CONTEXT_SELECTION_CONFIRM_WIDTH - 12), left + 6, top + 18, color("muted"), false);

        int buttonY = bottom - CONTEXT_SELECTION_CONFIRM_BUTTON_HEIGHT - 6;
        int okX = right - CONTEXT_SELECTION_CONFIRM_BUTTON_WIDTH * 2 - 10;
        int cancelX = right - CONTEXT_SELECTION_CONFIRM_BUTTON_WIDTH - 6;
        gfx.fill(okX, buttonY, okX + CONTEXT_SELECTION_CONFIRM_BUTTON_WIDTH, buttonY + CONTEXT_SELECTION_CONFIRM_BUTTON_HEIGHT, color("accent"));
        gfx.fill(cancelX, buttonY, cancelX + CONTEXT_SELECTION_CONFIRM_BUTTON_WIDTH, buttonY + CONTEXT_SELECTION_CONFIRM_BUTTON_HEIGHT, color("raised"));
        Component okLabel = P2SI18n.tr("screen.p2s.common.ok");
        ThemePaint.text(gfx, this.font, okLabel, okX + (CONTEXT_SELECTION_CONFIRM_BUTTON_WIDTH - P2STextLine.width(this.font, okLabel)) / 2, buttonY + 5, color("on-accent"), true);
        Component cancelLabel = P2SI18n.tr("screen.p2s.common.cancel");
        ThemePaint.text(gfx, this.font, cancelLabel, cancelX + (CONTEXT_SELECTION_CONFIRM_BUTTON_WIDTH - P2STextLine.width(this.font, cancelLabel)) / 2, buttonY + 5, color("text"), true);
    }

    private void drawContextDiffEditor(P2SGfx gfx) {
        int left = contextEditorX;
        int top = contextEditorY;
        int right = contextEditorX + contextEditorWidth;
        int bottom = contextEditorY + contextEditorHeight;
        int border = color(contextEditorFocused ? "focus" : "input-border");
        gfx.fill(left, top, right, bottom, color("input-bg"));
        gfx.fill(left, top, right, top + 1, border);
        gfx.fill(left, bottom - 1, right, bottom, border);
        gfx.fill(left, top, left + 1, bottom, border);
        gfx.fill(right - 1, top, right, bottom, border);

        int rowStep = CONTEXT_ROW_HEIGHT + CONTEXT_ROW_GAP;
        int baseY = top + CONTEXT_EDITOR_PADDING;
        int gutter = CONTEXT_DIFF_GUTTER;
        int oldNoX = left + 4;
        int newNoX = left + 36;
        int markerX = left + gutter - 14;
        int textX = left + gutter;
        int textWidth = Math.max(24, right - textX - CONTEXT_EDITOR_PADDING);

        int firstLine = contextScroll;
        int visibleRows = Math.max(1, contextVisibleRows);
        int lastLineExclusive = Math.min(contextDiffLines.size(), firstLine + visibleRows);
        for (int lineIndex = firstLine; lineIndex < lastLineExclusive; lineIndex++) {
            int row = lineIndex - firstLine;
            int rowY = baseY + row * rowStep;
            int rowBottom = rowY + CONTEXT_ROW_HEIGHT;
            DiffViewLine diffLine = contextDiffLines.get(lineIndex);

            int textColor = color("text");
            int markerColor = color("faint");
            switch (diffLine.type()) {
                case ADDED:
                    {
                    gfx.fill(left + 1, rowY, right - 1, rowBottom, color("diff-add-bg"));
                    textColor = color("diff-add-text");
                    markerColor = color("diff-add-text");
                }
                    break;
                case REMOVED:
                    {
                    gfx.fill(left + 1, rowY, right - 1, rowBottom, color("diff-remove-bg"));
                    textColor = color("diff-remove-text");
                    markerColor = color("diff-remove-text");
                }
                    break;
                case SKIP:
                    {
                    gfx.fill(left + 1, rowY, right - 1, rowBottom, color("inset"));
                    textColor = color("faint");
                    markerColor = color("faint");
                }
                    break;
                case SAME:
                    {
                }
                    break;
            }

            if (contextDiffNavIndex >= 0
                    && contextDiffNavIndex < contextDiffChangeRows.size()
                    && contextDiffChangeRows.get(contextDiffNavIndex) == lineIndex) {
                gfx.fill(left + 1, rowY, right - 1, rowY + 1, color("focus"));
                gfx.fill(left + 1, rowBottom - 1, right - 1, rowBottom, color("focus"));
            }

            if (diffLine.oldLineNo() > 0) {
                ThemePaint.text(gfx, this.font, Integer.toString(diffLine.oldLineNo()), oldNoX, rowY + 5, color("faint"), false);
            }
            if (diffLine.newLineNo() > 0) {
                ThemePaint.text(gfx, this.font, Integer.toString(diffLine.newLineNo()), newNoX, rowY + 5, color("faint"), false);
            }
            String marker;
            switch (diffLine.type()) {
                case ADDED:
                    marker = "+";
                    break;
                case REMOVED:
                    marker = "-";
                    break;
                case SKIP:
                    marker = "~";
                    break;
                default:
                    marker = " ";
                    break;
            }
            ThemePaint.text(gfx, this.font, marker, markerX, rowY + 5, markerColor, false);
            ThemePaint.text(gfx, this.font, clipTextToWidth(diffLine.text(), textWidth), textX, rowY + 5, textColor, false);
        }
    }

    private String clipTextToWidth(String text, int maxWidth) {
        if (text == null || text.isEmpty() || maxWidth <= 0) {
            return "";
        }
        if (this.font.width(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "...";
        int ellipsisWidth = this.font.width(ellipsis);
        int widthLimit = Math.max(0, maxWidth - ellipsisWidth);
        int width = 0;
        int end = 0;
        while (end < text.length()) {
            int charWidth = this.font.width(String.valueOf(text.charAt(end)));
            if (width + charWidth > widthLimit) {
                break;
            }
            width += charWidth;
            end++;
        }
        return text.substring(0, end) + ellipsis;
    }

    private List<EditBox> collectEditableBoxes() {
        List<EditBox> boxes = new ArrayList<>();
        if (input != null) {
            boxes.add(input);
        }
        if (workspaceCreateInput != null) {
            boxes.add(workspaceCreateInput);
        }
        if (workspaceRenameInput != null) {
            boxes.add(workspaceRenameInput);
        }
        if (checkpointNameInput != null) {
            boxes.add(checkpointNameInput);
        }
        if (choiceCustomInput != null) {
            boxes.add(choiceCustomInput);
        }
        return boxes;
    }

    private void drawHeader(P2SGfx gfx, int panelX, int panelWidth) {
        String meta = buildSessionHeaderMeta();
        if (P2SBackport.isBlank(meta)) {
            return;
        }
        int metaTop = getMessageTop(panelWidth) - CHAT_HEADER_META_HEIGHT;
        int dividerY = metaTop - 2;
        int left = panelX + PADDING;
        int right = panelX + panelWidth - PADDING;
        gfx.fill(left, dividerY, right, dividerY + 1, color("line"));
        ThemePaint.text(gfx, this.font, trimMiddleToWidth(meta, Math.max(40, right - left)), left, metaTop + 1, color("muted"), false);
    }

    private int countInfoSections(int contentWidth) {
        int count = 0;
        if (!getChoicePromptLines(contentWidth).isEmpty()) count++;
        if (!getPreviewLines(contentWidth).isEmpty()) count++;
        if (!getSummaryLines(contentWidth).isEmpty()) count++;
        if (!getPlanLines(contentWidth).isEmpty()) count++;
        if (!getCheckpointLines(contentWidth).isEmpty()) count++;
        return count;
    }

    private void drawInfoOverlay(P2SGfx gfx, int panelX, int panelWidth) {
        if (!infoOverlayVisible) return;

        int contentWidth = panelWidth - PADDING * 4;
        int overlayLeft = panelX + PADDING;
        int overlayTop = getMessageTop(panelWidth);
        int overlayBottom = getMessageBottom();
        int overlayRight = panelX + panelWidth - PADDING;
        int overlayHeight = overlayBottom - overlayTop;
        if (overlayHeight <= 0) return;

        // Semi-transparent background
        gfx.fill(overlayLeft, overlayTop, overlayRight, overlayBottom, color("overlay"));

        // Close button [X] in top-right
        int closeBtnX = overlayRight - PADDING - this.font.width("[X]");
        int closeBtnY = overlayTop + 4;
        ThemePaint.text(gfx, this.font, "[X]", closeBtnX, closeBtnY, color("danger"), true);

        // Build all overlay content lines
        List<OverlayLine> allLines = new ArrayList<>();
        int cw = contentWidth - PADDING;

        List<P2STextLine> choicePromptLines = getChoicePromptLines(cw);
        if (!choicePromptLines.isEmpty()) {
            allLines.add(new OverlayLine(null, color("warning"), true, P2SI18n.tr("screen.p2s.chat.overlay.action_required").getString()));
            for (P2STextLine line : choicePromptLines) {
                allLines.add(new OverlayLine(line, color("on-overlay"), false, null));
            }
            allLines.add(new OverlayLine(null, 0, false, null)); // spacer
        }

        List<P2STextLine> previewLines = getPreviewLines(cw);
        if (!previewLines.isEmpty()) {
            int color = color("warning");
            String risk = ClientSessionState.getPreviewRisk();
            if (risk == null || P2SBackport.isBlank(risk)) risk = ClientSessionState.getPendingRisk();
            if (risk == null || P2SBackport.isBlank(risk)) risk = "low";
            if ("high".equalsIgnoreCase(risk)) color = color("danger");
            else if ("medium".equalsIgnoreCase(risk)) color = color("warning");
            int changed = ClientSessionState.getPreviewChangedBlocks();
            if (changed <= 0) changed = ClientSessionState.getPendingChangedBlocks();
            allLines.add(new OverlayLine(null, color, true, P2SI18n.tr("screen.p2s.chat.overlay.pending_patch", changed, P2SI18n.riskComponent(risk)).getString()));
            for (P2STextLine line : previewLines) {
                allLines.add(new OverlayLine(line, color("on-overlay"), false, null));
            }
            allLines.add(new OverlayLine(null, 0, false, null));
        }

        List<P2STextLine> summaryLines = getSummaryLines(cw);
        if (!summaryLines.isEmpty()) {
            allLines.add(new OverlayLine(null, color("on-overlay"), true, P2SI18n.tr("screen.p2s.chat.overlay.current_structure").getString()));
            for (P2STextLine line : summaryLines) {
                allLines.add(new OverlayLine(line, color("on-overlay"), false, null));
            }
            allLines.add(new OverlayLine(null, 0, false, null));
        }

        List<OverlayLine> planLines = getPlanLines(cw);
        if (!planLines.isEmpty()) {
            allLines.add(new OverlayLine(null, color("tool-running"), true, P2SI18n.tr("screen.p2s.chat.overlay.plan").getString()));
            allLines.addAll(planLines);
            allLines.add(new OverlayLine(null, 0, false, null));
        }

        List<P2STextLine> checkpointLines = getCheckpointLines(cw);
        if (!checkpointLines.isEmpty()) {
            allLines.add(new OverlayLine(null, color("tool-done"), true, P2SI18n.tr("screen.p2s.chat.overlay.checkpoints", modeLabel()).getString()));
            for (P2STextLine line : checkpointLines) {
                allLines.add(new OverlayLine(line, color("on-overlay"), false, null));
            }
        }

        if (allLines.isEmpty()) {
            ThemePaint.text(gfx, this.font, P2SI18n.tr("screen.p2s.chat.overlay.no_info"), overlayLeft + PADDING, overlayTop + PADDING + this.font.lineHeight, color("faint"), true);
            return;
        }

        // Compute total content height and clamp scroll
        int lineH = this.font.lineHeight + LINE_SPACING;
        int totalContentHeight = allLines.size() * lineH;
        int maxScroll = Math.max(0, totalContentHeight - overlayHeight + PADDING * 2);
        infoOverlayScroll = clamp(infoOverlayScroll, 0, maxScroll);

        // Enable scissor to clip content within overlay
        gfx.enableScissor(overlayLeft, overlayTop, overlayRight, overlayBottom);

        int drawY = overlayTop + PADDING - (int) infoOverlayScroll;
        for (OverlayLine ol : allLines) {
            if (ol.title != null) {
                ThemePaint.text(gfx, this.font, ol.title, overlayLeft + PADDING, drawY, ol.color, true);
            } else if (ol.formatted != null) {
                ThemePaint.text(gfx, this.font, ol.formatted, overlayLeft + PADDING, drawY, ol.color, true);
            }
            drawY += lineH;
        }

        gfx.disableScissor();

        // Scrollbar indicator if content overflows
        if (totalContentHeight > overlayHeight - PADDING * 2) {
            int barHeight = Math.max(10, (overlayHeight * overlayHeight) / totalContentHeight);
            int barTrack = overlayHeight - barHeight;
            int barY = overlayTop + (maxScroll > 0 ? (int) (infoOverlayScroll / maxScroll * barTrack) : 0);
            gfx.fill(overlayRight - 3, barY, overlayRight - 1, barY + barHeight, color("scrollbar"));
        }
    }

    private static final class OverlayLine {
        private final P2STextLine formatted;
        private final int color;
        private final boolean isTitle;
        private final String title;

        private OverlayLine(P2STextLine formatted, int color, boolean isTitle, String title) {
            this.formatted = formatted;
            this.color = color;
            this.isTitle = isTitle;
            this.title = title;
        }

        public P2STextLine formatted() {
            return formatted;
        }

        public int color() {
            return color;
        }

        public boolean isTitle() {
            return isTitle;
        }

        public String title() {
            return title;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof OverlayLine)) return false;
            OverlayLine other = (OverlayLine) o;
            return java.util.Objects.equals(this.formatted, other.formatted) && this.color == other.color && this.isTitle == other.isTitle && java.util.Objects.equals(this.title, other.title);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(formatted, color, isTitle, title);
        }

        @Override
        public String toString() {
            return "OverlayLine[formatted=" + this.formatted + ", color=" + this.color + ", isTitle=" + this.isTitle + ", title=" + this.title + "]";
        }
    }

    private static final class ExplorerHitArea {
        private final String path;
        private final boolean folder;
        private final boolean toggle;
        private final int left;
        private final int top;
        private final int right;
        private final int bottom;

        private ExplorerHitArea(String path, boolean folder, boolean toggle, int left, int top, int right, int bottom) {
            this.path = path;
            this.folder = folder;
            this.toggle = toggle;
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }

        private boolean contains(double mouseX, double mouseY) {
            return mouseX >= left && mouseX <= right && mouseY >= top && mouseY <= bottom;
        }

        public String path() {
            return path;
        }

        public boolean folder() {
            return folder;
        }

        public boolean toggle() {
            return toggle;
        }

        public int left() {
            return left;
        }

        public int top() {
            return top;
        }

        public int right() {
            return right;
        }

        public int bottom() {
            return bottom;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ExplorerHitArea)) return false;
            ExplorerHitArea other = (ExplorerHitArea) o;
            return java.util.Objects.equals(this.path, other.path) && this.folder == other.folder && this.toggle == other.toggle && this.left == other.left && this.top == other.top && this.right == other.right && this.bottom == other.bottom;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(path, folder, toggle, left, top, right, bottom);
        }

        @Override
        public String toString() {
            return "ExplorerHitArea[path=" + this.path + ", folder=" + this.folder + ", toggle=" + this.toggle + ", left=" + this.left + ", top=" + this.top + ", right=" + this.right + ", bottom=" + this.bottom + "]";
        }
    }

    private static final class ChatRenderEntry {
        private final ClientSessionState.ChatMessage message;
        private final List<P2STextLine> headerLines;
        private final List<P2STextLine> detailLines;
        private final int totalHeight;
        private final int visualHeight;
        private final boolean toolLog;
        private final boolean error;
        private final boolean expanded;

        private ChatRenderEntry(ClientSessionState.ChatMessage message, List<P2STextLine> headerLines, List<P2STextLine> detailLines, int totalHeight, int visualHeight, boolean toolLog, boolean error, boolean expanded) {
            this.message = message;
            this.headerLines = headerLines;
            this.detailLines = detailLines;
            this.totalHeight = totalHeight;
            this.visualHeight = visualHeight;
            this.toolLog = toolLog;
            this.error = error;
            this.expanded = expanded;
        }

        public ClientSessionState.ChatMessage message() {
            return message;
        }

        public List<P2STextLine> headerLines() {
            return headerLines;
        }

        public List<P2STextLine> detailLines() {
            return detailLines;
        }

        public int totalHeight() {
            return totalHeight;
        }

        public int visualHeight() {
            return visualHeight;
        }

        public boolean toolLog() {
            return toolLog;
        }

        public boolean error() {
            return error;
        }

        public boolean expanded() {
            return expanded;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ChatRenderEntry)) return false;
            ChatRenderEntry other = (ChatRenderEntry) o;
            return java.util.Objects.equals(this.message, other.message) && java.util.Objects.equals(this.headerLines, other.headerLines) && java.util.Objects.equals(this.detailLines, other.detailLines) && this.totalHeight == other.totalHeight && this.visualHeight == other.visualHeight && this.toolLog == other.toolLog && this.error == other.error && this.expanded == other.expanded;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(message, headerLines, detailLines, totalHeight, visualHeight, toolLog, error, expanded);
        }

        @Override
        public String toString() {
            return "ChatRenderEntry[message=" + this.message + ", headerLines=" + this.headerLines + ", detailLines=" + this.detailLines + ", totalHeight=" + this.totalHeight + ", visualHeight=" + this.visualHeight + ", toolLog=" + this.toolLog + ", error=" + this.error + ", expanded=" + this.expanded + "]";
        }
    }

    private static final class ToolLogToggleArea {
        private final String messageId;
        private final int left;
        private final int top;
        private final int right;
        private final int bottom;

        private ToolLogToggleArea(String messageId, int left, int top, int right, int bottom) {
            this.messageId = messageId;
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }

        private boolean contains(double mouseX, double mouseY) {
            return mouseX >= left && mouseX <= right && mouseY >= top && mouseY <= bottom;
        }

        public String messageId() {
            return messageId;
        }

        public int left() {
            return left;
        }

        public int top() {
            return top;
        }

        public int right() {
            return right;
        }

        public int bottom() {
            return bottom;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ToolLogToggleArea)) return false;
            ToolLogToggleArea other = (ToolLogToggleArea) o;
            return java.util.Objects.equals(this.messageId, other.messageId) && this.left == other.left && this.top == other.top && this.right == other.right && this.bottom == other.bottom;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(messageId, left, top, right, bottom);
        }

        @Override
        public String toString() {
            return "ToolLogToggleArea[messageId=" + this.messageId + ", left=" + this.left + ", top=" + this.top + ", right=" + this.right + ", bottom=" + this.bottom + "]";
        }
    }

    private void drawStatus(P2SGfx gfx, int panelX) {
        String status = ClientSessionState.getStatus();
        if (status == null || P2SBackport.isBlank(status)) {
            return;
        }
        String statusField;
        switch (status) {
            case "planning":
            case "thinking":
            case "in_progress":
            case "applying":
            case "compacting":
                statusField = "tool-running";
                break;
            case "awaiting_confirm":
            case "awaiting_choice":
            case "pending":
            case "stopping":
                statusField = "tool-waiting";
                break;
            case "done":
            case "completed":
            case "committed":
                statusField = "tool-done";
                break;
            case "error":
            case "blocked":
                statusField = "tool-failed";
                break;
            default:
                statusField = "muted";
                break;
        }
        ThemePaint.text(gfx, this.font, P2SI18n.tr("screen.p2s.chat.status", P2SI18n.statusComponent(status)), panelX + PADDING, getStatusY(), color(statusField), true);
    }


    private void drawMessages(P2SGfx gfx, int panelX, int panelWidth) {
    int contentWidth = panelWidth - PADDING * 2;
    int messageTop = getMessageTop(panelWidth);
    int messageBottom = getMessageBottom();
    int messageAreaHeight = Math.max(0, messageBottom - messageTop);

    int totalHeight = computeContentHeight(contentWidth);
    int maxScroll = Math.max(0, totalHeight - messageAreaHeight);
    scrollOffset = clamp(scrollOffset, 0, maxScroll);

    toolLogToggleAreas.clear();
    int y = messageBottom + (int) scrollOffset;
    List<ChatRenderEntry> entries = buildChatRenderEntries(contentWidth);

    boolean isStreaming = ClientSessionState.isStreaming();
    String streamingText = isStreaming ? ClientSessionState.getStreamingText() : null;
    if (isStreaming && streamingText != null && !P2SBackport.isBlank(streamingText)) {
        String streamPrefix = P2SI18n.rolePrefix(P2SI18n.ROLE_ASSISTANT);
        List<P2STextLine> streamLines = P2STextLine.split(this.font, P2SI18n.lit(streamPrefix + streamingText), contentWidth);
        for (int li = streamLines.size() - 1; li >= 0; li--) {
            y -= this.font.lineHeight + LINE_SPACING;
            if (y < messageTop) {
                return;
            }
            if (y <= messageBottom - this.font.lineHeight) {
                ThemePaint.text(gfx, this.font, streamLines.get(li), panelX + PADDING, y, color("text"), true);
            }
        }
        y -= LINE_SPACING;
    }

    for (int i = entries.size() - 1; i >= 0 && y > messageTop; i--) {
        ChatRenderEntry entry = entries.get(i);
        int blockTop = y - entry.totalHeight();
        int visualBottom = blockTop + entry.visualHeight();
        if (visualBottom < messageTop) {
            return;
        }
        if (entry.toolLog()) {
            drawToolLogEntry(gfx, panelX, panelWidth, messageTop, messageBottom, blockTop, entry);
        } else {
            drawPlainChatEntry(gfx, panelX, messageTop, messageBottom, blockTop, entry);
        }
        y = blockTop;
    }
}

    private int computeContentHeight(int contentWidth) {
    int total = 0;
    for (ChatRenderEntry entry : buildChatRenderEntries(contentWidth)) {
        total += entry.totalHeight();
    }

    if (ClientSessionState.isStreaming()) {
        String streamingText = ClientSessionState.getStreamingText();
        if (streamingText != null && !P2SBackport.isBlank(streamingText)) {
            int lines = P2STextLine.split(this.font, P2SI18n.lit(P2SI18n.rolePrefix(P2SI18n.ROLE_ASSISTANT) + streamingText), contentWidth).size();
            total += lines * (this.font.lineHeight + LINE_SPACING);
            total += LINE_SPACING;
        }
    }

    return total;
}

    private List<ChatRenderEntry> buildChatRenderEntries(int contentWidth) {
    List<ClientSessionState.ChatMessage> messages = ClientSessionState.getMessages();
    pruneExpandedToolLogIds(messages);

    List<ChatRenderEntry> entries = new ArrayList<>(messages.size());
    int lineStep = this.font.lineHeight + LINE_SPACING;
    int plainWidth = Math.max(40, contentWidth);
    int toolWidth = Math.max(40, contentWidth - TOOL_LOG_PADDING_X * 2);
    for (ClientSessionState.ChatMessage message : messages) {
        if (message == null) {
            continue;
        }
        if (isToolLogMessage(message)) {
            boolean expanded = message.id() != null && expandedToolLogIds.contains(message.id());
            String prefix = expanded ? "v " : "> ";
            List<P2STextLine> headerLines = P2STextLine.split(this.font, P2SI18n.lit(prefix + message.text()), toolWidth);
            List<P2STextLine> detailLines = expanded ? wrapToolLogDetailLines(message.detail(), toolWidth) : P2SBackport.listOf();
            int visualHeight = TOOL_LOG_PADDING_Y * 2 + headerLines.size() * lineStep;
            if (expanded && !detailLines.isEmpty()) {
                visualHeight += TOOL_LOG_DETAIL_GAP + detailLines.size() * lineStep;
            }
            entries.add(new ChatRenderEntry(
                    message,
                    headerLines,
                    detailLines,
                    visualHeight + LINE_SPACING,
                    visualHeight,
                    true,
                    ClientSessionState.MESSAGE_KIND_TOOL_ERROR.equals(message.kind()),
                    expanded
            ));
            continue;
        }

        String line = rolePrefix(message.role()) + message.text();
        List<P2STextLine> lines = P2STextLine.split(this.font, P2SI18n.lit(line), plainWidth);
        int totalHeight = lines.size() * lineStep + LINE_SPACING;
        entries.add(new ChatRenderEntry(message, lines, P2SBackport.listOf(), totalHeight, totalHeight - LINE_SPACING, false, false, false));
    }
    return entries;
}

    private void drawPlainChatEntry(
        P2SGfx gfx,
        int panelX,
        int messageTop,
        int messageBottom,
        int blockTop,
        ChatRenderEntry entry
) {
    int lineStep = this.font.lineHeight + LINE_SPACING;
    int textX = panelX + PADDING;
    int color = roleColor(entry.message().role());
    for (int lineIndex = 0; lineIndex < entry.headerLines().size(); lineIndex++) {
        int lineY = blockTop + lineIndex * lineStep;
        if (lineY < messageTop || lineY > messageBottom - this.font.lineHeight) {
            continue;
        }
        ThemePaint.text(gfx, this.font, entry.headerLines().get(lineIndex), textX, lineY, color, true);
    }
}

    private void drawToolLogEntry(
        P2SGfx gfx,
        int panelX,
        int panelWidth,
        int messageTop,
        int messageBottom,
        int blockTop,
        ChatRenderEntry entry
) {
    int boxLeft = panelX + PADDING;
    int boxRight = panelX + panelWidth - PADDING;
    int visualTop = blockTop;
    int visualBottom = blockTop + entry.visualHeight();
    int fillTop = Math.max(messageTop, visualTop);
    int fillBottom = Math.min(messageBottom, visualBottom);
    if (fillBottom > fillTop) {
        int background = color(entry.error() ? "diff-remove-bg" : "raised");
        int border = color(entry.error() ? "tool-failed" : "line");
        gfx.fill(boxLeft, fillTop, boxRight, fillBottom, background);
        gfx.fill(boxLeft, fillTop, boxRight, fillTop + 1, border);
        gfx.fill(boxLeft, fillBottom - 1, boxRight, fillBottom, border);
    }

    if (entry.message().id() != null && !P2SBackport.isBlank(entry.message().id()) && fillBottom > fillTop) {
        toolLogToggleAreas.add(new ToolLogToggleArea(entry.message().id(), boxLeft, fillTop, boxRight, fillBottom));
    }

    int lineStep = this.font.lineHeight + LINE_SPACING;
    int textX = boxLeft + TOOL_LOG_PADDING_X;
    int headerY = visualTop + TOOL_LOG_PADDING_Y;
    int summaryColor = color(entry.error() ? "tool-failed" : "tool-done");
    for (int lineIndex = 0; lineIndex < entry.headerLines().size(); lineIndex++) {
        int lineY = headerY + lineIndex * lineStep;
        if (lineY < messageTop || lineY > messageBottom - this.font.lineHeight) {
            continue;
        }
        ThemePaint.text(gfx, this.font, entry.headerLines().get(lineIndex), textX, lineY, summaryColor, true);
    }

    if (!entry.expanded() || entry.detailLines().isEmpty()) {
        return;
    }

    int dividerY = headerY + entry.headerLines().size() * lineStep + 1;
    if (dividerY >= messageTop && dividerY < messageBottom) {
        gfx.fill(boxLeft + TOOL_LOG_PADDING_X, dividerY, boxRight - TOOL_LOG_PADDING_X, dividerY + 1, color("line"));
    }

    int detailY = headerY + entry.headerLines().size() * lineStep + TOOL_LOG_DETAIL_GAP;
    int detailColor = color(entry.error() ? "diff-remove-text" : "muted");
    for (int lineIndex = 0; lineIndex < entry.detailLines().size(); lineIndex++) {
        int lineY = detailY + lineIndex * lineStep;
        if (lineY < messageTop || lineY > messageBottom - this.font.lineHeight) {
            continue;
        }
        ThemePaint.text(gfx, this.font, entry.detailLines().get(lineIndex), textX, lineY, detailColor, false);
    }
}

    private List<P2STextLine> wrapToolLogDetailLines(String detail, int contentWidth) {
    List<P2STextLine> lines = new ArrayList<>();
    if (detail == null || P2SBackport.isBlank(detail)) {
        return lines;
    }
    String[] rawLines = detail.split("\\R");
    for (String rawLine : rawLines) {
        String normalized = rawLine == null ? "" : rawLine.trim();
        if (P2SBackport.isBlank(normalized)) {
            continue;
        }
        lines.addAll(P2STextLine.split(this.font, P2SI18n.lit("  " + normalized), contentWidth));
    }
    return lines;
}

    private boolean isToolLogMessage(ClientSessionState.ChatMessage message) {
    if (message == null) {
        return false;
    }
    return ClientSessionState.MESSAGE_KIND_TOOL_CALL.equals(message.kind())
            || ClientSessionState.MESSAGE_KIND_TOOL_ERROR.equals(message.kind());
}

    private void pruneExpandedToolLogIds(List<ClientSessionState.ChatMessage> messages) {
    Set<String> validIds = new LinkedHashSet<>();
    for (ClientSessionState.ChatMessage message : messages) {
        if (isToolLogMessage(message) && message.id() != null && !P2SBackport.isBlank(message.id())) {
            validIds.add(message.id());
        }
    }
    expandedToolLogIds.retainAll(validIds);
}

    private boolean toggleToolLogAt(double mouseX, double mouseY) {
    for (int index = toolLogToggleAreas.size() - 1; index >= 0; index--) {
        ToolLogToggleArea area = toolLogToggleAreas.get(index);
        if (!area.contains(mouseX, mouseY)) {
            continue;
        }
        if (expandedToolLogIds.contains(area.messageId())) {
            expandedToolLogIds.remove(area.messageId());
        } else {
            expandedToolLogIds.add(area.messageId());
        }
        clampScroll();
        return true;
    }
    return false;
}

    private int getMaxScroll() {
        int panelWidth = getPanelWidth();
        int contentWidth = panelWidth - PADDING * 2;
        int messageAreaHeight = Math.max(0, getMessageBottom() - getMessageTop(panelWidth));
        int totalHeight = computeContentHeight(contentWidth);
        return Math.max(0, totalHeight - messageAreaHeight);
    }

    private void clampScroll() {
        scrollOffset = clamp(scrollOffset, 0, getMaxScroll());
    }

    private int getPanelWidth() {
        return getSessionVisibleWidth();
    }

    private int getPanelX(int panelWidth) {
        return this.width - panelWidth;
    }

    private int getHeaderHeight(int panelWidth) {
        int maxBottom = PADDING + TOP_BUTTON_HEIGHT;
        maxBottom = Math.max(maxBottom, getVisibleWidgetBottom(configButton));
        maxBottom = Math.max(maxBottom, getVisibleWidgetBottom(compactButton));
        maxBottom = Math.max(maxBottom, getVisibleWidgetBottom(infoButton));
        maxBottom = Math.max(maxBottom, getVisibleWidgetBottom(applyButton));
        maxBottom = Math.max(maxBottom, getVisibleWidgetBottom(discardButton));
        maxBottom = Math.max(maxBottom, getVisibleWidgetBottom(undoButton));
        maxBottom = Math.max(maxBottom, getVisibleWidgetBottom(redoButton));
        maxBottom = Math.max(maxBottom, getVisibleWidgetBottom(checkpointCreateButton));
        maxBottom = Math.max(maxBottom, getVisibleWidgetBottom(checkpointListButton));
        maxBottom = Math.max(maxBottom, getVisibleWidgetBottom(checkpointPrevButton));
        maxBottom = Math.max(maxBottom, getVisibleWidgetBottom(checkpointNextButton));
        maxBottom = Math.max(maxBottom, getVisibleWidgetBottom(checkpointRollbackButton));
        maxBottom = Math.max(maxBottom, getVisibleWidgetBottom(checkpointModeButton));
        maxBottom = Math.max(maxBottom, getVisibleWidgetBottom(checkpointNameInput));
        maxBottom = Math.max(maxBottom, getVisibleWidgetBottom(checkpointRenameButton));
        maxBottom = Math.max(maxBottom, getVisibleWidgetBottom(discardReasonInput));
        maxBottom = Math.max(maxBottom, getVisibleWidgetBottom(discardOkButton));
        maxBottom = Math.max(maxBottom, getVisibleWidgetBottom(discardCancelButton));
        return Math.max(TOP_BUTTON_HEIGHT * 3 + 8, maxBottom - PADDING + 6) + CHAT_HEADER_META_HEIGHT;
    }

    private int getVisibleWidgetBottom(Button widget) {
        if (widget == null || !P2SWidgetCompat.isVisible(widget)) {
            return 0;
        }
        return P2SWidgetCompat.getY(widget) + P2SWidgetCompat.getHeight(widget);
    }

    private int getVisibleWidgetBottom(EditBox widget) {
        if (widget == null || !P2SWidgetCompat.isVisible(widget)) {
            return 0;
        }
        return P2SWidgetCompat.getY(widget) + P2SWidgetCompat.getHeight(widget);
    }

    private int getInputY() {
        return this.height - INPUT_HEIGHT - PADDING;
    }

    private int getChoicePopupTop() {
        if (!choicePopupVisible || !ClientSessionState.hasPendingChoice() || choicePopupHeight <= 0) {
            return Integer.MAX_VALUE;
        }
        return choicePopupY;
    }

    private int getStatusY() {
        int base = getInputY() - this.font.lineHeight - 4;
        int popupTop = getChoicePopupTop();
        if (popupTop == Integer.MAX_VALUE) {
            return base;
        }
        return Math.min(base, popupTop - this.font.lineHeight - 8);
    }

    private int getMessageTop(int panelWidth) {
        return PADDING + getHeaderHeight(panelWidth);
    }

    private int getMessageBottom() {
        int base = getStatusY() - 4;
        int popupTop = getChoicePopupTop();
        if (popupTop == Integer.MAX_VALUE) {
            return base;
        }
        return Math.min(base, popupTop - 8);
    }

    private List<P2STextLine> getSummaryLines(int contentWidth) {
        String summary = ClientSessionState.getStructureSummary();
        if (summary == null || P2SBackport.isBlank(summary)) {
            return P2SBackport.listOf();
        }
        String[] lines = summary.split("\\n");
        List<P2STextLine> result = new ArrayList<>();
        for (String line : lines) {
            if (line == null || P2SBackport.isBlank(line)) {
                continue;
            }
            result.addAll(P2STextLine.split(this.font, P2SI18n.lit(line), contentWidth));
        }
        return result;
    }

    private List<P2STextLine> getPreviewLines(int contentWidth) {
        String summary = ClientSessionState.getPreviewSummary();
        String detail = ClientSessionState.getPreviewDetail();
        if (summary == null || P2SBackport.isBlank(summary)) {
            summary = ClientSessionState.getPendingSummary();
        }
        if ((summary == null || P2SBackport.isBlank(summary)) && (detail == null || P2SBackport.isBlank(detail))) {
            return P2SBackport.listOf();
        }
        List<P2STextLine> result = new ArrayList<>();
        if (summary != null && !P2SBackport.isBlank(summary)) {
            result.addAll(P2STextLine.split(this.font, P2SI18n.lit(summary), contentWidth));
        }
        if (detail != null && !P2SBackport.isBlank(detail)) {
            String[] lines = detail.split("\\n");
            for (String line : lines) {
                if (line == null || P2SBackport.isBlank(line)) {
                    continue;
                }
                result.addAll(P2STextLine.split(this.font, P2SI18n.lit(line), contentWidth));
            }
        }
        int max = 12;
        if (result.size() > max) {
            return result.subList(0, max);
        }
        return result;
    }

    private List<P2STextLine> getChoicePromptLines(int contentWidth) {
        ClientSessionState.ChoiceRequest choice = ClientSessionState.getPendingChoice();
        if (choice == null || choice.prompt() == null || P2SBackport.isBlank(choice.prompt())) {
            return P2SBackport.listOf();
        }
        return P2STextLine.split(this.font, P2SI18n.lit(choice.prompt().trim()), contentWidth);
    }

    private List<OverlayLine> getPlanLines(int contentWidth) {
        List<ClientSessionState.PlanItem> items = ClientSessionState.getPlanItems();
        String explanation = ClientSessionState.getPlanExplanation();
        if (items.isEmpty() && (explanation == null || P2SBackport.isBlank(explanation))) {
            return P2SBackport.listOf();
        }
        List<OverlayLine> lines = new ArrayList<>();
        if (explanation != null && !P2SBackport.isBlank(explanation)) {
            addPlanLine(lines, P2SI18n.withStyle(P2SI18n.lit(explanation.trim()), ChatFormatting.ITALIC), contentWidth, "muted");
        }
        if (items.isEmpty()) {
            return lines;
        }
        int limit = Math.min(8, items.size());
        for (int i = 0; i < limit; i++) {
            ClientSessionState.PlanItem item = items.get(i);
            String status = item.status() == null ? "pending" : item.status();
            Component body = P2SI18n.lit(item.step());
            String field;
            if ("completed".equals(status)) {
                body = P2SI18n.withStyle(body, ChatFormatting.STRIKETHROUGH);
                field = "tool-done";
            } else if ("in_progress".equals(status)) {
                body = P2SI18n.withStyle(body, ChatFormatting.BOLD);
                field = "tool-running";
            } else {
                field = "tool-waiting";
            }
            String marker = "completed".equals(status) ? "✔ " : "□ ";
            Component line = P2SI18n.append(P2SI18n.lit(marker), body);
            addPlanLine(lines, line, contentWidth, field);
        }
        int more = items.size() - limit;
        if (more > 0) {
            lines.add(new OverlayLine(P2STextLine.ofComponent(P2SI18n.tr("screen.p2s.common.more", more)), color("muted"), false, null));
        }
        return lines;
    }


    private void addPlanLine(List<OverlayLine> lines, Component text, int width, String field) {
        for (P2STextLine wrapped : P2STextLine.split(this.font, text, width)) {
            lines.add(new OverlayLine(wrapped, color(field), false, null));
        }
    }

    private List<P2STextLine> getCheckpointLines(int contentWidth) {
        List<ClientSessionState.CheckpointInfo> checkpoints = ClientSessionState.getCheckpoints();
        if (checkpoints.isEmpty()) {
            return P2SBackport.listOf();
        }
        ClientSessionState.CheckpointInfo selected = ClientSessionState.getSelectedCheckpoint();
        List<P2STextLine> lines = new ArrayList<>();
        int start = Math.max(0, checkpoints.size() - 6);
        for (int i = start; i < checkpoints.size(); i++) {
            ClientSessionState.CheckpointInfo cp = checkpoints.get(i);
            boolean isSelected = selected != null && cp.id().equals(selected.id());
            String marker = isSelected ? ">" : "-";
            Component line = P2SI18n.append(
                    P2SI18n.lit(marker + " " + shortId(cp.id()) + " "),
                    P2SI18n.checkpointLabelComponent(cp.label())
            );
            if (cp.revision() != null && !P2SBackport.isBlank(cp.revision())) {
                line = P2SI18n.append(line, P2SI18n.lit(" [" + cp.revision() + "]"));
            }
            lines.addAll(P2STextLine.split(this.font, line, contentWidth));
        }
        return lines;
    }

    private String shortId(String id) {
        if (id == null) {
            return "";
        }
        String v = id.trim();
        return v.length() <= 8 ? v : v.substring(0, 8);
    }

    private String modeLabel() {
        return P2SI18n.rollbackModeComponent(ClientSessionState.getRollbackMode()).getString();
    }

    private void createCheckpoint() {
        JsonObject payload = new JsonObject();
        String label = checkpointNameInput != null ? checkpointNameInput.getValue().trim() : checkpointNameDraft.trim();
        payload.addProperty("label", label.isEmpty() ? "manual-" + ClientSessionState.getTurnCount() : label);
        sendSessionAction("create_checkpoint", payload.toString());
    }

    private void renameSelectedCheckpoint() {
        ClientSessionState.CheckpointInfo checkpoint = ClientSessionState.getSelectedCheckpoint();
        if (checkpoint == null || checkpoint.id() == null || P2SBackport.isBlank(checkpoint.id())) {
            return;
        }
        String label = checkpointNameInput != null ? checkpointNameInput.getValue().trim() : checkpointNameDraft.trim();
        if (label.isEmpty()) {
            return;
        }
        JsonObject payload = new JsonObject();
        payload.addProperty("checkpoint_id", checkpoint.id());
        payload.addProperty("label", label);
        sendSessionAction("rename_checkpoint", payload.toString());
    }

    private void enterWorkspaceRenameMode() {
        String selectedWorkspacePath = ClientSessionState.getSelectedWorkspacePath();
        if (selectedWorkspacePath == null || P2SBackport.isBlank(selectedWorkspacePath)) {
            return;
        }
        workspaceCreateMode = false;
        workspaceCreateFolderMode = false;
        workspaceCreateDraft = "";
        workspaceRenameMode = true;
        collapsedPanelFocus = PanelFocus.LEFT;
        String selectedName = ClientSessionState.getSelectedWorkspaceLabel();
        workspaceRenameDraft = selectedName == null ? "" : selectedName;
        createWidgets();
        if (workspaceCreateMode) {
            P2SWidgetCompat.setFocused(workspaceCreateInput, true);
        } else {
            P2SWidgetCompat.setFocused(workspaceRenameInput, true);
        }
        if (!contextEditorCollapsed) {
            P2SWidgetCompat.setFocused(input, false);
        }
        setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.rename_workspace"), "info");
    }

    private void exitWorkspaceRenameMode() {
        workspaceRenameMode = false;
        workspaceRenameDraft = "";
        createWidgets();
        if (!contextEditorCollapsed) {
            P2SWidgetCompat.setFocused(input, true);
        }
    }

    private void confirmWorkspaceRename() {
        String selectedWorkspacePath = ClientSessionState.getSelectedWorkspacePath();
        if (selectedWorkspacePath == null || P2SBackport.isBlank(selectedWorkspacePath)) {
            exitWorkspaceRenameMode();
            return;
        }
        String value = workspaceRenameInput != null ? workspaceRenameInput.getValue() : workspaceRenameDraft;
        if (value == null || value.trim().isEmpty()) {
            setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.workspace_name_empty"), "danger");
            return;
        }
        JsonObject payload = new JsonObject();
        payload.addProperty("path", selectedWorkspacePath);
        payload.addProperty("new_path", value.trim());
        if (!sendSessionAction("workspace_file_rename", payload.toString())) {
            return;
        }
        rememberWorkspaceFoldersForPath(value.trim());
        selectedExplorerFolderPath = parentFolderOfWorkspacePath(value.trim());
        workspaceExpandedSelectionPath = "";
        exitWorkspaceRenameMode();
        setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.renaming_workspace"), "muted");
    }

    private void deleteSelectedWorkspaceDoc() {
        String selectedWorkspacePath = ClientSessionState.getSelectedWorkspacePath();
        if (selectedWorkspacePath == null || P2SBackport.isBlank(selectedWorkspacePath)) {
            return;
        }
        JsonObject payload = new JsonObject();
        payload.addProperty("path", selectedWorkspacePath);
        if (!sendSessionAction("workspace_file_delete", payload.toString())) {
            return;
        }
        workspaceRenameMode = false;
        workspaceRenameDraft = "";
        contextLoadedDocId = "";
        clearContextDiffView();
        setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.deleting_workspace"), "muted");
        createWidgets();
    }

    private void rollbackSelectedCheckpoint() {
        ClientSessionState.CheckpointInfo cp = ClientSessionState.getSelectedCheckpoint();
        if (cp == null || cp.id() == null || P2SBackport.isBlank(cp.id())) {
            return;
        }
        JsonObject payload = new JsonObject();
        payload.addProperty("id", cp.id());
        payload.addProperty("mode", ClientSessionState.getRollbackMode());
        sendSessionAction("rollback_checkpoint", payload.toString());
    }

    private void syncChoicePopupRequestState() {
        ClientSessionState.ChoiceRequest choice = ClientSessionState.getPendingChoice();
        String requestId = choice == null ? "" : choice.requestId();
        if (!requestId.equals(activeChoiceRequestId)) {
            activeChoiceRequestId = requestId;
            choiceCustomDraft = "";
            if (choiceCustomInput != null) {
                choiceCustomInput.setValue("");
                P2SWidgetCompat.setFocused(choiceCustomInput, false);
            }
            choicePopupVisible = !P2SBackport.isBlank(requestId);
            if (choicePopupVisible) {
                infoOverlayVisible = false;
                P2SWidgetCompat.setFocused(input, false);
                P2SWidgetCompat.setFocused(choiceCustomInput, true);
            }
        }
        if (P2SBackport.isBlank(requestId)) {
            activeChoiceRequestId = "";
            choicePopupVisible = false;
        }
    }

    private void refreshChoiceButtons() {
        ClientSessionState.ChoiceRequest choice = ClientSessionState.getPendingChoice();
        List<ClientSessionState.ChoiceOption> options = choice == null ? P2SBackport.listOf() : choice.options();
        boolean hasChoice = !options.isEmpty();
        if (!hasChoice) {
            choicePopupVisible = false;
        }

        if (choiceToggleButton != null) {
            choiceToggleButton.visible = hasChoice;
            choiceToggleButton.active = hasChoice;
            String askLabel = P2SI18n.tr("screen.p2s.chat.choice.ask").getString();
            P2SWidgetCompat.setMessage(choiceToggleButton, P2SI18n.lit(askLabel + (choicePopupVisible ? " ▲" : " ▼")));
        }

        boolean showPopup = hasChoice && choicePopupVisible;
        for (int i = 0; i < choiceButtons.size(); i++) {
            Button button = choiceButtons.get(i);
            if (showPopup && i < options.size()) {
                ClientSessionState.ChoiceOption option = options.get(i);
                button.visible = true;
                button.active = true;
                P2SWidgetCompat.setMessage(button, P2SI18n.lit(choiceButtonLabel(option)));
            } else {
                button.visible = false;
                button.active = false;
                P2SWidgetCompat.setMessage(button, P2SI18n.empty());
            }
        }

        if (choiceCustomInput != null) {
            P2SWidgetCompat.setVisible(choiceCustomInput, showPopup);
            if (!showPopup) {
                P2SWidgetCompat.setFocused(choiceCustomInput, false);
            }
        }
        if (choiceCustomSubmitButton != null) {
            choiceCustomSubmitButton.visible = showPopup;
            choiceCustomSubmitButton.active = showPopup
                    && choiceCustomInput != null
                    && choiceCustomInput.getValue() != null
                    && !choiceCustomInput.getValue().trim().isEmpty();
        }
        if (choicePopupCloseButton != null) {
            choicePopupCloseButton.visible = showPopup;
            choicePopupCloseButton.active = showPopup;
        }
    }

    private String choiceButtonLabel(ClientSessionState.ChoiceOption option) {
        if (option == null) {
            return "";
        }
        String label = option.label() == null ? "" : option.label().trim();
        String description = option.description() == null ? "" : option.description().trim();
        if (P2SBackport.isBlank(description)) {
            return label;
        }
        return label + " — " + description;
    }

    private List<P2STextLine> getChoicePopupPromptLines(int contentWidth) {
        ClientSessionState.ChoiceRequest choice = ClientSessionState.getPendingChoice();
        if (choice == null || choice.prompt() == null || P2SBackport.isBlank(choice.prompt())) {
            return P2SBackport.listOf();
        }
        List<P2STextLine> lines = P2STextLine.split(this.font, P2SI18n.lit(choice.prompt().trim()), Math.max(40, contentWidth));
        int maxLines = 4;
        if (lines.size() <= maxLines) {
            return lines;
        }
        return new ArrayList<>(lines.subList(0, maxLines));
    }

    private void drawChoicePopup(P2SGfx gfx) {
        if (!choicePopupVisible || !ClientSessionState.hasPendingChoice() || choicePopupWidth <= 0 || choicePopupHeight <= 0) {
            return;
        }
        int panelWidth = getPanelWidth();
        int panelLeft = getPanelX(panelWidth);
        int panelRight = this.width;
        int left = choicePopupX;
        int top = choicePopupY;
        int right = left + choicePopupWidth;
        int bottom = top + choicePopupHeight;
        gfx.fill(panelLeft, Math.max(0, top - 6), panelRight, Math.min(this.height, bottom + 6), color("panel"));
        gfx.fill(left - 1, top - 1, right + 1, bottom + 1, color("line"));
        gfx.fill(left, top, right, bottom, color("inset"));
        gfx.fill(left + 1, top + 1, right - 1, bottom - 1, color("overlay"));
        gfx.fill(left, top, right, top + 22, color("raised"));
        gfx.fill(left, top, right, top + 1, color("accent"));
        gfx.fill(left, bottom - 1, right, bottom, color("line"));
        gfx.fill(left, top, left + 1, bottom, color("line"));
        gfx.fill(right - 1, top, right, bottom, color("line"));

        int titleX = left + 6;
        int titleY = top + 6;
        ThemePaint.text(gfx, this.font, P2SI18n.tr("screen.p2s.chat.overlay.action_required"), titleX, titleY, color("warning"), false);
        int dividerY = titleY + this.font.lineHeight + 4;
        gfx.fill(left + 6, dividerY, right - 6, dividerY + 1, color("line"));

        int promptY = dividerY + 6;
        List<P2STextLine> promptLines = getChoicePopupPromptLines(choicePopupWidth - 16);
        int lineStep = this.font.lineHeight + 1;
        for (int i = 0; i < promptLines.size(); i++) {
            ThemePaint.text(gfx, this.font, promptLines.get(i), left + 6, promptY + i * lineStep, color("on-overlay"), false);
        }
    }

    private boolean isInsideChoicePopup(double mouseX, double mouseY) {
        return choicePopupVisible
                && choicePopupWidth > 0
                && choicePopupHeight > 0
                && mouseX >= choicePopupX
                && mouseX <= choicePopupX + choicePopupWidth
                && mouseY >= choicePopupY
                && mouseY <= choicePopupY + choicePopupHeight;
    }

    private boolean isInsideChoicePopupWidget(double mouseX, double mouseY) {
        if (isInsideWidget(choiceCustomInput, mouseX, mouseY)
                || isInsideWidget(choiceCustomSubmitButton, mouseX, mouseY)
                || isInsideWidget(choicePopupCloseButton, mouseX, mouseY)) {
            return true;
        }
        for (Button button : choiceButtons) {
            if (isInsideWidget(button, mouseX, mouseY)) {
                return true;
            }
        }
        return false;
    }

    private boolean isInsideWidget(Button widget, double mouseX, double mouseY) {
        return widget != null
                && P2SWidgetCompat.isVisible(widget)
                && mouseX >= P2SWidgetCompat.getX(widget)
                && mouseX <= P2SWidgetCompat.getX(widget) + P2SWidgetCompat.getWidth(widget)
                && mouseY >= P2SWidgetCompat.getY(widget)
                && mouseY <= P2SWidgetCompat.getY(widget) + P2SWidgetCompat.getHeight(widget);
    }

    private boolean isInsideWidget(EditBox widget, double mouseX, double mouseY) {
        return widget != null
                && P2SWidgetCompat.isVisible(widget)
                && mouseX >= P2SWidgetCompat.getX(widget)
                && mouseX <= P2SWidgetCompat.getX(widget) + P2SWidgetCompat.getWidth(widget)
                && mouseY >= P2SWidgetCompat.getY(widget)
                && mouseY <= P2SWidgetCompat.getY(widget) + P2SWidgetCompat.getHeight(widget);
    }

    private void toggleChoicePopup() {
        if (!ClientSessionState.hasPendingChoice()) {
            return;
        }
        if (choicePopupVisible) {
            closeChoicePopup();
            return;
        }
        choicePopupVisible = true;
        collapsedPanelFocus = PanelFocus.RIGHT;
        infoOverlayVisible = false;
        P2SWidgetCompat.setFocused(choiceCustomInput, true);
        if (!contextEditorCollapsed) {
            P2SWidgetCompat.setFocused(input, false);
        }
    }

    private void closeChoicePopup() {
        if (choiceCustomInput != null) {
            choiceCustomDraft = choiceCustomInput.getValue();
            P2SWidgetCompat.setFocused(choiceCustomInput, false);
        }
        choicePopupVisible = false;
        if (!contextEditorCollapsed && !discardReasonMode) {
            P2SWidgetCompat.setFocused(input, true);
        }
        applyCollapsedPanelFocusState();
    }

    private static int roleColor(String role) {
        if (role == null) {
            return color("text");
        }
        if (P2SI18n.isUserRole(role)) {
            return color("accent");
        }
        if (P2SI18n.isAssistantRole(role)) {
            return color("text");
        }
        return color("muted");
    }

    private static String rolePrefix(String role) {
        return P2SI18n.rolePrefix(role);
    }

    private static double clamp(double value, double min, double max) {
        if (value < min) {
            return min;
        }
        if (value > max) {
            return max;
        }
        return value;
    }

    private void enterDiscardReasonMode() {
        if (!ClientSessionState.hasPendingPatch()) {
            return;
        }
        discardReasonMode = true;
        collapsedPanelFocus = PanelFocus.RIGHT;
        if (choicePopupVisible) {
            closeChoicePopup();
        }
        if (discardReasonInput != null) {
            discardReasonInput.setValue("");
            P2SWidgetCompat.setFocused(discardReasonInput, true);
        }
        if (!contextEditorCollapsed) {
            P2SWidgetCompat.setFocused(input, false);
        }
    }

    private void exitDiscardReasonMode() {
        discardReasonMode = false;
        if (discardReasonInput != null) {
            discardReasonInput.setValue("");
            P2SWidgetCompat.setFocused(discardReasonInput, false);
        }
        if (!contextEditorCollapsed) {
            P2SWidgetCompat.setFocused(input, true);
        }
        applyCollapsedPanelFocusState();
    }

    private void confirmDiscard() {
        String reason = discardReasonInput != null ? discardReasonInput.getValue() : "";
        queueNextPendingWorkspaceJump();
        exitDiscardReasonMode();
        ClientAgentManager.submitPatchDiscard(reason);
    }

    private void applySelectedPendingPatch() {
        if (hasShiftDown()) {
            ClientAgentManager.submitPatchApplyAll();
            return;
        }
        queueNextPendingWorkspaceJump();
        ClientAgentManager.submitPatchApply();
    }

    /** While the agent runs, the send button stops it when there is nothing to send. */
    private boolean isStopMode() {
        String text = input == null ? null : input.getValue();
        return ClientAgentManager.isAgentRunning() && (text == null || text.trim().isEmpty());
    }

    private void onSendButton() {
        if (isStopMode()) {
            ClientAgentManager.stopCurrentRun();
            return;
        }
        sendMessage();
    }

    private void sendMessage() {
        if (input == null) {
            return;
        }
        String text = input.getValue();
        if (text == null || text.trim().isEmpty()) {
            return;
        }

        String requestText = buildMessageWithQueuedContext(text);
        String visibleText = buildVisibleMessageText(text);
        ClientAgentManager.submitUserMessage(requestText, visibleText);

        if (!queuedContexts.isEmpty()) {
            queuedContexts.clear();
            setContextStatus(P2SI18n.tr("screen.p2s.chat.context.status.sent_with_message"), "success");
        }

        input.setValue("");
        P2SWidgetCompat.moveCursorToEnd(input, false);
        scrollOffset = 0;
    }

    private void submitChoice(int index) {
        ClientSessionState.ChoiceRequest choice = ClientSessionState.getPendingChoice();
        if (choice == null || choice.options() == null) {
            return;
        }
        if (index < 0 || index >= choice.options().size()) {
            return;
        }
        ClientSessionState.ChoiceOption option = choice.options().get(index);
        if (option == null || option.id() == null || P2SBackport.isBlank(option.id())) {
            return;
        }
        closeChoicePopup();
        choiceCustomDraft = "";
        ClientAgentManager.submitChoiceSelection(option.id());
    }

    private void submitCustomChoice() {
        String custom = choiceCustomInput != null ? choiceCustomInput.getValue() : choiceCustomDraft;
        if (custom == null || custom.trim().isEmpty()) {
            return;
        }
        closeChoicePopup();
        if (choiceCustomInput != null) {
            choiceCustomInput.setValue("");
        }
        choiceCustomDraft = "";
        ClientAgentManager.submitCustomChoice(custom);
    }

    private boolean sendSessionAction(String action, String payload) {
        return ClientServerBridge.sendSessionAction(action, payload);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static final class DockLayoutState {
        private final boolean sessionPanelCollapsed;
        private final boolean explorerPanelCollapsed;
        private final boolean contextEditorCollapsed;
        private final int sessionPanelWidth;
        private final int explorerPanelWidth;
        private final int lastSessionPanelWidth;
        private final int lastExplorerPanelWidth;

        private DockLayoutState(boolean sessionPanelCollapsed, boolean explorerPanelCollapsed, boolean contextEditorCollapsed, int sessionPanelWidth, int explorerPanelWidth, int lastSessionPanelWidth, int lastExplorerPanelWidth) {
            this.sessionPanelCollapsed = sessionPanelCollapsed;
            this.explorerPanelCollapsed = explorerPanelCollapsed;
            this.contextEditorCollapsed = contextEditorCollapsed;
            this.sessionPanelWidth = sessionPanelWidth;
            this.explorerPanelWidth = explorerPanelWidth;
            this.lastSessionPanelWidth = lastSessionPanelWidth;
            this.lastExplorerPanelWidth = lastExplorerPanelWidth;
        }

        public boolean sessionPanelCollapsed() {
            return sessionPanelCollapsed;
        }

        public boolean explorerPanelCollapsed() {
            return explorerPanelCollapsed;
        }

        public boolean contextEditorCollapsed() {
            return contextEditorCollapsed;
        }

        public int sessionPanelWidth() {
            return sessionPanelWidth;
        }

        public int explorerPanelWidth() {
            return explorerPanelWidth;
        }

        public int lastSessionPanelWidth() {
            return lastSessionPanelWidth;
        }

        public int lastExplorerPanelWidth() {
            return lastExplorerPanelWidth;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof DockLayoutState)) return false;
            DockLayoutState other = (DockLayoutState) o;
            return this.sessionPanelCollapsed == other.sessionPanelCollapsed && this.explorerPanelCollapsed == other.explorerPanelCollapsed && this.contextEditorCollapsed == other.contextEditorCollapsed && this.sessionPanelWidth == other.sessionPanelWidth && this.explorerPanelWidth == other.explorerPanelWidth && this.lastSessionPanelWidth == other.lastSessionPanelWidth && this.lastExplorerPanelWidth == other.lastExplorerPanelWidth;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(sessionPanelCollapsed, explorerPanelCollapsed, contextEditorCollapsed, sessionPanelWidth, explorerPanelWidth, lastSessionPanelWidth, lastExplorerPanelWidth);
        }

        @Override
        public String toString() {
            return "DockLayoutState[sessionPanelCollapsed=" + this.sessionPanelCollapsed + ", explorerPanelCollapsed=" + this.explorerPanelCollapsed + ", contextEditorCollapsed=" + this.contextEditorCollapsed + ", sessionPanelWidth=" + this.sessionPanelWidth + ", explorerPanelWidth=" + this.explorerPanelWidth + ", lastSessionPanelWidth=" + this.lastSessionPanelWidth + ", lastExplorerPanelWidth=" + this.lastExplorerPanelWidth + "]";
        }
    }

    private static final class ContextSelectionRange {
        private final int startLine;
        private final int startColumn;
        private final int endLine;
        private final int endColumn;

        private ContextSelectionRange(int startLine, int startColumn, int endLine, int endColumn) {
            this.startLine = startLine;
            this.startColumn = startColumn;
            this.endLine = endLine;
            this.endColumn = endColumn;
        }

        public int startLine() {
            return startLine;
        }

        public int startColumn() {
            return startColumn;
        }

        public int endLine() {
            return endLine;
        }

        public int endColumn() {
            return endColumn;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ContextSelectionRange)) return false;
            ContextSelectionRange other = (ContextSelectionRange) o;
            return this.startLine == other.startLine && this.startColumn == other.startColumn && this.endLine == other.endLine && this.endColumn == other.endColumn;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(startLine, startColumn, endLine, endColumn);
        }

        @Override
        public String toString() {
            return "ContextSelectionRange[startLine=" + this.startLine + ", startColumn=" + this.startColumn + ", endLine=" + this.endLine + ", endColumn=" + this.endColumn + "]";
        }
    }

    private enum PanelFocus {
        NONE,
        LEFT,
        RIGHT
    }

    private enum DiffOpType {
        SAME,
        ADD,
        REMOVE
    }

    private enum DiffLineType {
        SAME,
        ADDED,
        REMOVED,
        SKIP
    }

    private static final class DiffOp {
        private final DiffOpType type;
        private final String text;

        private DiffOp(DiffOpType type, String text) {
            this.type = type;
            this.text = text;
        }

        public DiffOpType type() {
            return type;
        }

        public String text() {
            return text;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof DiffOp)) return false;
            DiffOp other = (DiffOp) o;
            return java.util.Objects.equals(this.type, other.type) && java.util.Objects.equals(this.text, other.text);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(type, text);
        }

        @Override
        public String toString() {
            return "DiffOp[type=" + this.type + ", text=" + this.text + "]";
        }
    }

    private static final class DiffViewLine {
        private final DiffLineType type;
        private final int oldLineNo;
        private final int newLineNo;
        private final String text;

        private DiffViewLine(DiffLineType type, int oldLineNo, int newLineNo, String text) {
            this.type = type;
            this.oldLineNo = oldLineNo;
            this.newLineNo = newLineNo;
            this.text = text;
        }

        public DiffLineType type() {
            return type;
        }

        public int oldLineNo() {
            return oldLineNo;
        }

        public int newLineNo() {
            return newLineNo;
        }

        public String text() {
            return text;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof DiffViewLine)) return false;
            DiffViewLine other = (DiffViewLine) o;
            return java.util.Objects.equals(this.type, other.type) && this.oldLineNo == other.oldLineNo && this.newLineNo == other.newLineNo && java.util.Objects.equals(this.text, other.text);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(type, oldLineNo, newLineNo, text);
        }

        @Override
        public String toString() {
            return "DiffViewLine[type=" + this.type + ", oldLineNo=" + this.oldLineNo + ", newLineNo=" + this.newLineNo + ", text=" + this.text + "]";
        }
    }

    private static final class DiffBuildResult {
        private final List<DiffViewLine> lines;
        private final List<Integer> changeRows;
        private final int committedLineCount;
        private final int stagedLineCount;
        private final boolean truncated;

        private DiffBuildResult(List<DiffViewLine> lines, List<Integer> changeRows, int committedLineCount, int stagedLineCount, boolean truncated) {
            this.lines = lines;
            this.changeRows = changeRows;
            this.committedLineCount = committedLineCount;
            this.stagedLineCount = stagedLineCount;
            this.truncated = truncated;
        }

        public List<DiffViewLine> lines() {
            return lines;
        }

        public List<Integer> changeRows() {
            return changeRows;
        }

        public int committedLineCount() {
            return committedLineCount;
        }

        public int stagedLineCount() {
            return stagedLineCount;
        }

        public boolean truncated() {
            return truncated;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof DiffBuildResult)) return false;
            DiffBuildResult other = (DiffBuildResult) o;
            return java.util.Objects.equals(this.lines, other.lines) && java.util.Objects.equals(this.changeRows, other.changeRows) && this.committedLineCount == other.committedLineCount && this.stagedLineCount == other.stagedLineCount && this.truncated == other.truncated;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(lines, changeRows, committedLineCount, stagedLineCount, truncated);
        }

        @Override
        public String toString() {
            return "DiffBuildResult[lines=" + this.lines + ", changeRows=" + this.changeRows + ", committedLineCount=" + this.committedLineCount + ", stagedLineCount=" + this.stagedLineCount + ", truncated=" + this.truncated + "]";
        }
    }

    private static final class ContextSnippet {
        private final String label;
        private final String content;

        private ContextSnippet(String label, String content) {
            this.label = label;
            this.content = content;
        }

        public String label() {
            return label;
        }

        public String content() {
            return content;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ContextSnippet)) return false;
            ContextSnippet other = (ContextSnippet) o;
            return java.util.Objects.equals(this.label, other.label) && java.util.Objects.equals(this.content, other.content);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(label, content);
        }

        @Override
        public String toString() {
            return "ContextSnippet[label=" + this.label + ", content=" + this.content + "]";
        }
    }

    private enum ContextTab {
        SCRIPT,
        DIFF
    }
}
