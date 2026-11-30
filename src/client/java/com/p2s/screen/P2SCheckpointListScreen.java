package com.p2s.screen;

import com.p2s.screen.widget.P2SFlatButton;
import com.p2s.screen.widget.P2SThemedEditBox;
import com.p2s.screen.widget.ThemePaint;

import static com.p2s.screen.widget.ThemePaint.color;

import com.p2s.ClientServerBridge;
import com.google.gson.JsonObject;
import com.p2s.ClientSessionState;
import com.p2s.P2SI18n;
import com.p2s.compat.P2SGfx;
import com.p2s.compat.P2SScreenBase;
import com.p2s.compat.P2SWidgetCompat;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import com.p2s.compat.P2SInputCompat;

import java.util.ArrayList;
import java.util.List;

public class P2SCheckpointListScreen extends P2SScreenBase {
    private static final int ROW_HEIGHT = 22;
    private static final int ROW_GAP = 2;
    private static final int BUTTON_HEIGHT = 20;
    private static final int MIN_VISIBLE_ROWS = 6;
    private static final int MAX_VISIBLE_ROWS = 18;

    private final Screen parent;
    private final List<Button> rowButtons = new ArrayList<>();
    private int scroll = 0;
    private int visibleRows = MIN_VISIBLE_ROWS;
    private int listLeft = 0;
    private int listTop = 0;
    private int listRight = 0;
    private int listBottom = 0;

    private EditBox checkpointNameInput;
    private Button scrollUpButton;
    private Button scrollDownButton;
    private Button createButton;
    private Button renameButton;
    private Button rollbackButton;
    private Button modeButton;
    private Component statusText = P2SI18n.empty();
    private String statusColor = "muted";
    private String lastSignature = "";

