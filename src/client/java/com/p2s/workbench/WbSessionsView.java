package com.p2s.workbench;

import com.google.gson.JsonObject;
import com.p2s.ClientAgentManager;
import com.p2s.ClientServerBridge;
import com.p2s.ClientSessionState;
import com.p2s.P2SBackport;
import com.p2s.P2SI18n;
import com.p2s.compat.P2SGfx;
import com.p2s.compat.P2SInputCompat;
import com.p2s.compat.P2SWidgetCompat;
import com.p2s.screen.widget.P2SThemedEditBox;
import com.p2s.store.SessionPersistence;
import net.minecraft.client.gui.Font;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Studio Stage 5: Sessions & Checkpoint Timeline.
 * Left pane: persisted SessionPersistence list for active project (New / Close / Restore / Delete).
 * Right pane: Checkpoint creator, Rollback mode toggle, and visual timeline with Rename/Rollback.
 */
public final class WbSessionsView {
    private final Font font;
    private final P2SThemedEditBox checkpointInput;
    private final P2SThemedEditBox cpRenameBox;

    private List<SessionPersistence.SessionIndexEntry> sessions = new ArrayList<>();
    private String lastProjectId = "";
    private String renamingCheckpointId = "";
    private String statusMsg = "";
    private String statusField = "muted";

    private int sessScroll;
    private int sessMaxScroll;
    private int cpScroll;
    private int cpMaxScroll;
    private int sessX, sessY, sessW, sessH;
    private int cpX, cpY, cpW, cpH;

    public WbSessionsView(Font font) {
        this.font = font;
        this.checkpointInput = new P2SThemedEditBox(font, 0, 0, 120, 18, P2SI18n.tr("screen.p2s.wb.checkpoints.name_hint"));
        this.checkpointInput.setMaxLength(96);
        P2SWidgetCompat.setHint(this.checkpointInput, P2SI18n.tr("screen.p2s.wb.checkpoints.name_hint"));

        this.cpRenameBox = new P2SThemedEditBox(font, 0, 0, 120, 16, P2SI18n.tr("screen.p2s.wb.checkpoints.name_hint"));
        this.cpRenameBox.setMaxLength(96);
    }

    public List<P2SThemedEditBox> widgets() {
        return P2SBackport.listOf(checkpointInput, cpRenameBox);
    }

    public boolean hasFocusedInput() {
        return (P2SWidgetCompat.isVisible(checkpointInput) && P2SWidgetCompat.isFocused(checkpointInput))
                || (P2SWidgetCompat.isVisible(cpRenameBox) && P2SWidgetCompat.isFocused(cpRenameBox));
    }

    public void onActivated() {
        refreshSessions();
    }

    private void refreshSessions() {
        String pid = ClientSessionState.getProjectId();
        lastProjectId = pid == null ? "" : pid;
        sessions = P2SBackport.isBlank(lastProjectId) ? new ArrayList<>() : SessionPersistence.listSessions(lastProjectId);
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
            Runnable onSwitchToChat
    ) {
        String pid = ClientSessionState.getProjectId();
        if (!pid.equals(lastProjectId)) {
            refreshSessions();
        }
        P2SWidgetCompat.setVisible(checkpointInput, true);
        P2SWidgetCompat.setVisible(cpRenameBox, false);

        int pad = 10;
        int gap = 10;
        int leftW = Math.max(150, (w - pad * 2 - gap) / 2);
        int rightW = Math.max(150, w - pad * 2 - gap - leftW);
        int footH = statusMsg.isEmpty() ? 0 : 18;
        int paneH = h - pad * 2 - footH;

        renderSessionColumn(gfx, regions, x + pad, y + pad, leftW, paneH, mx, my, onSwitchToChat);
        renderCheckpointColumn(gfx, regions, x + pad + leftW + gap, y + pad, rightW, paneH, mx, my);

        if (footH > 0) {
            int fy = y + h - footH;
            WbUi.rect(gfx, x + pad, fy, w - pad * 2, footH - 2, WbUi.c("inset"));
            gfx.drawString(font, WbUi.clip(font, statusMsg, w - pad * 2 - 12), x + pad + 6, fy + 4, WbUi.c(statusField), false);
        }
    }

