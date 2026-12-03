package com.p2s.workbench;

import com.p2s.ClientSessionState;
import com.p2s.P2SBackport;
import com.p2s.P2SClientConfig;
import com.p2s.P2SI18n;
import com.p2s.compat.P2SGameCompat;
import com.p2s.compat.P2SGfx;
import com.p2s.compat.P2SInputCompat;
import com.p2s.compat.P2SWidgetCompat;
import com.p2s.screen.widget.P2SMultiLineTextEditor;
import com.p2s.screen.widget.P2SThemedEditBox;
import com.p2s.store.MemoryStore;
import com.p2s.store.SkillStore;
import net.minecraft.client.gui.Font;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Studio "Knowledge Hub" stage (inspired by pi & pi-hermes-memory):
 * elevates reusable Agent knowledge out of buried System Settings into a dedicated workspace with:
 *   1. Skills (SKILL.md + docs/ hierarchical directory tree + inline Markdown editor)
 *   2. Memory (searchable Global [G] & Project [P] L2 persistent memory browser, manual upsert, toggle & clear)
 */
public final class WbKnowledgeView {
    public enum SubTab {
        SKILLS,
        MEMORY
    }

    private enum MemoryFilter {
        ALL,
        GLOBAL,
        PROJECT
    }

    private enum SkillTreeKind {
        SKILL_DIR,
        MAIN_DOC,
        SUBFOLDER,
        SUBDOC
    }

    private static final class SkillTreeRow {
        private final SkillTreeKind kind;
        private final String skillId;
        private final String folderKey;
        private final String pathOrLabel;
        private final int indent;
        private final int badgeCount;
        private final boolean expanded;

        private SkillTreeRow(
                SkillTreeKind kind,
                String skillId,
                String folderKey,
                String pathOrLabel,
                int indent,
                int badgeCount,
                boolean expanded
        ) {
            this.kind = kind;
            this.skillId = skillId;
            this.folderKey = folderKey;
            this.pathOrLabel = pathOrLabel;
            this.indent = indent;
            this.badgeCount = badgeCount;
            this.expanded = expanded;
        }

        public SkillTreeKind kind() { return kind; }
        public String skillId() { return skillId; }
        public String folderKey() { return folderKey; }
        public String pathOrLabel() { return pathOrLabel; }
        public int indent() { return indent; }
        public int badgeCount() { return badgeCount; }
        public boolean expanded() { return expanded; }
    }

    private static final class MemoryDisplayRow {
        final boolean global;
        final MemoryStore.MemoryEntry entry;

        MemoryDisplayRow(boolean global, MemoryStore.MemoryEntry entry) {
            this.global = global;
            this.entry = entry;
        }
    }

    private final Font font;
    private SubTab activeTab = SubTab.SKILLS;
    private String statusMsg = "";
    private String statusField = "muted";

    // Skills Directory Tree & Inline Markdown Editor
    private final P2SThemedEditBox skillNameBox;
    private final P2SThemedEditBox skillDescBox;
    private final P2SThemedEditBox subdocPathBox;
    private final P2SMultiLineTextEditor skillBodyEditor;
    private List<SkillStore.SkillMeta> skills = new ArrayList<>();
    private final Map<String, List<SkillStore.SubdocMeta>> subdocCache = new HashMap<>();
    private final Set<String> expandedSkills = new HashSet<>();
    private final Set<String> expandedFolders = new HashSet<>();
    private String selectedSkillId = "";
    private String selectedSubdocPath = "";
    private boolean creatingSkill;
    private boolean creatingSubdoc;
    private int skillScroll;
    private int skillMaxScroll;
    private int skillListX, skillListY, skillListW, skillListH;
    private int skillEdX, skillEdY, skillEdW, skillEdH;
    private boolean skillBodyVisible;

    // L2 Persistent Memory Browser & Manual Upsert
    private final P2SThemedEditBox memSearchBox;
    private final P2SThemedEditBox memKeyBox;
    private final P2SThemedEditBox memValueBox;
    private MemoryFilter memFilter = MemoryFilter.ALL;
    private boolean addingMemory;
    private boolean addMemoryGlobal = true;
    private int memScroll;
    private int memMaxScroll;
    private int memListX, memListY, memListW, memListH;

    public WbKnowledgeView(Font font) {
        this.font = font;
        this.skillNameBox = box(80, P2SI18n.tr("screen.p2s.skill_editor.name").getString());
        this.skillDescBox = box(256, P2SI18n.tr("screen.p2s.skill_editor.description").getString());
        this.subdocPathBox = box(128, "subdocs/template.md");
        this.skillBodyEditor = new P2SMultiLineTextEditor(font);
        this.skillBodyEditor.setMaxLength(65536);

        this.memSearchBox = box(128, P2SI18n.tr("screen.p2s.wb.knowledge.mem_search_hint").getString());
        this.memKeyBox = box(MemoryStore.MAX_KEY_LENGTH, P2SI18n.tr("screen.p2s.wb.knowledge.mem_key_hint").getString());
        this.memValueBox = box(MemoryStore.MAX_ENTRY_TEXT_LENGTH, P2SI18n.tr("screen.p2s.wb.knowledge.mem_value_hint").getString());

        reloadSkills(true);
    }

    private P2SThemedEditBox box(int maxLen, String hint) {
        P2SThemedEditBox b = new P2SThemedEditBox(font, 0, 0, 120, 18, P2SGameCompat.literal(hint));
        b.setMaxLength(maxLen);
        P2SWidgetCompat.setHint(b, P2SGameCompat.literal(hint));
        return b;
    }

    public List<P2SThemedEditBox> widgets() {
        return P2SBackport.listOf(skillNameBox, skillDescBox, subdocPathBox, memSearchBox, memKeyBox, memValueBox);
    }

    public void onActivated() {
        reloadSkills(false);
    }

    public void openTab(SubTab tab) {
        if (tab != null) {
            this.activeTab = tab;
        }
        statusMsg = "";
        hideAllWidgets();
        reloadSkills(false);
    }

    public void selectAndFocusSkill(String skillId) {
        this.activeTab = SubTab.SKILLS;
        reloadSkills(false);
        if (!P2SBackport.isBlank(skillId)) {
            selectSkillDoc(skillId, "");
        }
    }

