package com.p2s.screen.chat;

import com.p2s.P2SI18n;
import com.p2s.compat.P2SWidgetCompat;
import com.p2s.screen.widget.P2SFlatButton;
import com.p2s.screen.widget.P2SThemedEditBox;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

public final class P2SChatSessionWidgets {
    private static final int CHOICE_TOGGLE_WIDTH = 52;
    private static final int CHOICE_POPUP_PADDING = 6;
    private static final int CHOICE_POPUP_GAP = 4;
    private static final int CHOICE_POPUP_PROMPT_LINES = 4;
    private static final int CHOICE_POPUP_CLOSE_SIZE = 18;
    private static final int CHOICE_POPUP_SUBMIT_WIDTH = 44;

    private P2SChatSessionWidgets() {
    }

    public interface Host {
        Font font();

        Button addButton(Button button);

        EditBox addEditBox(EditBox editBox);
    }

    public static final class Config {
        private final int panelX;
        private final int panelWidth;
        private final int padding;
        private final int inputHeight;
        private final int buttonWidth;
        private final int topButtonHeight;
        private final int smallButtonWidth;
        private final int choiceButtonCount;
        private final int inputY;
        private final boolean contextEditorFocused;
        private final boolean choicePopupVisible;
        private final String inputDraft;
        private final String discardReasonDraft;
        private final String checkpointNameDraft;
        private final String choiceCustomDraft;
        private final String rollbackModeLabel;
        private final Runnable onSendMessage;
        private final Runnable onOpenProjects;
        private final Runnable onOpenSessions;
        private final Runnable onNewSession;
        private final Runnable onCompactHistory;
        private final Runnable onToggleInfo;
        private final Runnable onOpenConfig;
        private final Runnable onExport;
        private final Runnable onOpenCheckpoints;
        private final Runnable onApplyPatch;
        private final Runnable onEnterDiscardReasonMode;
        private final Runnable onUndo;
        private final Runnable onRedo;
        private final Runnable onCreateCheckpoint;
        private final Runnable onSelectPreviousCheckpoint;
        private final Runnable onSelectNextCheckpoint;
        private final Runnable onRollbackCheckpoint;
        private final Runnable onRenameCheckpoint;
        private final Runnable onToggleRollbackMode;
        private final Runnable onToggleChoicePopup;
        private final IntConsumer onSubmitChoice;
        private final Runnable onSubmitCustomChoice;
        private final Runnable onCloseChoicePopup;
        private final Runnable onConfirmDiscard;
        private final Runnable onExitDiscardMode;

        public Config(int panelX, int panelWidth, int padding, int inputHeight, int buttonWidth, int topButtonHeight, int smallButtonWidth, int choiceButtonCount, int inputY, boolean contextEditorFocused, boolean choicePopupVisible, String inputDraft, String discardReasonDraft, String checkpointNameDraft, String choiceCustomDraft, String rollbackModeLabel, Runnable onSendMessage, Runnable onOpenProjects, Runnable onOpenSessions, Runnable onNewSession, Runnable onCompactHistory, Runnable onToggleInfo, Runnable onOpenConfig, Runnable onExport, Runnable onOpenCheckpoints, Runnable onApplyPatch, Runnable onEnterDiscardReasonMode, Runnable onUndo, Runnable onRedo, Runnable onCreateCheckpoint, Runnable onSelectPreviousCheckpoint, Runnable onSelectNextCheckpoint, Runnable onRollbackCheckpoint, Runnable onRenameCheckpoint, Runnable onToggleRollbackMode, Runnable onToggleChoicePopup, IntConsumer onSubmitChoice, Runnable onSubmitCustomChoice, Runnable onCloseChoicePopup, Runnable onConfirmDiscard, Runnable onExitDiscardMode) {
            this.panelX = panelX;
            this.panelWidth = panelWidth;
            this.padding = padding;
            this.inputHeight = inputHeight;
            this.buttonWidth = buttonWidth;
            this.topButtonHeight = topButtonHeight;
            this.smallButtonWidth = smallButtonWidth;
            this.choiceButtonCount = choiceButtonCount;
            this.inputY = inputY;
            this.contextEditorFocused = contextEditorFocused;
            this.choicePopupVisible = choicePopupVisible;
            this.inputDraft = inputDraft;
            this.discardReasonDraft = discardReasonDraft;
            this.checkpointNameDraft = checkpointNameDraft;
            this.choiceCustomDraft = choiceCustomDraft;
            this.rollbackModeLabel = rollbackModeLabel;
            this.onSendMessage = onSendMessage;
            this.onOpenProjects = onOpenProjects;
            this.onOpenSessions = onOpenSessions;
            this.onNewSession = onNewSession;
            this.onCompactHistory = onCompactHistory;
            this.onToggleInfo = onToggleInfo;
            this.onOpenConfig = onOpenConfig;
            this.onExport = onExport;
            this.onOpenCheckpoints = onOpenCheckpoints;
            this.onApplyPatch = onApplyPatch;
            this.onEnterDiscardReasonMode = onEnterDiscardReasonMode;
            this.onUndo = onUndo;
            this.onRedo = onRedo;
            this.onCreateCheckpoint = onCreateCheckpoint;
            this.onSelectPreviousCheckpoint = onSelectPreviousCheckpoint;
            this.onSelectNextCheckpoint = onSelectNextCheckpoint;
            this.onRollbackCheckpoint = onRollbackCheckpoint;
            this.onRenameCheckpoint = onRenameCheckpoint;
            this.onToggleRollbackMode = onToggleRollbackMode;
            this.onToggleChoicePopup = onToggleChoicePopup;
            this.onSubmitChoice = onSubmitChoice;
            this.onSubmitCustomChoice = onSubmitCustomChoice;
            this.onCloseChoicePopup = onCloseChoicePopup;
            this.onConfirmDiscard = onConfirmDiscard;
            this.onExitDiscardMode = onExitDiscardMode;
        }