    private void renderSessionColumn(
            P2SGfx gfx,
            WbUi.Regions regions,
            int x,
            int y,
            int w,
            int h,
            double mx,
            double my,
            Runnable onSwitchToChat
    ) {
        WbUi.card(gfx, x, y, w, h, "panel", "line");
        int hdrH = 26;
        WbUi.rect(gfx, x + 1, y + 1, w - 2, hdrH, WbUi.c("inset"));
        gfx.fill(x + 1, y + hdrH + 1, x + w - 1, y + hdrH + 2, WbUi.c("line"));

        String hdr = P2SI18n.tr("screen.p2s.wb.sessions.list_title", sessions.size()).getString();
        gfx.drawString(font, WbUi.clip(font, hdr, w - 118), x + 8, y + 9, WbUi.c("text"), false);

        boolean hasProj = ClientSessionState.hasProject();
        WbUi.button(gfx, regions, font, mx, my, x + w - 108, y + 4, 52, 18,
                P2SI18n.tr("screen.p2s.sessions.new_session").getString(),
                WbIcons.Icon.PLUS, WbUi.ButtonStyle.PRIMARY, hasProj, false, null, () -> {
                    ClientAgentManager.newSession();
                    refreshSessions();
                    if (onSwitchToChat != null) onSwitchToChat.run();
                });
        WbUi.button(gfx, regions, font, mx, my, x + w - 52, y + 4, 46, 18,
                P2SI18n.tr("screen.p2s.wb.sessions.reset").getString(),
                null, WbUi.ButtonStyle.SECONDARY, ClientSessionState.isActive(), false, null, () -> {
                    ClientAgentManager.closeCurrentSession();
                    refreshSessions();
                });

        sessX = x + 6;
        sessY = y + hdrH + 6;
        sessW = w - 12;
        sessH = Math.max(40, y + h - sessY - 6);

        if (!hasProj) {
            gfx.drawString(font, WbUi.clip(font, P2SI18n.tr("screen.p2s.sessions.status.open_project_first").getString(), sessW - 10),
                    sessX + 4, sessY + 10, WbUi.c("warning"), false);
            return;
        }
        if (sessions.isEmpty()) {
            gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.sessions.empty").getString(), sessX + 4, sessY + 10, WbUi.c("faint"), false);
            return;
        }

        int rowH = 38;
        int gap = 5;
        int totalH = sessions.size() * (rowH + gap);
        sessMaxScroll = Math.max(0, totalH - sessH);
        if (sessScroll > sessMaxScroll) sessScroll = sessMaxScroll;

        gfx.enableScissor(sessX, sessY, sessX + sessW, sessY + sessH);
        regions.pushClip(sessX, sessY, sessW, sessH);
        int ry = sessY - sessScroll;
        String activeSessId = ClientSessionState.getSessionId();
        for (SessionPersistence.SessionIndexEntry entry : sessions) {
            if (ry + rowH >= sessY && ry <= sessY + sessH) {
                boolean current = entry.id().equals(activeSessId);
                boolean hov = WbUi.isHovered(mx, my, sessX, ry, sessW - 6, rowH);
                if (current) {
                    WbUi.accentCard(gfx, sessX, ry, sessW - 6, rowH, "selected", "accent");
                } else {
                    WbUi.card(gfx, sessX, ry, sessW - 6, rowH, hov ? "raised" : "inset", hov ? "focus" : "line");
                }

                int delW = 36;
                int openW = 44;
                int rightBtnX = sessX + sessW - 12;
                WbUi.button(gfx, regions, font, mx, my, rightBtnX - delW, ry + 5, delW, 17,
                        P2SI18n.tr("screen.p2s.workspace.delete_short").getString(),
                        null, WbUi.ButtonStyle.DANGER, true, false, null, () -> {
                            boolean ok = SessionPersistence.deleteSession(entry.id());
                            refreshSessions();
                            statusMsg = P2SI18n.tr(ok ? "screen.p2s.sessions.status.deleted" : "screen.p2s.sessions.status.delete_failed").getString();
                            statusField = ok ? "success" : "danger";
                        });
                WbUi.button(gfx, regions, font, mx, my, rightBtnX - delW - 4 - openW, ry + 5, openW, 17,
                        P2SI18n.tr(current ? "screen.p2s.wb.projects.current" : "screen.p2s.common.open").getString(),
                        null, current ? WbUi.ButtonStyle.ACCENT_OUTLINE : WbUi.ButtonStyle.PRIMARY, true, current, null, () -> {
                            ClientAgentManager.restoreSession(entry.id());
                            statusMsg = P2SI18n.tr("screen.p2s.sessions.status.loaded", entry.title()).getString();
                            statusField = "success";
                            if (onSwitchToChat != null) onSwitchToChat.run();
                        });

                String title = P2SBackport.isBlank(entry.title()) ? entry.id() : entry.title();
                gfx.drawString(font, WbUi.clip(font, title, rightBtnX - delW - openW - sessX - 18), sessX + 8, ry + 7,
                        current ? WbUi.c("accent") : WbUi.c("text"), false);
                String meta = entry.messageCount() + " msgs · " + formatTime(entry.updatedAt());
                gfx.drawString(font, WbUi.clip(font, meta, sessW - 20), sessX + 8, ry + 22, WbUi.c("faint"), false);
            }
            ry += rowH + gap;
        }
        regions.popClip();
        gfx.disableScissor();
        WbUi.drawScrollbar(gfx, sessX + sessW - 4, sessY, sessH, sessH, totalH, sessScroll);
    }