    public boolean hasFocusedInput() {
        for (P2SThemedEditBox b : widgets()) {
            if (P2SWidgetCompat.isVisible(b) && P2SWidgetCompat.isFocused(b)) {
                return true;
            }
        }
        return activeTab == SubTab.SKILLS && skillBodyVisible && skillBodyEditor.isFocused();
    }

    public void blurEditors() {
        skillBodyEditor.setFocused(false);
        unfocusBoxes();
    }

    private void hideAllWidgets() {
        for (P2SThemedEditBox b : widgets()) {
            P2SWidgetCompat.setVisible(b, false);
            b.clearScrollClip();
        }
    }

    public void render(P2SGfx gfx, WbUi.Regions regions, int x, int y, int w, int h, double mx, double my) {
        hideAllWidgets();
        skillBodyVisible = false;

        int tabBarH = 30;
        if (WbUi.isLiquidGlass()) {
            WbUi.hline(gfx, x + 8, y + tabBarH - 1, Math.max(0, w - 16), WbUi.glassDividerColor());
        } else {
            WbUi.rect(gfx, x, y, w, tabBarH, WbUi.c("panel"));
            gfx.fill(x, y + tabBarH - 1, x + w, y + tabBarH, WbUi.c("line"));
        }

        String activeProjId = ClientSessionState.getProjectId();
        MemoryStore.MemorySnapshot memSnap = MemoryStore.load(activeProjId);
        int memCount = memSnap.globalEntries().size() + memSnap.projectEntries().size();

        List<String> tabLabels = P2SBackport.listOf(
                P2SI18n.tr("screen.p2s.wb.knowledge.tab_skills", skills.size()).getString(),
                P2SI18n.tr("screen.p2s.wb.knowledge.tab_memory", memCount).getString()
        );
        int segW = Math.min(320, Math.max(180, w - 20));
        WbUi.drawSegmented(gfx, regions, font, mx, my, x + 10, y + 5, segW, 20, tabLabels, activeTab.ordinal(), idx -> {
            activeTab = SubTab.values()[idx];
            statusMsg = "";
            if (activeTab == SubTab.SKILLS) {
                reloadSkills(false);
            }
        });

        // Right-aligned pi-style slash hint inside the header strip
        int hintX = x + 18 + segW;
        int hintAvail = x + w - 12 - hintX;
        if (hintAvail >= 110) {
            String slashHint = P2SI18n.tr("screen.p2s.wb.knowledge.slash_hint").getString();
            String clipped = WbUi.clip(font, slashHint, hintAvail);
            gfx.drawString(font, clipped, x + w - 12 - font.width(clipped), y + 11, WbUi.c("muted"), false);
        }

        int bodyY = y + tabBarH + 6;
        int footH = 18;
        int bodyH = Math.max(60, y + h - bodyY - footH - 4);

        if (activeTab == SubTab.SKILLS) {
            renderSkillsTab(gfx, regions, x + 10, bodyY, w - 20, bodyH, mx, my);
        } else {
            renderMemoryTab(gfx, regions, x + 10, bodyY, w - 20, bodyH, activeProjId, memSnap, mx, my);
        }

        if (!statusMsg.isEmpty()) {
            int fy = y + h - footH;
            int footBg = WbUi.isLiquidGlass() ? WbUi.glassFill(WbUi.c("inset"), 64, 124) : WbUi.c("inset");
            WbUi.rect(gfx, x + 10, fy, w - 20, footH - 2, footBg);
            gfx.drawString(font, WbUi.clip(font, statusMsg, w - 32), x + 16, fy + 4, WbUi.c(statusField), false);
        }
    }

    // ========================================================================= Tab 1: Skills Directory Tree & Editor