        public int panelX() {
            return panelX;
        }

        public int panelWidth() {
            return panelWidth;
        }

        public int padding() {
            return padding;
        }

        public int inputHeight() {
            return inputHeight;
        }

        public int buttonWidth() {
            return buttonWidth;
        }

        public int topButtonHeight() {
            return topButtonHeight;
        }

        public int smallButtonWidth() {
            return smallButtonWidth;
        }

        public int choiceButtonCount() {
            return choiceButtonCount;
        }

        public int inputY() {
            return inputY;
        }

        public boolean contextEditorFocused() {
            return contextEditorFocused;
        }

        public boolean choicePopupVisible() {
            return choicePopupVisible;
        }

        public String inputDraft() {
            return inputDraft;
        }

        public String discardReasonDraft() {
            return discardReasonDraft;
        }

        public String checkpointNameDraft() {
            return checkpointNameDraft;
        }

        public String choiceCustomDraft() {
            return choiceCustomDraft;
        }

        public String rollbackModeLabel() {
            return rollbackModeLabel;
        }

        public Runnable onSendMessage() {
            return onSendMessage;
        }

        public Runnable onOpenProjects() {
            return onOpenProjects;
        }

        public Runnable onOpenSessions() {
            return onOpenSessions;
        }

        public Runnable onNewSession() {
            return onNewSession;
        }

        public Runnable onCompactHistory() {
            return onCompactHistory;
        }

        public Runnable onToggleInfo() {
            return onToggleInfo;
        }

        public Runnable onOpenConfig() {
            return onOpenConfig;
        }

        public Runnable onExport() {
            return onExport;
        }

        public Runnable onOpenCheckpoints() {
            return onOpenCheckpoints;
        }

        public Runnable onApplyPatch() {
            return onApplyPatch;
        }

        public Runnable onEnterDiscardReasonMode() {
            return onEnterDiscardReasonMode;
        }

        public Runnable onUndo() {
            return onUndo;
        }

        public Runnable onRedo() {
            return onRedo;
        }

        public Runnable onCreateCheckpoint() {
            return onCreateCheckpoint;
        }

        public Runnable onSelectPreviousCheckpoint() {
            return onSelectPreviousCheckpoint;
        }

        public Runnable onSelectNextCheckpoint() {
            return onSelectNextCheckpoint;
        }

        public Runnable onRollbackCheckpoint() {
            return onRollbackCheckpoint;
        }

        public Runnable onRenameCheckpoint() {
            return onRenameCheckpoint;
        }

        public Runnable onToggleRollbackMode() {
            return onToggleRollbackMode;
        }

        public Runnable onToggleChoicePopup() {
            return onToggleChoicePopup;
        }

        public IntConsumer onSubmitChoice() {
            return onSubmitChoice;
        }

        public Runnable onSubmitCustomChoice() {
            return onSubmitCustomChoice;
        }