    private void renderCheckpointColumn(
            P2SGfx gfx,
            WbUi.Regions regions,
            int x,
            int y,
            int w,
            int h,
            double mx,
            double my
    ) {
        WbUi.card(gfx, x, y, w, h, "panel", "line");
        int hdrH = 26;
        WbUi.rect(gfx, x + 1, y + 1, w - 2, hdrH, WbUi.c("inset"));
        gfx.fill(x + 1, y + hdrH + 1, x + w - 1, y + hdrH + 2, WbUi.c("line"));

        List<ClientSessionState.CheckpointInfo> cps = ClientSessionState.getCheckpoints();
        gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.checkpoints.title", cps.size()).getString(), x + 8, y + 9, WbUi.c("text"), false);

        // Rollback mode toggle pill
        String modeLabel = P2SI18n.rollbackModeComponent(ClientSessionState.getRollbackMode()).getString();
        int modeW = Math.min(w / 2, Math.max(70, font.width(modeLabel) + 12));
        WbUi.button(gfx, regions, font, mx, my, x + w - modeW - 6, y + 4, modeW, 18,
                modeLabel, null, WbUi.ButtonStyle.SECONDARY, true, false,
                P2SI18n.tr("screen.p2s.checkpoints.mode", modeLabel), ClientSessionState::toggleRollbackMode);

        // Create checkpoint row
        int formY = y + hdrH + 6;
        int createW = 68;
        P2SWidgetCompat.setX(checkpointInput, x + 8);
        P2SWidgetCompat.setY(checkpointInput, formY);
        P2SWidgetCompat.setWidth(checkpointInput, Math.max(40, w - 20 - createW));
        checkpointInput.renderBox(gfx, (int) mx, (int) my, 0f);
        WbUi.button(gfx, regions, font, mx, my, x + w - createW - 6, formY, createW, 18,
                P2SI18n.tr("screen.p2s.wb.checkpoints.create").getString(),
                WbIcons.Icon.CHECKPOINT, WbUi.ButtonStyle.PRIMARY, ClientSessionState.hasProject(), false, null, this::createCheckpoint);

        cpX = x + 6;
        cpY = formY + 24;
        cpW = w - 12;
        cpH = Math.max(40, y + h - cpY - 6);

        if (cps.isEmpty()) {
            gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.checkpoints.empty").getString(), cpX + 4, cpY + 10, WbUi.c("faint"), false);
            return;
        }

        int rowH = 38;
        int gap = 5;
        int totalH = cps.size() * (rowH + gap);
        cpMaxScroll = Math.max(0, totalH - cpH);
        if (cpScroll > cpMaxScroll) cpScroll = cpMaxScroll;

        gfx.enableScissor(cpX, cpY, cpX + cpW, cpY + cpH);
        regions.pushClip(cpX, cpY, cpW, cpH);
        ClientSessionState.CheckpointInfo selCp = ClientSessionState.getSelectedCheckpoint();
        String selId = selCp == null ? "" : selCp.id();

        int ry = cpY - cpScroll;
        for (int i = cps.size() - 1; i >= 0; i--) {
            ClientSessionState.CheckpointInfo cp = cps.get(i);
            if (ry + rowH >= cpY && ry <= cpY + cpH) {
                boolean selected = cp.id().equals(selId);
                boolean editing = cp.id().equals(renamingCheckpointId);
                boolean hov = WbUi.isHovered(mx, my, cpX, ry, cpW - 6, rowH);

                // Vertical timeline connector line + node
                int lineX = cpX + 10;
                gfx.fill(lineX, ry, lineX + 1, ry + rowH + gap, WbUi.c("line"));
                WbUi.rect(gfx, lineX - 2, ry + 10, 5, 5, selected ? WbUi.c("accent") : WbUi.c("muted"));

                int cardX = cpX + 20;
                int cardW = cpW - 26;
                WbUi.card(gfx, cardX, ry, cardW, rowH, selected ? "selected" : (hov ? "raised" : "inset"),
                        selected ? "accent" : "line");
                regions.addClick(cardX, ry, cardW, rowH, () -> ClientSessionState.selectCheckpointById(cp.id()));

                int rightBtnX = cardX + cardW - 6;
                if (editing) {
                    P2SWidgetCompat.setVisible(cpRenameBox, true);
                    cpRenameBox.setScrollClip(cpX, cpY, cpX + cpW, cpY + cpH);
                    P2SWidgetCompat.setX(cpRenameBox, cardX + 6);
                    P2SWidgetCompat.setY(cpRenameBox, ry + 5);
                    P2SWidgetCompat.setWidth(cpRenameBox, Math.max(40, cardW - 96));
                    cpRenameBox.renderBox(gfx, (int) mx, (int) my, 0f);
                    WbUi.button(gfx, regions, font, mx, my, rightBtnX - 80, ry + 5, 38, 16,
                            P2SI18n.tr("screen.p2s.common.save").getString(),
                            null, WbUi.ButtonStyle.PRIMARY, !cpRenameBox.getValue().trim().isEmpty(), false, null,
                            () -> submitRenameCheckpoint(cp));
                    WbUi.button(gfx, regions, font, mx, my, rightBtnX - 38, ry + 5, 38, 16,
                            P2SI18n.tr("screen.p2s.wb.cancel").getString(),
                            null, WbUi.ButtonStyle.GHOST, true, false, null, () -> renamingCheckpointId = "");
                } else {
                    int rollW = 46;
                    int renW = 44;
                    WbUi.button(gfx, regions, font, mx, my, rightBtnX - rollW, ry + 5, rollW, 16,
                            P2SI18n.tr("screen.p2s.wb.checkpoints.rollback").getString(),
                            WbIcons.Icon.UNDO, WbUi.ButtonStyle.DANGER, true, false, null, () -> rollbackCheckpoint(cp));
                    WbUi.button(gfx, regions, font, mx, my, rightBtnX - rollW - 4 - renW, ry + 5, renW, 16,
                            P2SI18n.tr("screen.p2s.common.rename").getString(),
                            null, WbUi.ButtonStyle.GHOST, true, false, null, () -> {
                                renamingCheckpointId = cp.id();
                                cpRenameBox.setValue(cp.label() == null ? "" : cp.label());
                                P2SWidgetCompat.setFocused(cpRenameBox, true);
                            });

                    String label = P2SI18n.checkpointLabelComponent(cp.label()).getString();
                    gfx.drawString(font, WbUi.clip(font, label, rightBtnX - rollW - renW - cardX - 18), cardX + 7, ry + 7,
                            selected ? WbUi.c("accent") : WbUi.c("text"), false);
                }

                String rev = cp.revision() == null ? "-" : (cp.revision().length() > 14 ? cp.revision().substring(0, 14) + "…" : cp.revision());
                gfx.drawString(font, "rev: " + rev, cardX + 7, ry + 23, WbUi.c("faint"), false);
            }
            ry += rowH + gap;
        }
        regions.popClip();
        gfx.disableScissor();
        WbUi.drawScrollbar(gfx, cpX + cpW - 4, cpY, cpH, cpH, totalH, cpScroll);
    }