    private void renderSkillsTab(P2SGfx gfx, WbUi.Regions regions, int x, int y, int w, int h, double mx, double my) {
        int listColW = Math.min(246, Math.max(150, (int) (w * 0.36)));
        int edX = x + listColW + 8;
        int edW = Math.max(120, w - listColW - 8);

        WbUi.card(gfx, x, y, listColW, h, "panel", "line");
        int hdrH = 24;
        WbUi.cardHeader(gfx, x, y, listColW, hdrH);

        boolean canCreateSubdoc = !P2SBackport.isBlank(selectedSkillId) && !creatingSkill;
        int subBtnW = 46;
        int skillBtnW = 40;
        int titleMaxW = Math.max(36, listColW - subBtnW - skillBtnW - 20);
        gfx.drawString(font, WbUi.clip(font,
                P2SI18n.tr("screen.p2s.wb.settings.skills_list", skills.size()).getString(), titleMaxW),
                x + 7, y + 8, WbUi.c("text"), false);
        WbUi.button(gfx, regions, font, mx, my, x + listColW - subBtnW - 5, y + 4, subBtnW, 16,
                P2SI18n.tr("screen.p2s.wb.settings.new_subdoc_short").getString(), null, WbUi.ButtonStyle.SECONDARY,
                canCreateSubdoc, creatingSubdoc, P2SI18n.tr("screen.p2s.wb.settings.new_subdoc_tip"), this::beginCreateSubdoc);
        WbUi.button(gfx, regions, font, mx, my, x + listColW - subBtnW - skillBtnW - 8, y + 4, skillBtnW, 16,
                P2SI18n.tr("screen.p2s.common.new").getString(), WbIcons.Icon.PLUS, WbUi.ButtonStyle.PRIMARY,
                true, creatingSkill, P2SI18n.tr("screen.p2s.wb.settings.new_skill_tip"), this::beginCreateSkill);

        skillListX = x + 4;
        skillListY = y + hdrH + 4;
        skillListW = listColW - 8;
        int listFootH = 26;
        skillListH = Math.max(40, h - hdrH - listFootH - 10);

        List<SkillTreeRow> rows = buildSkillTreeRows();
        String activeSkillId = SkillStore.activeSkillId();
        int rowH = 20;
        int gap = 2;
        int totalH = Math.max(1, rows.size()) * (rowH + gap);
        skillMaxScroll = Math.max(0, totalH - skillListH);
        if (skillScroll > skillMaxScroll) skillScroll = skillMaxScroll;

        gfx.enableScissor(skillListX, skillListY, skillListX + skillListW, skillListY + skillListH);
        regions.pushClip(skillListX, skillListY, skillListW, skillListH);
        int ry = skillListY - skillScroll;
        for (SkillTreeRow r : rows) {
            if (ry + rowH >= skillListY && ry <= skillListY + skillListH) {
                int indentPx = r.indent() * 10;
                int rx = skillListX + indentPx;
                int rw = Math.max(30, skillListW - 5 - indentPx);
                boolean hov = WbUi.isHovered(mx, my, skillListX, ry, skillListW - 5, rowH);
                boolean isSel;
                switch (r.kind()) {
                    case MAIN_DOC:
                        isSel = !creatingSkill && !creatingSubdoc
                                && r.skillId().equals(selectedSkillId) && selectedSubdocPath.isEmpty();
                        break;
                    case SUBDOC:
                        isSel = !creatingSkill && !creatingSubdoc
                                && r.skillId().equals(selectedSkillId) && r.pathOrLabel().equals(selectedSubdocPath);
                        break;
                    default:
                        isSel = false;
                        break;
                }
                boolean isParentSkillActive = r.skillId().equals(activeSkillId);

                if (isSel) {
                    WbUi.accentCard(gfx, skillListX, ry, skillListW - 5, rowH, "selected", "accent");
                } else if (r.kind() == SkillTreeKind.SKILL_DIR) {
                    WbUi.box(gfx, skillListX, ry, skillListW - 5, rowH,
                            hov ? WbUi.c("raised") : WbUi.c("inset"),
                            isParentSkillActive ? WbUi.c("accent") : (hov ? WbUi.c("focus") : WbUi.c("line")));
                } else if (hov) {
                    WbUi.rect(gfx, skillListX, ry, skillListW - 5, rowH, WbUi.c("raised"));
                }

                switch (r.kind()) {
                    case SKILL_DIR: {
                        String chev = r.expanded() ? "▾" : "▸";
                        gfx.drawString(font, chev, rx + 4, ry + 6, WbUi.c("muted"), false);
                        WbIcons.draw(gfx, WbIcons.Icon.FOLDER, rx + 13, ry + 5,
                                isParentSkillActive ? WbUi.c("accent") : WbUi.c("text"));
                        String cntTxt = "(" + r.badgeCount() + ")";
                        int cntW = font.width(cntTxt) + 4;
                        String title = (isParentSkillActive ? "★ " : "") + r.pathOrLabel();
                        gfx.drawString(font, WbUi.clip(font, title, Math.max(20, rw - 27 - cntW)),
                                rx + 25, ry + 6, isParentSkillActive ? WbUi.c("accent") : WbUi.c("text"), false);
                        if (r.badgeCount() > 0) {
                            gfx.drawString(font, cntTxt, skillListX + skillListW - 6 - cntW, ry + 6, WbUi.c("faint"), false);
                        }
                        regions.addClick(skillListX, ry, skillListW - 5, rowH, () -> toggleSkillDir(r.skillId()));
                        break;
                    }
                    case MAIN_DOC: {
                        WbIcons.draw(gfx, WbIcons.Icon.FILE, rx + 4, ry + 5, isSel ? WbUi.c("accent") : WbUi.c("muted"));
                        gfx.drawString(font, "SKILL.md", rx + 16, ry + 6,
                                isSel ? WbUi.c("accent") : WbUi.c("text"), false);
                        regions.addClick(skillListX, ry, skillListW - 5, rowH, () -> selectSkillDoc(r.skillId(), ""));
                        break;
                    }
                    case SUBFOLDER: {
                        String chev = r.expanded() ? "▾" : "▸";
                        gfx.drawString(font, chev, rx + 4, ry + 6, WbUi.c("muted"), false);
                        WbIcons.draw(gfx, WbIcons.Icon.FOLDER, rx + 13, ry + 5, WbUi.c("muted"));
                        String cntTxt = r.badgeCount() > 0 ? " (" + r.badgeCount() + ")" : "";
                        gfx.drawString(font, WbUi.clip(font, r.pathOrLabel() + cntTxt, Math.max(20, rw - 28)),
                                rx + 25, ry + 6, WbUi.c("muted"), false);
                        regions.addClick(skillListX, ry, skillListW - 5, rowH, () -> toggleFolder(r.folderKey()));
                        break;
                    }
                    case SUBDOC: {
                        WbIcons.draw(gfx, WbIcons.Icon.FILE, rx + 4, ry + 5, isSel ? WbUi.c("accent") : WbUi.c("faint"));
                        String leaf = r.pathOrLabel().contains("/")
                                ? r.pathOrLabel().substring(r.pathOrLabel().lastIndexOf('/') + 1)
                                : r.pathOrLabel();
                        gfx.drawString(font, WbUi.clip(font, leaf, Math.max(20, rw - 20)),
                                rx + 16, ry + 6, isSel ? WbUi.c("accent") : WbUi.c("text"), false);
                        regions.addTooltip(skillListX, ry, skillListW - 5, rowH,
                                P2SGameCompat.literal(r.skillId() + "/" + r.pathOrLabel()));
                        regions.addClick(skillListX, ry, skillListW - 5, rowH, () -> selectSkillDoc(r.skillId(), r.pathOrLabel()));
                        break;
                    }
                }
            }
            ry += rowH + gap;
        }
        regions.popClip();
        gfx.disableScissor();
        WbUi.drawScrollbar(gfx, skillListX + skillListW - 3, skillListY, skillListH, skillListH, totalH, skillScroll);

        int lfy = y + h - listFootH + 2;
        boolean hasSkillSel = !creatingSkill && !P2SBackport.isBlank(selectedSkillId);
        boolean editingSubdoc = !creatingSkill && !creatingSubdoc && !P2SBackport.isBlank(selectedSubdocPath);
        int halfBtn = (listColW - 14) / 2;
        WbUi.button(gfx, regions, font, mx, my, x + 5, lfy, halfBtn, 19,
                P2SI18n.tr("screen.p2s.wb.settings.skill_activate").getString(),
                WbIcons.Icon.CHECK, WbUi.ButtonStyle.ACCENT_OUTLINE, hasSkillSel && !selectedSkillId.equals(activeSkillId), false, null, () -> {
                    if (SkillStore.setActiveSkill(selectedSkillId)) {
                        statusMsg = P2SI18n.tr("screen.p2s.config.skills.status.active_set", selectedSkillId).getString();
                        statusField = "success";
                    }
                });
        WbUi.button(gfx, regions, font, mx, my, x + 9 + halfBtn, lfy, halfBtn, 19,
                P2SI18n.tr(editingSubdoc ? "screen.p2s.wb.settings.delete_subdoc_short" : "screen.p2s.wb.settings.delete_skill_short").getString(),
                WbIcons.Icon.CROSS, WbUi.ButtonStyle.DANGER, hasSkillSel, false, null, () -> {
                    if (editingSubdoc) {
                        String removed = selectedSubdocPath;
                        if (SkillStore.deleteSubdoc(selectedSkillId, removed)) {
                            selectedSubdocPath = "";
                            reloadSkills(false);
                            selectSkillDoc(selectedSkillId, "");
                            statusMsg = P2SI18n.tr("screen.p2s.wb.settings.subdoc_deleted", removed).getString();
                            statusField = "success";
                        }
                    } else {
                        String removedId = selectedSkillId;
                        if (SkillStore.deleteSkill(removedId)) {
                            selectedSkillId = "";
                            selectedSubdocPath = "";
                            reloadSkills(true);
                            statusMsg = P2SI18n.tr("screen.p2s.config.skills.status.deleted", removedId).getString();
                            statusField = "success";
                        }
                    }
                });

        // Right: Inline Markdown Editor
        WbUi.card(gfx, edX, y, edW, h, "panel", "line");
        WbUi.cardHeader(gfx, edX, y, edW, hdrH);

        String edTitle;
        if (creatingSkill) {
            edTitle = P2SI18n.tr("screen.p2s.wb.settings.skill_new_title").getString();
        } else if (creatingSubdoc) {
            edTitle = selectedSkillId + " / " + P2SI18n.tr("screen.p2s.wb.settings.new_subdoc_title").getString();
        } else if (!P2SBackport.isBlank(selectedSubdocPath)) {
            edTitle = selectedSkillId + " / " + selectedSubdocPath;
        } else {
            edTitle = selectedSkillId + " / SKILL.md";
        }
        gfx.drawString(font, WbUi.clip(font, edTitle, edW - 84), edX + 8, y + 8, WbUi.c("text"), false);
        boolean canSave = creatingSubdoc
                ? !subdocPathBox.getValue().trim().isEmpty()
                : (!P2SBackport.isBlank(selectedSubdocPath) || !skillNameBox.getValue().trim().isEmpty());
        WbUi.button(gfx, regions, font, mx, my, edX + edW - 68, y + 4, 62, 16,
                P2SI18n.tr("screen.p2s.common.save").getString(),
                WbIcons.Icon.CHECK, WbUi.ButtonStyle.PRIMARY, canSave, false, null, this::saveInlineSkill);

        int bodyTop = y + hdrH + 6;
        if (creatingSkill || (!creatingSubdoc && P2SBackport.isBlank(selectedSubdocPath))) {
            int nHalf = (edW - 22) / 2;
            P2SWidgetCompat.setVisible(skillNameBox, true);
            P2SWidgetCompat.setX(skillNameBox, edX + 8);
            P2SWidgetCompat.setY(skillNameBox, bodyTop);
            P2SWidgetCompat.setWidth(skillNameBox, Math.max(40, nHalf));
            skillNameBox.renderBox(gfx, (int) mx, (int) my, 0f);

            P2SWidgetCompat.setVisible(skillDescBox, true);
            P2SWidgetCompat.setX(skillDescBox, edX + 14 + nHalf);
            P2SWidgetCompat.setY(skillDescBox, bodyTop);
            P2SWidgetCompat.setWidth(skillDescBox, Math.max(40, nHalf));
            skillDescBox.renderBox(gfx, (int) mx, (int) my, 0f);
            bodyTop += 24;
        } else if (creatingSubdoc) {
            String pathLbl = P2SI18n.tr("screen.p2s.wb.settings.subdoc_path_label").getString();
            gfx.drawString(font, pathLbl, edX + 8, bodyTop + 5, WbUi.c("faint"), false);
            int lblW = font.width(pathLbl) + 8;
            P2SWidgetCompat.setVisible(subdocPathBox, true);
            P2SWidgetCompat.setX(subdocPathBox, edX + 8 + lblW);
            P2SWidgetCompat.setY(subdocPathBox, bodyTop);
            P2SWidgetCompat.setWidth(subdocPathBox, Math.max(80, edW - 16 - lblW));
            subdocPathBox.renderBox(gfx, (int) mx, (int) my, 0f);
            bodyTop += 24;
        }

        int bodyHeight = Math.max(40, y + h - bodyTop - 6);
        skillEdX = edX + 8;
        skillEdY = bodyTop;
        skillEdW = edW - 16;
        skillEdH = bodyHeight;
        skillBodyVisible = true;
        skillBodyEditor.setBounds(skillEdX, skillEdY, skillEdW, skillEdH);
        skillBodyEditor.render(gfx);
    }