        public Runnable onCloseChoicePopup() {
            return onCloseChoicePopup;
        }

        public Runnable onConfirmDiscard() {
            return onConfirmDiscard;
        }

        public Runnable onExitDiscardMode() {
            return onExitDiscardMode;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Config)) return false;
            Config other = (Config) o;
            return this.panelX == other.panelX && this.panelWidth == other.panelWidth && this.padding == other.padding && this.inputHeight == other.inputHeight && this.buttonWidth == other.buttonWidth && this.topButtonHeight == other.topButtonHeight && this.smallButtonWidth == other.smallButtonWidth && this.choiceButtonCount == other.choiceButtonCount && this.inputY == other.inputY && this.contextEditorFocused == other.contextEditorFocused && this.choicePopupVisible == other.choicePopupVisible && java.util.Objects.equals(this.inputDraft, other.inputDraft) && java.util.Objects.equals(this.discardReasonDraft, other.discardReasonDraft) && java.util.Objects.equals(this.checkpointNameDraft, other.checkpointNameDraft) && java.util.Objects.equals(this.choiceCustomDraft, other.choiceCustomDraft) && java.util.Objects.equals(this.rollbackModeLabel, other.rollbackModeLabel) && java.util.Objects.equals(this.onSendMessage, other.onSendMessage) && java.util.Objects.equals(this.onOpenProjects, other.onOpenProjects) && java.util.Objects.equals(this.onOpenSessions, other.onOpenSessions) && java.util.Objects.equals(this.onNewSession, other.onNewSession) && java.util.Objects.equals(this.onCompactHistory, other.onCompactHistory) && java.util.Objects.equals(this.onToggleInfo, other.onToggleInfo) && java.util.Objects.equals(this.onOpenConfig, other.onOpenConfig) && java.util.Objects.equals(this.onExport, other.onExport) && java.util.Objects.equals(this.onOpenCheckpoints, other.onOpenCheckpoints) && java.util.Objects.equals(this.onApplyPatch, other.onApplyPatch) && java.util.Objects.equals(this.onEnterDiscardReasonMode, other.onEnterDiscardReasonMode) && java.util.Objects.equals(this.onUndo, other.onUndo) && java.util.Objects.equals(this.onRedo, other.onRedo) && java.util.Objects.equals(this.onCreateCheckpoint, other.onCreateCheckpoint) && java.util.Objects.equals(this.onSelectPreviousCheckpoint, other.onSelectPreviousCheckpoint) && java.util.Objects.equals(this.onSelectNextCheckpoint, other.onSelectNextCheckpoint) && java.util.Objects.equals(this.onRollbackCheckpoint, other.onRollbackCheckpoint) && java.util.Objects.equals(this.onRenameCheckpoint, other.onRenameCheckpoint) && java.util.Objects.equals(this.onToggleRollbackMode, other.onToggleRollbackMode) && java.util.Objects.equals(this.onToggleChoicePopup, other.onToggleChoicePopup) && java.util.Objects.equals(this.onSubmitChoice, other.onSubmitChoice) && java.util.Objects.equals(this.onSubmitCustomChoice, other.onSubmitCustomChoice) && java.util.Objects.equals(this.onCloseChoicePopup, other.onCloseChoicePopup) && java.util.Objects.equals(this.onConfirmDiscard, other.onConfirmDiscard) && java.util.Objects.equals(this.onExitDiscardMode, other.onExitDiscardMode);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(panelX, panelWidth, padding, inputHeight, buttonWidth, topButtonHeight, smallButtonWidth, choiceButtonCount, inputY, contextEditorFocused, choicePopupVisible, inputDraft, discardReasonDraft, checkpointNameDraft, choiceCustomDraft, rollbackModeLabel, onSendMessage, onOpenProjects, onOpenSessions, onNewSession, onCompactHistory, onToggleInfo, onOpenConfig, onExport, onOpenCheckpoints, onApplyPatch, onEnterDiscardReasonMode, onUndo, onRedo, onCreateCheckpoint, onSelectPreviousCheckpoint, onSelectNextCheckpoint, onRollbackCheckpoint, onRenameCheckpoint, onToggleRollbackMode, onToggleChoicePopup, onSubmitChoice, onSubmitCustomChoice, onCloseChoicePopup, onConfirmDiscard, onExitDiscardMode);
        }

        @Override
        public String toString() {
            return "Config[panelX=" + this.panelX + ", panelWidth=" + this.panelWidth + ", padding=" + this.padding + ", inputHeight=" + this.inputHeight + ", buttonWidth=" + this.buttonWidth + ", topButtonHeight=" + this.topButtonHeight + ", smallButtonWidth=" + this.smallButtonWidth + ", choiceButtonCount=" + this.choiceButtonCount + ", inputY=" + this.inputY + ", contextEditorFocused=" + this.contextEditorFocused + ", choicePopupVisible=" + this.choicePopupVisible + ", inputDraft=" + this.inputDraft + ", discardReasonDraft=" + this.discardReasonDraft + ", checkpointNameDraft=" + this.checkpointNameDraft + ", choiceCustomDraft=" + this.choiceCustomDraft + ", rollbackModeLabel=" + this.rollbackModeLabel + ", onSendMessage=" + this.onSendMessage + ", onOpenProjects=" + this.onOpenProjects + ", onOpenSessions=" + this.onOpenSessions + ", onNewSession=" + this.onNewSession + ", onCompactHistory=" + this.onCompactHistory + ", onToggleInfo=" + this.onToggleInfo + ", onOpenConfig=" + this.onOpenConfig + ", onExport=" + this.onExport + ", onOpenCheckpoints=" + this.onOpenCheckpoints + ", onApplyPatch=" + this.onApplyPatch + ", onEnterDiscardReasonMode=" + this.onEnterDiscardReasonMode + ", onUndo=" + this.onUndo + ", onRedo=" + this.onRedo + ", onCreateCheckpoint=" + this.onCreateCheckpoint + ", onSelectPreviousCheckpoint=" + this.onSelectPreviousCheckpoint + ", onSelectNextCheckpoint=" + this.onSelectNextCheckpoint + ", onRollbackCheckpoint=" + this.onRollbackCheckpoint + ", onRenameCheckpoint=" + this.onRenameCheckpoint + ", onToggleRollbackMode=" + this.onToggleRollbackMode + ", onToggleChoicePopup=" + this.onToggleChoicePopup + ", onSubmitChoice=" + this.onSubmitChoice + ", onSubmitCustomChoice=" + this.onSubmitCustomChoice + ", onCloseChoicePopup=" + this.onCloseChoicePopup + ", onConfirmDiscard=" + this.onConfirmDiscard + ", onExitDiscardMode=" + this.onExitDiscardMode + "]";
        }
    }

    public static final class BuildResult {
        private final EditBox input;
        private final Button sendButton;
        private final Button compactButton;
        private final Button configButton;
        private final Button applyButton;
        private final Button discardButton;
        private final Button undoButton;
        private final Button redoButton;
        private final Button checkpointCreateButton;
        private final Button checkpointListButton;
        private final Button checkpointPrevButton;
        private final Button checkpointNextButton;
        private final Button checkpointRollbackButton;
        private final Button checkpointModeButton;
        private final EditBox checkpointNameInput;
        private final Button checkpointRenameButton;
        private final Button infoButton;
        private final Button choiceToggleButton;
        private final EditBox choiceCustomInput;
        private final Button choiceCustomSubmitButton;
        private final Button choicePopupCloseButton;
        private final int choicePopupX;
        private final int choicePopupY;
        private final int choicePopupWidth;
        private final int choicePopupHeight;
        private final EditBox discardReasonInput;
        private final Button discardOkButton;
        private final Button discardCancelButton;
        private final List<Button> choiceButtons;

        public BuildResult(EditBox input, Button sendButton, Button compactButton, Button configButton, Button applyButton, Button discardButton, Button undoButton, Button redoButton, Button checkpointCreateButton, Button checkpointListButton, Button checkpointPrevButton, Button checkpointNextButton, Button checkpointRollbackButton, Button checkpointModeButton, EditBox checkpointNameInput, Button checkpointRenameButton, Button infoButton, Button choiceToggleButton, EditBox choiceCustomInput, Button choiceCustomSubmitButton, Button choicePopupCloseButton, int choicePopupX, int choicePopupY, int choicePopupWidth, int choicePopupHeight, EditBox discardReasonInput, Button discardOkButton, Button discardCancelButton, List<Button> choiceButtons) {
            this.input = input;
            this.sendButton = sendButton;
            this.compactButton = compactButton;
            this.configButton = configButton;
            this.applyButton = applyButton;
            this.discardButton = discardButton;
            this.undoButton = undoButton;
            this.redoButton = redoButton;
            this.checkpointCreateButton = checkpointCreateButton;
            this.checkpointListButton = checkpointListButton;
            this.checkpointPrevButton = checkpointPrevButton;
            this.checkpointNextButton = checkpointNextButton;
            this.checkpointRollbackButton = checkpointRollbackButton;
            this.checkpointModeButton = checkpointModeButton;
            this.checkpointNameInput = checkpointNameInput;
            this.checkpointRenameButton = checkpointRenameButton;
            this.infoButton = infoButton;
            this.choiceToggleButton = choiceToggleButton;
            this.choiceCustomInput = choiceCustomInput;
            this.choiceCustomSubmitButton = choiceCustomSubmitButton;
            this.choicePopupCloseButton = choicePopupCloseButton;
            this.choicePopupX = choicePopupX;
            this.choicePopupY = choicePopupY;
            this.choicePopupWidth = choicePopupWidth;
            this.choicePopupHeight = choicePopupHeight;
            this.discardReasonInput = discardReasonInput;
            this.discardOkButton = discardOkButton;
            this.discardCancelButton = discardCancelButton;
            this.choiceButtons = choiceButtons;
        }

        public EditBox input() {
            return input;
        }

        public Button sendButton() {
            return sendButton;
        }

        public Button compactButton() {
            return compactButton;
        }

        public Button configButton() {
            return configButton;
        }

        public Button applyButton() {
            return applyButton;
        }

        public Button discardButton() {
            return discardButton;
        }

        public Button undoButton() {
            return undoButton;
        }

        public Button redoButton() {
            return redoButton;
        }

        public Button checkpointCreateButton() {
            return checkpointCreateButton;
        }

        public Button checkpointListButton() {
            return checkpointListButton;
        }

        public Button checkpointPrevButton() {
            return checkpointPrevButton;
        }

        public Button checkpointNextButton() {
            return checkpointNextButton;
        }

        public Button checkpointRollbackButton() {
            return checkpointRollbackButton;
        }

        public Button checkpointModeButton() {
            return checkpointModeButton;
        }

        public EditBox checkpointNameInput() {
            return checkpointNameInput;
        }

        public Button checkpointRenameButton() {
            return checkpointRenameButton;
        }

        public Button infoButton() {
            return infoButton;
        }

        public Button choiceToggleButton() {
            return choiceToggleButton;
        }

        public EditBox choiceCustomInput() {
            return choiceCustomInput;
        }

        public Button choiceCustomSubmitButton() {
            return choiceCustomSubmitButton;
        }

        public Button choicePopupCloseButton() {
            return choicePopupCloseButton;
        }

        public int choicePopupX() {
            return choicePopupX;
        }

        public int choicePopupY() {
            return choicePopupY;
        }

        public int choicePopupWidth() {
            return choicePopupWidth;
        }

        public int choicePopupHeight() {
            return choicePopupHeight;
        }

        public EditBox discardReasonInput() {
            return discardReasonInput;
        }

        public Button discardOkButton() {
            return discardOkButton;
        }

        public Button discardCancelButton() {
            return discardCancelButton;
        }

        public List<Button> choiceButtons() {
            return choiceButtons;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof BuildResult)) return false;
            BuildResult other = (BuildResult) o;
            return java.util.Objects.equals(this.input, other.input) && java.util.Objects.equals(this.sendButton, other.sendButton) && java.util.Objects.equals(this.compactButton, other.compactButton) && java.util.Objects.equals(this.configButton, other.configButton) && java.util.Objects.equals(this.applyButton, other.applyButton) && java.util.Objects.equals(this.discardButton, other.discardButton) && java.util.Objects.equals(this.undoButton, other.undoButton) && java.util.Objects.equals(this.redoButton, other.redoButton) && java.util.Objects.equals(this.checkpointCreateButton, other.checkpointCreateButton) && java.util.Objects.equals(this.checkpointListButton, other.checkpointListButton) && java.util.Objects.equals(this.checkpointPrevButton, other.checkpointPrevButton) && java.util.Objects.equals(this.checkpointNextButton, other.checkpointNextButton) && java.util.Objects.equals(this.checkpointRollbackButton, other.checkpointRollbackButton) && java.util.Objects.equals(this.checkpointModeButton, other.checkpointModeButton) && java.util.Objects.equals(this.checkpointNameInput, other.checkpointNameInput) && java.util.Objects.equals(this.checkpointRenameButton, other.checkpointRenameButton) && java.util.Objects.equals(this.infoButton, other.infoButton) && java.util.Objects.equals(this.choiceToggleButton, other.choiceToggleButton) && java.util.Objects.equals(this.choiceCustomInput, other.choiceCustomInput) && java.util.Objects.equals(this.choiceCustomSubmitButton, other.choiceCustomSubmitButton) && java.util.Objects.equals(this.choicePopupCloseButton, other.choicePopupCloseButton) && this.choicePopupX == other.choicePopupX && this.choicePopupY == other.choicePopupY && this.choicePopupWidth == other.choicePopupWidth && this.choicePopupHeight == other.choicePopupHeight && java.util.Objects.equals(this.discardReasonInput, other.discardReasonInput) && java.util.Objects.equals(this.discardOkButton, other.discardOkButton) && java.util.Objects.equals(this.discardCancelButton, other.discardCancelButton) && java.util.Objects.equals(this.choiceButtons, other.choiceButtons);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(input, sendButton, compactButton, configButton, applyButton, discardButton, undoButton, redoButton, checkpointCreateButton, checkpointListButton, checkpointPrevButton, checkpointNextButton, checkpointRollbackButton, checkpointModeButton, checkpointNameInput, checkpointRenameButton, infoButton, choiceToggleButton, choiceCustomInput, choiceCustomSubmitButton, choicePopupCloseButton, choicePopupX, choicePopupY, choicePopupWidth, choicePopupHeight, discardReasonInput, discardOkButton, discardCancelButton, choiceButtons);
        }

        @Override
        public String toString() {
            return "BuildResult[input=" + this.input + ", sendButton=" + this.sendButton + ", compactButton=" + this.compactButton + ", configButton=" + this.configButton + ", applyButton=" + this.applyButton + ", discardButton=" + this.discardButton + ", undoButton=" + this.undoButton + ", redoButton=" + this.redoButton + ", checkpointCreateButton=" + this.checkpointCreateButton + ", checkpointListButton=" + this.checkpointListButton + ", checkpointPrevButton=" + this.checkpointPrevButton + ", checkpointNextButton=" + this.checkpointNextButton + ", checkpointRollbackButton=" + this.checkpointRollbackButton + ", checkpointModeButton=" + this.checkpointModeButton + ", checkpointNameInput=" + this.checkpointNameInput + ", checkpointRenameButton=" + this.checkpointRenameButton + ", infoButton=" + this.infoButton + ", choiceToggleButton=" + this.choiceToggleButton + ", choiceCustomInput=" + this.choiceCustomInput + ", choiceCustomSubmitButton=" + this.choiceCustomSubmitButton + ", choicePopupCloseButton=" + this.choicePopupCloseButton + ", choicePopupX=" + this.choicePopupX + ", choicePopupY=" + this.choicePopupY + ", choicePopupWidth=" + this.choicePopupWidth + ", choicePopupHeight=" + this.choicePopupHeight + ", discardReasonInput=" + this.discardReasonInput + ", discardOkButton=" + this.discardOkButton + ", discardCancelButton=" + this.discardCancelButton + ", choiceButtons=" + this.choiceButtons + "]";
        }
    }

    public static BuildResult build(Host host, Config config) {
        int inputLeft = config.panelX() + config.padding();
        int sendX = config.panelX() + config.panelWidth() - config.padding() - config.buttonWidth();
        int choiceToggleX = sendX - CHOICE_TOGGLE_WIDTH - 4;
        int inputWidth = Math.max(60, choiceToggleX - 4 - inputLeft);

        EditBox input = host.addEditBox(new P2SThemedEditBox(host.font(),
                inputLeft,
                config.inputY(),
                inputWidth,
                config.inputHeight(),
                P2SI18n.empty()));
        input.setMaxLength(512);
        input.setValue(config.inputDraft() == null ? "" : config.inputDraft());
        com.p2s.compat.P2SWidgetCompat.setFocused(input, !config.contextEditorFocused());

        Button choiceToggleButton = host.addButton(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.chat.choice.ask"), btn -> config.onToggleChoicePopup().run())
                .bounds(choiceToggleX, config.inputY(), CHOICE_TOGGLE_WIDTH, config.inputHeight())
                .build());
        choiceToggleButton.visible = false;
        choiceToggleButton.active = false;

        Button sendButton = host.addButton(P2SFlatButton.themed(P2SI18n.lit(">"), btn -> config.onSendMessage().run())
                .bounds(sendX, config.inputY(), config.buttonWidth(), config.inputHeight())
                .build());

        int topRowY = config.padding();
        int navX = config.panelX() + config.padding();

        host.addButton(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.chat.projects"), btn -> config.onOpenProjects().run())
                .bounds(navX, topRowY, 60, config.inputHeight())
                .build());
        navX += 64;

        host.addButton(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.chat.sessions"), btn -> config.onOpenSessions().run())
                .bounds(navX, topRowY, 60, config.inputHeight())
                .build());
        navX += 64;

        host.addButton(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.common.new"), btn -> config.onNewSession().run())
                .bounds(navX, topRowY, 40, config.inputHeight())
                .build());
        navX += 44;

        Button infoButton = host.addButton(P2SFlatButton.themed(P2SI18n.lit("[i]"), btn -> config.onToggleInfo().run())
                .bounds(navX, topRowY, 32, config.inputHeight())
                .build());

        int configWidth = 56;
        int compactWidth = 64;
        Button configButton = host.addButton(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.chat.config"), btn -> config.onOpenConfig().run())
                .bounds(config.panelX() + config.panelWidth() - config.padding() - configWidth, topRowY, configWidth, config.inputHeight())
                .build());

        Button compactButton = host.addButton(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.chat.compact"), btn -> config.onCompactHistory().run())
                .bounds(config.panelX() + config.panelWidth() - config.padding() - configWidth - compactWidth - 4, topRowY, compactWidth, config.inputHeight())
                .build());

        int rowY = config.padding() + config.topButtonHeight() + 4;
        int actionWidth = config.smallButtonWidth() * 2 + 2;
        int rowStart = config.panelX() + config.panelWidth() - config.padding() - actionWidth;

        host.addButton(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.chat.export"), btn -> config.onExport().run())
                .bounds(config.panelX() + config.padding(), rowY, 78, config.topButtonHeight())
                .build());

        Button undoButton = host.addButton(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.chat.undo"), btn -> config.onUndo().run())
                .bounds(rowStart, rowY, config.smallButtonWidth(), config.topButtonHeight())
                .build());

        Button redoButton = host.addButton(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.chat.redo"), btn -> config.onRedo().run())
                .bounds(rowStart + config.smallButtonWidth() + 2, rowY, config.smallButtonWidth(), config.topButtonHeight())
                .build());

        int checkpointY = rowY + config.topButtonHeight() + 2;
        int checkpointX = config.panelX() + config.padding();
        Button checkpointCreateButton = host.addButton(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.chat.checkpoint.create_short"), btn -> config.onCreateCheckpoint().run())
                .bounds(checkpointX, checkpointY, 40, config.topButtonHeight())
                .build());

        Button checkpointListButton = host.addButton(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.chat.checkpoint.list_short"), btn -> config.onOpenCheckpoints().run())
                .bounds(checkpointX + 42, checkpointY, 40, config.topButtonHeight())
                .build());

        int promptLineStep = host.font().lineHeight + 1;
        int promptHeight = CHOICE_POPUP_PROMPT_LINES * promptLineStep;
        int choicePopupWidth = config.panelWidth() - config.padding() * 2;
        int optionAreaHeight = config.choiceButtonCount() * config.topButtonHeight() + Math.max(0, config.choiceButtonCount() - 1) * CHOICE_POPUP_GAP;
        int choicePopupHeight = CHOICE_POPUP_PADDING
                + CHOICE_POPUP_CLOSE_SIZE
                + 2
                + promptHeight
                + 8
                + optionAreaHeight
                + 8
                + config.inputHeight()
                + CHOICE_POPUP_PADDING;
        int choicePopupX = config.panelX() + config.padding();
        int choicePopupY = Math.max(checkpointY + config.topButtonHeight() + 6, config.inputY() - choicePopupHeight - 6);
        int popupInnerX = choicePopupX + CHOICE_POPUP_PADDING;
        int popupInnerWidth = choicePopupWidth - CHOICE_POPUP_PADDING * 2;
        int closeButtonX = choicePopupX + choicePopupWidth - CHOICE_POPUP_PADDING - CHOICE_POPUP_CLOSE_SIZE;
        int closeButtonY = choicePopupY + CHOICE_POPUP_PADDING;

        Button choicePopupCloseButton = host.addButton(P2SFlatButton.themed(P2SI18n.lit("X"), btn -> config.onCloseChoicePopup().run())
                .bounds(closeButtonX, closeButtonY, CHOICE_POPUP_CLOSE_SIZE, CHOICE_POPUP_CLOSE_SIZE)
                .build());
        choicePopupCloseButton.visible = config.choicePopupVisible();
        choicePopupCloseButton.active = config.choicePopupVisible();

        List<Button> choiceButtons = new ArrayList<>();
        int optionY = closeButtonY + CHOICE_POPUP_CLOSE_SIZE + 2 + promptHeight + 8;
        for (int i = 0; i < config.choiceButtonCount(); i++) {
            final int index = i;
            Button choiceButton = host.addButton(P2SFlatButton.themed(P2SI18n.empty(), btn -> config.onSubmitChoice().accept(index))
                    .bounds(popupInnerX, optionY + i * (config.topButtonHeight() + CHOICE_POPUP_GAP), popupInnerWidth, config.topButtonHeight())
                    .build());
            choiceButton.visible = false;
            choiceButton.active = false;
            choiceButtons.add(choiceButton);
        }

        int customY = optionY + optionAreaHeight + 8;
        int customInputWidth = popupInnerWidth - CHOICE_POPUP_SUBMIT_WIDTH - CHOICE_POPUP_GAP;
        EditBox choiceCustomInput = host.addEditBox(new P2SThemedEditBox(host.font(), popupInnerX, customY, customInputWidth,
                config.inputHeight(), P2SI18n.empty()));
        choiceCustomInput.setMaxLength(256);
        P2SWidgetCompat.setHint(choiceCustomInput, P2SI18n.tr("screen.p2s.chat.choice.custom_hint"));
        choiceCustomInput.setValue(config.choiceCustomDraft() == null ? "" : config.choiceCustomDraft());
        P2SWidgetCompat.setVisible(choiceCustomInput, config.choicePopupVisible());

        Button choiceCustomSubmitButton = host.addButton(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.chat.choice.use"), btn -> config.onSubmitCustomChoice().run())
                .bounds(popupInnerX + customInputWidth + CHOICE_POPUP_GAP, customY, CHOICE_POPUP_SUBMIT_WIDTH, config.inputHeight())
                .build());
        choiceCustomSubmitButton.visible = config.choicePopupVisible();
        choiceCustomSubmitButton.active = config.choicePopupVisible();

        int discardRowY = checkpointY + config.topButtonHeight() + 2;
        int discardInputWidth = actionWidth - config.buttonWidth() * 2 - 8;
        EditBox discardReasonInput = host.addEditBox(new P2SThemedEditBox(host.font(), rowStart, discardRowY, discardInputWidth,
                config.inputHeight(), P2SI18n.empty()));
        discardReasonInput.setMaxLength(256);
        P2SWidgetCompat.setHint(discardReasonInput, P2SI18n.tr("screen.p2s.chat.discard_reason_hint"));
        discardReasonInput.setValue(config.discardReasonDraft() == null ? "" : config.discardReasonDraft());
        P2SWidgetCompat.setVisible(discardReasonInput, false);

        Button discardOkButton = host.addButton(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.common.ok"), btn -> config.onConfirmDiscard().run())
                .bounds(rowStart + discardInputWidth + 4, discardRowY, config.buttonWidth(), config.inputHeight())
                .build());
        discardOkButton.visible = false;

        Button discardCancelButton = host.addButton(P2SFlatButton.themed(P2SI18n.lit("X"), btn -> config.onExitDiscardMode().run())
                .bounds(rowStart + discardInputWidth + config.buttonWidth() + 8, discardRowY, config.buttonWidth(), config.inputHeight())
                .build());
        discardCancelButton.visible = false;

        return new BuildResult(
                input,
                sendButton,
                compactButton,
                configButton,
                null,
                null,
                undoButton,
                redoButton,
                checkpointCreateButton,
                checkpointListButton,
                null,
                null,
                null,
                null,
                null,
                null,
                infoButton,
                choiceToggleButton,
                choiceCustomInput,
                choiceCustomSubmitButton,
                choicePopupCloseButton,
                choicePopupX,
                choicePopupY,
                choicePopupWidth,
                choicePopupHeight,
                discardReasonInput,
                discardOkButton,
                discardCancelButton,
                choiceButtons
        );
    }
}