    public P2SCheckpointListScreen(Screen parent) {
        super(P2SI18n.tr("screen.p2s.checkpoints.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        super.init();
        String nameDraft = checkpointNameInput == null ? currentCheckpointLabel() : checkpointNameInput.getValue();

        p2sClearWidgets();
        rowButtons.clear();

        int panelWidth = Math.min(760, this.width - 40);
        int left = (this.width - panelWidth) / 2;
        int top = 40;
        int rowStep = ROW_HEIGHT + ROW_GAP;
        listTop = 92;

        int reservedBottom = 58;
        int availableListHeight = Math.max(ROW_HEIGHT, this.height - listTop - reservedBottom - BUTTON_HEIGHT - 12);
        visibleRows = Math.max(MIN_VISIBLE_ROWS, Math.min(MAX_VISIBLE_ROWS, availableListHeight / rowStep));
        int listHeight = visibleRows * rowStep - ROW_GAP;
        int bottomY = listTop + listHeight + 8;

        listLeft = left;
        listRight = left + panelWidth;
        listBottom = listTop + listHeight;

        checkpointNameInput = new P2SThemedEditBox(this.font, left, top, panelWidth, 20, P2SI18n.tr("screen.p2s.chat.checkpoint.name_hint"));
        checkpointNameInput.setMaxLength(120);
        checkpointNameInput.setValue(nameDraft == null ? "" : nameDraft);
        P2SWidgetCompat.setHint(checkpointNameInput, P2SI18n.tr("screen.p2s.chat.checkpoint.name_hint"));
        p2sAddRenderableWidget(checkpointNameInput);

        for (int i = 0; i < visibleRows; i++) {
            int rowY = listTop + i * rowStep;
            final int row = i;
            Button rowBtn = P2SFlatButton.themed(P2SI18n.empty(), btn -> selectCheckpoint(row))
                    .bounds(left, rowY, panelWidth, ROW_HEIGHT)
                    .build();
            rowButtons.add(rowBtn);
            p2sAddRenderableWidget(rowBtn);
        }

        scrollUpButton = p2sAddRenderableWidget(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.common.up"), btn -> scrollBy(-1))
                .bounds(left, bottomY, 50, BUTTON_HEIGHT).build());

        scrollDownButton = p2sAddRenderableWidget(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.common.down"), btn -> scrollBy(1))
                .bounds(left + 56, bottomY, 60, BUTTON_HEIGHT).build());

        createButton = p2sAddRenderableWidget(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.chat.checkpoint.create_short"), btn -> createCheckpoint())
                .bounds(left + 124, bottomY, 60, BUTTON_HEIGHT).build());

        renameButton = p2sAddRenderableWidget(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.chat.checkpoint.rename_short"), btn -> renameCheckpoint())
                .bounds(left + 190, bottomY, 70, BUTTON_HEIGHT).build());

        rollbackButton = p2sAddRenderableWidget(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.chat.checkpoint.rollback_short"), btn -> rollbackCheckpoint())
                .bounds(left + 266, bottomY, 70, BUTTON_HEIGHT).build());

        modeButton = p2sAddRenderableWidget(P2SFlatButton.themed(modeLabel(), btn -> {
            ClientSessionState.toggleRollbackMode();
            P2SWidgetCompat.setMessage(btn, modeLabel());
            refreshRows();
            refreshControls();
        }).bounds(left + 342, bottomY, 120, BUTTON_HEIGHT).build());

        p2sAddRenderableWidget(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.common.back"), btn -> onClose())
                .bounds(left + panelWidth - 60, bottomY, 60, BUTTON_HEIGHT).build());

        refreshRows();
        refreshControls();
        lastSignature = buildSignature();
    }

    private void refreshFromStateIfNeeded() {
        String signature = buildSignature();
        if (signature.equals(lastSignature)) {
            refreshControls();
            return;
        }
        lastSignature = signature;
        scroll = Math.min(scroll, maxScroll());
        if (checkpointNameInput != null && !checkpointNameInput.isFocused()) {
            checkpointNameInput.setValue(currentCheckpointLabel());
        }
        refreshRows();
        refreshControls();
    }

    private void refreshRows() {
        List<ClientSessionState.CheckpointInfo> checkpoints = ClientSessionState.getCheckpoints();
        ClientSessionState.CheckpointInfo selected = ClientSessionState.getSelectedCheckpoint();
        String selectedId = selected == null ? "" : selected.id();
        for (int i = 0; i < visibleRows; i++) {
            int idx = scroll + i;
            Button rowBtn = rowButtons.get(i);
            if (idx >= 0 && idx < checkpoints.size()) {
                ClientSessionState.CheckpointInfo checkpoint = checkpoints.get(idx);
                String label = checkpoint.label() == null || com.p2s.P2SBackport.isBlank(checkpoint.label()) ? checkpoint.id() : checkpoint.label();
                String revision = checkpoint.revision() == null || com.p2s.P2SBackport.isBlank(checkpoint.revision()) ? "-" : shortRevision(checkpoint.revision());
                boolean isSelected = checkpoint.id() != null && checkpoint.id().equals(selectedId);
                P2SFlatButton.setSelected(rowBtn, isSelected);
                String prefix = isSelected ? "› " : "  ";
                P2SWidgetCompat.setMessage(rowBtn, P2SI18n.lit(prefix + label + "  [" + revision + "]"));
                rowBtn.visible = true;
                rowBtn.active = !isSelected;
            } else {
                P2SWidgetCompat.setMessage(rowBtn, P2SI18n.empty());
                rowBtn.visible = false;
                rowBtn.active = false;
            }
        }
    }

    private void refreshControls() {
        boolean hasSelected = ClientSessionState.getSelectedCheckpoint() != null;
        String label = checkpointNameInput == null ? "" : checkpointNameInput.getValue().trim();
        if (scrollUpButton != null) {
            scrollUpButton.active = scroll > 0;
        }
        if (scrollDownButton != null) {
            scrollDownButton.active = scroll < maxScroll();
        }
        if (createButton != null) {
            createButton.active = true;
        }
        if (renameButton != null) {
            renameButton.active = hasSelected && !label.isEmpty();
        }
        if (rollbackButton != null) {
            rollbackButton.active = hasSelected;
        }
        if (modeButton != null) {
            modeButton.active = hasSelected;
            P2SWidgetCompat.setMessage(modeButton, modeLabel());
        }
    }

    private int maxScroll() {
        return Math.max(0, ClientSessionState.getCheckpoints().size() - visibleRows);
    }

    private void scrollBy(int amount) {
        scroll = Math.max(0, Math.min(maxScroll(), scroll + amount));
        refreshRows();
        refreshControls();
    }

    private void ensureVisible(int index) {
        if (index < 0) {
            return;
        }
        if (index < scroll) {
            scroll = index;
        } else if (index >= scroll + visibleRows) {
            scroll = Math.max(0, index - visibleRows + 1);
        }
    }

    private void moveSelection(int delta) {
        List<ClientSessionState.CheckpointInfo> checkpoints = ClientSessionState.getCheckpoints();
        if (checkpoints.isEmpty()) {
            return;
        }
        int selectedIndex = -1;
        ClientSessionState.CheckpointInfo selected = ClientSessionState.getSelectedCheckpoint();
        String selectedId = selected == null ? "" : selected.id();
        for (int i = 0; i < checkpoints.size(); i++) {
            ClientSessionState.CheckpointInfo checkpoint = checkpoints.get(i);
            if (checkpoint != null && checkpoint.id() != null && checkpoint.id().equals(selectedId)) {
                selectedIndex = i;
                break;
            }
        }
        int targetIndex;
        if (selectedIndex < 0) {
            targetIndex = delta > 0 ? 0 : checkpoints.size() - 1;
        } else {
            targetIndex = Math.max(0, Math.min(checkpoints.size() - 1, selectedIndex + delta));
        }
        ClientSessionState.CheckpointInfo checkpoint = checkpoints.get(targetIndex);
        if (checkpoint == null || checkpoint.id() == null || com.p2s.P2SBackport.isBlank(checkpoint.id())) {
            return;
        }
        ClientSessionState.selectCheckpointById(checkpoint.id());
        if (checkpointNameInput != null && !checkpointNameInput.isFocused()) {
            checkpointNameInput.setValue(checkpoint.label() == null ? "" : checkpoint.label());
        }
        ensureVisible(targetIndex);
        refreshRows();
        refreshControls();
    }

    private void selectCheckpoint(int row) {
        int idx = scroll + row;
        List<ClientSessionState.CheckpointInfo> checkpoints = ClientSessionState.getCheckpoints();
        if (idx < 0 || idx >= checkpoints.size()) {
            return;
        }
        ClientSessionState.CheckpointInfo checkpoint = checkpoints.get(idx);
        if (checkpoint == null || checkpoint.id() == null || com.p2s.P2SBackport.isBlank(checkpoint.id())) {
            return;
        }
        ClientSessionState.selectCheckpointById(checkpoint.id());
        if (checkpointNameInput != null) {
            checkpointNameInput.setValue(checkpoint.label() == null ? "" : checkpoint.label());
        }
        refreshRows();
        refreshControls();
    }

    private void createCheckpoint() {
        JsonObject payload = new JsonObject();
        String label = checkpointNameInput == null ? "" : checkpointNameInput.getValue().trim();
        payload.addProperty("label", label.isEmpty() ? "manual-" + ClientSessionState.getTurnCount() : label);
        if (!sendSessionAction("create_checkpoint", payload.toString())) {
            return;
        }
        statusText = P2SI18n.tr("screen.p2s.checkpoints.status.creating");
        statusColor = "muted";
    }

    private void renameCheckpoint() {
        ClientSessionState.CheckpointInfo checkpoint = ClientSessionState.getSelectedCheckpoint();
        if (checkpoint == null || checkpoint.id() == null || com.p2s.P2SBackport.isBlank(checkpoint.id())) {
            return;
        }
        String label = checkpointNameInput == null ? "" : checkpointNameInput.getValue().trim();
        if (label.isEmpty()) {
            return;
        }
        JsonObject payload = new JsonObject();
        payload.addProperty("checkpoint_id", checkpoint.id());
        payload.addProperty("label", label);
        if (!sendSessionAction("rename_checkpoint", payload.toString())) {
            return;
        }
        statusText = P2SI18n.tr("screen.p2s.checkpoints.status.renaming", label);
        statusColor = "muted";
    }

    private void rollbackCheckpoint() {
        ClientSessionState.CheckpointInfo checkpoint = ClientSessionState.getSelectedCheckpoint();
        if (checkpoint == null || checkpoint.id() == null || com.p2s.P2SBackport.isBlank(checkpoint.id())) {
            return;
        }
        JsonObject payload = new JsonObject();
        payload.addProperty("id", checkpoint.id());
        payload.addProperty("mode", ClientSessionState.getRollbackMode());
        if (!sendSessionAction("rollback_checkpoint", payload.toString())) {
            return;
        }
        statusText = P2SI18n.tr("screen.p2s.checkpoints.status.rolling_back", checkpoint.label() == null ? checkpoint.id() : checkpoint.label());
        statusColor = "muted";
    }

    private boolean sendSessionAction(String action, String payload) {
        return ClientServerBridge.sendSessionAction(action, payload);
    }

    private Component modeLabel() {
        return P2SI18n.tr("screen.p2s.checkpoints.mode", P2SI18n.rollbackModeComponent(ClientSessionState.getRollbackMode()).getString());
    }

    private String currentCheckpointLabel() {
        ClientSessionState.CheckpointInfo checkpoint = ClientSessionState.getSelectedCheckpoint();
        return checkpoint == null || checkpoint.label() == null ? "" : checkpoint.label();
    }

    private String buildSignature() {
        StringBuilder sb = new StringBuilder();
        ClientSessionState.CheckpointInfo selected = ClientSessionState.getSelectedCheckpoint();
        sb.append(selected == null ? "" : selected.id()).append('|').append(ClientSessionState.getRollbackMode());
        for (ClientSessionState.CheckpointInfo checkpoint : ClientSessionState.getCheckpoints()) {
            if (checkpoint == null) {
                continue;
            }
            sb.append('|').append(checkpoint.id()).append(':').append(checkpoint.label()).append(':').append(checkpoint.revision());
        }
        return sb.toString();
    }

    private static String shortRevision(String revision) {
        if (revision == null) {
            return "-";
        }
        String value = revision.trim();
        return value.length() <= 16 ? value : value.substring(0, 16) + "...";
    }

    @Override
    public void p2sRenderBackground(P2SGfx gfx, int mouseX, int mouseY, float delta) {
        gfx.fill(0, 0, this.width, this.height, color("backdrop"));
        int panelWidth = Math.min(760, this.width - 40);
        int left = (this.width - panelWidth) / 2;
        int panelLeft = left - 8;
        int panelTop = 18;
        int panelRight = left + panelWidth + 8;
        int panelBottom = Math.min(this.height - 18, listBottom + 38);
        gfx.fill(panelLeft, panelTop, panelRight, panelBottom, color("panel"));
        gfx.fill(panelLeft, panelTop, panelRight, panelTop + 1, color("line"));
        gfx.fill(panelLeft, panelBottom - 1, panelRight, panelBottom, color("line"));
        gfx.fill(panelLeft, panelTop, panelLeft + 1, panelBottom, color("line"));
        gfx.fill(panelRight - 1, panelTop, panelRight, panelBottom, color("line"));

    }

    @Override
    public void p2sRender(P2SGfx gfx, int mouseX, int mouseY, float delta) {
        refreshFromStateIfNeeded();

        p2sSuperRender(gfx, mouseX, mouseY, delta);
        int left = (this.width - Math.min(760, this.width - 40)) / 2;

        String fileName = ClientSessionState.getSelectedWorkspaceLabel();
        if (fileName == null || com.p2s.P2SBackport.isBlank(fileName)) {
            fileName = P2SI18n.tr("screen.p2s.workspace.unnamed").getString();
        }
        ThemePaint.text(gfx, this.font, P2SI18n.tr("screen.p2s.checkpoints.header", fileName, ClientSessionState.getCheckpoints().size()), left, 24, color("text"), true);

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
        if (keyCode == P2SInputCompat.KEY_UP && (checkpointNameInput == null || !checkpointNameInput.isFocused())) {
            moveSelection(-1);
            return true;
        }
        if (keyCode == P2SInputCompat.KEY_DOWN && (checkpointNameInput == null || !checkpointNameInput.isFocused())) {
            moveSelection(1);
            return true;
        }
        if (keyCode == P2SInputCompat.KEY_PAGE_UP) {
            moveSelection(-Math.max(1, visibleRows - 1));
            return true;
        }
        if (keyCode == P2SInputCompat.KEY_PAGE_DOWN) {
            moveSelection(Math.max(1, visibleRows - 1));
            return true;
        }
        if ((keyCode == P2SInputCompat.KEY_ENTER || keyCode == P2SInputCompat.KEY_KP_ENTER) && checkpointNameInput != null && checkpointNameInput.isFocused()) {
            if (ClientSessionState.getSelectedCheckpoint() != null) {
                renameCheckpoint();
            } else {
                createCheckpoint();
            }
            return true;
        }
        return p2sSuperKeyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean p2sMouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (mouseX >= listLeft && mouseX <= listRight && mouseY >= listTop && mouseY <= listBottom) {
            if (verticalAmount > 0) {
                scrollBy(-1);
            } else if (verticalAmount < 0) {
                scrollBy(1);
            }
            return true;
        }
        return p2sSuperMouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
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
}