    // ========================================================================= Tab 2: Persistent Memory Browser (L2)

    private void renderMemoryTab(
            P2SGfx gfx,
            WbUi.Regions regions,
            int x,
            int y,
            int w,
            int h,
            String activeProjId,
            MemoryStore.MemorySnapshot snap,
            double mx,
            double my
    ) {
        boolean hasProject = !P2SBackport.isBlank(activeProjId);
        int gCount = snap.globalEntries().size();
        int pCount = snap.projectEntries().size();
        int totalAll = gCount + pCount;

        // Top toolbar card: ON/OFF toggle + Scope filter + Search + Add / Clear
        int topH = 56;
        WbUi.card(gfx, x, y, w, topH, "panel", "line");

        int row1Y = y + 6;
        int toggleW = Math.min(156, Math.max(108, (int) (w * 0.25)));
        boolean memOn = P2SClientConfig.isPersistentMemoryEnabled();
        WbUi.drawToggle(gfx, regions, font, mx, my, x + 8, row1Y, toggleW, 18,
                P2SI18n.tr("screen.p2s.wb.settings.persistent_memory").getString(),
                memOn, null, () -> {
                    boolean next = !P2SClientConfig.isPersistentMemoryEnabled();
                    P2SClientConfig.setPersistentMemoryEnabled(next, true);
                    statusMsg = P2SI18n.tr("screen.p2s.wb.settings.persistent_memory").getString() + ": " + (next ? "ON" : "OFF");
                    statusField = "success";
                });

        int clearW = 54;
        int addW = 78;
        int rightX = x + w - 8;
        rightX -= clearW;
        WbUi.button(gfx, regions, font, mx, my, rightX, row1Y, clearW, 18,
                P2SI18n.tr("screen.p2s.wb.settings.mem_clear_all").getString(),
                null, WbUi.ButtonStyle.DANGER, totalAll > 0, false, null, () -> {
                    if (memFilter == MemoryFilter.GLOBAL) {
                        MemoryStore.replaceGlobal(P2SBackport.listOf());
                    } else if (memFilter == MemoryFilter.PROJECT && hasProject) {
                        MemoryStore.replaceProject(activeProjId, P2SBackport.listOf());
                    } else {
                        MemoryStore.replaceGlobal(P2SBackport.listOf());
                        if (hasProject) {
                            MemoryStore.replaceProject(activeProjId, P2SBackport.listOf());
                        }
                    }
                    statusMsg = P2SI18n.tr("screen.p2s.wb.settings.mem_cleared").getString();
                    statusField = "success";
                });
        rightX -= addW + 5;
        WbUi.button(gfx, regions, font, mx, my, rightX, row1Y, addW, 18,
                P2SI18n.tr("screen.p2s.wb.knowledge.mem_add_btn").getString(),
                WbIcons.Icon.PLUS, WbUi.ButtonStyle.PRIMARY, true, addingMemory, null, () -> {
                    addingMemory = !addingMemory;
                    if (addingMemory) {
                        if (!hasProject) {
                            addMemoryGlobal = true;
                        }
                        P2SWidgetCompat.setFocused(memValueBox, true);
                    }
                });

        int filterX = x + 14 + toggleW;
        int filterAvail = Math.max(96, rightX - filterX - 8);
        List<String> scopeLabels = P2SBackport.listOf(
                P2SI18n.tr("screen.p2s.wb.knowledge.filter_all", totalAll).getString(),
                P2SI18n.tr("screen.p2s.wb.knowledge.filter_global", gCount).getString(),
                P2SI18n.tr("screen.p2s.wb.knowledge.filter_project", pCount).getString()
        );
        WbUi.drawSegmented(gfx, regions, font, mx, my, filterX, row1Y, Math.min(240, filterAvail), 18,
                scopeLabels, memFilter.ordinal(), idx -> {
                    memFilter = MemoryFilter.values()[idx];
                    memScroll = 0;
                });

        // Row 2: Search box + Quota telemetry
        int row2Y = y + 30;
        String quotaTxt = P2SI18n.tr("screen.p2s.wb.knowledge.mem_quota",
                gCount, P2SClientConfig.getPersistentMemoryMaxGlobalEntries(),
                pCount, P2SClientConfig.getPersistentMemoryMaxProjectEntries()).getString();
        int quotaW = font.width(quotaTxt) + 8;
        int searchW = Math.max(100, w - 24 - quotaW);
        P2SWidgetCompat.setVisible(memSearchBox, true);
        P2SWidgetCompat.setX(memSearchBox, x + 8);
        P2SWidgetCompat.setY(memSearchBox, row2Y);
        P2SWidgetCompat.setWidth(memSearchBox, searchW);
        memSearchBox.renderBox(gfx, (int) mx, (int) my, 0f);
        gfx.drawString(font, quotaTxt, x + w - 8 - font.width(quotaTxt), row2Y + 5, WbUi.c("muted"), false);

        int curY = y + topH + 6;

        // Optional inline "Add Memory" card
        if (addingMemory) {
            int addCardH = 54;
            WbUi.accentCard(gfx, x, curY, w, addCardH, "panel", "accent");
            int scopeW = 112;
            List<String> addScopes = P2SBackport.listOf(
                    P2SI18n.tr("screen.p2s.wb.knowledge.scope_global").getString(),
                    P2SI18n.tr("screen.p2s.wb.knowledge.scope_project").getString()
            );
            WbUi.drawSegmented(gfx, regions, font, mx, my, x + 8, curY + 6, scopeW, 18,
                    addScopes, addMemoryGlobal ? 0 : 1, idx -> {
                        if (idx == 1 && !hasProject) {
                            statusMsg = P2SI18n.tr("screen.p2s.wb.knowledge.mem_no_project").getString();
                            statusField = "warning";
                            return;
                        }
                        addMemoryGlobal = (idx == 0);
                    });

            int keyW = Math.min(168, Math.max(84, (w - scopeW - 150)));
            P2SWidgetCompat.setVisible(memKeyBox, true);
            P2SWidgetCompat.setX(memKeyBox, x + 14 + scopeW);
            P2SWidgetCompat.setY(memKeyBox, curY + 6);
            P2SWidgetCompat.setWidth(memKeyBox, keyW);
            memKeyBox.renderBox(gfx, (int) mx, (int) my, 0f);

            int cancelW = 46;
            int saveW = 54;
            WbUi.button(gfx, regions, font, mx, my, x + w - 8 - cancelW, curY + 6, cancelW, 18,
                    P2SI18n.tr("screen.p2s.wb.cancel").getString(),
                    null, WbUi.ButtonStyle.GHOST, true, false, null, () -> addingMemory = false);
            WbUi.button(gfx, regions, font, mx, my, x + w - 12 - cancelW - saveW, curY + 6, saveW, 18,
                    P2SI18n.tr("screen.p2s.common.save").getString(),
                    WbIcons.Icon.CHECK, WbUi.ButtonStyle.PRIMARY, !memValueBox.getValue().trim().isEmpty(), false, null,
                    () -> submitAddMemory(activeProjId));

            P2SWidgetCompat.setVisible(memValueBox, true);
            P2SWidgetCompat.setX(memValueBox, x + 8);
            P2SWidgetCompat.setY(memValueBox, curY + 30);
            P2SWidgetCompat.setWidth(memValueBox, Math.max(80, w - 16));
            memValueBox.renderBox(gfx, (int) mx, (int) my, 0f);

            curY += addCardH + 6;
        }

        // Scrollable Memory Entries List
        int listCardH = Math.max(48, y + h - curY);
        WbUi.card(gfx, x, curY, w, listCardH, "panel", "line");

        String query = memSearchBox.getValue().trim().toLowerCase(Locale.ROOT);
        List<MemoryDisplayRow> rows = new ArrayList<>();
        if (memFilter != MemoryFilter.PROJECT) {
            for (MemoryStore.MemoryEntry e : snap.globalEntries()) {
                if (matchesQuery(e, query)) {
                    rows.add(new MemoryDisplayRow(true, e));
                }
            }
        }
        if (memFilter != MemoryFilter.GLOBAL) {
            for (MemoryStore.MemoryEntry e : snap.projectEntries()) {
                if (matchesQuery(e, query)) {
                    rows.add(new MemoryDisplayRow(false, e));
                }
            }
        }

        memListX = x + 6;
        memListY = curY + 6;
        memListW = w - 12;
        memListH = Math.max(24, listCardH - 12);

        if (rows.isEmpty()) {
            String emptyTxt = query.isEmpty()
                    ? P2SI18n.tr("screen.p2s.wb.knowledge.mem_empty_hint").getString()
                    : P2SI18n.tr("screen.p2s.wb.knowledge.mem_no_match").getString();
            List<String> wrapped = WbUi.wrapLines(font, emptyTxt, Math.max(80, memListW - 16));
            int ey = memListY + 10;
            for (String line : wrapped) {
                gfx.drawString(font, line, memListX + 8, ey, WbUi.c("muted"), false);
                ey += font.lineHeight + 3;
            }
            memMaxScroll = 0;
            memScroll = 0;
            return;
        }

        int rowH = 26;
        int gap = 4;
        int totalH = rows.size() * (rowH + gap);
        memMaxScroll = Math.max(0, totalH - memListH);
        if (memScroll > memMaxScroll) memScroll = memMaxScroll;

        gfx.enableScissor(memListX, memListY, memListX + memListW, memListY + memListH);
        regions.pushClip(memListX, memListY, memListW, memListH);
        int ry = memListY - memScroll;
        int rowW = memListW - 6;
        for (MemoryDisplayRow row : rows) {
            if (ry + rowH >= memListY && ry <= memListY + memListH) {
                MemoryStore.MemoryEntry e = row.entry;
                boolean hov = WbUi.isHovered(mx, my, memListX, ry, rowW, rowH);
                WbUi.box(gfx, memListX, ry, rowW, rowH,
                        hov ? WbUi.c("raised") : WbUi.c("inset"),
                        hov ? WbUi.c("focus") : WbUi.c("line"));

                String scopeTag = row.global ? "G" : "P";
                int tagCol = WbUi.c(row.global ? "accent" : "info");
                int tagW = WbUi.pill(gfx, font, memListX + 6, ry + 6, scopeTag, tagCol, WbUi.c("backdrop"), tagCol);
                int cx = memListX + 12 + tagW;

                if (!P2SBackport.isBlank(e.key())) {
                    String kStr = e.key();
                    int kw = WbUi.pill(gfx, font, cx, ry + 6, WbUi.clip(font, kStr, 110),
                            WbUi.c("muted"), WbUi.c("panel"), WbUi.c("line"));
                    cx += kw + 6;
                }

                int delW = 18;
                int textW = Math.max(40, memListX + rowW - delW - 8 - cx);
                gfx.drawString(font, WbUi.clip(font, e.text(), textW), cx, ry + 9, WbUi.c("text"), false);
                if (font.width(e.text()) > textW) {
                    regions.addTooltip(memListX + 4, ry, rowW - delW - 10, rowH, P2SGameCompat.literal(
                            (P2SBackport.isBlank(e.key()) ? "" : ("[" + e.key() + "] ")) + e.text()));
                }

                String keyOrText = !P2SBackport.isBlank(e.key()) ? e.key() : e.text();
                WbUi.button(gfx, regions, font, mx, my, memListX + rowW - delW - 4, ry + 5, delW, 16,
                        "×", null, WbUi.ButtonStyle.GHOST, true, false, null, () -> {
                            boolean removed = row.global
                                    ? MemoryStore.removeGlobal(null, keyOrText)
                                    : MemoryStore.removeProject(null, activeProjId, keyOrText);
                            if (removed) {
                                statusMsg = P2SI18n.tr("screen.p2s.wb.settings.mem_removed").getString();
                                statusField = "success";
                            }
                        });
            }
            ry += rowH + gap;
        }
        regions.popClip();
        gfx.disableScissor();
        WbUi.drawScrollbar(gfx, memListX + memListW - 4, memListY, memListH, memListH, totalH, memScroll);
    }

