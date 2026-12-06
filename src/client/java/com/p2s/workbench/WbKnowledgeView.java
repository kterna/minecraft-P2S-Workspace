package com.p2s.workbench;

import com.google.gson.JsonObject;
import com.p2s.ClientSessionState;
import com.p2s.ClientToolBridge;
import com.p2s.P2SBackport;
import com.p2s.P2SClientConfig;
import com.p2s.P2SI18n;
import com.p2s.PrefabEngine;
import com.p2s.compat.P2SClientLifecycleCompat;
import com.p2s.compat.P2SGameCompat;
import com.p2s.compat.P2SGfx;
import com.p2s.compat.P2SInputCompat;
import com.p2s.compat.P2SWidgetCompat;
import com.p2s.screen.widget.P2SMultiLineTextEditor;
import com.p2s.screen.widget.P2SThemedEditBox;
import com.p2s.store.MemoryStore;
import com.p2s.store.PrefabStore;
import com.p2s.store.SkillStore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Studio "Knowledge Hub" stage (inspired by pi & pi-hermes-memory):
 * elevates reusable Agent knowledge out of buried System Settings into a dedicated workspace with:
 *   1. Skills (SKILL.md + subdocs/ hierarchical directory tree + inline Markdown editor)
 *   2. Memory (searchable Global [G] & Project [P] L2 persistent memory browser, manual upsert, toggle & clear)
 *   3. Prefabs (reusable building modules with an inline TOML editor)
 *
 * Editors track a "last loaded / saved" baseline so unsaved edits are never silently replaced: switching documents,
 * leaving the hub, or closing the workbench prompts Save / Discard / Cancel, and background store changes
 * (polled through the stores' revision counters) only refresh lists or show a non-blocking "changed on disk" banner.
 */
public final class WbKnowledgeView {
    public enum SubTab {
        SKILLS,
        MEMORY,
        PREFABS
    }

    public interface Callbacks {
        void insertChatPrompt(String text);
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

    private static final long STATUS_TTL_MS = 5000L;
    private static final long ACTIVE_SKILL_REFRESH_MS = 2000L;
    private static final int KEY_S = 83;

    private final Font font;
    private SubTab activeTab = SubTab.SKILLS;
    private String statusMsg = "";
    private String statusField = "muted";
    private long statusAt;
    private boolean statusSticky;

    private final WbUi.ConfirmDialog dialog = new WbUi.ConfirmDialog();
    private final WbUi.Regions scratchRegions = new WbUi.Regions();

    // Skills Directory Tree & Inline Markdown Editor
    private final P2SThemedEditBox skillNameBox;
    private final P2SThemedEditBox skillDescBox;
    private final P2SThemedEditBox subdocPathBox;
    private final P2SMultiLineTextEditor skillBodyEditor;
    private List<SkillStore.SkillMeta> skills = new ArrayList<>();
    private final Map<String, List<SkillStore.SubdocMeta>> subdocCache = new HashMap<>();
    private final Set<String> builtinSkills = new HashSet<>();
    private final Set<String> builtinSubdocs = new HashSet<>();
    private final Set<String> expandedSkills = new HashSet<>();
    private final Set<String> expandedFolders = new HashSet<>();
    private String selectedSkillId = "";
    private String selectedSubdocPath = "";
    /** Pseudo skill id selecting skills/INDEX.md ('@' can never appear in a real skill id). */
    private static final String INDEX_SEL = "@index";
    private String indexCheckText;
    private List<String> indexBroken = new ArrayList<>();
    private boolean creatingSkill;
    private boolean creatingSubdoc;
    private String draftPrevSkillId = "";
    private String draftPrevSubdoc = "";
    private String skillBaseText = "";
    private String skillBaseName = "";
    private String skillBaseDesc = "";
    private String skillDiskSig;
    private boolean skillDiskChanged;
    private boolean skillDiskGone;
    private boolean skillNarrowEditor;
    private boolean skillNarrowLayout;
    private String activeSkillId = "";
    private long activeSkillCheckedAt;
    private long seenSkillRev = Long.MIN_VALUE;
    private int skillScroll;
    private int skillMaxScroll;
    private int skillListX, skillListY, skillListW, skillListH;
    private int skillEdX, skillEdY, skillEdW, skillEdH;
    private boolean skillBodyVisible;

    // L2 Persistent Memory Browser & Manual Upsert
    private final P2SThemedEditBox memSearchBox;
    private final P2SThemedEditBox memKeyBox;
    private final P2SThemedEditBox memValueBox;
    private boolean addingMemory;
    private boolean addMemoryGlobal = true;
    /** Entry being edited in the composer; null when the composer creates a new memory. */
    private MemoryDisplayRow memEditTarget;
    private final Map<String, List<String>> memWrapCache = new HashMap<>();
    private int memWrapWidth = -1;
    private final Map<String, Boolean> memLinkCache = new HashMap<>();
    private long memLinkRev = Long.MIN_VALUE;
    private MemoryStore.MemorySnapshot memSnap;
    private String memSnapProj;
    private long seenMemRev = Long.MIN_VALUE;
    private int memScroll;
    private int memMaxScroll;
    private int memListX, memListY, memListW, memListH;

    // Reusable Building Prefabs Library
    private final P2SThemedEditBox prefabSearchBox;
    private final P2SThemedEditBox prefabExtractIdBox;
    private final P2SMultiLineTextEditor prefabBodyEditor;
    private List<PrefabStore.PrefabSummary> prefabs = new ArrayList<>();
    private final Set<String> builtinPrefabs = new HashSet<>();
    private static final String PREFAB_PREVIEW_TEXTURE = "p2s-prefab-preview";
    private String prefabPreviewSource;
    private int prefabPreviewRotation;
    private int[] prefabPreviewPixels;
    private String prefabPreviewError;
    /** Textured previews take tens of milliseconds for big prefabs, so they render off the client thread. */
    private static final java.util.concurrent.ExecutorService PREFAB_PREVIEW_EXECUTOR =
            java.util.concurrent.Executors.newSingleThreadExecutor(runnable -> {
                Thread thread = new Thread(runnable, "P2S prefab preview");
                thread.setDaemon(true);
                return thread;
            });
    private final java.util.concurrent.atomic.AtomicInteger prefabPreviewGeneration = new java.util.concurrent.atomic.AtomicInteger();
    /** Finished render waiting to be picked up on the client thread: {generation, pixels or null, error or null}. */
    private volatile Object[] prefabPreviewResult;
    private boolean prefabPreviewPending;
    private boolean prefabSourceVisible;
    private String selectedPrefabId = "";
    private String prefabBaseText = "";
    private String prefabDiskText;
    private boolean prefabDiskChanged;
    private boolean prefabDiskGone;
    private boolean prefabNarrowEditor;
    private boolean prefabNarrowLayout;
    private long seenPrefabRev = Long.MIN_VALUE;
    private boolean extractingPrefab;
    private boolean extractInFlight;
    private int prefabScroll;
    private int prefabMaxScroll;
    private int prefabListX, prefabListY, prefabListW, prefabListH;
    private int prefabEdX, prefabEdY, prefabEdW, prefabEdH;
    private boolean prefabBodyVisible;

    public WbKnowledgeView(Font font) {
        this.font = font;
        this.skillNameBox = box(80, tr("screen.p2s.skill_editor.name"));
        this.skillDescBox = box(256, tr("screen.p2s.skill_editor.description"));
        this.subdocPathBox = box(128, tr("screen.p2s.wb.knowledge.subdoc_path_hint"));
        this.skillBodyEditor = new P2SMultiLineTextEditor(font);
        this.skillBodyEditor.setMaxLength(65536);

        this.memSearchBox = box(128, tr("screen.p2s.wb.knowledge.mem_search_hint"));
        this.memKeyBox = box(MemoryStore.MAX_KEY_LENGTH, tr("screen.p2s.wb.knowledge.mem_key_hint"));
        this.memValueBox = box(MemoryStore.MAX_ENTRY_TEXT_LENGTH, tr("screen.p2s.wb.knowledge.mem_value_hint"));

        this.prefabSearchBox = box(128, tr("screen.p2s.wb.knowledge.prefab_search_hint"));
        this.prefabExtractIdBox = box(96, "custom/my-module");
        this.prefabBodyEditor = new P2SMultiLineTextEditor(font);
        this.prefabBodyEditor.setMaxLength(262144);

        pollStores();
    }

    private static String tr(String key, Object... args) {
        return P2SI18n.tr(key, args).getString();
    }

    private P2SThemedEditBox box(int maxLen, String hint) {
        P2SThemedEditBox b = new P2SThemedEditBox(font, 0, 0, 120, 18, P2SGameCompat.literal(hint));
        b.setMaxLength(maxLen);
        P2SWidgetCompat.setHint(b, P2SGameCompat.literal(hint));
        return b;
    }

    public List<P2SThemedEditBox> widgets() {
        return P2SBackport.listOf(skillNameBox, skillDescBox, subdocPathBox,
                memSearchBox, memKeyBox, memValueBox,
                prefabSearchBox, prefabExtractIdBox);
    }

    public void onActivated() {
        clearStatus();
        forceRefresh();
    }

    public void openTab(SubTab tab) {
        if (tab != null) {
            this.activeTab = tab;
        }
        clearStatus();
        hideAllWidgets();
        forceRefresh();
    }

    private void forceRefresh() {
        seenSkillRev = Long.MIN_VALUE;
        seenPrefabRev = Long.MIN_VALUE;
        seenMemRev = Long.MIN_VALUE;
        activeSkillCheckedAt = 0L;
    }

    public boolean hasFocusedInput() {
        if (dialog.isOpen()) {
            return true;
        }
        for (P2SThemedEditBox b : widgets()) {
            if (P2SWidgetCompat.isVisible(b) && P2SWidgetCompat.isFocused(b)) {
                return true;
            }
        }
        return (activeTab == SubTab.SKILLS && skillBodyVisible && skillBodyEditor.isFocused())
                || (activeTab == SubTab.PREFABS && prefabBodyVisible && prefabBodyEditor.isFocused());
    }

    public void blurEditors() {
        skillBodyEditor.setFocused(false);
        prefabBodyEditor.setFocused(false);
        unfocusBoxes();
    }

    private void hideAllWidgets() {
        for (P2SThemedEditBox b : widgets()) {
            P2SWidgetCompat.setVisible(b, false);
            b.clearScrollClip();
        }
    }

    // ========================================================================= Unsaved-changes guard (public hooks)

    /** True when the Skills or Prefabs editor holds edits that differ from the last loaded / saved content. */
    public boolean hasUnsavedChanges() {
        return isSkillDirty() || isPrefabDirty();
    }

    /**
     * Called by the workbench before leaving the hub (stage switch / close). Returns true when leaving must be
     * deferred: an inline Save / Discard / Cancel dialog is shown and {@code proceed} runs after Save or Discard.
     */
    public boolean guardLeave(Runnable proceed) {
        if (dialog.isOpen()) {
            return true;
        }
        if (isSkillDirty()) {
            activeTab = SubTab.SKILLS;
            skillNarrowEditor = true;
            askUnsaved(SubTab.SKILLS, proceed);
            return true;
        }
        if (isPrefabDirty()) {
            activeTab = SubTab.PREFABS;
            prefabNarrowEditor = true;
            askUnsaved(SubTab.PREFABS, proceed);
            return true;
        }
        return false;
    }

    private void askUnsaved(SubTab tab, Runnable proceed) {
        final Runnable next = proceed == null ? () -> { } : proceed;
        String label = tab == SubTab.SKILLS ? currentSkillDocLabel() : selectedPrefabId;
        confirm(tr("screen.p2s.wb.knowledge.unsaved_title"),
                tr("screen.p2s.wb.knowledge.unsaved_msg", label),
                WbUi.ConfirmDialog.choice(tr("screen.p2s.common.save"), WbUi.ButtonStyle.PRIMARY, () -> {
                    if (tab == SubTab.SKILLS) {
                        saveInlineSkill(next);
                    } else {
                        saveSelectedPrefab(next);
                    }
                }),
                WbUi.ConfirmDialog.choice(tr("screen.p2s.wb.knowledge.btn_discard"), WbUi.ButtonStyle.DANGER, () -> {
                    if (tab == SubTab.SKILLS) {
                        discardSkillEdits();
                    } else {
                        discardPrefabEdits();
                    }
                    next.run();
                }),
                cancelChoice());
    }

    private void confirm(String title, String message, WbUi.ConfirmDialog.Choice... choices) {
        blurEditors();
        dialog.open(title, message, P2SBackport.listOf(choices));
    }

    private static WbUi.ConfirmDialog.Choice cancelChoice() {
        return WbUi.ConfirmDialog.choice(tr("screen.p2s.common.cancel"), WbUi.ButtonStyle.GHOST, null);
    }

    private void guardSkill(Runnable action) {
        if (dialog.isOpen()) {
            return;
        }
        if (!isSkillDirty()) {
            action.run();
            return;
        }
        askUnsaved(SubTab.SKILLS, action);
    }

    private void guardPrefab(Runnable action) {
        if (dialog.isOpen()) {
            return;
        }
        if (!isPrefabDirty()) {
            action.run();
            return;
        }
        askUnsaved(SubTab.PREFABS, action);
    }

    // ========================================================================= Status line

    private void setStatus(String msg, String field) {
        statusMsg = msg == null ? "" : msg;
        statusField = field == null ? "muted" : field;
        statusAt = System.currentTimeMillis();
        statusSticky = false;
    }

    private void setStickyStatus(String msg, String field) {
        setStatus(msg, field);
        statusSticky = true;
    }

    private void clearStatus() {
        if (statusSticky && extractInFlight) {
            return;
        }
        statusMsg = "";
        statusSticky = false;
    }

    private void tickStatus() {
        if (!statusMsg.isEmpty() && !statusSticky && System.currentTimeMillis() - statusAt > STATUS_TTL_MS) {
            statusMsg = "";
        }
    }

    private static String storeError(String raw) {
        return tr("screen.p2s.wb.knowledge.store_error", P2SBackport.isBlank(raw) ? "?" : raw);
    }

    // ========================================================================= Store polling (no per-frame disk IO)

    private void pollStores() {
        long sr = SkillStore.revision();
        if (sr != seenSkillRev) {
            seenSkillRev = sr;
            refreshSkillLists();
            ensureSkillSelection();
            checkSkillDocOnDisk();
        } else if (System.currentTimeMillis() - activeSkillCheckedAt > ACTIVE_SKILL_REFRESH_MS) {
            refreshActiveSkill();
        }
        long pr = PrefabStore.revision();
        if (pr != seenPrefabRev) {
            seenPrefabRev = pr;
            refreshPrefabList();
            ensurePrefabSelection();
            checkPrefabOnDisk();
        }
        String proj = ClientSessionState.getProjectId();
        long mr = MemoryStore.revision();
        if (memSnap == null || mr != seenMemRev || !Objects.equals(proj, memSnapProj)) {
            seenMemRev = mr;
            memSnapProj = proj;
            memSnap = MemoryStore.load(proj);
        }
    }

    private void refreshActiveSkill() {
        String a = SkillStore.activeSkillId();
        activeSkillId = a == null ? "" : a;
        activeSkillCheckedAt = System.currentTimeMillis();
    }

    // ========================================================================= Render

    public void render(P2SGfx gfx, WbUi.Regions regions, int x, int y, int w, int h, double mx, double my, Callbacks callbacks) {
        pollStores();
        tickStatus();
        hideAllWidgets();
        skillBodyVisible = false;
        prefabBodyVisible = false;

        boolean modal = dialog.isOpen();
        WbUi.Regions r = regions;
        double rmx = mx;
        double rmy = my;
        if (modal) {
            scratchRegions.clear();
            r = scratchRegions;
            rmx = -10000;
            rmy = -10000;
        }

        int tabBarH = 30;
        if (WbUi.isLiquidGlass()) {
            WbUi.hline(gfx, x + 8, y + tabBarH - 1, Math.max(0, w - 16), WbUi.glassDividerColor());
        } else {
            WbUi.rect(gfx, x, y, w, tabBarH, WbUi.c("panel"));
            gfx.fill(x, y + tabBarH - 1, x + w, y + tabBarH, WbUi.c("line"));
        }

        String activeProjId = memSnapProj;
        MemoryStore.MemorySnapshot snap = memSnap;
        int memCount = snap == null ? 0 : snap.globalEntries().size() + snap.projectEntries().size();

        List<String> tabLabels = P2SBackport.listOf(
                tr("screen.p2s.wb.knowledge.tab_skills", skills.size()) + (isSkillDirty() ? " ●" : ""),
                tr("screen.p2s.wb.knowledge.tab_memory", memCount),
                tr("screen.p2s.wb.knowledge.tab_prefabs", prefabs.size()) + (isPrefabDirty() ? " ●" : "")
        );
        int segW = Math.max(60, Math.min(430, w - 20));
        WbUi.drawSegmented(gfx, r, font, rmx, rmy, x + 10, y + 5, segW, 20, tabLabels, activeTab.ordinal(), idx -> {
            SubTab next = SubTab.values()[idx];
            if (next == activeTab) {
                return;
            }
            // Edits live in their own editor per sub-tab, so switching sub-tabs never loses them.
            activeTab = next;
            clearStatus();
            if (next == SubTab.SKILLS) {
                refreshSkillLists();
                checkSkillDocOnDisk();
            } else if (next == SubTab.PREFABS) {
                refreshPrefabList();
                checkPrefabOnDisk();
            }
        });

        // Right-aligned pi-style slash hint inside the header strip
        int hintX = x + 18 + segW;
        int hintAvail = x + w - 12 - hintX;
        if (hintAvail >= 110) {
            String slashHint = tr("screen.p2s.wb.knowledge.slash_hint");
            String clipped = WbUi.clip(font, slashHint, hintAvail);
            gfx.drawString(font, clipped, x + w - 12 - font.width(clipped), y + 11, WbUi.c("muted"), false);
        }

        int bodyY = y + tabBarH + 6;
        int footH = 18;
        int bodyH = Math.max(60, y + h - bodyY - footH - 4);

        if (activeTab == SubTab.SKILLS) {
            renderSkillsTab(gfx, r, x + 10, bodyY, w - 20, bodyH, rmx, rmy);
        } else if (activeTab == SubTab.MEMORY) {
            renderMemoryTab(gfx, r, x + 10, bodyY, w - 20, bodyH, activeProjId,
                    snap == null ? new MemoryStore.MemorySnapshot(P2SBackport.listOf(), P2SBackport.listOf()) : snap,
                    rmx, rmy);
        } else {
            renderPrefabsTab(gfx, r, x + 10, bodyY, w - 20, bodyH, rmx, rmy, callbacks);
        }

        if (!statusMsg.isEmpty()) {
            int fy = y + h - footH;
            int footBg = WbUi.isLiquidGlass() ? WbUi.glassFill(WbUi.c("inset"), 64, 124) : WbUi.c("inset");
            WbUi.rect(gfx, x + 10, fy, w - 20, footH - 2, footBg);
            WbUi.drawClipped(gfx, r, font, statusMsg, x + 16, fy + 4, w - 32, WbUi.c(statusField));
        }

        if (modal) {
            hideAllWidgets();
            skillBodyEditor.setFocused(false);
            prefabBodyEditor.setFocused(false);
            dialog.render(gfx, font, x, y, w, h, mx, my);
        }
    }

    // ========================================================================= Tab 1: Skills Directory Tree & Editor

    private void renderSkillsTab(P2SGfx gfx, WbUi.Regions regions, int x, int y, int w, int h, double mx, double my) {
        boolean narrow = w < 360;
        skillNarrowLayout = narrow;
        boolean showList = !narrow || !skillNarrowEditor;
        int listColW = narrow ? w : Math.min(246, Math.max(150, (int) (w * 0.36)));
        int edX = narrow ? x : x + listColW + 8;
        int edW = narrow ? w : w - listColW - 8;
        if (showList) {
            renderSkillList(gfx, regions, x, y, listColW, h, mx, my);
        }
        if (!narrow || skillNarrowEditor) {
            renderSkillEditor(gfx, regions, edX, y, edW, h, mx, my, narrow);
        }
    }

    private void renderSkillList(P2SGfx gfx, WbUi.Regions regions, int x, int y, int listColW, int h, double mx, double my) {
        WbUi.card(gfx, x, y, listColW, h, "panel", "line");
        int hdrH = 24;
        WbUi.cardHeader(gfx, x, y, listColW, hdrH);

        boolean canCreateSubdoc = !P2SBackport.isBlank(selectedSkillId) && !creatingSkill && !INDEX_SEL.equals(selectedSkillId);
        int subBtnW = 46;
        int skillBtnW = 40;
        int titleMaxW = Math.max(20, listColW - subBtnW - skillBtnW - 20);
        WbUi.drawClipped(gfx, regions, font, tr("screen.p2s.wb.settings.skills_list", skills.size()),
                x + 7, y + 8, titleMaxW, WbUi.c("text"));
        WbUi.button(gfx, regions, font, mx, my, x + listColW - subBtnW - 5, y + 4, subBtnW, 16,
                tr("screen.p2s.wb.settings.new_subdoc_short"), null, WbUi.ButtonStyle.SECONDARY,
                canCreateSubdoc, creatingSubdoc, P2SI18n.tr("screen.p2s.wb.settings.new_subdoc_tip"), this::beginCreateSubdoc);
        WbUi.button(gfx, regions, font, mx, my, x + listColW - subBtnW - skillBtnW - 8, y + 4, skillBtnW, 16,
                tr("screen.p2s.common.new"), WbIcons.Icon.PLUS, WbUi.ButtonStyle.PRIMARY,
                true, creatingSkill, P2SI18n.tr("screen.p2s.wb.settings.new_skill_tip"), this::beginCreateSkill);

        skillListX = x + 4;
        skillListY = y + hdrH + 4;
        skillListW = listColW - 8;
        int listFootH = 26;
        skillListH = Math.max(40, h - hdrH - listFootH - 10);

        List<SkillTreeRow> rows = buildSkillTreeRows();
        int rowH = 20;
        int gap = 2;
        int totalH = (Math.max(1, rows.size()) + 1) * (rowH + gap);
        skillMaxScroll = Math.max(0, totalH - skillListH);
        if (skillScroll > skillMaxScroll) skillScroll = skillMaxScroll;

        if (rows.isEmpty()) {
            int ey = skillListY + 6;
            for (String line : WbUi.wrapLines(font, tr("screen.p2s.wb.knowledge.skills_empty"), Math.max(40, skillListW - 12))) {
                if (ey + font.lineHeight > skillListY + skillListH) break;
                gfx.drawString(font, line, skillListX + 6, ey, WbUi.c("muted"), false);
                ey += font.lineHeight + 3;
            }
        }

        gfx.enableScissor(skillListX, skillListY, skillListX + skillListW, skillListY + skillListH);
        regions.pushClip(skillListX, skillListY, skillListW, skillListH);
        int ry = skillListY - skillScroll;
        if (ry + rowH >= skillListY && ry <= skillListY + skillListH) {
            renderIndexRow(gfx, regions, ry, rowH, mx, my);
        }
        ry += rowH + gap;
        for (SkillTreeRow r : rows) {
            if (ry + rowH >= skillListY && ry <= skillListY + skillListH) {
                renderSkillTreeRow(gfx, regions, r, ry, rowH, mx, my);
            }
            ry += rowH + gap;
        }
        regions.popClip();
        gfx.disableScissor();
        WbUi.drawScrollbar(gfx, skillListX + skillListW - 3, skillListY, skillListH, skillListH, totalH, skillScroll);

        // Footer: Activate | Delete / Hide / Cancel draft | Restore defaults
        int lfy = y + h - listFootH + 2;
        boolean drafting = creatingSkill || creatingSubdoc;
        boolean hasSkillSel = !drafting && !P2SBackport.isBlank(selectedSkillId) && !INDEX_SEL.equals(selectedSkillId);
        boolean editingSubdoc = hasSkillSel && !P2SBackport.isBlank(selectedSubdocPath);
        int restoreW = 20;
        int halfBtn = Math.max(30, (listColW - 18 - restoreW) / 2);
        WbUi.button(gfx, regions, font, mx, my, x + 5, lfy, halfBtn, 19,
                tr("screen.p2s.wb.settings.skill_activate"),
                WbIcons.Icon.CHECK, WbUi.ButtonStyle.ACCENT_OUTLINE, hasSkillSel && !selectedSkillId.equals(activeSkillId), false, null, () -> {
                    if (SkillStore.setActiveSkill(selectedSkillId)) {
                        refreshActiveSkill();
                        setStatus(tr("screen.p2s.config.skills.status.active_set", selectedSkillId), "success");
                    } else {
                        setStatus(tr("screen.p2s.config.skills.status.active_failed"), "danger");
                    }
                });
        int b2x = x + 9 + halfBtn;
        if (drafting) {
            WbUi.button(gfx, regions, font, mx, my, b2x, lfy, halfBtn, 19,
                    tr("screen.p2s.common.cancel"), WbIcons.Icon.CROSS, WbUi.ButtonStyle.GHOST, true, false,
                    P2SI18n.tr("screen.p2s.wb.knowledge.cancel_draft_tip"), this::cancelDraft);
        } else if (editingSubdoc) {
            boolean builtin = builtinSubdocs.contains(selectedSkillId + "/" + selectedSubdocPath);
            WbUi.button(gfx, regions, font, mx, my, b2x, lfy, halfBtn, 19,
                    tr(builtin ? "screen.p2s.wb.knowledge.hide_doc_short" : "screen.p2s.wb.settings.delete_subdoc_short"),
                    WbIcons.Icon.CROSS, WbUi.ButtonStyle.DANGER, true, false,
                    builtin ? P2SI18n.tr("screen.p2s.wb.knowledge.hide_tip") : null, this::confirmDeleteSubdoc);
        } else {
            boolean builtin = builtinSkills.contains(selectedSkillId);
            WbUi.button(gfx, regions, font, mx, my, b2x, lfy, halfBtn, 19,
                    tr(builtin ? "screen.p2s.wb.knowledge.btn_hide" : "screen.p2s.wb.settings.delete_skill_short"),
                    WbIcons.Icon.CROSS, WbUi.ButtonStyle.DANGER, hasSkillSel, false,
                    builtin ? P2SI18n.tr("screen.p2s.wb.knowledge.hide_tip") : null, this::confirmDeleteSkill);
        }
        WbUi.button(gfx, regions, font, mx, my, x + listColW - 5 - restoreW, lfy, restoreW, 19,
                "", WbIcons.Icon.UNDO, WbUi.ButtonStyle.SECONDARY, true, false,
                P2SI18n.tr("screen.p2s.wb.knowledge.restore_skills_tip"), this::confirmRestoreSkills);
    }

    /** Pinned first row: skills/INDEX.md, flagged when a line points at a missing doc. */
    private void renderIndexRow(P2SGfx gfx, WbUi.Regions regions, int ry, int rowH, double mx, double my) {
        boolean sel = INDEX_SEL.equals(selectedSkillId) && !creatingSkill && !creatingSubdoc;
        boolean hov = WbUi.isHovered(mx, my, skillListX, ry, skillListW - 5, rowH);
        if (sel) {
            WbUi.accentCard(gfx, skillListX, ry, skillListW - 5, rowH, "selected", "accent");
        } else if (hov) {
            WbUi.rect(gfx, skillListX, ry, skillListW - 5, rowH, WbUi.c("raised"));
        }
        String label = tr("screen.p2s.wb.knowledge.index_row");
        int broken = brokenIndexTargets(sel ? skillBodyEditor.getText() : SkillStore.readIndex()).size();
        String tag = broken > 0 ? String.valueOf(broken) : "";
        int tagW = tag.isEmpty() ? 0 : font.width(tag) + 10;
        WbUi.drawClipped(gfx, regions, font, label, skillListX + 6, ry + 6,
                Math.max(20, skillListW - 18 - tagW), sel ? WbUi.c("accent") : WbUi.c("text"));
        if (tagW > 0) {
            WbUi.pill(gfx, font, skillListX + skillListW - 9 - tagW, ry + 3, tag,
                    WbUi.c("danger"), WbUi.c("panel"), WbUi.c("danger"));
        }
        regions.addTooltip(skillListX, ry, skillListW - 5, rowH, P2SI18n.tr(broken > 0
                ? "screen.p2s.wb.knowledge.index_row_broken_tip" : "screen.p2s.wb.knowledge.index_row_tip", broken));
        regions.addClick(skillListX, ry, skillListW - 5, rowH, () -> requestSelectSkillDoc(INDEX_SEL, ""));
    }

    private static String subdocVfsPath(String skillId, String subPath) {
        String rel = subPath.startsWith("subdocs/") ? subPath : "subdocs/" + subPath;
        return "skills/" + skillId + "/" + rel;
    }

    private void renderSkillTreeRow(P2SGfx gfx, WbUi.Regions regions, SkillTreeRow r, int ry, int rowH, double mx, double my) {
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
                boolean builtin = builtinSkills.contains(r.skillId());
                String cntTxt = "(" + r.badgeCount() + ")";
                int cntW = r.badgeCount() > 0 ? font.width(cntTxt) + 4 : 0;
                String badge = tr(builtin ? "screen.p2s.wb.knowledge.badge_builtin" : "screen.p2s.wb.knowledge.badge_custom");
                int badgeW = rw >= 170 ? font.width(badge) + 12 : 0;
                String title = (isParentSkillActive ? "★ " : "") + r.pathOrLabel();
                gfx.drawString(font, WbUi.clip(font, title, Math.max(20, rw - 27 - cntW - badgeW)),
                        rx + 25, ry + 6, isParentSkillActive ? WbUi.c("accent") : WbUi.c("text"), false);
                int rightX = skillListX + skillListW - 6;
                if (cntW > 0) {
                    gfx.drawString(font, cntTxt, rightX - cntW, ry + 6, WbUi.c("faint"), false);
                }
                if (badgeW > 0) {
                    WbUi.pill(gfx, font, rightX - cntW - badgeW, ry + 3, badge,
                            WbUi.c(builtin ? "faint" : "info"), WbUi.c("panel"), WbUi.c("line"));
                }
                regions.addTooltip(skillListX, ry, skillListW - 5, rowH, P2SGameCompat.literal(
                        r.pathOrLabel() + " (" + r.skillId() + ") · " + badge
                                + (isParentSkillActive ? " · ★ " + tr("screen.p2s.wb.knowledge.active_skill") : "")));
                regions.addClick(skillListX, ry, skillListW - 5, rowH, () -> toggleSkillDir(r.skillId()));
                break;
            }
            case MAIN_DOC: {
                WbIcons.draw(gfx, WbIcons.Icon.FILE, rx + 4, ry + 5, isSel ? WbUi.c("accent") : WbUi.c("muted"));
                String lbl = (isSel && isSkillDirty() ? "● " : "") + "SKILL.md";
                gfx.drawString(font, lbl, rx + 16, ry + 6, isSel ? WbUi.c("accent") : WbUi.c("text"), false);
                regions.addClick(skillListX, ry, skillListW - 5, rowH, () -> requestSelectSkillDoc(r.skillId(), ""));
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
                String lbl = (isSel && isSkillDirty() ? "● " : "") + leaf;
                gfx.drawString(font, WbUi.clip(font, lbl, Math.max(20, rw - 20)),
                        rx + 16, ry + 6, isSel ? WbUi.c("accent") : WbUi.c("text"), false);
                boolean builtin = builtinSubdocs.contains(r.skillId() + "/" + r.pathOrLabel());
                regions.addTooltip(skillListX, ry, skillListW - 5, rowH,
                        P2SGameCompat.literal(r.skillId() + "/" + r.pathOrLabel() + " · "
                                + tr(builtin ? "screen.p2s.wb.knowledge.badge_builtin" : "screen.p2s.wb.knowledge.badge_custom")));
                regions.addClick(skillListX, ry, skillListW - 5, rowH, () -> requestSelectSkillDoc(r.skillId(), r.pathOrLabel()));
                break;
            }
        }
    }

    private void renderSkillEditor(P2SGfx gfx, WbUi.Regions regions, int edX, int y, int edW, int h,
                                   double mx, double my, boolean narrow) {
        WbUi.card(gfx, edX, y, edW, h, "panel", "line");
        int hdrH = 24;
        WbUi.cardHeader(gfx, edX, y, edW, hdrH);

        int hx = edX + 8;
        if (narrow) {
            WbUi.button(gfx, regions, font, mx, my, edX + 4, y + 4, 18, 16, "", WbIcons.Icon.BACK,
                    WbUi.ButtonStyle.GHOST, true, false, P2SI18n.tr("screen.p2s.common.back"),
                    () -> skillNarrowEditor = false);
            hx = edX + 26;
        }

        boolean nothing = !creatingSkill && !creatingSubdoc && P2SBackport.isBlank(selectedSkillId);
        if (nothing) {
            int ey = y + hdrH + 10;
            for (String line : WbUi.wrapLines(font, tr("screen.p2s.wb.knowledge.skills_select_hint"), Math.max(40, edW - 20))) {
                gfx.drawString(font, line, edX + 10, ey, WbUi.c("muted"), false);
                ey += font.lineHeight + 3;
            }
            return;
        }

        boolean dirty = isSkillDirty();
        String edTitle;
        if (creatingSkill) {
            edTitle = tr("screen.p2s.wb.settings.skill_new_title");
        } else if (creatingSubdoc) {
            edTitle = selectedSkillId + " / " + tr("screen.p2s.wb.settings.new_subdoc_title");
        } else if (isIndexSelected()) {
            edTitle = tr("screen.p2s.wb.knowledge.index_title");
        } else if (!P2SBackport.isBlank(selectedSubdocPath)) {
            edTitle = selectedSkillId + " / " + selectedSubdocPath;
        } else {
            edTitle = selectedSkillId + " / SKILL.md";
        }
        int saveW = 62;
        int saveX = edX + edW - saveW - 6;
        String badge = "";
        boolean builtin = false;
        if (!creatingSkill && !creatingSubdoc && !isIndexSelected() && edW >= 240) {
            builtin = P2SBackport.isBlank(selectedSubdocPath)
                    ? builtinSkills.contains(selectedSkillId)
                    : builtinSubdocs.contains(selectedSkillId + "/" + selectedSubdocPath);
            badge = tr(builtin ? "screen.p2s.wb.knowledge.badge_builtin" : "screen.p2s.wb.knowledge.badge_custom");
        }
        int badgeW = badge.isEmpty() ? 0 : font.width(badge) + 12;
        int titleX = hx;
        if (dirty) {
            gfx.drawString(font, "●", hx, y + 8, WbUi.c("warning"), false);
            regions.addTooltip(hx - 1, y + 6, 9, 12, P2SI18n.tr("screen.p2s.wb.knowledge.dirty_tip"));
            titleX += font.width("●") + 4;
        }
        WbUi.drawClipped(gfx, regions, font, edTitle, titleX, y + 8, Math.max(20, saveX - badgeW - 6 - titleX), WbUi.c("text"));
        if (badgeW > 0) {
            WbUi.pill(gfx, font, saveX - badgeW - 2, y + 5, badge,
                    WbUi.c(builtin ? "faint" : "info"), WbUi.c("panel"), WbUi.c("line"));
        }
        WbUi.button(gfx, regions, font, mx, my, saveX, y + 4, saveW, 16,
                tr("screen.p2s.common.save"),
                WbIcons.Icon.CHECK, WbUi.ButtonStyle.PRIMARY, canSaveSkill(), dirty,
                P2SI18n.tr("screen.p2s.wb.knowledge.save_tip"), () -> saveInlineSkill(null));

        int bodyTop = y + hdrH + 6;
        if (showsSkillMeta()) {
            if (edW >= 260) {
                int nHalf = (edW - 22) / 2;
                placeBox(gfx, skillNameBox, edX + 8, bodyTop, Math.max(40, nHalf), mx, my);
                placeBox(gfx, skillDescBox, edX + 14 + nHalf, bodyTop, Math.max(40, nHalf), mx, my);
                bodyTop += 24;
            } else {
                placeBox(gfx, skillNameBox, edX + 8, bodyTop, edW - 16, mx, my);
                bodyTop += 22;
                placeBox(gfx, skillDescBox, edX + 8, bodyTop, edW - 16, mx, my);
                bodyTop += 24;
            }
        } else if (creatingSubdoc) {
            String pathLbl = tr("screen.p2s.wb.settings.subdoc_path_label");
            int lblW = font.width(pathLbl) + 8;
            if (edW - 16 - lblW < 90) {
                lblW = 0;
            } else {
                gfx.drawString(font, pathLbl, edX + 8, bodyTop + 5, WbUi.c("faint"), false);
            }
            placeBox(gfx, subdocPathBox, edX + 8 + lblW, bodyTop, Math.max(40, edW - 16 - lblW), mx, my);
            bodyTop += 24;
        }

        if (isIndexSelected()) {
            List<String> broken = brokenIndexTargets(skillBodyEditor.getText());
            String hint = broken.isEmpty() ? tr("screen.p2s.wb.knowledge.index_hint")
                    : tr("screen.p2s.wb.knowledge.index_broken", broken.size(), String.join(", ", broken));
            int hintColor = WbUi.c(broken.isEmpty() ? "muted" : "danger");
            for (String line : WbUi.wrapLines(font, hint, Math.max(40, edW - 16))) {
                gfx.drawString(font, line, edX + 8, bodyTop, hintColor, false);
                bodyTop += font.lineHeight + 2;
            }
            bodyTop += 4;
        } else if (!creatingSkill && !creatingSubdoc && !P2SBackport.isBlank(selectedSubdocPath)
                && !SkillStore.isScriptSubdoc(selectedSubdocPath)
                && !SkillStore.indexMentions(subdocVfsPath(selectedSkillId, selectedSubdocPath))) {
            String hint = tr("screen.p2s.wb.knowledge.index_missing_doc");
            int hw = Math.max(40, edW - 16);
            WbUi.drawClipped(gfx, regions, font, hint, edX + 8, bodyTop + 1, hw, WbUi.c("warning"));
            regions.addClick(edX + 8, bodyTop - 1, Math.min(hw, font.width(hint)), font.lineHeight + 2,
                    () -> requestSelectSkillDoc(INDEX_SEL, ""));
            bodyTop += font.lineHeight + 6;
        }
        if (skillDiskChanged) {
            bodyTop += renderDiskBanner(gfx, regions, edX + 8, bodyTop, edW - 16, mx, my, skillDiskGone,
                    this::reloadSkillFromDisk, this::keepMineSkill);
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

    /** Non-blocking "changed on disk" banner with Reload / Keep mine. Returns the vertical space consumed. */
    private int renderDiskBanner(P2SGfx gfx, WbUi.Regions regions, int bx, int by, int bw, double mx, double my,
                                 boolean gone, Runnable onReload, Runnable onKeep) {
        int bh = 20;
        int bg = WbUi.isLiquidGlass() ? WbUi.glassFill(WbUi.c("inset"), 90, 150) : WbUi.c("inset");
        WbUi.box(gfx, bx, by, bw, bh, bg, WbUi.c("warning"));
        String keepTxt = tr("screen.p2s.wb.knowledge.btn_keep_mine");
        String reloadTxt = tr("screen.p2s.wb.knowledge.btn_reload");
        int keepW = font.width(keepTxt) + 12;
        int reloadW = font.width(reloadTxt) + 12;
        int textW = bw - keepW - reloadW - 18;
        if (textW < 40) {
            keepW = Math.max(24, (bw - 50) / 2);
            reloadW = keepW;
            textW = bw - keepW - reloadW - 18;
        }
        WbIcons.draw(gfx, WbIcons.Icon.WARNING, bx + 4, by + 5, WbUi.c("warning"));
        String msg = tr(gone ? "screen.p2s.wb.knowledge.disk_gone_banner" : "screen.p2s.wb.knowledge.disk_changed_banner");
        WbUi.drawClipped(gfx, regions, font, msg, bx + 16, by + 6, Math.max(10, textW - 6), WbUi.c("warning"));
        int kx = bx + bw - 3 - keepW;
        WbUi.button(gfx, regions, font, mx, my, kx, by + 2, keepW, 16, keepTxt, null,
                WbUi.ButtonStyle.GHOST, true, false, P2SI18n.tr("screen.p2s.wb.knowledge.keep_mine_tip"), onKeep);
        WbUi.button(gfx, regions, font, mx, my, kx - 3 - reloadW, by + 2, reloadW, 16, reloadTxt, null,
                WbUi.ButtonStyle.SECONDARY, true, false, P2SI18n.tr("screen.p2s.wb.knowledge.reload_tip"), onReload);
        return bh + 4;
    }

    // ========================================================================= Tab 2: Persistent Memory (grouped card flow)

    /** Knowledge-index pointers inside memory text, e.g. {@code skills/component-library/subdocs/roof-gable.md}. */
    private static final Pattern SKILL_LINK = Pattern.compile("skills/([a-z0-9][a-z0-9_-]{0,47})/([A-Za-z0-9_./-]+?\\.md)");
    private static final int MEM_SECTION_HEADER_H = 34;
    private static final int MEM_CARD_GAP = 6;

    private static final class MemLink {
        final String skillId;
        final String path;
        final String label;

        MemLink(String skillId, String path) {
            this.skillId = skillId;
            this.path = path;
            this.label = skillId + "/" + path;
        }
    }

    private static final class MemSection {
        final boolean global;
        final List<MemoryStore.MemoryEntry> all;
        final List<MemoryDisplayRow> rows;
        final int cap;
        /** Entries the prompt builder injects (most recently updated {@code cap}); identity-based. */
        final Set<MemoryStore.MemoryEntry> injected;
        /** Least recently updated entry when the bucket is exactly full: the next write evicts it. */
        final MemoryStore.MemoryEntry nextEvict;

        MemSection(boolean global, List<MemoryStore.MemoryEntry> all, List<MemoryDisplayRow> rows, int cap,
                   Set<MemoryStore.MemoryEntry> injected, MemoryStore.MemoryEntry nextEvict) {
            this.global = global;
            this.all = all;
            this.rows = rows;
            this.cap = cap;
            this.injected = injected;
            this.nextEvict = nextEvict;
        }
    }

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
        boolean memOn = P2SClientConfig.isPersistentMemoryEnabled();
        String query = memSearchBox.getValue().trim().toLowerCase(Locale.ROOT);
        int gCap = MemoryStore.clampCap(P2SClientConfig.getPersistentMemoryMaxGlobalEntries());
        int pCap = MemoryStore.clampCap(P2SClientConfig.getPersistentMemoryMaxProjectEntries());

        // ---- Row 1: enable switch (left) + New (right). Row 2: search.
        int cy = y;
        String newLbl = tr("screen.p2s.wb.knowledge.mem_new_btn");
        boolean iconNew = w < 240;
        int newW = iconNew ? 20 : font.width(newLbl) + 30;
        int toggleW = Math.max(60, Math.min(220, w - newW - 8));
        WbUi.drawToggle(gfx, regions, font, mx, my, x, cy, toggleW, 18,
                tr("screen.p2s.wb.settings.persistent_memory"), memOn,
                P2SGameCompat.literal(tr("screen.p2s.wb.knowledge.mem_toggle_status",
                        tr(memOn ? "screen.p2s.common.on" : "screen.p2s.common.off"))), () -> {
                    boolean next = !P2SClientConfig.isPersistentMemoryEnabled();
                    P2SClientConfig.setPersistentMemoryEnabled(next, true);
                    setStatus(tr("screen.p2s.wb.knowledge.mem_toggle_status",
                            tr(next ? "screen.p2s.common.on" : "screen.p2s.common.off")), "success");
                });
        WbUi.button(gfx, regions, font, mx, my, x + w - newW, cy, newW, 18,
                iconNew ? "" : newLbl, WbIcons.Icon.PLUS, WbUi.ButtonStyle.PRIMARY, true,
                addingMemory && memEditTarget == null,
                iconNew ? P2SI18n.tr("screen.p2s.wb.knowledge.mem_new_btn") : null,
                () -> openMemoryComposer(null, hasProject));
        cy += 24;
        placeBox(gfx, memSearchBox, x, cy, w, mx, my);
        cy += 24;

        // ---- Disabled banner: say plainly that nothing here reaches the agent right now.
        if (!memOn) {
            List<String> lines = WbUi.wrapLines(font, tr("screen.p2s.wb.knowledge.mem_off_banner"), Math.max(40, w - 16));
            int bh = 8 + lines.size() * (font.lineHeight + 2);
            WbUi.accentCard(gfx, x, cy, w, bh, "panel", "warning");
            int ly = cy + 5;
            for (String l : lines) {
                gfx.drawString(font, l, x + 8, ly, WbUi.c("warning"), false);
                ly += font.lineHeight + 2;
            }
            cy += bh + 6;
        }

        if (addingMemory) {
            cy += renderMemoryComposer(gfx, regions, x, cy, w, mx, my, hasProject) + 6;
        }

        MemSection gSec = buildMemSection(true, snap.globalEntries(), gCap, query);
        MemSection pSec = hasProject ? buildMemSection(false, snap.projectEntries(), pCap, query) : null;

        memListX = x;
        memListY = cy;
        memListW = w;
        memListH = Math.max(24, y + h - cy);
        int cardW = memListW - 8;

        int total = measureMemSection(gSec, cardW) + 10
                + (pSec == null ? MEM_SECTION_HEADER_H : measureMemSection(pSec, cardW));
        memMaxScroll = Math.max(0, total - memListH);
        memScroll = Math.max(0, Math.min(memScroll, memMaxScroll));

        gfx.enableScissor(memListX, memListY, memListX + memListW, memListY + memListH);
        regions.pushClip(memListX, memListY, memListW, memListH);
        long now = System.currentTimeMillis();
        int ry = memListY - memScroll;
        ry = drawMemSection(gfx, regions, gSec, ry, cardW, memOn, query, activeProjId, now, mx, my);
        ry += 10;
        if (pSec != null) {
            drawMemSection(gfx, regions, pSec, ry, cardW, memOn, query, activeProjId, now, mx, my);
        } else {
            gfx.drawString(font, WbUi.clip(font, tr("screen.p2s.wb.knowledge.mem_section_project_none"), cardW - 4),
                    memListX + 2, ry + 3, WbUi.c("text"), false);
            WbUi.hline(gfx, memListX + 2, ry + 15, cardW - 4, WbUi.c("line"));
            gfx.drawString(font, WbUi.clip(font, tr("screen.p2s.wb.knowledge.mem_no_project_list"), cardW - 4),
                    memListX + 2, ry + 21, WbUi.c("faint"), false);
        }
        regions.popClip();
        gfx.disableScissor();
        WbUi.drawScrollbar(gfx, memListX + memListW - 4, memListY, memListH, memListH, total, memScroll);
    }

    private MemSection buildMemSection(boolean global, List<MemoryStore.MemoryEntry> entries, int cap, String query) {
        List<MemoryStore.MemoryEntry> all = new ArrayList<>();
        List<MemoryDisplayRow> rows = new ArrayList<>();
        for (MemoryStore.MemoryEntry e : entries) {
            if (e == null) continue;
            all.add(e);
            if (matchesQuery(e, query)) {
                rows.add(new MemoryDisplayRow(global, e));
            }
        }
        List<MemoryStore.MemoryEntry> byRecency = new ArrayList<>(all);
        Collections.sort(byRecency, (a, b) -> Long.compare(memRecency(b), memRecency(a)));
        Set<MemoryStore.MemoryEntry> injected = Collections.newSetFromMap(new IdentityHashMap<MemoryStore.MemoryEntry, Boolean>());
        for (int i = 0; i < Math.min(cap, byRecency.size()); i++) {
            injected.add(byRecency.get(i));
        }
        MemoryStore.MemoryEntry nextEvict = all.size() == cap && !byRecency.isEmpty()
                ? byRecency.get(byRecency.size() - 1) : null;
        return new MemSection(global, all, rows, cap, injected, nextEvict);
    }

    private static long memRecency(MemoryStore.MemoryEntry e) {
        return e.updatedAt() > 0 ? e.updatedAt() : e.createdAt();
    }

    private int measureMemSection(MemSection s, int cardW) {
        if (s.rows.isEmpty()) {
            return MEM_SECTION_HEADER_H + 20;
        }
        int total = MEM_SECTION_HEADER_H;
        for (MemoryDisplayRow row : s.rows) {
            total += memCardHeight(row, cardW) + MEM_CARD_GAP;
        }
        return total;
    }

    private int drawMemSection(P2SGfx gfx, WbUi.Regions regions, MemSection s, int sy, int cardW, boolean memOn,
                               String query, String activeProjId, long now, double mx, double my) {
        int sx = memListX;
        String title = s.global
                ? tr("screen.p2s.wb.knowledge.mem_section_global")
                : tr("screen.p2s.wb.knowledge.mem_section_project", memProjectLabel(activeProjId));
        String count = tr("screen.p2s.wb.knowledge.mem_section_count", s.all.size(), s.cap);

        int clearW = 0;
        if (!s.rows.isEmpty()) {
            clearW = 18;
            final List<MemoryDisplayRow> targets = new ArrayList<>(s.rows);
            final boolean global = s.global;
            WbUi.button(gfx, regions, font, mx, my, sx + cardW - clearW, sy, clearW, 14, "", WbIcons.Icon.CROSS,
                    WbUi.ButtonStyle.GHOST, true, false,
                    P2SI18n.tr("screen.p2s.wb.knowledge.mem_section_clear_tip", targets.size()),
                    () -> confirmClearMemorySection(global, targets, activeProjId));
        }
        int countW = font.width(count);
        gfx.drawString(font, count, sx + cardW - clearW - 6 - countW, sy + 3, WbUi.c("muted"), false);
        gfx.drawString(font, WbUi.clip(font, title, Math.max(20, cardW - clearW - countW - 14)), sx + 2, sy + 3,
                WbUi.c("text"), false);

        int size = s.all.size();
        float ratio = s.cap <= 0 ? 0f : Math.min(1f, size / (float) s.cap);
        String barCol = size >= s.cap ? "danger" : ratio >= 0.75f ? "warning" : "accent";
        WbUi.drawProgressBar(gfx, sx + 2, sy + 14, cardW - 4, 5, ratio, WbUi.c(barCol));

        String status;
        String statusCol;
        if (!memOn) {
            status = tr("screen.p2s.wb.knowledge.mem_not_injected_off");
            statusCol = "warning";
        } else if (size > s.cap) {
            status = tr("screen.p2s.wb.knowledge.mem_over_cap_status", size - s.cap);
            statusCol = "warning";
        } else if (s.nextEvict != null) {
            status = tr("screen.p2s.wb.knowledge.mem_full_next", memDisplayName(s.nextEvict));
            statusCol = "warning";
        } else if (ratio >= 0.75f) {
            status = tr("screen.p2s.wb.knowledge.mem_near_full");
            statusCol = "warning";
        } else {
            status = tr("screen.p2s.wb.knowledge.mem_injected");
            statusCol = "muted";
        }
        gfx.drawString(font, WbUi.clip(font, status, cardW - 4), sx + 2, sy + 23, WbUi.c(statusCol), false);

        int ry = sy + MEM_SECTION_HEADER_H;
        if (s.rows.isEmpty()) {
            String t = query.isEmpty()
                    ? tr("screen.p2s.wb.knowledge.mem_section_empty")
                    : tr("screen.p2s.wb.knowledge.mem_section_no_match");
            gfx.drawString(font, WbUi.clip(font, t, cardW - 8), sx + 6, ry + 4, WbUi.c("faint"), false);
            return ry + 20;
        }
        for (MemoryDisplayRow row : s.rows) {
            int ch = memCardHeight(row, cardW);
            if (ry + ch >= memListY && ry <= memListY + memListH) {
                renderMemoryCard(gfx, regions, row, s, sx, ry, cardW, ch, memOn, now, mx, my, activeProjId);
            }
            ry += ch + MEM_CARD_GAP;
        }
        return ry;
    }

    private int memCardHeight(MemoryDisplayRow row, int cardW) {
        int lines = memWrap(row.entry.text(), cardW - 14).size();
        int h = 20 + lines * (font.lineHeight + 2) + 4;
        if (!memLinks(row.entry.text()).isEmpty()) {
            h += 16;
        }
        return h;
    }

    private void renderMemoryCard(P2SGfx gfx, WbUi.Regions regions, MemoryDisplayRow row, MemSection s,
                                  int cx, int cy, int cw, int ch, boolean memOn, long now,
                                  double mx, double my, String activeProjId) {
        MemoryStore.MemoryEntry e = row.entry;
        boolean editing = addingMemory && memEditTarget != null && memEditTarget.global == row.global
                && sameMemory(memEditTarget.entry, e);
        boolean hov = WbUi.isHovered(mx, my, cx, cy, cw, ch);
        if (editing) {
            WbUi.accentCard(gfx, cx, cy, cw, ch, "raised", "accent");
        } else {
            WbUi.box(gfx, cx, cy, cw, ch, hov ? WbUi.c("raised") : WbUi.c("inset"), hov ? WbUi.c("focus") : WbUi.c("line"));
        }

        int bw = 16;
        int delX = cx + cw - bw - 3;
        int editX = delX - bw - 2;
        WbUi.button(gfx, regions, font, mx, my, editX, cy + 3, bw, 14, "", WbIcons.Icon.EDIT, WbUi.ButtonStyle.GHOST,
                true, editing, P2SI18n.tr("screen.p2s.wb.knowledge.mem_edit_tip"),
                () -> openMemoryComposer(row, !P2SBackport.isBlank(activeProjId)));
        WbUi.button(gfx, regions, font, mx, my, delX, cy + 3, bw, 14, "", WbIcons.Icon.CROSS, WbUi.ButtonStyle.GHOST,
                true, false, P2SI18n.tr("screen.p2s.wb.knowledge.mem_del_tip"),
                () -> confirmDeleteMemory(row, activeProjId));

        // Header: key · source · time, plus a status tag when the entry is not (or soon not) in the prompt.
        int hx = cx + 6;
        int hy = cy + 6;
        int hLimit = editX - 4;
        String tag = null;
        if (memOn && !s.injected.contains(e)) {
            tag = tr("screen.p2s.wb.knowledge.mem_tag_over_cap");
        } else if (s.nextEvict == e) {
            tag = tr("screen.p2s.wb.knowledge.mem_tag_next_evict");
        }
        if (tag != null) {
            int tw = font.width(tag) + 8;
            if (hLimit - tw - hx > 40) {
                WbUi.pill(gfx, font, hLimit - tw, cy + 3, tag, WbUi.c("warning"), WbUi.c("panel"), WbUi.c("warning"));
                hLimit -= tw + 4;
            }
        }
        String meta = memSourceLabel(e.source()) + (e.updatedAt() > 0 ? " · " + relTime(now, e.updatedAt()) : "");
        int metaW = font.width(meta);
        if (!P2SBackport.isBlank(e.key())) {
            int keyMax = Math.max(20, hLimit - hx - metaW - 10);
            String k = WbUi.clip(font, e.key(), keyMax);
            gfx.drawString(font, k, hx, hy, WbUi.c("accent"), false);
            if (font.width(e.key()) > keyMax) {
                regions.addTooltip(hx, hy - 2, font.width(k), 12, P2SGameCompat.literal(e.key()));
            }
            hx += font.width(k) + 6;
        }
        gfx.drawString(font, WbUi.clip(font, meta, Math.max(10, hLimit - hx)), hx, hy, WbUi.c("faint"), false);

        // Body: full text, wrapped — nothing hidden behind a tooltip.
        int ty = cy + 20;
        int lh = font.lineHeight + 2;
        for (String line : memWrap(e.text(), cw - 14)) {
            gfx.drawString(font, line, cx + 7, ty, WbUi.c("text"), false);
            ty += lh;
        }

        // Knowledge links: open the referenced skill doc; flag pointers whose target is gone.
        List<MemLink> links = memLinks(e.text());
        if (!links.isEmpty()) {
            int lx = cx + 6;
            int ly = ty + 1;
            for (MemLink l : links) {
                int maxW = cx + cw - 6 - lx;
                if (maxW < 40) break;
                boolean ok = memLinkExists(l);
                String shown = WbUi.clip(font, (ok ? "↗ " : "⚠ ") + l.label, maxW - 8);
                int pw = font.width(shown) + 8;
                boolean linkHov = WbUi.isHovered(mx, my, lx, ly, pw, 13);
                int col = WbUi.c(ok ? (linkHov ? "focus" : "accent") : "danger");
                WbUi.pill(gfx, font, lx, ly, shown, col, WbUi.c("panel"), col);
                final MemLink fl = l;
                if (ok) {
                    regions.addClick(lx, ly, pw, 13, () -> openSkillLink(fl));
                    regions.addTooltip(lx, ly, pw, 13, P2SGameCompat.literal(tr("screen.p2s.wb.knowledge.mem_link_tip", "skills/" + l.label)));
                } else {
                    regions.addTooltip(lx, ly, pw, 13, P2SGameCompat.literal(tr("screen.p2s.wb.knowledge.mem_link_missing", "skills/" + l.label)));
                }
                lx += pw + 4;
            }
        }
    }

    private int renderMemoryComposer(P2SGfx gfx, WbUi.Regions regions, int x, int cy, int w, double mx, double my,
                                     boolean hasProject) {
        String val = memValueBox.getValue();
        int innerW = w - 16;
        List<String> preview = Collections.emptyList();
        if (font.width(val) > innerW - 10) {
            preview = WbUi.wrapLines(font, val, innerW - 4);
            if (preview.size() > 5) {
                preview = new ArrayList<>(preview.subList(0, 5));
                preview.set(4, preview.get(4) + " …");
            }
        }
        int lh = font.lineHeight + 1;
        boolean narrow = w < 300;
        int h = 6 + 18 + (narrow ? 22 : 0) + 4 + 18 + 4 + 18 + (preview.isEmpty() ? 0 : 4 + preview.size() * lh) + 6 + 18 + 6;
        WbUi.accentCard(gfx, x, cy, w, h, "panel", "accent");

        int yy = cy + 6;
        int segW = 130;
        String title = memEditTarget == null
                ? tr("screen.p2s.wb.knowledge.mem_composer_new")
                : tr("screen.p2s.wb.knowledge.mem_composer_edit");
        gfx.drawString(font, WbUi.clip(font, title, narrow ? innerW : innerW - segW - 8), x + 8, yy + 5, WbUi.c("text"), false);
        WbUi.drawSegmented(gfx, regions, font, mx, my,
                narrow ? x + 8 : x + w - 8 - segW, narrow ? yy + 22 : yy, narrow ? innerW : segW, 18,
                P2SBackport.listOf(tr("screen.p2s.wb.knowledge.scope_global"), tr("screen.p2s.wb.knowledge.scope_project")),
                addMemoryGlobal ? 0 : 1, idx -> {
                    if (idx == 1 && !hasProject) {
                        setStatus(tr("screen.p2s.wb.knowledge.mem_project_required"), "warning");
                        return;
                    }
                    addMemoryGlobal = idx == 0;
                });
        yy += 18 + (narrow ? 22 : 0) + 4;
        placeBox(gfx, memKeyBox, x + 8, yy, innerW, mx, my);
        yy += 22;
        placeBox(gfx, memValueBox, x + 8, yy, innerW, mx, my);
        yy += 18;
        if (!preview.isEmpty()) {
            yy += 4;
            for (String line : preview) {
                gfx.drawString(font, line, x + 10, yy, WbUi.c("muted"), false);
                yy += lh;
            }
        }
        yy += 6;

        String saveLbl = tr("screen.p2s.common.save");
        String cancelLbl = tr("screen.p2s.wb.cancel");
        int saveW = font.width(saveLbl) + 28;
        int cancelW = font.width(cancelLbl) + 14;
        boolean canSave = !val.trim().isEmpty();
        WbUi.button(gfx, regions, font, mx, my, x + w - 8 - saveW, yy, saveW, 18, saveLbl, WbIcons.Icon.CHECK,
                WbUi.ButtonStyle.PRIMARY, canSave, false, null, () -> submitAddMemory(memSnapProj));
        WbUi.button(gfx, regions, font, mx, my, x + w - 12 - saveW - cancelW, yy, cancelW, 18, cancelLbl, null,
                WbUi.ButtonStyle.GHOST, true, false, null, this::closeMemoryComposer);
        String counter = tr("screen.p2s.wb.knowledge.mem_count_chars", val.trim().length(), MemoryStore.MAX_ENTRY_TEXT_LENGTH)
                + "  ·  " + tr("screen.p2s.wb.knowledge.mem_composer_hint");
        gfx.drawString(font, WbUi.clip(font, counter, Math.max(10, w - 28 - saveW - cancelW)), x + 8, yy + 5,
                WbUi.c("faint"), false);
        return h;
    }

    private void openMemoryComposer(MemoryDisplayRow row, boolean hasProject) {
        addingMemory = true;
        memEditTarget = row;
        if (row != null) {
            memKeyBox.setValue(row.entry.key());
            memValueBox.setValue(row.entry.text());
            addMemoryGlobal = row.global;
        } else {
            memKeyBox.setValue("");
            memValueBox.setValue("");
            if (!hasProject) {
                addMemoryGlobal = true;
            }
        }
        unfocusBoxes();
        P2SWidgetCompat.setFocused(memValueBox, true);
    }

    private void closeMemoryComposer() {
        addingMemory = false;
        memEditTarget = null;
        unfocusBoxes();
    }

    private String memProjectLabel(String projectId) {
        String name = ClientSessionState.getProjectName();
        return P2SBackport.isBlank(name) ? (projectId == null ? "" : projectId) : name;
    }

    private String memDisplayName(MemoryStore.MemoryEntry e) {
        return !P2SBackport.isBlank(e.key()) ? e.key() : WbUi.clip(font, e.text(), 120);
    }

    private static boolean sameMemory(MemoryStore.MemoryEntry a, MemoryStore.MemoryEntry b) {
        if (a == null || b == null) return false;
        if (!P2SBackport.isBlank(a.key()) || !P2SBackport.isBlank(b.key())) {
            return a.key().equalsIgnoreCase(b.key());
        }
        return a.text() != null && a.text().equals(b.text());
    }

    private static String memSourceLabel(String source) {
        if (MemoryStore.SOURCE_AGENT.equals(source)) return tr("screen.p2s.wb.knowledge.mem_src_agent");
        if (MemoryStore.SOURCE_USER.equals(source)) return tr("screen.p2s.wb.knowledge.mem_src_user");
        if (MemoryStore.SOURCE_AUTO.equals(source)) return tr("screen.p2s.wb.knowledge.mem_src_auto");
        return tr("screen.p2s.wb.knowledge.mem_src_unknown");
    }

    private List<String> memWrap(String text, int width) {
        if (width != memWrapWidth || memWrapCache.size() > 512) {
            memWrapCache.clear();
            memWrapWidth = width;
        }
        String t = text == null ? "" : text;
        List<String> cached = memWrapCache.get(t);
        if (cached == null) {
            cached = WbUi.wrapLines(font, t, width);
            memWrapCache.put(t, cached);
        }
        return cached;
    }

    private static List<MemLink> memLinks(String text) {
        List<MemLink> out = new ArrayList<>();
        if (text == null || text.indexOf("skills/") < 0) {
            return out;
        }
        Matcher m = SKILL_LINK.matcher(text);
        while (m.find() && out.size() < 4) {
            out.add(new MemLink(m.group(1), m.group(2)));
        }
        return out;
    }

    private boolean memLinkExists(MemLink l) {
        long rev = SkillStore.revision();
        if (rev != memLinkRev) {
            memLinkCache.clear();
            memLinkRev = rev;
        }
        Boolean v = memLinkCache.get(l.label);
        if (v == null) {
            boolean ok;
            try {
                ok = "SKILL.md".equalsIgnoreCase(l.path)
                        ? SkillStore.readSkill(l.skillId) != null
                        : SkillStore.readSubdoc(l.skillId, l.path) != null;
            } catch (RuntimeException ex) {
                ok = false;
            }
            v = ok;
            memLinkCache.put(l.label, v);
        }
        return v;
    }

    private void openSkillLink(MemLink l) {
        String sub = "SKILL.md".equalsIgnoreCase(l.path) ? "" : l.path;
        activeTab = SubTab.SKILLS;
        clearStatus();
        refreshSkillLists();
        requestSelectSkillDoc(l.skillId, sub);
    }

    private static String relTime(long now, long then) {
        long d = Math.max(0L, now - then) / 1000L;
        if (d < 60) return tr("screen.p2s.wb.knowledge.rel_now");
        if (d < 3600) return tr("screen.p2s.wb.knowledge.rel_min", d / 60);
        if (d < 86400) return tr("screen.p2s.wb.knowledge.rel_hour", d / 3600);
        return tr("screen.p2s.wb.knowledge.rel_day", d / 86400);
    }

    private void confirmDeleteMemory(MemoryDisplayRow row, String activeProjId) {
        MemoryStore.MemoryEntry e = row.entry;
        String keyOrText = !P2SBackport.isBlank(e.key()) ? e.key() : e.text();
        String shown = (P2SBackport.isBlank(e.key()) ? "" : "[" + e.key() + "] ") + e.text();
        confirm(tr("screen.p2s.wb.knowledge.confirm_delete_title"),
                tr("screen.p2s.wb.knowledge.mem_del_msg", shown),
                WbUi.ConfirmDialog.choice(tr("screen.p2s.common.delete"), WbUi.ButtonStyle.DANGER, () -> {
                    boolean removed = row.global
                            ? MemoryStore.removeGlobal(null, keyOrText)
                            : MemoryStore.removeProject(null, activeProjId, keyOrText);
                    seenMemRev = Long.MIN_VALUE;
                    if (memEditTarget != null && memEditTarget.global == row.global && sameMemory(memEditTarget.entry, e)) {
                        closeMemoryComposer();
                    }
                    if (removed) {
                        setStatus(tr("screen.p2s.wb.settings.mem_removed"), "success");
                    } else {
                        setStatus(tr("screen.p2s.wb.knowledge.delete_failed", WbUi.clip(font, keyOrText, 120)), "danger");
                    }
                }),
                cancelChoice());
    }

    private void confirmClearMemorySection(boolean global, List<MemoryDisplayRow> targets, String activeProjId) {
        if (targets == null || targets.isEmpty()) {
            return;
        }
        final List<MemoryDisplayRow> list = new ArrayList<>(targets);
        String q = memSearchBox.getValue().trim();
        String scope = global
                ? tr("screen.p2s.wb.knowledge.mem_section_global")
                : tr("screen.p2s.wb.knowledge.mem_section_project", memProjectLabel(activeProjId));
        String msg = q.isEmpty()
                ? tr("screen.p2s.wb.knowledge.mem_clear_msg", list.size(), scope)
                : tr("screen.p2s.wb.knowledge.mem_clear_msg_query", list.size(), scope, q);
        confirm(tr("screen.p2s.wb.knowledge.confirm_delete_title"), msg,
                WbUi.ConfirmDialog.choice(tr("screen.p2s.wb.knowledge.mem_clear_btn", list.size()), WbUi.ButtonStyle.DANGER, () -> {
                    int removed = 0;
                    for (MemoryDisplayRow row : list) {
                        MemoryStore.MemoryEntry e = row.entry;
                        String keyOrText = !P2SBackport.isBlank(e.key()) ? e.key() : e.text();
                        boolean ok = row.global
                                ? MemoryStore.removeGlobal(null, keyOrText)
                                : MemoryStore.removeProject(null, activeProjId, keyOrText);
                        if (ok) removed++;
                    }
                    seenMemRev = Long.MIN_VALUE;
                    if (memEditTarget != null && memEditTarget.global == global) {
                        closeMemoryComposer();
                    }
                    setStatus(tr("screen.p2s.wb.knowledge.mem_cleared_n", removed), removed > 0 ? "success" : "warning");
                }),
                cancelChoice());
    }

    /** Saves the composer: adds a new memory, or edits / moves {@link #memEditTarget} in place. */
    private void submitAddMemory(String activeProjId) {
        String key = memKeyBox.getValue().trim();
        String val = memValueBox.getValue().trim();
        if (val.isEmpty()) {
            unfocusBoxes();
            P2SWidgetCompat.setFocused(memValueBox, true);
            setStatus(tr("screen.p2s.wb.knowledge.mem_need_value"), "warning");
            return;
        }
        if (!addMemoryGlobal && P2SBackport.isBlank(activeProjId)) {
            setStatus(tr("screen.p2s.wb.knowledge.mem_project_required"), "warning");
            return;
        }
        int cap = addMemoryGlobal
                ? P2SClientConfig.getPersistentMemoryMaxGlobalEntries()
                : P2SClientConfig.getPersistentMemoryMaxProjectEntries();
        MemoryDisplayRow target = memEditTarget;
        boolean existed = target != null || memoryExists(addMemoryGlobal, key, val);
        MemoryStore.UpsertResult res;
        if (target != null) {
            res = MemoryStore.editEntry(null, target.global, activeProjId, target.entry,
                    addMemoryGlobal, activeProjId, key, val, cap, MemoryStore.SOURCE_USER);
        } else {
            res = addMemoryGlobal
                    ? MemoryStore.upsertGlobal(null, key, val, cap, MemoryStore.SOURCE_USER)
                    : MemoryStore.upsertProject(null, activeProjId, key, val, cap, MemoryStore.SOURCE_USER);
        }
        seenMemRev = Long.MIN_VALUE;
        if (res != null && res.ok()) {
            boolean moved = target != null && target.global != addMemoryGlobal;
            memKeyBox.setValue("");
            memValueBox.setValue("");
            closeMemoryComposer();
            String k = res.key();
            String msg;
            String field = "success";
            if ("unchanged".equals(res.status())) {
                msg = tr("screen.p2s.wb.knowledge.mem_unchanged", k);
                field = "muted";
            } else {
                msg = tr(existed ? "screen.p2s.wb.knowledge.mem_updated" : "screen.p2s.wb.knowledge.mem_added", k);
                if (moved) {
                    msg += tr("screen.p2s.wb.knowledge.mem_moved", addMemoryGlobal
                            ? tr("screen.p2s.wb.knowledge.scope_global") : tr("screen.p2s.wb.knowledge.scope_project"));
                }
            }
            List<?> evicted = res.evicted();
            int n = evicted == null ? 0 : evicted.size();
            if (n > 0) {
                msg += tr("screen.p2s.wb.knowledge.mem_evicted", n, MemoryStore.clampCap(cap));
                field = "warning";
            }
            setStatus(msg, field);
        } else {
            setStatus(res != null && !P2SBackport.isBlank(res.error())
                    ? storeError(res.error())
                    : tr("screen.p2s.wb.knowledge.mem_save_failed"), "danger");
        }
    }

    private boolean memoryExists(boolean global, String key, String val) {
        if (memSnap == null) {
            return false;
        }
        List<MemoryStore.MemoryEntry> list = global ? memSnap.globalEntries() : memSnap.projectEntries();
        for (MemoryStore.MemoryEntry e : list) {
            if (e == null) continue;
            if (!P2SBackport.isBlank(key) && key.equalsIgnoreCase(e.key())) return true;
            if (e.text() != null && e.text().trim().equalsIgnoreCase(val)) return true;
        }
        return false;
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
            // Only auto-open SKILL.md when that cannot discard anything.
            if (!skillId.equals(selectedSkillId) && !isSkillDirty() && !creatingSkill && !creatingSubdoc) {
                loadSkillDoc(skillId, "", false);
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

    /** Refreshes the skill list, subdoc tree, built-in markers and active skill. Never touches the editor. */
    private void refreshSkillLists() {
        skills = SkillStore.listSkills();
        subdocCache.clear();
        builtinSkills.clear();
        builtinSubdocs.clear();
        for (SkillStore.SkillMeta meta : skills) {
            List<SkillStore.SubdocMeta> docs = SkillStore.listSubdocs(meta.id());
            subdocCache.put(meta.id(), docs);
            if (SkillStore.isDefaultSkill(meta.id())) {
                builtinSkills.add(meta.id());
            }
            for (SkillStore.SubdocMeta sd : docs) {
                if (SkillStore.isDefaultSubdoc(meta.id(), sd.path())) {
                    builtinSubdocs.add(meta.id() + "/" + sd.path());
                }
            }
        }
        refreshActiveSkill();
    }

    private boolean skillExists(String id) {
        if (P2SBackport.isBlank(id)) return false;
        for (SkillStore.SkillMeta s : skills) {
            if (s.id().equals(id)) return true;
        }
        return false;
    }

    /** Picks a document when nothing valid is selected; never replaces a dirty editor or an open draft. */
    private void ensureSkillSelection() {
        if (creatingSkill || creatingSubdoc) return;
        if (INDEX_SEL.equals(selectedSkillId)) return;
        if (skillExists(selectedSkillId)) return;
        if (isSkillDirty()) return;
        if (skills.isEmpty()) {
            clearSkillDoc();
            return;
        }
        String pick = skillExists(activeSkillId) ? activeSkillId : skills.get(0).id();
        loadSkillDoc(pick, "", false);
    }

    /** Detects on-disk changes of the open document (e.g. agent writes): reload when clean, banner when dirty. */
    private void checkSkillDocOnDisk() {
        if (creatingSkill || creatingSubdoc || P2SBackport.isBlank(selectedSkillId)) return;
        String sig = readSkillDiskSig(selectedSkillId, selectedSubdocPath);
        if (Objects.equals(sig, skillDiskSig)) return;
        if (isSkillDirty()) {
            skillDiskChanged = true;
            skillDiskGone = sig == null;
            return;
        }
        String label = currentSkillDocLabel();
        if (sig == null) {
            if (!P2SBackport.isBlank(selectedSubdocPath) && skillExists(selectedSkillId)) {
                loadSkillDoc(selectedSkillId, "", false);
            } else {
                clearSkillDoc();
                ensureSkillSelection();
            }
        } else {
            loadSkillDoc(selectedSkillId, selectedSubdocPath, true);
        }
        setStatus(tr("screen.p2s.wb.knowledge.reloaded_from_disk", label), "muted");
    }

    private static String readSkillDiskSig(String id, String subPath) {
        if (P2SBackport.isBlank(id)) return null;
        if (INDEX_SEL.equals(id)) return SkillStore.readIndex();
        if (P2SBackport.isBlank(subPath)) {
            SkillStore.SkillDocument doc = SkillStore.readSkill(id);
            if (doc == null) return null;
            return doc.meta().name() + "\u0000" + doc.meta().description() + "\u0000" + (doc.body() == null ? "" : doc.body());
        }
        SkillStore.SubdocDocument sub = SkillStore.readSubdoc(id, subPath);
        return sub == null ? null : (sub.body() == null ? "" : sub.body());
    }

    private void requestSelectSkillDoc(String id, String subPath) {
        String sp = subPath == null ? "" : subPath;
        if (!creatingSkill && !creatingSubdoc && Objects.equals(id, selectedSkillId) && sp.equals(selectedSubdocPath)) {
            skillNarrowEditor = true;
            return;
        }
        guardSkill(() -> {
            loadSkillDoc(id, sp, false);
            skillNarrowEditor = true;
        });
    }

    /** Unconditionally loads a document into the editor and resets the dirty baseline + disk snapshot. */
    private void loadSkillDoc(String id, String subdocPath, boolean preserveView) {
        creatingSkill = false;
        creatingSubdoc = false;
        skillDiskChanged = false;
        skillDiskGone = false;
        selectedSkillId = id == null ? "" : id;
        selectedSubdocPath = subdocPath == null ? "" : subdocPath;
        if (P2SBackport.isBlank(selectedSkillId)) {
            clearSkillDoc();
            return;
        }
        if (isIndexSelected()) {
            String body = SkillStore.readIndex();
            setEditorText(skillBodyEditor, body, preserveView);
            skillDiskSig = body;
            markSkillBaseline();
            return;
        }
        expandedSkills.add(selectedSkillId);
        expandedFolders.add(selectedSkillId + "/subdocs");
        expandedFolders.add(selectedSkillId + "/docs");
        if (P2SBackport.isBlank(selectedSubdocPath)) {
            SkillStore.SkillDocument doc = SkillStore.readSkill(selectedSkillId);
            if (doc == null) {
                clearSkillDoc();
                return;
            }
            String body = doc.body() == null ? "" : doc.body();
            skillNameBox.setValue(doc.meta().name());
            skillDescBox.setValue(doc.meta().description());
            setEditorText(skillBodyEditor, body, preserveView);
            skillDiskSig = doc.meta().name() + "\u0000" + doc.meta().description() + "\u0000" + body;
        } else {
            SkillStore.SubdocDocument sub = SkillStore.readSubdoc(selectedSkillId, selectedSubdocPath);
            if (sub == null) {
                loadSkillDoc(selectedSkillId, "", false);
                return;
            }
            String body = sub.body() == null ? "" : sub.body();
            setEditorText(skillBodyEditor, body, preserveView);
            skillDiskSig = body;
        }
        markSkillBaseline();
    }

    private static void setEditorText(P2SMultiLineTextEditor editor, String text, boolean preserveView) {
        if (preserveView) {
            editor.setTextPreservingView(text);
        } else {
            editor.setText(text);
        }
    }

    private void markSkillBaseline() {
        skillBaseText = skillBodyEditor.getText();
        skillBaseName = skillNameBox.getValue();
        skillBaseDesc = skillDescBox.getValue();
    }

    private void clearSkillDoc() {
        creatingSkill = false;
        creatingSubdoc = false;
        selectedSkillId = "";
        selectedSubdocPath = "";
        skillNameBox.setValue("");
        skillDescBox.setValue("");
        skillBodyEditor.setText("");
        skillDiskSig = null;
        skillDiskChanged = false;
        skillDiskGone = false;
        markSkillBaseline();
    }

    private boolean showsSkillMeta() {
        return creatingSkill
                || (!creatingSubdoc && P2SBackport.isBlank(selectedSubdocPath) && !P2SBackport.isBlank(selectedSkillId)
                && !isIndexSelected());
    }

    private boolean isIndexSelected() {
        return !creatingSkill && !creatingSubdoc && INDEX_SEL.equals(selectedSkillId);
    }

    /** Index lines whose target doc does not exist; recomputed when the text or the store changes. */
    private List<String> brokenIndexTargets(String text) {
        String key = SkillStore.revision() + "\u0000" + text;
        if (!key.equals(indexCheckText)) {
            indexCheckText = key;
            List<String> broken = new ArrayList<>();
            for (String line : text.split("\n")) {
                String target = SkillStore.indexLineTarget(line);
                if (target != null && !SkillStore.skillDocExists(target) && !broken.contains(target)) {
                    broken.add(target);
                }
            }
            indexBroken = broken;
        }
        return indexBroken;
    }

    private boolean isSkillDirty() {
        if (!creatingSkill && !creatingSubdoc && P2SBackport.isBlank(selectedSkillId)) {
            return false;
        }
        if (!skillBodyEditor.getText().equals(skillBaseText)) {
            return true;
        }
        return showsSkillMeta()
                && (!skillNameBox.getValue().equals(skillBaseName) || !skillDescBox.getValue().equals(skillBaseDesc));
    }

    private boolean canSaveSkill() {
        if (isIndexSelected()) {
            return true;
        }
        if (creatingSubdoc) {
            return !subdocPathBox.getValue().trim().isEmpty();
        }
        if (creatingSkill || P2SBackport.isBlank(selectedSubdocPath)) {
            return !skillNameBox.getValue().trim().isEmpty() && (creatingSkill || !P2SBackport.isBlank(selectedSkillId));
        }
        return !P2SBackport.isBlank(selectedSkillId);
    }

    private String currentSkillDocLabel() {
        if (creatingSkill) {
            String n = skillNameBox.getValue().trim();
            return n.isEmpty() ? tr("screen.p2s.wb.settings.skill_new_title") : n;
        }
        if (creatingSubdoc) {
            return selectedSkillId + "/" + normalizeUiSubdocPath(subdocPathBox.getValue());
        }
        if (isIndexSelected()) {
            return SkillStore.INDEX_FILE_NAME;
        }
        return selectedSkillId + "/" + (P2SBackport.isBlank(selectedSubdocPath) ? "SKILL.md" : selectedSubdocPath);
    }

    private void discardSkillEdits() {
        if (creatingSkill || creatingSubdoc) {
            cancelDraft();
            return;
        }
        if (P2SBackport.isBlank(selectedSkillId) || readSkillDiskSig(selectedSkillId, selectedSubdocPath) == null) {
            clearSkillDoc();
            ensureSkillSelection();
            return;
        }
        loadSkillDoc(selectedSkillId, selectedSubdocPath, true);
    }

    private void reloadSkillFromDisk() {
        String label = currentSkillDocLabel();
        discardSkillEdits();
        setStatus(tr("screen.p2s.wb.knowledge.reloaded_from_disk", label), "muted");
    }

    private void keepMineSkill() {
        skillDiskChanged = false;
        skillDiskGone = false;
        // The user explicitly chose their version; acknowledge the current disk state so saving won't re-prompt.
        skillDiskSig = readSkillDiskSig(selectedSkillId, selectedSubdocPath);
    }

    private void beginCreateSkill() {
        if (creatingSkill) {
            return;
        }
        guardSkill(() -> {
            draftPrevSkillId = selectedSkillId;
            draftPrevSubdoc = selectedSubdocPath;
            creatingSkill = true;
            creatingSubdoc = false;
            skillDiskChanged = false;
            selectedSkillId = "";
            selectedSubdocPath = "";
            skillNameBox.setValue("");
            skillDescBox.setValue("");
            skillBodyEditor.setText(tr("screen.p2s.wb.knowledge.skill_template"));
            markSkillBaseline();
            skillNarrowEditor = true;
            unfocusBoxes();
            P2SWidgetCompat.setFocused(skillNameBox, true);
        });
    }

    private void beginCreateSubdoc() {
        if (P2SBackport.isBlank(selectedSkillId) || creatingSubdoc) {
            return;
        }
        guardSkill(() -> {
            if (P2SBackport.isBlank(selectedSkillId)) {
                return;
            }
            draftPrevSkillId = selectedSkillId;
            draftPrevSubdoc = selectedSubdocPath;
            creatingSkill = false;
            creatingSubdoc = true;
            skillDiskChanged = false;
            selectedSubdocPath = "";
            String path = uniqueSubdocPath(selectedSkillId, "subdocs/new-topic");
            subdocPathBox.setValue(path);
            String topic = path.substring(path.lastIndexOf('/') + 1, path.length() - 3);
            skillBodyEditor.setText(tr("screen.p2s.wb.knowledge.subdoc_template", topic, topic));
            markSkillBaseline();
            skillNarrowEditor = true;
            unfocusBoxes();
            P2SWidgetCompat.setFocused(subdocPathBox, true);
        });
    }

    /** Cancels a new-skill / new-subdoc draft (never deletes anything on disk). */
    private void cancelDraft() {
        creatingSkill = false;
        creatingSubdoc = false;
        String prevId = draftPrevSkillId;
        String prevSub = draftPrevSubdoc;
        draftPrevSkillId = "";
        draftPrevSubdoc = "";
        if (skillExists(prevId)) {
            loadSkillDoc(prevId, prevSub, false);
        } else {
            clearSkillDoc();
            ensureSkillSelection();
        }
    }

    private static String uniqueSubdocPath(String skillId, String base) {
        String p = base + ".md";
        for (int i = 2; i < 500 && SkillStore.readSubdoc(skillId, p) != null; i++) {
            p = base + "-" + i + ".md";
        }
        return p;
    }

    /** UI subdoc writes always land under subdocs/ (matching the agent-side write rule). */
    private static String normalizeUiSubdocPath(String raw) {
        String p = raw == null ? "" : raw.trim().replace('\\', '/');
        while (p.startsWith("/")) {
            p = p.substring(1);
        }
        if (p.isEmpty()) {
            return "";
        }
        if (!p.toLowerCase(Locale.ROOT).endsWith(".md")) {
            p = p + ".md";
        }
        if (p.startsWith("docs/")) {
            p = "sub" + p;
        } else if (!p.startsWith("subdocs/")) {
            p = "subdocs/" + p;
        }
        return p;
    }

    private void saveInlineSkill(Runnable onSaved) {
        if (creatingSubdoc) {
            String path = normalizeUiSubdocPath(subdocPathBox.getValue());
            if (path.isEmpty()) {
                setStatus(tr("screen.p2s.wb.knowledge.subdoc_path_required"), "warning");
                return;
            }
            if (SkillStore.readSubdoc(selectedSkillId, path) != null) {
                confirm(tr("screen.p2s.wb.knowledge.overwrite_title"),
                        tr("screen.p2s.wb.knowledge.subdoc_exists_msg", path, selectedSkillId),
                        WbUi.ConfirmDialog.choice(tr("screen.p2s.wb.knowledge.btn_overwrite"), WbUi.ButtonStyle.DANGER,
                                () -> doSaveNewSubdoc(path, onSaved)),
                        cancelChoice());
                return;
            }
            doSaveNewSubdoc(path, onSaved);
            return;
        }
        if (creatingSkill) {
            doSaveSkillDoc(onSaved);
            return;
        }
        if (P2SBackport.isBlank(selectedSkillId)) {
            return;
        }
        String cur = readSkillDiskSig(selectedSkillId, selectedSubdocPath);
        if (!Objects.equals(cur, skillDiskSig)) {
            confirm(tr("screen.p2s.wb.knowledge.disk_conflict_title"),
                    tr("screen.p2s.wb.knowledge.disk_conflict_msg", currentSkillDocLabel()),
                    WbUi.ConfirmDialog.choice(tr("screen.p2s.wb.knowledge.btn_overwrite"), WbUi.ButtonStyle.DANGER,
                            () -> doSaveSkillDoc(onSaved)),
                    WbUi.ConfirmDialog.choice(tr("screen.p2s.wb.knowledge.btn_reload"), WbUi.ButtonStyle.SECONDARY,
                            this::reloadSkillFromDisk),
                    cancelChoice());
            return;
        }
        doSaveSkillDoc(onSaved);
    }

    private void doSaveNewSubdoc(String path, Runnable onSaved) {
        SkillStore.SubdocDocument saved = SkillStore.saveSubdoc(selectedSkillId, path, skillBodyEditor.getText());
        if (saved == null) {
            setStatus(tr("screen.p2s.skill_editor.status.save_failed"), "danger");
            return;
        }
        creatingSubdoc = false;
        selectedSubdocPath = saved.path();
        expandedSkills.add(selectedSkillId);
        int slash = saved.path().lastIndexOf('/');
        if (slash > 0) {
            expandedFolders.add(selectedSkillId + "/" + saved.path().substring(0, slash));
        }
        afterSkillSaved(saved.path(), onSaved);
    }

    /** Saves SKILL.md (create or update) or the open subdoc, keeping editor text, cursor and scroll untouched. */
    private void doSaveSkillDoc(Runnable onSaved) {
        String body = skillBodyEditor.getText();
        if (isIndexSelected()) {
            try {
                SkillStore.saveIndex(body);
            } catch (Exception e) {
                setStatus(tr("screen.p2s.wb.knowledge.store_error", e.getMessage()), "danger");
                return;
            }
            afterSkillSaved(SkillStore.INDEX_FILE_NAME, onSaved);
            return;
        }
        if (!creatingSkill && !P2SBackport.isBlank(selectedSubdocPath)) {
            SkillStore.SubdocDocument saved = SkillStore.saveSubdoc(selectedSkillId, selectedSubdocPath, body);
            if (saved == null) {
                setStatus(tr("screen.p2s.skill_editor.status.save_failed"), "danger");
                return;
            }
            selectedSubdocPath = saved.path();
            afterSkillSaved(saved.path(), onSaved);
            return;
        }
        String name = skillNameBox.getValue().trim();
        String desc = skillDescBox.getValue().trim();
        if (name.isEmpty()) {
            setStatus(tr("screen.p2s.skill_editor.status.name_required"), "danger");
            unfocusBoxes();
            P2SWidgetCompat.setFocused(skillNameBox, true);
            return;
        }
        SkillStore.SkillDocument saved = creatingSkill
                ? SkillStore.createSkill(name, desc, body)
                : SkillStore.updateSkill(selectedSkillId, name, desc, body);
        if (saved == null) {
            setStatus(tr("screen.p2s.skill_editor.status.save_failed"), "danger");
            return;
        }
        creatingSkill = false;
        selectedSkillId = saved.meta().id();
        selectedSubdocPath = "";
        expandedSkills.add(selectedSkillId);
        afterSkillSaved(selectedSkillId + "/SKILL.md", onSaved);
    }

    private void afterSkillSaved(String label, Runnable onSaved) {
        draftPrevSkillId = "";
        draftPrevSubdoc = "";
        markSkillBaseline();
        skillDiskSig = readSkillDiskSig(selectedSkillId, selectedSubdocPath);
        skillDiskChanged = false;
        skillDiskGone = false;
        refreshSkillLists();
        setStatus(tr("screen.p2s.status.saved") + ": " + label, "success");
        if (onSaved != null) {
            onSaved.run();
        }
    }

    private void confirmDeleteSkill() {
        final String id = selectedSkillId;
        if (P2SBackport.isBlank(id)) return;
        final boolean builtin = builtinSkills.contains(id);
        int docs = subdocCache.getOrDefault(id, Collections.emptyList()).size() + 1;
        String msg = builtin
                ? tr("screen.p2s.wb.knowledge.hide_skill_msg", id)
                : tr("screen.p2s.wb.knowledge.del_skill_msg", id, docs);
        confirm(tr(builtin ? "screen.p2s.wb.knowledge.confirm_hide_title" : "screen.p2s.wb.knowledge.confirm_delete_title"), msg,
                WbUi.ConfirmDialog.choice(tr(builtin ? "screen.p2s.wb.knowledge.btn_hide" : "screen.p2s.common.delete"),
                        WbUi.ButtonStyle.DANGER, () -> {
                            if (SkillStore.deleteSkill(id)) {
                                if (id.equals(selectedSkillId)) {
                                    clearSkillDoc();
                                }
                                refreshSkillLists();
                                ensureSkillSelection();
                                setStatus(builtin
                                        ? tr("screen.p2s.wb.knowledge.skill_hidden", id)
                                        : tr("screen.p2s.config.skills.status.deleted", id), "success");
                            } else {
                                setStatus(tr("screen.p2s.config.skills.status.delete_failed", id), "danger");
                            }
                        }),
                cancelChoice());
    }

    private void confirmDeleteSubdoc() {
        final String id = selectedSkillId;
        final String path = selectedSubdocPath;
        if (P2SBackport.isBlank(id) || P2SBackport.isBlank(path)) return;
        final boolean builtin = builtinSubdocs.contains(id + "/" + path);
        String msg = builtin
                ? tr("screen.p2s.wb.knowledge.hide_subdoc_msg", path, id)
                : tr("screen.p2s.wb.knowledge.del_subdoc_msg", path, id);
        confirm(tr(builtin ? "screen.p2s.wb.knowledge.confirm_hide_title" : "screen.p2s.wb.knowledge.confirm_delete_title"), msg,
                WbUi.ConfirmDialog.choice(tr(builtin ? "screen.p2s.wb.knowledge.btn_hide" : "screen.p2s.common.delete"),
                        WbUi.ButtonStyle.DANGER, () -> {
                            if (SkillStore.deleteSubdoc(id, path)) {
                                refreshSkillLists();
                                if (id.equals(selectedSkillId) && path.equals(selectedSubdocPath)) {
                                    loadSkillDoc(id, "", false);
                                }
                                setStatus(builtin
                                        ? tr("screen.p2s.wb.knowledge.subdoc_hidden", path)
                                        : tr("screen.p2s.wb.settings.subdoc_deleted", path), "success");
                            } else {
                                setStatus(tr("screen.p2s.wb.knowledge.delete_failed", path), "danger");
                            }
                        }),
                cancelChoice());
    }

    private void confirmRestoreSkills() {
        confirm(tr("screen.p2s.wb.knowledge.restore_title"), tr("screen.p2s.wb.knowledge.restore_skills_msg"),
                WbUi.ConfirmDialog.choice(tr("screen.p2s.wb.knowledge.restore_defaults"), WbUi.ButtonStyle.PRIMARY, () -> {
                    int n = SkillStore.restoreDefaults();
                    refreshSkillLists();
                    ensureSkillSelection();
                    checkSkillDocOnDisk();
                    setStatus(n > 0 ? tr("screen.p2s.wb.knowledge.restored", n) : tr("screen.p2s.wb.knowledge.restore_none"),
                            n > 0 ? "success" : "muted");
                }),
                cancelChoice());
    }

    // ========================================================================= Tab 3: Reusable Prefabs Library

    private void renderPrefabsTab(P2SGfx gfx, WbUi.Regions regions, int x, int y, int w, int h,
                                  double mx, double my, Callbacks callbacks) {
        boolean narrow = w < 380;
        prefabNarrowLayout = narrow;
        int listColW = narrow ? w : Math.min(254, Math.max(160, (int) (w * 0.37)));
        int edX = narrow ? x : x + listColW + 10;
        int edW = narrow ? w : w - listColW - 10;
        if (!narrow || !prefabNarrowEditor) {
            renderPrefabList(gfx, regions, x, y, listColW, h, mx, my);
        }
        if (!narrow || prefabNarrowEditor) {
            renderPrefabEditor(gfx, regions, edX, y, edW, h, mx, my, callbacks, narrow);
        }
    }

    private void renderPrefabList(P2SGfx gfx, WbUi.Regions regions, int x, int y, int listColW, int h, double mx, double my) {
        // Left Pane: Extract / New / Restore + Search + Category pills + Scrollable Prefab List
        WbUi.card(gfx, x, y, listColW, h, "panel", "line");
        int lx = x + 8;
        int lw = listColW - 16;
        int ly = y + 8;

        int btnRestoreW = 20;
        int btnNewW = 46;
        int btnExtW = Math.max(40, lw - btnNewW - btnRestoreW - 8);
        WbUi.button(gfx, regions, font, mx, my, lx, ly, btnExtW, 18,
                extractInFlight
                        ? tr("screen.p2s.wb.knowledge.prefab_extracting")
                        : tr("screen.p2s.wb.knowledge.prefab_extract"),
                WbIcons.Icon.PLUS, WbUi.ButtonStyle.PRIMARY, !extractInFlight, extractingPrefab,
                P2SI18n.tr("screen.p2s.wb.knowledge.prefab_extract_tip"), () -> {
                    extractingPrefab = !extractingPrefab;
                    if (extractingPrefab) {
                        prefabExtractIdBox.setValue(uniquePrefabId("custom/module"));
                        unfocusBoxes();
                        P2SWidgetCompat.setFocused(prefabExtractIdBox, true);
                    }
                });
        WbUi.button(gfx, regions, font, mx, my, lx + btnExtW + 4, ly, btnNewW, 18,
                tr("screen.p2s.wb.knowledge.prefab_new"),
                null, WbUi.ButtonStyle.GHOST, true, false, null, this::createBlankPrefab);
        WbUi.button(gfx, regions, font, mx, my, lx + lw - btnRestoreW, ly, btnRestoreW, 18,
                "", WbIcons.Icon.UNDO, WbUi.ButtonStyle.SECONDARY, true, false,
                P2SI18n.tr("screen.p2s.wb.knowledge.restore_prefabs_tip"), this::confirmRestorePrefabs);
        ly += 22;

        // Optional inline extract bar
        if (extractingPrefab) {
            int formH = 44;
            int fBg = WbUi.isLiquidGlass() ? WbUi.glassFill(WbUi.c("inset"), 72, 130) : WbUi.c("inset");
            WbUi.box(gfx, lx, ly, lw, formH, fBg, WbUi.c("accent"));
            placeBox(gfx, prefabExtractIdBox, lx + 4, ly + 4, lw - 8, mx, my);
            int cancelW = 40;
            WbUi.button(gfx, regions, font, mx, my, lx + 4, ly + 23, Math.max(30, lw - 12 - cancelW), 16,
                    tr("screen.p2s.wb.knowledge.prefab_extract_now"),
                    null, WbUi.ButtonStyle.PRIMARY, !extractInFlight, false, null, this::requestExtract);
            WbUi.button(gfx, regions, font, mx, my, lx + lw - 4 - cancelW, ly + 23, cancelW, 16,
                    tr("screen.p2s.common.cancel"),
                    null, WbUi.ButtonStyle.GHOST, true, false, null, () -> extractingPrefab = false);
            ly += formH + 4;
        }

        // Search input
        placeBox(gfx, prefabSearchBox, lx, ly, lw, mx, my);
        ly += 22;

        // Filter prefabs
        String q = prefabSearchBox.getValue() == null ? "" : prefabSearchBox.getValue().trim().toLowerCase(Locale.ROOT);
        List<PrefabStore.PrefabSummary> filtered = new ArrayList<>();
        for (PrefabStore.PrefabSummary s : prefabs) {
            if (!q.isEmpty()) {
                boolean hit = s.id().toLowerCase(Locale.ROOT).contains(q)
                        || s.name().toLowerCase(Locale.ROOT).contains(q)
                        || prefabDisplayName(s).toLowerCase(Locale.ROOT).contains(q)
                        || s.category().toLowerCase(Locale.ROOT).contains(q)
                        || prefabCategoryLabel(s.category()).toLowerCase(Locale.ROOT).contains(q)
                        || s.description().toLowerCase(Locale.ROOT).contains(q)
                        || prefabDisplayDescription(s).toLowerCase(Locale.ROOT).contains(q);
                if (!hit) {
                    for (String t : s.tags()) {
                        if (t != null && t.toLowerCase(Locale.ROOT).contains(q)) { hit = true; break; }
                    }
                }
                if (!hit) continue;
            }
            filtered.add(s);
        }

        // Scrollable list
        prefabListX = lx;
        prefabListY = ly;
        prefabListW = lw;
        prefabListH = Math.max(40, y + h - ly - 8);
        int rowH = 34;
        int groupH = 16;
        int totalH = Math.max(1, filtered.size() * (rowH + 3)
                + (int) filtered.stream().map(PrefabStore.PrefabSummary::category).distinct().count() * groupH);
        prefabMaxScroll = Math.max(0, totalH - prefabListH);
        prefabScroll = Math.max(0, Math.min(prefabScroll, prefabMaxScroll));

        if (filtered.isEmpty()) {
            String emptyTxt = prefabs.isEmpty()
                    ? tr("screen.p2s.wb.knowledge.prefabs_none")
                    : tr("screen.p2s.wb.knowledge.prefab_empty");
            int ey = prefabListY + 6;
            for (String line : WbUi.wrapLines(font, emptyTxt, Math.max(40, prefabListW - 12))) {
                if (ey + font.lineHeight > prefabListY + prefabListH) break;
                gfx.drawString(font, line, prefabListX + 6, ey, WbUi.c("muted"), false);
                ey += font.lineHeight + 3;
            }
            return;
        }

        gfx.enableScissor(prefabListX, prefabListY, prefabListX + prefabListW, prefabListY + prefabListH);
        regions.pushClip(prefabListX, prefabListY, prefabListW, prefabListH);
        int ry = prefabListY - prefabScroll;
        boolean dirty = isPrefabDirty();
        String category = null;
        for (PrefabStore.PrefabSummary s : filtered) {
            if (!s.category().equals(category)) {
                // Group header: the list is sorted by category.
                category = s.category();
                if (ry + groupH > prefabListY && ry < prefabListY + prefabListH) {
                    gfx.drawString(font, WbUi.clip(font, prefabCategoryLabel(category), prefabListW - 10),
                            prefabListX + 2, ry + 3, WbUi.c("muted"), false);
                }
                ry += groupH;
            }
            if (ry + rowH >= prefabListY && ry <= prefabListY + prefabListH) {
                boolean sel = s.id().equals(selectedPrefabId);
                boolean hov = WbUi.isHovered(mx, my, prefabListX, ry, prefabListW - 4, rowH);
                int bg = sel ? WbUi.c("selected") : (hov ? WbUi.c("hover")
                        : (WbUi.isLiquidGlass() ? WbUi.glassFill(WbUi.c("inset"), 54, 112) : WbUi.c("inset")));
                WbUi.box(gfx, prefabListX, ry, prefabListW - 4, rowH, bg, sel ? WbUi.c("accent") : WbUi.c("line"));

                String sizeTag = s.sizeLabel();
                int sizeW = font.width(sizeTag) + 8;
                WbUi.pill(gfx, font, prefabListX + prefabListW - 8 - sizeW, ry + 3, sizeTag,
                        WbUi.c("text"), WbUi.c("inset"), WbUi.c("line"));
                boolean builtin = builtinPrefabs.contains(s.id());
                String badge = tr(builtin ? "screen.p2s.wb.knowledge.badge_builtin" : "screen.p2s.wb.knowledge.badge_custom");
                int badgeW = prefabListW >= 150 ? font.width(badge) + 8 : 0;
                if (badgeW > 0) {
                    WbUi.pill(gfx, font, prefabListX + prefabListW - 8 - badgeW, ry + 18, badge,
                            WbUi.c(builtin ? "faint" : "info"), WbUi.c("panel"), WbUi.c("line"));
                }

                String title = (sel && dirty ? "● " : "") + prefabDisplayName(s);
                gfx.drawString(font, WbUi.clip(font, title, Math.max(20, prefabListW - sizeW - 18)),
                        prefabListX + 6, ry + 5, sel ? WbUi.c("accent") : WbUi.c("text"), false);
                gfx.drawString(font, WbUi.clip(font, s.id(), Math.max(20, prefabListW - 16 - (badgeW > 0 ? badgeW + 4 : 0))),
                        prefabListX + 6, ry + 20, WbUi.c("muted"), false);

                regions.addTooltip(prefabListX, ry, prefabListW - 4, rowH, P2SGameCompat.literal(
                        prefabDisplayName(s) + " · " + s.id() + " · " + badge
                                + (P2SBackport.isBlank(s.description()) ? "" : "\n" + prefabDisplayDescription(s))));
                final String pid = s.id();
                regions.addClick(prefabListX, ry, prefabListW - 4, rowH, () -> requestSelectPrefab(pid));
            }
            ry += rowH + 3;
        }
        regions.popClip();
        gfx.disableScissor();
        if (prefabMaxScroll > 0) {
            WbUi.drawScrollbar(gfx, prefabListX + prefabListW - 3, prefabListY, prefabListH, prefabListH, totalH, prefabScroll);
        }
    }

    private void renderPrefabEditor(P2SGfx gfx, WbUi.Regions regions, int edX, int y, int edW, int h,
                                    double mx, double my, Callbacks callbacks, boolean narrow) {
        // Right Pane: Prefab Metadata + Semantic Palette Pills + Inline TOML Editor
        WbUi.card(gfx, edX, y, edW, h, "panel", "line");
        int rx = edX + 10;
        int rw = edW - 20;
        int ey = y + 8;

        if (narrow) {
            WbUi.button(gfx, regions, font, mx, my, rx - 4, ey, 18, 18, "", WbIcons.Icon.BACK,
                    WbUi.ButtonStyle.GHOST, true, false, P2SI18n.tr("screen.p2s.common.back"),
                    () -> prefabNarrowEditor = false);
            rx += 18;
            rw -= 18;
        }

        if (P2SBackport.isBlank(selectedPrefabId)) {
            int ty = ey + 4;
            for (String line : WbUi.wrapLines(font, tr("screen.p2s.wb.knowledge.prefab_select_hint"), Math.max(40, rw))) {
                gfx.drawString(font, line, rx, ty, WbUi.c("muted"), false);
                ty += font.lineHeight + 3;
            }
            return;
        }
        PrefabStore.PrefabSummary selSummary = findPrefabSummary(selectedPrefabId);
        boolean dirty = isPrefabDirty();
        boolean builtin = builtinPrefabs.contains(selectedPrefabId);

        // Header line: dirty marker + Name + Size badge + Insert into Chat button
        int btnInsertW = Math.min(76, Math.max(40, rw / 3));
        final String insertId = selectedPrefabId;
        WbUi.button(gfx, regions, font, mx, my, rx + rw - btnInsertW, ey, btnInsertW, 18,
                tr("screen.p2s.wb.knowledge.prefab_use_chat"),
                null, WbUi.ButtonStyle.PRIMARY, callbacks != null, false,
                P2SI18n.tr("screen.p2s.wb.knowledge.prefab_use_chat_tip"), () -> {
                    if (callbacks != null) {
                        callbacks.insertChatPrompt("/prefab:" + insertId + " ");
                    }
                });
        int tx = rx;
        if (dirty) {
            gfx.drawString(font, "●", tx, ey + 5, WbUi.c("warning"), false);
            regions.addTooltip(tx - 1, ey + 3, 9, 12, P2SI18n.tr("screen.p2s.wb.knowledge.dirty_tip"));
            tx += font.width("●") + 4;
        }
        String badge = tr(builtin ? "screen.p2s.wb.knowledge.badge_builtin" : "screen.p2s.wb.knowledge.badge_custom");
        int badgeW = rw >= 220 ? font.width(badge) + 12 : 0;
        String headTitle = selSummary == null ? selectedPrefabId : prefabDisplayName(selSummary) + "  [" + selSummary.sizeLabel() + "]";
        int titleMax = Math.max(20, rx + rw - btnInsertW - 6 - badgeW - tx);
        int drawnW = WbUi.drawClipped(gfx, regions, font, headTitle, tx, ey + 5, titleMax, WbUi.c("text"));
        if (badgeW > 0) {
            WbUi.pill(gfx, font, tx + drawnW + 6, ey + 2, badge,
                    WbUi.c(builtin ? "faint" : "info"), WbUi.c("panel"), WbUi.c("line"));
        }
        ey += 22;

        if (selSummary != null && !P2SBackport.isBlank(selSummary.description())) {
            WbUi.drawClipped(gfx, regions, font, prefabDisplayDescription(selSummary), rx, ey, rw, WbUi.c("muted"));
            ey += 13;
        }

        // Semantic palette key chips (single row, as many as fit)
        if (selSummary != null && !selSummary.paletteKeys().isEmpty()) {
            int px = rx;
            int shown = Math.min(6, selSummary.paletteKeys().size());
            for (int i = 0; i < shown; i++) {
                String chip = selSummary.paletteKeys().get(i);
                int cw = font.width(chip) + 10;
                if (px + cw > rx + rw) break;
                int actualW = WbUi.pill(gfx, font, px, ey, chip, WbUi.c("text"), WbUi.c("inset"), WbUi.c("line"));
                px += actualW + 4;
            }
            ey += 16;
        }

        if (prefabDiskChanged) {
            ey += renderDiskBanner(gfx, regions, rx, ey, rw, mx, my, prefabDiskGone,
                    this::reloadPrefabFromDisk, this::keepMinePrefab);
        }

        // Shape preview / TOML source toggle
        int toggleW = Math.min(64, rw / 3);
        WbUi.button(gfx, regions, font, mx, my, rx, ey, toggleW, 17,
                tr("screen.p2s.wb.knowledge.prefab_preview"), null,
                WbUi.ButtonStyle.SECONDARY, true, !prefabSourceVisible, null, () -> {
                    prefabSourceVisible = false;
                    prefabBodyEditor.setFocused(false);
                });
        WbUi.button(gfx, regions, font, mx, my, rx + toggleW + 4, ey, toggleW, 17, "TOML", null,
                WbUi.ButtonStyle.SECONDARY, true, prefabSourceVisible, null, () -> prefabSourceVisible = true);
        if (!prefabSourceVisible) {
            WbUi.button(gfx, regions, font, mx, my, rx + rw - toggleW, ey, toggleW, 17,
                    tr("screen.p2s.wb.knowledge.prefab_rotate_preview"), null,
                    WbUi.ButtonStyle.GHOST, true, false, null, () -> {
                        prefabPreviewRotation = (prefabPreviewRotation + 1) % 4;
                        prefabPreviewSource = null;
                    });
        }
        ey += 21;

        int btnBarH = 22;
        prefabEdX = edX + 10;
        prefabEdY = ey + 2;
        prefabEdW = edW - 20;
        prefabEdH = Math.max(40, y + h - prefabEdY - btnBarH - 12);
        prefabBodyVisible = prefabSourceVisible;
        if (prefabSourceVisible) {
            prefabBodyEditor.setBounds(prefabEdX, prefabEdY, prefabEdW, prefabEdH);
            prefabBodyEditor.render(gfx);
        } else {
            renderPrefabPreview(gfx, prefabEdX, prefabEdY, prefabEdW, prefabEdH);
        }

        // Bottom actions: Save (Ctrl+S) + Delete / Hide
        int by = prefabEdY + prefabEdH + 6;
        int delW = 64;
        int saveW = Math.max(40, Math.min(96, prefabEdW - delW - 6));
        WbUi.button(gfx, regions, font, mx, my, prefabEdX, by, saveW, 18,
                tr("screen.p2s.wb.knowledge.prefab_save"),
                null, WbUi.ButtonStyle.PRIMARY, true, dirty, P2SI18n.tr("screen.p2s.wb.knowledge.save_tip"),
                () -> saveSelectedPrefab(null));
        WbUi.button(gfx, regions, font, mx, my, prefabEdX + prefabEdW - delW, by, delW, 18,
                tr(builtin ? "screen.p2s.wb.knowledge.btn_hide" : "screen.p2s.common.delete"),
                null, WbUi.ButtonStyle.DANGER, true, false,
                builtin ? P2SI18n.tr("screen.p2s.wb.knowledge.hide_tip") : null, this::confirmDeletePrefab);
    }

    /** Translated name of an unrenamed built-in prefab; custom or renamed prefabs keep their TOML name. */
    static String prefabDisplayName(PrefabStore.PrefabSummary s) {
        PrefabEngine.PrefabMeta bundled = PrefabStore.bundledMeta(s.id());
        if (bundled == null || !bundled.name.equals(s.name())) {
            return s.name();
        }
        return trOr("prefab.p2s." + s.id().replace('/', '.') + ".name", s.name());
    }

    private static String prefabDisplayDescription(PrefabStore.PrefabSummary s) {
        PrefabEngine.PrefabMeta bundled = PrefabStore.bundledMeta(s.id());
        if (bundled == null || !bundled.description.equals(s.description())) {
            return s.description();
        }
        return trOr("prefab.p2s." + s.id().replace('/', '.') + ".description", s.description());
    }

    private static String prefabCategoryLabel(String category) {
        return trOr("screen.p2s.wb.knowledge.prefab_cat_" + category, category);
    }

    private static String trOr(String key, String fallback) {
        String text = P2SI18n.tr(key).getString();
        return text == null || text.isEmpty() || text.equals(key) ? fallback : text;
    }

    private void renderPrefabPreview(P2SGfx gfx, int x, int y, int w, int h) {
        WbUi.card(gfx, x, y, w, h, "inset", "line");
        String source = prefabBodyEditor.getText();
        if (!source.equals(prefabPreviewSource)) {
            prefabPreviewSource = source;
            final int generation = prefabPreviewGeneration.incrementAndGet();
            final int rotation = prefabPreviewRotation;
            prefabPreviewPending = true;
            PREFAB_PREVIEW_EXECUTOR.execute(() -> {
                if (generation != prefabPreviewGeneration.get()) {
                    return;
                }
                int[] pixels = null;
                String error = null;
                try {
                    pixels = PrefabPreview.render(source, rotation);
                } catch (RuntimeException ex) {
                    error = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
                }
                prefabPreviewResult = new Object[]{generation, pixels, error};
            });
        }
        Object[] result = prefabPreviewResult;
        if (result != null && (Integer) result[0] == prefabPreviewGeneration.get()) {
            prefabPreviewResult = null;
            prefabPreviewPending = false;
            P2SGfx.releaseImage(PREFAB_PREVIEW_TEXTURE);
            prefabPreviewPixels = (int[]) result[1];
            prefabPreviewError = (String) result[2];
        }
        int side = Math.min(h, w) - 4;
        if (prefabPreviewPending && prefabPreviewPixels == null && h >= 18) {
            String label = P2SI18n.tr("screen.p2s.wb.knowledge.prefab_preview_rendering").getString();
            gfx.drawString(font, WbUi.clip(font, label, w - 12), x + 6, y + 6, WbUi.c("muted"), false);
        } else if (prefabPreviewPixels != null && side > 0) {
            gfx.drawImage(PREFAB_PREVIEW_TEXTURE, prefabPreviewPixels, PrefabPreview.EDGE, PrefabPreview.EDGE,
                    x + (w - side) / 2, y + (h - side) / 2, side, side);
        } else if (h >= 18) {
            String label = P2SI18n.tr("screen.p2s.wb.knowledge.prefab_preview_empty").getString();
            gfx.drawString(font, WbUi.clip(font, label, w - 12), x + 6, y + 6, WbUi.c("muted"), false);
            if (prefabPreviewError != null) {
                int ly = y + 6 + font.lineHeight + 4;
                for (String line : WbUi.wrapLines(font, prefabPreviewError, Math.max(40, w - 12))) {
                    if (ly + font.lineHeight > y + h - 4) break;
                    gfx.drawString(font, line, x + 6, ly, WbUi.c("danger"), false);
                    ly += font.lineHeight + 2;
                }
            }
        }
    }

    /** Refreshes the prefab list + built-in markers. Never touches the editor. */
    private void refreshPrefabList() {
        prefabs = PrefabStore.listPrefabs("", "");
        builtinPrefabs.clear();
        for (PrefabStore.PrefabSummary s : prefabs) {
            if (PrefabStore.isBuiltin(s.id())) {
                builtinPrefabs.add(s.id());
            }
        }
    }

    private void ensurePrefabSelection() {
        if (findPrefabSummary(selectedPrefabId) != null) return;
        if (isPrefabDirty()) return;
        if (prefabs.isEmpty()) {
            clearPrefabDoc();
            return;
        }
        loadPrefab(prefabs.get(0).id(), false);
    }

    private void checkPrefabOnDisk() {
        if (P2SBackport.isBlank(selectedPrefabId)) return;
        PrefabStore.PrefabEntry e = PrefabStore.readPrefab(selectedPrefabId);
        String disk = e == null ? null : e.rawToml();
        if (Objects.equals(disk, prefabDiskText)) return;
        if (isPrefabDirty()) {
            prefabDiskChanged = true;
            prefabDiskGone = disk == null;
            return;
        }
        String label = selectedPrefabId;
        if (disk == null) {
            clearPrefabDoc();
            ensurePrefabSelection();
        } else {
            loadPrefab(selectedPrefabId, true);
        }
        setStatus(tr("screen.p2s.wb.knowledge.reloaded_from_disk", label), "muted");
    }

    private void requestSelectPrefab(String id) {
        if (Objects.equals(id, selectedPrefabId)) {
            prefabNarrowEditor = true;
            return;
        }
        guardPrefab(() -> {
            loadPrefab(id, false);
            prefabNarrowEditor = true;
        });
    }

    private boolean loadPrefab(String id, boolean preserveView) {
        PrefabStore.PrefabEntry entry = PrefabStore.readPrefab(id);
        if (entry == null) {
            return false;
        }
        selectedPrefabId = entry.summary().id();
        setEditorText(prefabBodyEditor, entry.rawToml(), preserveView);
        prefabBaseText = prefabBodyEditor.getText();
        prefabDiskText = entry.rawToml();
        prefabDiskChanged = false;
        prefabDiskGone = false;
        return true;
    }

    private void clearPrefabDoc() {
        selectedPrefabId = "";
        prefabBodyEditor.setText("");
        prefabBaseText = prefabBodyEditor.getText();
        prefabDiskText = null;
        prefabDiskChanged = false;
        prefabDiskGone = false;
    }

    private boolean isPrefabDirty() {
        return !P2SBackport.isBlank(selectedPrefabId) && !prefabBodyEditor.getText().equals(prefabBaseText);
    }

    private void discardPrefabEdits() {
        if (P2SBackport.isBlank(selectedPrefabId) || !loadPrefab(selectedPrefabId, true)) {
            clearPrefabDoc();
            ensurePrefabSelection();
        }
    }

    private void reloadPrefabFromDisk() {
        String label = selectedPrefabId;
        discardPrefabEdits();
        setStatus(tr("screen.p2s.wb.knowledge.reloaded_from_disk", label), "muted");
    }

    private void keepMinePrefab() {
        prefabDiskChanged = false;
        prefabDiskGone = false;
        PrefabStore.PrefabEntry e = PrefabStore.readPrefab(selectedPrefabId);
        prefabDiskText = e == null ? null : e.rawToml();
    }

    private PrefabStore.PrefabSummary findPrefabSummary(String id) {
        if (P2SBackport.isBlank(id)) return null;
        for (PrefabStore.PrefabSummary s : prefabs) {
            if (id.equals(s.id())) return s;
        }
        return null;
    }

    private static String uniquePrefabId(String base) {
        if (!PrefabStore.exists(base)) {
            return base;
        }
        for (int i = 2; i < 1000; i++) {
            String candidate = base + "-" + i;
            if (!PrefabStore.exists(candidate)) {
                return candidate;
            }
        }
        return base + "-" + System.currentTimeMillis();
    }

    private void createBlankPrefab() {
        guardPrefab(() -> {
            prefabSourceVisible = true;
            String id = uniquePrefabId("custom/new-module");
            String template = "[prefab]\n"
                    + "id = \"" + id + "\"\n"
                    + "name = \"Custom Module\"\n"
                    + "category = \"custom\"\n"
                    + "tags = [\"custom\"]\n"
                    + "size = [3, 3, 1]\n"
                    + "anchor = [1, 0, 0]\n"
                    + "front_facing = \"south\"\n"
                    + "description = \"Custom reusable architectural module.\"\n\n"
                    + "[palette]\n"
                    + "frame = \"minecraft:spruce_log\"\n"
                    + "wall = \"minecraft:stone_bricks\"\n\n"
                    + "[[part]]\n"
                    + "name = \"body\"\n"
                    + "priority = 10\n\n"
                    + "[[part.action]]\n"
                    + "type = \"box\"\n"
                    + "block = \"wall\"\n"
                    + "from = [0, 0, 0]\n"
                    + "to = [2, 2, 0]\n"
                    + "mode = \"solid\"\n";
            try {
                PrefabStore.PrefabEntry saved = PrefabStore.savePrefab(id, template, false, false);
                refreshPrefabList();
                if (saved != null) {
                    loadPrefab(saved.summary().id(), false);
                }
                prefabNarrowEditor = true;
                setStatus(tr("screen.p2s.wb.knowledge.prefab_saved", id), "success");
            } catch (RuntimeException ex) {
                setStatus(storeError(ex.getMessage()), "danger");
            }
        });
    }

    private void saveSelectedPrefab(Runnable onSaved) {
        if (P2SBackport.isBlank(selectedPrefabId)) {
            return;
        }
        final String raw = prefabBodyEditor.getText();
        final String origId;
        final String targetId;
        try {
            PrefabEngine.PrefabDocument parsed = PrefabEngine.parsePrefabToml(raw);
            PrefabStore.PrefabSummary sum = findPrefabSummary(selectedPrefabId);
            origId = PrefabEngine.normalizePrefabId(selectedPrefabId, sum != null ? sum.category() : parsed.meta.category);
            String rawTarget = !P2SBackport.isBlank(parsed.meta.id) ? parsed.meta.id : selectedPrefabId;
            String normTarget = PrefabEngine.normalizePrefabId(rawTarget, parsed.meta.category);
            // Canonical id = relative path (category = first segment): an explicitly edited `category` moves the prefab.
            boolean hasCategoryKey = raw.matches("(?s)(.*\\n)?[ \\t]*category[ \\t]*=.*");
            if (hasCategoryKey && !P2SBackport.isBlank(parsed.meta.category) && normTarget.indexOf('/') > 0) {
                String cat = PrefabEngine.normalizeCategory(parsed.meta.category);
                if (!normTarget.startsWith(cat + "/")) {
                    normTarget = cat + normTarget.substring(normTarget.indexOf('/'));
                }
            }
            targetId = normTarget;
        } catch (RuntimeException ex) {
            setStatus(tr("screen.p2s.wb.knowledge.prefab_parse_error", String.valueOf(ex.getMessage())), "danger");
            return;
        }

        if (!targetId.equals(origId)) {
            // id / category edited in the TOML: never silently fork a copy.
            String msg = tr("screen.p2s.wb.knowledge.prefab_id_changed_msg", origId, targetId);
            if (PrefabStore.exists(targetId)) {
                msg += tr("screen.p2s.wb.knowledge.prefab_id_target_exists", targetId);
            }
            confirm(tr("screen.p2s.wb.knowledge.prefab_id_changed_title"), msg,
                    WbUi.ConfirmDialog.choice(tr("screen.p2s.wb.knowledge.btn_save_copy"), WbUi.ButtonStyle.PRIMARY,
                            () -> doSavePrefab(targetId, raw, null, true, false, onSaved)),
                    WbUi.ConfirmDialog.choice(tr("screen.p2s.wb.knowledge.btn_rename"), WbUi.ButtonStyle.SECONDARY,
                            () -> doSavePrefab(targetId, raw, selectedPrefabId, true, false, onSaved)),
                    cancelChoice());
            return;
        }
        PrefabStore.PrefabEntry cur = PrefabStore.readPrefab(selectedPrefabId);
        String disk = cur == null ? null : cur.rawToml();
        if (!Objects.equals(disk, prefabDiskText)) {
            confirm(tr("screen.p2s.wb.knowledge.disk_conflict_title"),
                    tr("screen.p2s.wb.knowledge.disk_conflict_msg", selectedPrefabId),
                    WbUi.ConfirmDialog.choice(tr("screen.p2s.wb.knowledge.btn_overwrite"), WbUi.ButtonStyle.DANGER,
                            () -> doSavePrefab(targetId, raw, null, true, PrefabStore.isBuiltin(targetId), onSaved)),
                    WbUi.ConfirmDialog.choice(tr("screen.p2s.wb.knowledge.btn_reload"), WbUi.ButtonStyle.SECONDARY,
                            this::reloadPrefabFromDisk),
                    cancelChoice());
            return;
        }
        doSavePrefab(targetId, raw, null, true, PrefabStore.isBuiltin(targetId), onSaved);
    }

    /** Writes the prefab, optionally removing the old id (rename). Keeps editor text, cursor and scroll. */
    private void doSavePrefab(String targetId, String raw, String deleteOldId, boolean overwrite,
                              boolean allowBuiltinOverwrite, Runnable onSaved) {
        try {
            PrefabStore.PrefabEntry saved = PrefabStore.savePrefab(targetId, raw, overwrite, allowBuiltinOverwrite);
            String oldLabel = selectedPrefabId;
            if (saved != null) {
                selectedPrefabId = saved.summary().id();
            }
            boolean renamed = false;
            if (!P2SBackport.isBlank(deleteOldId) && !deleteOldId.equals(selectedPrefabId)) {
                renamed = PrefabStore.deletePrefab(deleteOldId);
            }
            PrefabStore.PrefabEntry now = PrefabStore.readPrefab(selectedPrefabId);
            prefabDiskText = now == null ? raw : now.rawToml();
            if (now != null && !now.rawToml().equals(prefabBodyEditor.getText())) {
                // The store rewrites the [prefab] id/category to match the path: mirror that without moving the caret.
                prefabBodyEditor.setTextPreservingView(now.rawToml());
            }
            prefabBaseText = prefabBodyEditor.getText();
            prefabDiskChanged = false;
            prefabDiskGone = false;
            refreshPrefabList();
            setStatus(renamed
                    ? tr("screen.p2s.wb.knowledge.prefab_renamed", oldLabel, selectedPrefabId)
                    : tr("screen.p2s.wb.knowledge.prefab_saved", selectedPrefabId), "success");
            if (onSaved != null) {
                onSaved.run();
            }
        } catch (RuntimeException ex) {
            setStatus(storeError(ex.getMessage()), "danger");
        }
    }

    private void confirmDeletePrefab() {
        final String id = selectedPrefabId;
        if (P2SBackport.isBlank(id)) return;
        final boolean builtin = builtinPrefabs.contains(id);
        confirm(tr(builtin ? "screen.p2s.wb.knowledge.confirm_hide_title" : "screen.p2s.wb.knowledge.confirm_delete_title"),
                tr(builtin ? "screen.p2s.wb.knowledge.hide_prefab_msg" : "screen.p2s.wb.knowledge.del_prefab_msg", id),
                WbUi.ConfirmDialog.choice(tr(builtin ? "screen.p2s.wb.knowledge.btn_hide" : "screen.p2s.common.delete"),
                        WbUi.ButtonStyle.DANGER, () -> {
                            if (PrefabStore.deletePrefab(id)) {
                                if (id.equals(selectedPrefabId)) {
                                    clearPrefabDoc();
                                }
                                refreshPrefabList();
                                ensurePrefabSelection();
                                setStatus(tr(builtin ? "screen.p2s.wb.knowledge.prefab_hidden" : "screen.p2s.wb.knowledge.prefab_deleted", id), "success");
                            } else {
                                setStatus(tr("screen.p2s.wb.knowledge.delete_failed", id), "danger");
                            }
                        }),
                cancelChoice());
    }

    private void confirmRestorePrefabs() {
        confirm(tr("screen.p2s.wb.knowledge.restore_title"), tr("screen.p2s.wb.knowledge.restore_prefabs_msg"),
                WbUi.ConfirmDialog.choice(tr("screen.p2s.wb.knowledge.restore_defaults"), WbUi.ButtonStyle.PRIMARY, () -> {
                    int n = PrefabStore.restoreDefaults();
                    refreshPrefabList();
                    ensurePrefabSelection();
                    checkPrefabOnDisk();
                    setStatus(n > 0 ? tr("screen.p2s.wb.knowledge.restored", n) : tr("screen.p2s.wb.knowledge.restore_none"),
                            n > 0 ? "success" : "muted");
                }),
                cancelChoice());
    }

    private void requestExtract() {
        if (extractInFlight) return;
        final String reqId = prefabExtractIdBox.getValue() == null ? "" : prefabExtractIdBox.getValue().trim();
        if (!P2SBackport.isBlank(reqId)) {
            String norm;
            try {
                norm = PrefabEngine.normalizePrefabId(reqId, "custom");
            } catch (RuntimeException ex) {
                setStatus(storeError(ex.getMessage()), "danger");
                return;
            }
            if (PrefabStore.exists(norm)) {
                confirm(tr("screen.p2s.wb.knowledge.overwrite_title"),
                        tr("screen.p2s.wb.knowledge.prefab_exists_msg", norm),
                        WbUi.ConfirmDialog.choice(tr("screen.p2s.wb.knowledge.btn_overwrite"), WbUi.ButtonStyle.DANGER,
                                () -> triggerExtractFromWorld(reqId, true)),
                        cancelChoice());
                return;
            }
        }
        triggerExtractFromWorld(reqId, false);
    }

    private void triggerExtractFromWorld(String reqId, boolean overwrite) {
        if (extractInFlight) return;
        extractInFlight = true;
        JsonObject args = new JsonObject();
        if (!P2SBackport.isBlank(reqId)) {
            args.addProperty("id", reqId);
        }
        setStickyStatus(tr("screen.p2s.wb.knowledge.prefab_extracting"), "muted");
        try {
            ClientToolBridge.call("extract_prefab", args).whenComplete((res, ex) -> P2SClientLifecycleCompat.execute(Minecraft.getInstance(), () -> {
                try {
                    handleExtractResult(res, ex, reqId, overwrite);
                } catch (RuntimeException err) {
                    extractInFlight = false;
                    setStatus(tr("screen.p2s.wb.knowledge.extract_failed", String.valueOf(err.getMessage())), "danger");
                }
            }));
        } catch (RuntimeException err) {
            extractInFlight = false;
            setStatus(tr("screen.p2s.wb.knowledge.extract_failed", String.valueOf(err.getMessage())), "danger");
        }
    }

    private void handleExtractResult(JsonObject res, Throwable ex, String reqId, boolean overwrite) {
        extractInFlight = false;
        boolean ok = ex == null && res != null && res.has("ok") && res.get("ok").isJsonPrimitive() && res.get("ok").getAsBoolean();
        if (!ok) {
            String err = (res != null && res.has("error") && res.get("error").isJsonPrimitive()) ? res.get("error").getAsString()
                    : (ex != null && ex.getMessage() != null ? ex.getMessage() : "");
            setStatus(P2SBackport.isBlank(err)
                    ? tr("screen.p2s.wb.knowledge.extract_failed_generic")
                    : tr("screen.p2s.wb.knowledge.extract_failed", err), "danger");
            return;
        }
        String savedId = res.has("id") ? res.get("id").getAsString() : reqId;
        String toml = res.has("toml") ? res.get("toml").getAsString() : "";
        int nonAir = res.has("non_air") ? res.get("non_air").getAsInt() : 0;
        saveExtractedPrefab(savedId, toml, nonAir, overwrite);
    }

    private void saveExtractedPrefab(String savedId, String toml, int nonAir, boolean overwrite) {
        if (!overwrite && !P2SBackport.isBlank(savedId)) {
            String norm;
            try {
                norm = PrefabEngine.normalizePrefabId(savedId, "custom");
            } catch (RuntimeException ex) {
                setStatus(storeError(ex.getMessage()), "danger");
                return;
            }
            if (PrefabStore.exists(norm)) {
                confirm(tr("screen.p2s.wb.knowledge.overwrite_title"),
                        tr("screen.p2s.wb.knowledge.prefab_exists_msg", norm),
                        WbUi.ConfirmDialog.choice(tr("screen.p2s.wb.knowledge.btn_overwrite"), WbUi.ButtonStyle.DANGER,
                                () -> saveExtractedPrefab(savedId, toml, nonAir, true)),
                        cancelChoice());
                return;
            }
        }
        try {
            PrefabStore.PrefabEntry saved = PrefabStore.savePrefab(savedId, toml, overwrite, false);
            String id = saved != null ? saved.summary().id() : savedId;
            extractingPrefab = false;
            refreshPrefabList();
            if (isPrefabDirty()) {
                // Never replace unsaved edits: the new prefab shows up in the list only.
                setStatus(tr("screen.p2s.wb.knowledge.extract_saved_dirty", id, nonAir), "warning");
                return;
            }
            if (saved != null) {
                loadPrefab(saved.summary().id(), false);
                prefabNarrowEditor = true;
            }
            setStatus(tr("screen.p2s.wb.knowledge.prefab_extracted", id, nonAir), "success");
        } catch (RuntimeException saveErr) {
            setStatus(storeError(saveErr.getMessage()), "danger");
        }
    }

    // ========================================================================= Input Events

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (dialog.isOpen()) {
            return dialog.keyPressed(keyCode);
        }
        if (P2SInputCompat.hasControlDown() && keyCode == KEY_S) {
            if (activeTab == SubTab.MEMORY && addingMemory) {
                submitAddMemory(memSnapProj);
                return true;
            }
            if (activeTab == SubTab.SKILLS && (creatingSkill || creatingSubdoc || !P2SBackport.isBlank(selectedSkillId))) {
                if (canSaveSkill()) {
                    saveInlineSkill(null);
                }
                return true;
            }
            if (activeTab == SubTab.PREFABS && !P2SBackport.isBlank(selectedPrefabId)) {
                saveSelectedPrefab(null);
                return true;
            }
        }
        if (activeTab == SubTab.SKILLS && skillBodyEditor.isFocused()) {
            if (keyCode == P2SInputCompat.KEY_ESCAPE) {
                skillBodyEditor.setFocused(false);
                return true;
            }
            return skillBodyEditor.keyPressed(keyCode, modifiers);
        }
        if (activeTab == SubTab.PREFABS && prefabBodyEditor.isFocused()) {
            if (keyCode == P2SInputCompat.KEY_ESCAPE) {
                prefabBodyEditor.setFocused(false);
                return true;
            }
            return prefabBodyEditor.keyPressed(keyCode, modifiers);
        }
        if (activeTab == SubTab.PREFABS && extractingPrefab && P2SWidgetCompat.isFocused(prefabExtractIdBox)) {
            if (keyCode == P2SInputCompat.KEY_ENTER || keyCode == P2SInputCompat.KEY_KP_ENTER) {
                requestExtract();
                return true;
            }
            if (keyCode == P2SInputCompat.KEY_ESCAPE) {
                extractingPrefab = false;
                unfocusBoxes();
                return true;
            }
        }
        if (activeTab == SubTab.MEMORY && addingMemory
                && (P2SWidgetCompat.isFocused(memValueBox) || P2SWidgetCompat.isFocused(memKeyBox))) {
            if (keyCode == P2SInputCompat.KEY_ENTER || keyCode == P2SInputCompat.KEY_KP_ENTER) {
                if (P2SWidgetCompat.isFocused(memKeyBox) && memValueBox.getValue().trim().isEmpty()) {
                    unfocusBoxes();
                    P2SWidgetCompat.setFocused(memValueBox, true);
                    setStatus(tr("screen.p2s.wb.knowledge.mem_need_value"), "muted");
                    return true;
                }
                submitAddMemory(memSnapProj);
                return true;
            }
            if (keyCode == P2SInputCompat.KEY_ESCAPE) {
                closeMemoryComposer();
                return true;
            }
        }
        for (P2SThemedEditBox b : widgets()) {
            if (P2SWidgetCompat.isVisible(b) && P2SWidgetCompat.isFocused(b)) {
                return P2SWidgetCompat.keyPressed(b, keyCode, scanCode, modifiers);
            }
        }
        // Narrow single-column layout: Esc steps back from the editor to the list before closing anything.
        if (keyCode == P2SInputCompat.KEY_ESCAPE) {
            if (activeTab == SubTab.MEMORY && addingMemory) {
                closeMemoryComposer();
                return true;
            }
            if (activeTab == SubTab.SKILLS && skillNarrowLayout && skillNarrowEditor) {
                skillNarrowEditor = false;
                return true;
            }
            if (activeTab == SubTab.PREFABS && prefabNarrowLayout && prefabNarrowEditor) {
                prefabNarrowEditor = false;
                return true;
            }
        }
        return false;
    }

    public boolean charTyped(char ch, int modifiers) {
        if (dialog.isOpen()) {
            return true;
        }
        if (activeTab == SubTab.SKILLS && skillBodyEditor.isFocused()) {
            return skillBodyEditor.charTyped(ch, modifiers);
        }
        if (activeTab == SubTab.PREFABS && prefabBodyEditor.isFocused()) {
            return prefabBodyEditor.charTyped(ch, modifiers);
        }
        for (P2SThemedEditBox b : widgets()) {
            if (P2SWidgetCompat.isVisible(b) && P2SWidgetCompat.isFocused(b)) {
                return P2SWidgetCompat.charTyped(b, ch, modifiers);
            }
        }
        return false;
    }

    public boolean mouseClicked(double mx, double my, int button) {
        if (dialog.isOpen()) {
            return dialog.mouseClicked(mx, my, button);
        }
        boolean inSkillViewport = mx >= skillEdX && mx < skillEdX + skillEdW && my >= skillEdY && my < skillEdY + skillEdH;
        if (activeTab == SubTab.SKILLS && skillBodyVisible && inSkillViewport
                && skillBodyEditor.mouseClicked(mx, my, button)) {
            unfocusBoxes();
            return true;
        }
        boolean inPrefabViewport = mx >= prefabEdX && mx < prefabEdX + prefabEdW && my >= prefabEdY && my < prefabEdY + prefabEdH;
        if (activeTab == SubTab.PREFABS && prefabBodyVisible && inPrefabViewport
                && prefabBodyEditor.mouseClicked(mx, my, button)) {
            unfocusBoxes();
            return true;
        }
        if (button == P2SInputCompat.MOUSE_LEFT) {
            skillBodyEditor.setFocused(false);
            prefabBodyEditor.setFocused(false);
        }
        return false;
    }

    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dialog.isOpen()) {
            return true;
        }
        if (activeTab == SubTab.SKILLS && skillBodyVisible) {
            return skillBodyEditor.mouseDragged(mx, my, button);
        }
        if (activeTab == SubTab.PREFABS && prefabBodyVisible) {
            return prefabBodyEditor.mouseDragged(mx, my, button);
        }
        return false;
    }

    public boolean mouseReleased(double mx, double my, int button) {
        if (dialog.isOpen()) {
            return true;
        }
        if (activeTab == SubTab.SKILLS && skillBodyVisible) {
            return skillBodyEditor.mouseReleased(mx, my, button);
        }
        if (activeTab == SubTab.PREFABS && prefabBodyVisible) {
            return prefabBodyEditor.mouseReleased(mx, my, button);
        }
        return false;
    }

    public boolean mouseScrolled(double mx, double my, double deltaY) {
        if (dialog.isOpen()) {
            return true;
        }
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
        if (activeTab == SubTab.PREFABS) {
            if (prefabBodyVisible && mx >= prefabEdX && mx < prefabEdX + prefabEdW && my >= prefabEdY && my < prefabEdY + prefabEdH
                    && prefabBodyEditor.contains(mx, my) && prefabBodyEditor.mouseScrolled(mx, my, deltaY)) {
                return true;
            }
            if (mx >= prefabListX && mx < prefabListX + prefabListW && my >= prefabListY && my < prefabListY + prefabListH) {
                prefabScroll = Math.max(0, Math.min(prefabMaxScroll, prefabScroll - (int) Math.round(deltaY * 22)));
                return true;
            }
        }
        return false;
    }

    private void placeBox(P2SGfx gfx, P2SThemedEditBox box, int bx, int by, int bw, double mx, double my) {
        P2SWidgetCompat.setVisible(box, true);
        P2SWidgetCompat.setX(box, bx);
        P2SWidgetCompat.setY(box, by);
        P2SWidgetCompat.setWidth(box, Math.max(20, bw));
        box.renderBox(gfx, (int) mx, (int) my, 0f);
    }

    private void unfocusBoxes() {
        for (P2SThemedEditBox b : widgets()) {
            P2SWidgetCompat.setFocused(b, false);
        }
    }
}