    private void createCheckpoint() {
        JsonObject payload = new JsonObject();
        String label = checkpointInput.getValue().trim();
        payload.addProperty("label", label.isEmpty() ? ("manual-" + ClientSessionState.getTurnCount()) : label);
        if (ClientServerBridge.sendSessionAction("create_checkpoint", payload.toString())) {
            checkpointInput.setValue("");
            statusMsg = P2SI18n.tr("screen.p2s.checkpoints.status.creating").getString();
            statusField = "muted";
        }
    }

    private void submitRenameCheckpoint(ClientSessionState.CheckpointInfo cp) {
        String nextLabel = cpRenameBox.getValue().trim();
        if (nextLabel.isEmpty()) return;
        renamingCheckpointId = "";
        P2SWidgetCompat.setFocused(cpRenameBox, false);
        JsonObject payload = new JsonObject();
        payload.addProperty("checkpoint_id", cp.id());
        payload.addProperty("label", nextLabel);
        if (ClientServerBridge.sendSessionAction("rename_checkpoint", payload.toString())) {
            statusMsg = P2SI18n.tr("screen.p2s.checkpoints.status.renaming", nextLabel).getString();
            statusField = "muted";
        }
    }

    private void rollbackCheckpoint(ClientSessionState.CheckpointInfo cp) {
        ClientSessionState.selectCheckpointById(cp.id());
        JsonObject payload = new JsonObject();
        payload.addProperty("id", cp.id());
        payload.addProperty("mode", ClientSessionState.getRollbackMode());
        if (ClientServerBridge.sendSessionAction("rollback_checkpoint", payload.toString())) {
            statusMsg = P2SI18n.tr("screen.p2s.checkpoints.status.rolling_back",
                    cp.label() == null ? cp.id() : cp.label()).getString();
            statusField = "warning";
        }
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!P2SBackport.isBlank(renamingCheckpointId) && P2SWidgetCompat.isVisible(cpRenameBox) && P2SWidgetCompat.isFocused(cpRenameBox)) {
            if (keyCode == P2SInputCompat.KEY_ESCAPE) {
                renamingCheckpointId = "";
                P2SWidgetCompat.setFocused(cpRenameBox, false);
                return true;
            }
            return P2SWidgetCompat.keyPressed(cpRenameBox, keyCode, scanCode, modifiers);
        }
        if (P2SWidgetCompat.isVisible(checkpointInput) && P2SWidgetCompat.isFocused(checkpointInput)) {
            if (keyCode == P2SInputCompat.KEY_ENTER || keyCode == P2SInputCompat.KEY_KP_ENTER) {
                createCheckpoint();
                return true;
            }
            return P2SWidgetCompat.keyPressed(checkpointInput, keyCode, scanCode, modifiers);
        }
        return false;
    }

    public boolean charTyped(char ch, int modifiers) {
        if (!P2SBackport.isBlank(renamingCheckpointId) && P2SWidgetCompat.isVisible(cpRenameBox) && P2SWidgetCompat.isFocused(cpRenameBox)) return P2SWidgetCompat.charTyped(cpRenameBox, ch, modifiers);
        if (P2SWidgetCompat.isVisible(checkpointInput) && P2SWidgetCompat.isFocused(checkpointInput)) return P2SWidgetCompat.charTyped(checkpointInput, ch, modifiers);
        return false;
    }

    public boolean mouseScrolled(double mx, double my, double deltaY) {
        if (mx >= sessX && mx < sessX + sessW && my >= sessY && my < sessY + sessH) {
            sessScroll = Math.max(0, Math.min(sessMaxScroll, sessScroll - (int) Math.round(deltaY * 22)));
            return true;
        }
        if (mx >= cpX && mx < cpX + cpW && my >= cpY && my < cpY + cpH) {
            cpScroll = Math.max(0, Math.min(cpMaxScroll, cpScroll - (int) Math.round(deltaY * 22)));
            return true;
        }
        return false;
    }

    private static String formatTime(long millis) {
        if (millis <= 0) return "-";
        try {
            return new SimpleDateFormat("MM-dd HH:mm").format(new Date(millis));
        } catch (Exception e) {
            return "-";
        }
    }
}