    private void submitAddMemory(String activeProjId) {
        String key = memKeyBox.getValue().trim();
        String val = memValueBox.getValue().trim();
        if (val.isEmpty()) {
            return;
        }
        MemoryStore.UpsertResult res;
        if (addMemoryGlobal) {
            res = MemoryStore.upsertGlobal(null, key, val, P2SClientConfig.getPersistentMemoryMaxGlobalEntries());
        } else {
            res = MemoryStore.upsertProject(null, activeProjId, key, val, P2SClientConfig.getPersistentMemoryMaxProjectEntries());
        }
        if (res != null && res.ok()) {
            memKeyBox.setValue("");
            memValueBox.setValue("");
            addingMemory = false;
            statusMsg = P2SI18n.tr("screen.p2s.wb.knowledge.mem_saved", res.key()).getString();
            statusField = "success";
        } else {
            statusMsg = res != null && !P2SBackport.isBlank(res.error()) ? res.error() : "Failed saving memory";
            statusField = "danger";
        }
    }

    private static boolean matchesQuery(MemoryStore.MemoryEntry entry, String queryLower) {
        if (entry == null) return false;
        if (queryLower == null || queryLower.isEmpty()) return true;
        String k = entry.key() == null ? "" : entry.key().toLowerCase(Locale.ROOT);
        String t = entry.text() == null ? "" : entry.text().toLowerCase(Locale.ROOT);
        return k.contains(queryLower) || t.contains(queryLower);
    }

    // ========================================================================= Skill Tree Helpers

    private List<SkillTreeRow> buildSkillTreeRows() {
        List<SkillTreeRow> rows = new ArrayList<>();
        for (SkillStore.SkillMeta s : skills) {
            List<SkillStore.SubdocMeta> docs = subdocCache.getOrDefault(s.id(), Collections.emptyList());
            boolean skillExp = expandedSkills.contains(s.id());
            rows.add(new SkillTreeRow(SkillTreeKind.SKILL_DIR, s.id(), "", s.name(), 0, docs.size(), skillExp));
            if (!skillExp) {
                continue;
            }
            rows.add(new SkillTreeRow(SkillTreeKind.MAIN_DOC, s.id(), "", "SKILL.md", 1, 0, false));
            if (docs.isEmpty()) {
                continue;
            }
            TreeMap<String, List<SkillStore.SubdocMeta>> grouped = new TreeMap<>();
            for (SkillStore.SubdocMeta sd : docs) {
                String p = sd.path();
                int slash = p.lastIndexOf('/');
                String folder = slash >= 0 ? p.substring(0, slash) : "";
                grouped.computeIfAbsent(folder, k -> new ArrayList<>()).add(sd);
            }
            for (Map.Entry<String, List<SkillStore.SubdocMeta>> entry : grouped.entrySet()) {
                String folder = entry.getKey();
                if (folder.isEmpty()) {
                    for (SkillStore.SubdocMeta sd : entry.getValue()) {
                        rows.add(new SkillTreeRow(SkillTreeKind.SUBDOC, s.id(), "", sd.path(), 1, 0, false));
                    }
                } else {
                    String folderKey = s.id() + "/" + folder;
                    boolean fExp = expandedFolders.contains(folderKey);
                    rows.add(new SkillTreeRow(SkillTreeKind.SUBFOLDER, s.id(), folderKey, folder + "/", 1, entry.getValue().size(), fExp));
                    if (fExp) {
                        for (SkillStore.SubdocMeta sd : entry.getValue()) {
                            rows.add(new SkillTreeRow(SkillTreeKind.SUBDOC, s.id(), folderKey, sd.path(), 2, 0, false));
                        }
                    }
                }
            }
        }
        return rows;
    }

    private void toggleSkillDir(String skillId) {
        if (expandedSkills.contains(skillId)) {
            expandedSkills.remove(skillId);
        } else {
            expandedSkills.add(skillId);
            expandedFolders.add(skillId + "/subdocs");
            expandedFolders.add(skillId + "/docs");
            if (!skillId.equals(selectedSkillId)) {
                selectSkillDoc(skillId, "");
            }
        }
    }

    private void toggleFolder(String folderKey) {
        if (expandedFolders.contains(folderKey)) {
            expandedFolders.remove(folderKey);
        } else {
            expandedFolders.add(folderKey);
        }
    }

    private void reloadSkills(boolean selectFirstIfEmpty) {
        skills = SkillStore.listSkills();
        subdocCache.clear();
        for (SkillStore.SkillMeta meta : skills) {
            subdocCache.put(meta.id(), SkillStore.listSubdocs(meta.id()));
        }
        if (creatingSkill || creatingSubdoc) return;
        if ((P2SBackport.isBlank(selectedSkillId) || skills.stream().noneMatch(s -> s.id().equals(selectedSkillId)))
                && (selectFirstIfEmpty || P2SBackport.isBlank(selectedSkillId)) && !skills.isEmpty()) {
            String active = SkillStore.activeSkillId();
            String pick = (active != null && !P2SBackport.isBlank(active)) ? active : skills.get(0).id();
            selectSkillDoc(pick, "");
        } else if (!P2SBackport.isBlank(selectedSkillId)) {
            selectSkillDoc(selectedSkillId, selectedSubdocPath);
        }
    }

    private void selectSkillDoc(String id, String subdocPath) {
        creatingSkill = false;
        creatingSubdoc = false;
        selectedSkillId = id == null ? "" : id;
        selectedSubdocPath = subdocPath == null ? "" : subdocPath;
        if (!P2SBackport.isBlank(selectedSkillId)) {
            expandedSkills.add(selectedSkillId);
            expandedFolders.add(selectedSkillId + "/subdocs");
            expandedFolders.add(selectedSkillId + "/docs");
        }
        if (P2SBackport.isBlank(selectedSubdocPath)) {
            SkillStore.SkillDocument doc = SkillStore.readSkill(selectedSkillId);
            if (doc != null) {
                skillNameBox.setValue(doc.meta().name());
                skillDescBox.setValue(doc.meta().description());
                skillBodyEditor.setText(doc.body() == null ? "" : doc.body());
            }
        } else {
            SkillStore.SubdocDocument sub = SkillStore.readSubdoc(selectedSkillId, selectedSubdocPath);
            if (sub != null) {
                skillBodyEditor.setText(sub.body() == null ? "" : sub.body());
            } else {
                selectedSubdocPath = "";
                selectSkillDoc(selectedSkillId, "");
            }
        }
    }

    private void beginCreateSkill() {
        creatingSkill = true;
        creatingSubdoc = false;
        selectedSkillId = "";
        selectedSubdocPath = "";
        skillNameBox.setValue("");
        skillDescBox.setValue("");
        skillBodyEditor.setText("# New Building Skill\n\n");
        P2SWidgetCompat.setFocused(skillNameBox, true);
    }

    private void beginCreateSubdoc() {
        if (P2SBackport.isBlank(selectedSkillId)) {
            return;
        }
        creatingSkill = false;
        creatingSubdoc = true;
        selectedSubdocPath = "";
        subdocPathBox.setValue("docs/rules.md");
        skillBodyEditor.setText("---\nname: \"New Subdoc\"\ndescription: \"\"\n---\n\n# Subdoc Template\n");
        P2SWidgetCompat.setFocused(subdocPathBox, true);
    }

    private void saveInlineSkill() {
        String body = skillBodyEditor.getText();
        if (creatingSubdoc) {
            String path = subdocPathBox.getValue().trim();
            SkillStore.SubdocDocument saved = SkillStore.saveSubdoc(selectedSkillId, path, body);
            if (saved == null) {
                statusMsg = P2SI18n.tr("screen.p2s.skill_editor.status.save_failed").getString();
                statusField = "danger";
                return;
            }
            creatingSubdoc = false;
            selectedSubdocPath = saved.path();
            expandedSkills.add(selectedSkillId);
            expandedFolders.add(selectedSkillId + "/subdocs");
            expandedFolders.add(selectedSkillId + "/docs");
            reloadSkills(false);
            statusMsg = P2SI18n.tr("screen.p2s.status.saved").getString() + ": " + saved.path();
            statusField = "success";
            return;
        }
        if (!P2SBackport.isBlank(selectedSubdocPath)) {
            SkillStore.SubdocDocument saved = SkillStore.saveSubdoc(selectedSkillId, selectedSubdocPath, body);
            if (saved == null) {
                statusMsg = P2SI18n.tr("screen.p2s.skill_editor.status.save_failed").getString();
                statusField = "danger";
                return;
            }
            reloadSkills(false);
            statusMsg = P2SI18n.tr("screen.p2s.status.saved").getString() + ": " + saved.path();
            statusField = "success";
            return;
        }
        String name = skillNameBox.getValue().trim();
        String desc = skillDescBox.getValue().trim();
        if (name.isEmpty()) {
            statusMsg = P2SI18n.tr("screen.p2s.skill_editor.status.name_required").getString();
            statusField = "danger";
            return;
        }
        SkillStore.SkillDocument saved = creatingSkill || P2SBackport.isBlank(selectedSkillId)
                ? SkillStore.createSkill(name, desc, body)
                : SkillStore.updateSkill(selectedSkillId, name, desc, body);
        if (saved == null) {
            statusMsg = P2SI18n.tr("screen.p2s.skill_editor.status.save_failed").getString();
            statusField = "danger";
            return;
        }
        creatingSkill = false;
        selectedSkillId = saved.meta().id();
        selectedSubdocPath = "";
        expandedSkills.add(selectedSkillId);
        reloadSkills(false);
        statusMsg = P2SI18n.tr("screen.p2s.status.saved").getString();
        statusField = "success";
    }

    // ========================================================================= Input Events

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (activeTab == SubTab.SKILLS && skillBodyEditor.isFocused()) {
            if (P2SInputCompat.hasControlDown() && keyCode == 83) { // Ctrl+S
                saveInlineSkill();
                return true;
            }
            if (keyCode == P2SInputCompat.KEY_ESCAPE) {
                skillBodyEditor.setFocused(false);
                return true;
            }
            return skillBodyEditor.keyPressed(keyCode, modifiers);
        }
        if (activeTab == SubTab.MEMORY && addingMemory
                && (P2SWidgetCompat.isFocused(memValueBox) || P2SWidgetCompat.isFocused(memKeyBox))) {
            if (keyCode == P2SInputCompat.KEY_ENTER || keyCode == P2SInputCompat.KEY_KP_ENTER) {
                submitAddMemory(ClientSessionState.getProjectId());
                return true;
            }
            if (keyCode == P2SInputCompat.KEY_ESCAPE) {
                addingMemory = false;
                unfocusBoxes();
                return true;
            }
        }
        for (P2SThemedEditBox b : widgets()) {
            if (P2SWidgetCompat.isVisible(b) && P2SWidgetCompat.isFocused(b)) {
                return P2SWidgetCompat.keyPressed(b, keyCode, scanCode, modifiers);
            }
        }
        return false;
    }

    public boolean charTyped(char ch, int modifiers) {
        if (activeTab == SubTab.SKILLS && skillBodyEditor.isFocused()) {
            return skillBodyEditor.charTyped(ch, modifiers);
        }
        for (P2SThemedEditBox b : widgets()) {
            if (P2SWidgetCompat.isVisible(b) && P2SWidgetCompat.isFocused(b)) {
                return P2SWidgetCompat.charTyped(b, ch, modifiers);
            }
        }
        return false;
    }

    public boolean mouseClicked(double mx, double my, int button) {
        boolean inSkillViewport = mx >= skillEdX && mx < skillEdX + skillEdW && my >= skillEdY && my < skillEdY + skillEdH;
        if (activeTab == SubTab.SKILLS && skillBodyVisible && inSkillViewport
                && skillBodyEditor.mouseClicked(mx, my, button)) {
            unfocusBoxes();
            return true;
        }
        if (button == P2SInputCompat.MOUSE_LEFT) {
            skillBodyEditor.setFocused(false);
        }
        return false;
    }

    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        return activeTab == SubTab.SKILLS && skillBodyVisible && skillBodyEditor.mouseDragged(mx, my, button);
    }

    public boolean mouseReleased(double mx, double my, int button) {
        return activeTab == SubTab.SKILLS && skillBodyVisible && skillBodyEditor.mouseReleased(mx, my, button);
    }

    public boolean mouseScrolled(double mx, double my, double deltaY) {
        if (activeTab == SubTab.SKILLS) {
            if (skillBodyVisible && mx >= skillEdX && mx < skillEdX + skillEdW && my >= skillEdY && my < skillEdY + skillEdH
                    && skillBodyEditor.contains(mx, my) && skillBodyEditor.mouseScrolled(mx, my, deltaY)) {
                return true;
            }
            if (mx >= skillListX && mx < skillListX + skillListW && my >= skillListY && my < skillListY + skillListH) {
                skillScroll = Math.max(0, Math.min(skillMaxScroll, skillScroll - (int) Math.round(deltaY * 20)));
                return true;
            }
        }
        if (activeTab == SubTab.MEMORY) {
            if (mx >= memListX && mx < memListX + memListW && my >= memListY && my < memListY + memListH) {
                memScroll = Math.max(0, Math.min(memMaxScroll, memScroll - (int) Math.round(deltaY * 22)));
                return true;
            }
        }
        return false;
    }

    private void unfocusBoxes() {
        for (P2SThemedEditBox b : widgets()) {
            P2SWidgetCompat.setFocused(b, false);
        }
    }
}
