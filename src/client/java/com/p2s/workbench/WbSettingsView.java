package com.p2s.workbench;

import com.p2s.ClientSessionState;
import com.p2s.ClientThemes;
import com.p2s.P2SBackport;
import com.p2s.P2SClientConfig;
import com.p2s.P2SI18n;
import com.p2s.agent.llm.ImageGenProtocol;
import com.p2s.agent.llm.LlmApi;
import com.p2s.agent.llm.ModelListClient;
import com.p2s.agent.llm.ThinkingLevel;
import com.p2s.compat.P2SClientLifecycleCompat;
import com.p2s.compat.P2SGameCompat;
import com.p2s.compat.P2SGfx;
import com.p2s.compat.P2SInputCompat;
import com.p2s.compat.P2SWidgetCompat;
import com.p2s.screen.widget.P2SMultiLineTextEditor;
import com.p2s.screen.widget.P2SThemedEditBox;
import com.p2s.store.MemoryStore;
import com.p2s.store.SkillStore;
import com.p2s.theme.P2STheme;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Studio Stage 6: Unified Settings Hub.
 * 3 inline sub-tabs without popup jumps:
 *   1. General & Appearance (selection wand item + visual item picker, themes directory reload, 8-theme visual grid)
 *   2. LLM Protocol & Safety Limits (standard OpenAI/Responses/Anthropic/Gemini protocols, key reveal, custom instructions)
 *   3. Skills Manager (hierarchical skill & subdocs/ directory tree + inline Markdown editor)
 */
public final class WbSettingsView {
    public enum SubTab {
        GENERAL,
        LLM,
        SKILLS
    }

    private static final List<LlmApi> DISPLAYED_PROTOCOLS = P2SBackport.listOf(
            LlmApi.OPENAI_COMPLETIONS,
            LlmApi.OPENAI_RESPONSES,
            LlmApi.ANTHROPIC_MESSAGES,
            LlmApi.GOOGLE_GENERATIVE_AI
    );

    private static final List<ImageGenProtocol> DISPLAYED_IMAGE_PROTOCOLS = P2SBackport.listOf(
            ImageGenProtocol.OPENAI_IMAGES,
            ImageGenProtocol.GEMINI_NATIVE,
            ImageGenProtocol.OPENAI_CHAT_IMAGE
    );

    private static final String[] QUICK_SELECTION_ITEM_IDS = {
            "minecraft:wooden_axe",
            "minecraft:wooden_hoe",
            "minecraft:wooden_shovel",
            "minecraft:wooden_sword",
            "minecraft:golden_axe",
            "minecraft:golden_hoe",
            "minecraft:iron_axe",
            "minecraft:stick",
            "minecraft:blaze_rod",
            "minecraft:breeze_rod",
            "minecraft:amethyst_shard",
            "minecraft:compass",
            "minecraft:feather",
            "minecraft:shears",
            "minecraft:ender_eye"
    };

    private static List<Item> quickSelectionItems() {
        List<Item> out = new ArrayList<>();
        for (String id : QUICK_SELECTION_ITEM_IDS) {
            Item item = P2SGameCompat.findItem(id);
            if (item != null && !"minecraft:air".equals(P2SGameCompat.itemId(item))) {
                out.add(item);
            }
        }
        return out;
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

    private final Font font;
    private SubTab activeTab = SubTab.GENERAL;
    private String statusMsg = "";
    private String statusField = "muted";

    // General & Appearance + Visual Selection Item Picker
    private final P2SThemedEditBox selectionItemBox;
    private final P2SThemedEditBox itemFilterBox;
    private boolean itemPickerOpen;
    private int genScroll;
    private int genMaxScroll;
    private int genX, genY, genW, genH;

    // LLM & Safety
    private final P2SThemedEditBox apiUrlBox;
    private final P2SThemedEditBox apiKeyBox;
    private final P2SThemedEditBox modelBox;
    private final P2SThemedEditBox tempBox;
    private final P2SThemedEditBox httpTimeoutBox;
    private final P2SThemedEditBox sessionTimeoutBox;
    private final P2SThemedEditBox maxPatchOpsBox;
    private final P2SThemedEditBox maxBlocksBox;
    private final P2SThemedEditBox ctxWindowBox;
    private final P2SThemedEditBox keepRecentBox;
    private final P2SThemedEditBox memGlobalBox;
    private final P2SThemedEditBox memProjectBox;
    private enum ModelPickerTarget {
        NONE,
        LLM,
        IMAGE
    }

    private final P2SThemedEditBox imgApiUrlBox;
    private final P2SThemedEditBox imgApiKeyBox;
    private final P2SThemedEditBox imgModelBox;
    private final P2SThemedEditBox imgSizeBox;
    private final P2SThemedEditBox imgMaxEdgeBox;
    private final P2SThemedEditBox modelFilterBox;
    private final P2SMultiLineTextEditor extraInstructionsEditor;
    private LlmApi protocol;
    private ThinkingLevel thinking;
    private boolean useToolCall;
    private boolean useStreaming;
    private boolean persistentMemoryEnabled;
    private boolean apiKeyMasked = true;
    private boolean imgGenEnabled;
    private boolean imgGenAgentToolEnabled;
    private ImageGenProtocol imgGenProtocol = ImageGenProtocol.OPENAI_IMAGES;
    private boolean imgApiKeyMasked = true;
    private ModelPickerTarget modelPickerTarget = ModelPickerTarget.NONE;
    private boolean modelFetching;
    private ModelPickerTarget modelFetchingTarget = ModelPickerTarget.NONE;
    private List<String> fetchedModels = Collections.emptyList();
    private int modelPickerScroll;
    private int modelPickerMaxScroll;
    private int modelPickerX, modelPickerY, modelPickerW, modelPickerH;
    private final AtomicInteger modelFetchGen = new AtomicInteger();
    private boolean extraInstructionsVisible;
    private int llmScroll;
    private int llmMaxScroll;
    private int llmX, llmY, llmW, llmH;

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

    public WbSettingsView(Font font) {
        this.font = font;

        this.selectionItemBox = box(128, P2SI18n.tr("screen.p2s.config.selection_item").getString());
        this.itemFilterBox = box(64, P2SI18n.tr("screen.p2s.wb.settings.item_search_hint").getString());

        this.apiUrlBox = box(512, "https://api.openai.com/v1");
        this.apiKeyBox = box(1024, "sk-...");
        applyApiKeyMask();
        this.modelBox = box(256, "model");
        this.tempBox = box(16, "");
        this.httpTimeoutBox = box(8, "60");
        this.sessionTimeoutBox = box(8, "120");
        this.maxPatchOpsBox = box(8, "120");
        this.maxBlocksBox = box(8, "20000");
        this.ctxWindowBox = box(10, "128000");
        this.keepRecentBox = box(10, "20000");
        this.memGlobalBox = box(8, "8");
        this.memProjectBox = box(8, "16");
        this.imgApiUrlBox = box(512, ModelListClient.exampleImageUrl(ImageGenProtocol.OPENAI_IMAGES));
        this.imgApiKeyBox = box(1024, P2SI18n.tr("screen.p2s.wb.settings.img_inherit_hint").getString());
        applyImgApiKeyMask();
        this.imgModelBox = box(256, ModelListClient.exampleImageModel(ImageGenProtocol.OPENAI_IMAGES));
        this.imgSizeBox = box(32, "1024x1024");
        this.imgMaxEdgeBox = box(8, "1024");
        this.modelFilterBox = box(128, P2SI18n.tr("screen.p2s.wb.settings.models_filter_hint").getString());
        this.extraInstructionsEditor = new P2SMultiLineTextEditor(font);
        this.extraInstructionsEditor.setMaxLength(16384);
        this.extraInstructionsEditor.setShowLineNumbers(false);

        this.skillNameBox = box(80, P2SI18n.tr("screen.p2s.skill_editor.name").getString());
        this.skillDescBox = box(256, P2SI18n.tr("screen.p2s.skill_editor.description").getString());
        this.subdocPathBox = box(128, "subdocs/template.md");
        this.skillBodyEditor = new P2SMultiLineTextEditor(font);
        this.skillBodyEditor.setMaxLength(65536);

        syncFromConfig();
        reloadSkills(true);
    }

    private P2SThemedEditBox box(int maxLen, String hint) {
        P2SThemedEditBox b = new P2SThemedEditBox(font, 0, 0, 120, 18, P2SGameCompat.literal(hint));
        b.setMaxLength(maxLen);
        P2SWidgetCompat.setHint(b, P2SGameCompat.literal(hint));
        return b;
    }

    public List<P2SThemedEditBox> widgets() {
        return P2SBackport.listOf(
                selectionItemBox, itemFilterBox,
                apiUrlBox, apiKeyBox, modelBox, tempBox,
                imgApiUrlBox, imgApiKeyBox, imgModelBox, imgSizeBox, imgMaxEdgeBox, modelFilterBox,
                httpTimeoutBox, sessionTimeoutBox, maxPatchOpsBox, maxBlocksBox, ctxWindowBox, keepRecentBox, memGlobalBox, memProjectBox,
                skillNameBox, skillDescBox, subdocPathBox
        );
    }

    public boolean hasFocusedInput() {
        for (P2SThemedEditBox b : widgets()) {
            if (P2SWidgetCompat.isVisible(b) && P2SWidgetCompat.isFocused(b)) return true;
        }
        return (activeTab == SubTab.LLM && extraInstructionsVisible && extraInstructionsEditor.isFocused())
                || (activeTab == SubTab.SKILLS && skillBodyVisible && skillBodyEditor.isFocused());
    }

    public void setActiveTab(SubTab tab) {
        this.activeTab = tab == null ? SubTab.GENERAL : tab;
        hideAllWidgets();
    }

    public void syncFromConfig() {
        selectionItemBox.setValue(P2SClientConfig.getSelectionItemId());
        P2SWidgetCompat.moveCursorToStart(selectionItemBox, false);
        apiUrlBox.setValue(P2SClientConfig.getApiUrl());
        P2SWidgetCompat.moveCursorToStart(apiUrlBox, false);
        apiKeyBox.setValue(P2SClientConfig.getApiKey());
        P2SWidgetCompat.moveCursorToStart(apiKeyBox, false);
        modelBox.setValue(P2SClientConfig.getModel());
        P2SWidgetCompat.moveCursorToStart(modelBox, false);
        tempBox.setValue(P2SClientConfig.temperature() == null ? "" : P2SClientConfig.temperature().toString());
        httpTimeoutBox.setValue(Integer.toString(P2SClientConfig.getHttpTimeoutSeconds()));
        sessionTimeoutBox.setValue(Integer.toString(P2SClientConfig.getSessionJobTimeoutSeconds()));
        maxPatchOpsBox.setValue(Integer.toString(P2SClientConfig.getMaxPatchOps()));
        maxBlocksBox.setValue(Integer.toString(P2SClientConfig.getMaxBlocksPerCommit()));
        ctxWindowBox.setValue(Integer.toString(P2SClientConfig.getContextWindowTokens()));
        keepRecentBox.setValue(Integer.toString(P2SClientConfig.getCompactKeepRecentTokens()));
        memGlobalBox.setValue(Integer.toString(P2SClientConfig.getPersistentMemoryMaxGlobalEntries()));
        memProjectBox.setValue(Integer.toString(P2SClientConfig.getPersistentMemoryMaxProjectEntries()));
        extraInstructionsEditor.setText(P2SClientConfig.getExtraInstructions());
        protocol = P2SClientConfig.protocol();
        thinking = P2SClientConfig.thinking();
        useToolCall = P2SClientConfig.isUseToolCall();
        useStreaming = P2SClientConfig.getUseStreaming();
        persistentMemoryEnabled = P2SClientConfig.isPersistentMemoryEnabled();
        imgGenEnabled = P2SClientConfig.isImageGenEnabled();
        imgGenAgentToolEnabled = P2SClientConfig.isImageGenAgentToolEnabled();
        imgGenProtocol = P2SClientConfig.getImageGenProtocol();
        imgApiUrlBox.setValue(P2SClientConfig.getImageGenApiUrl());
        P2SWidgetCompat.moveCursorToStart(imgApiUrlBox, false);
        imgApiKeyBox.setValue(P2SClientConfig.getImageGenApiKey());
        P2SWidgetCompat.moveCursorToStart(imgApiKeyBox, false);
        imgModelBox.setValue(P2SClientConfig.getImageGenModel());
        P2SWidgetCompat.moveCursorToStart(imgModelBox, false);
        imgSizeBox.setValue(P2SClientConfig.getImageGenSize());
        imgMaxEdgeBox.setValue(Integer.toString(P2SClientConfig.getImageGenMaxEdge()));
        refreshProtocolHints();
    }

    private void refreshProtocolHints() {
        P2SWidgetCompat.setHint(apiUrlBox, P2SGameCompat.literal(ModelListClient.exampleUrl(protocol)));
        P2SWidgetCompat.setHint(imgApiUrlBox, P2SGameCompat.literal(ModelListClient.exampleImageUrl(imgGenProtocol)));
        P2SWidgetCompat.setHint(imgModelBox, P2SGameCompat.literal(ModelListClient.exampleImageModel(imgGenProtocol)));
    }

    private void applyApiKeyMask() {
        P2SWidgetCompat.setPasswordMask(apiKeyBox, apiKeyMasked);
    }

    private void applyImgApiKeyMask() {
        P2SWidgetCompat.setPasswordMask(imgApiKeyBox, imgApiKeyMasked);
    }

    private void hideAllWidgets() {
        for (P2SThemedEditBox b : widgets()) {
            P2SWidgetCompat.setVisible(b, false);
            b.clearScrollClip();
        }
    }

    public void render(P2SGfx gfx, WbUi.Regions regions, int x, int y, int w, int h, double mx, double my) {
        hideAllWidgets();
        extraInstructionsVisible = false;
        skillBodyVisible = false;

        // Top sub-tabs strip
        int tabBarH = 30;
        if (WbUi.isLiquidGlass()) {
            WbUi.hline(gfx, x + 8, y + tabBarH - 1, Math.max(0, w - 16), WbUi.glassDividerColor());
        } else {
            WbUi.rect(gfx, x, y, w, tabBarH, WbUi.c("panel"));
            gfx.fill(x, y + tabBarH - 1, x + w, y + tabBarH, WbUi.c("line"));
        }

        List<String> tabLabels = P2SBackport.listOf(
                P2SI18n.tr("screen.p2s.wb.settings.tab_general").getString(),
                P2SI18n.tr("screen.p2s.wb.settings.tab_llm").getString(),
                P2SI18n.tr("screen.p2s.wb.settings.tab_skills").getString()
        );
        int segW = Math.min(460, w - 20);
        WbUi.drawSegmented(gfx, regions, font, mx, my, x + 10, y + 5, segW, 20, tabLabels, activeTab.ordinal(), idx -> {
            activeTab = SubTab.values()[idx];
            statusMsg = "";
        });

        int bodyY = y + tabBarH + 6;
        // Keep footer space stable so saving once does not shift scroll height or button coordinates.
        int footH = 18;
        int bodyH = Math.max(60, y + h - bodyY - footH - 4);

        switch (activeTab) {
            case GENERAL:
                renderGeneralTab(gfx, regions, x + 10, bodyY, w - 20, bodyH, mx, my);
                break;
            case LLM:
                renderLlmTab(gfx, regions, x + 10, bodyY, w - 20, bodyH, mx, my);
                break;
            case SKILLS:
                renderSkillsTab(gfx, regions, x + 10, bodyY, w - 20, bodyH, mx, my);
                break;
        }

        if (!statusMsg.isEmpty()) {
            int fy = y + h - footH;
            WbUi.rect(gfx, x + 10, fy, w - 20, footH - 2, WbUi.c("inset"));
            gfx.drawString(font, WbUi.clip(font, statusMsg, w - 32), x + 16, fy + 4, WbUi.c(statusField), false);
        }
    }

    // ========================================================================= General & Appearance Tab

    private void renderGeneralTab(P2SGfx gfx, WbUi.Regions regions, int x, int y, int w, int h, double mx, double my) {
        genX = x;
        genY = y;
        genW = w;
        genH = h;

        List<P2STheme> themes = P2STheme.available();
        int cols = w >= 660 ? 4 : (w >= 460 ? 3 : 2);
        int gap = 8;
        int cardW = Math.max(110, (w - 14 - gap * (cols - 1)) / cols);
        int cardH = 68;
        int rows = Math.max(1, (themes.size() + cols - 1) / cols);

        int pickerExtraH = itemPickerOpen ? 124 : 0;
        int baseCardH = 140 + pickerExtraH;
        int topSectionH = baseCardH + 10;
        int totalH = topSectionH + 26 + rows * (cardH + gap);

        genMaxScroll = Math.max(0, totalH - h);
        if (genScroll > genMaxScroll) genScroll = genMaxScroll;

        gfx.enableScissor(x, y, x + w, y + h);
        regions.pushClip(x, y, w, h);
        int curY = y - genScroll;

        // Selection item, visual picker & theme folder info
        WbUi.card(gfx, x, curY, w - 8, baseCardH, "panel", "line");
        String currentItemId = selectionItemBox.getValue().trim();
        Item resolvedItem = resolveRegisteredItem(currentItemId);
        String resolvedName = resolvedItem != null
                ? P2SGameCompat.itemDisplayName(new ItemStack(resolvedItem))
                : P2SI18n.tr("screen.p2s.wb.settings.item_unknown").getString();
        gfx.drawString(font, P2SI18n.tr("screen.p2s.config.selection_item").getString(), x + 10, curY + 8, WbUi.c("text"), false);
        String previewName = "· " + resolvedName;
        gfx.drawString(font, WbUi.clip(font, previewName, Math.max(40, w - 120)),
                x + 14 + font.width(P2SI18n.tr("screen.p2s.config.selection_item").getString()),
                curY + 8, resolvedItem != null ? WbUi.c("accent") : WbUi.c("warning"), false);

        int selY = curY + 21;
        gfx.renderItem(resolvedItem != null ? new ItemStack(resolvedItem) : WbUi.hintBlockItem(currentItemId), x + 10, selY + 1);
        int pickBtnW = 68;
        int resetW = 62;
        int saveW = 50;
        int boxW = Math.max(70, w - 10 - 30 - pickBtnW - resetW - saveW - 28);
        positionScrolledWidget(selectionItemBox, x + 30, selY, boxW, x, y, x + w, y + h);
        selectionItemBox.renderBox(gfx, (int) mx, (int) my, 0f);

        int bx = x + 30 + boxW + 6;
        if (selY >= y && selY + 18 <= y + h) {
            WbUi.button(gfx, regions, font, mx, my, bx, selY, pickBtnW, 18,
                    P2SI18n.tr(itemPickerOpen ? "screen.p2s.wb.settings.pick_close" : "screen.p2s.wb.settings.pick_item").getString(),
                    null, itemPickerOpen ? WbUi.ButtonStyle.ACCENT_OUTLINE : WbUi.ButtonStyle.SECONDARY, true, itemPickerOpen,
                    P2SI18n.tr("screen.p2s.wb.settings.pick_item_tip"), () -> {
                        itemPickerOpen = !itemPickerOpen;
                        if (itemPickerOpen) {
                            P2SWidgetCompat.setFocused(itemFilterBox, true);
                        }
                    });
            bx += pickBtnW + 5;
            WbUi.button(gfx, regions, font, mx, my, bx, selY, saveW, 18,
                    P2SI18n.tr("screen.p2s.common.save").getString(), null, WbUi.ButtonStyle.PRIMARY, true, false, null, () -> {
                        applySelectionItemId(selectionItemBox.getValue());
                    });
            bx += saveW + 5;
            WbUi.button(gfx, regions, font, mx, my, bx, selY, resetW, 18,
                    P2SI18n.tr("screen.p2s.common.reset_default").getString(), null, WbUi.ButtonStyle.SECONDARY, true, false, null, () -> {
                        P2SClientConfig.setSelectionItemId(P2SClientConfig.defaultSelectionItemId(), true);
                        selectionItemBox.setValue(P2SClientConfig.getSelectionItemId());
                        statusMsg = P2SI18n.tr("screen.p2s.status.reset_to_default").getString();
                        statusField = "success";
                    });
        }

        int nextInfoY = curY + 46;
        if (itemPickerOpen) {
            renderSelectionItemPicker(gfx, regions, x + 10, nextInfoY, w - 28, pickerExtraH - 8, x, y, x + w, y + h, currentItemId, mx, my);
            nextInfoY += pickerExtraH;
        }

        // Liquid Glass UI material toggle
        if (nextInfoY >= y && nextInfoY + 22 <= y + h) {
            WbUi.drawToggle(
                    gfx, regions, font, mx, my,
                    x + 10, nextInfoY + 2, Math.min(240, w - 28), 22,
                    P2SI18n.tr("screen.p2s.wb.settings.liquid_glass").getString(),
                    P2SClientConfig.isLiquidGlassEnabled(),
                    P2SI18n.tr("screen.p2s.wb.settings.liquid_glass_tip"),
                    () -> {
                        boolean nextVal = !P2SClientConfig.isLiquidGlassEnabled();
                        P2SClientConfig.setLiquidGlassEnabled(nextVal);
                        LiquidGlassPainter.clearCache();
                        LiquidGlassBackdropBlur.invalidate();
                        statusMsg = P2SI18n.tr("screen.p2s.wb.settings.liquid_glass").getString() + ": " + (nextVal ? "ON" : "OFF");
                        statusField = "success";
                    }
            );
        }
        nextInfoY += 28;

        // Config / theme directory info + Reload Themes
        Path cfgDir = FabricLoader.getInstance().getConfigDir();
        gfx.drawString(font, WbUi.clip(font, "Config: " + cfgDir.resolve("p2s_client.json"), w - 130),
                x + 10, nextInfoY + 4, WbUi.c("faint"), false);
        gfx.drawString(font, WbUi.clip(font, "Themes: " + cfgDir.resolve("p2s_themes"), w - 130),
                x + 10, nextInfoY + 18, WbUi.c("faint"), false);
        gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.settings.theme_hint").getString(),
                x + 10, nextInfoY + 34, WbUi.c("muted"), false);
        if (nextInfoY + 6 >= y && nextInfoY + 26 <= y + h) {
            WbUi.button(gfx, regions, font, mx, my, x + w - 114, nextInfoY + 6, 98, 20,
                    P2SI18n.tr("screen.p2s.wb.settings.reload_themes").getString(),
                    WbIcons.Icon.PALETTE, WbUi.ButtonStyle.SECONDARY, true, false, null, () -> {
                        P2STheme.reload(cfgDir.resolve("p2s_themes"), P2SClientConfig.getThemeId(), err -> {});
                        statusMsg = P2SI18n.tr("screen.p2s.wb.settings.themes_reloaded", P2STheme.available().size()).getString();
                        statusField = "success";
                    });
        }
        curY += topSectionH;

        // 8-Theme Swatch Card Grid
        gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.settings.theme_grid", themes.size()).getString(),
                x, curY, WbUi.c("text"), false);
        curY += 16;

        String activeId = P2STheme.current().id();
        for (int i = 0; i < themes.size(); i++) {
            int col = i % cols;
            int row = i / cols;
            int cx = x + col * (cardW + gap);
            int cy = curY + row * (cardH + gap);
            P2STheme t = themes.get(i);
            boolean active = t.id().equals(activeId);
            boolean hov = WbUi.isHovered(mx, my, cx, cy, cardW, cardH);

            WbUi.box(gfx, cx, cy, cardW, cardH, active ? WbUi.c("selected") : (hov ? WbUi.c("raised") : WbUi.c("panel")),
                    active ? WbUi.c("accent") : (hov ? WbUi.c("focus") : WbUi.c("line")));

            int px = cx + 6;
            int py = cy + 6;
            int pw = cardW - 12;
            int ph = 34;
            WbUi.box(gfx, px, py, pw, ph, t.color("backdrop"), t.color("line"));
            WbUi.rect(gfx, px + 1, py + 1, pw - 2, 7, t.color("panel"));
            WbUi.rect(gfx, px + 1, py + 8, Math.max(12, pw / 4), ph - 9, t.color("inset"));
            WbUi.rect(gfx, px + 4, py + 12, Math.max(8, pw / 4 - 6), 3, t.color("accent"));
            WbUi.rect(gfx, px + Math.max(14, pw / 4) + 3, py + 12, Math.max(18, pw / 2), 8, t.color("raised"));
            WbUi.rect(gfx, px + Math.max(14, pw / 4) + 3, py + 23, Math.max(14, pw / 3), 6, t.color("accent"));
            WbUi.rect(gfx, px + pw - 22, py + 3, 4, 3, t.color("accent"));
            WbUi.rect(gfx, px + pw - 16, py + 3, 4, 3, t.color("success"));
            WbUi.rect(gfx, px + pw - 10, py + 3, 4, 3, t.color("warning"));

            gfx.drawString(font, WbUi.clip(font, t.name(), cardW - 36), cx + 6, cy + 44,
                    active ? WbUi.c("accent") : WbUi.c("text"), false);
            gfx.drawString(font, WbUi.clip(font, t.id(), cardW - 36), cx + 6, cy + 55, WbUi.c("faint"), false);
            if (active) {
                WbIcons.draw(gfx, WbIcons.Icon.CHECK, cx + cardW - 15, cy + 47, WbUi.c("accent"));
            }
            if (y <= cy + cardH && cy <= y + h) {
                regions.addClick(cx, cy, cardW, cardH, () -> {
                    ClientThemes.select(t.id());
                    LiquidGlassPainter.clearCache();
                    LiquidGlassBackdropBlur.invalidate();
                    statusMsg = P2SI18n.tr("screen.p2s.status.saved").getString() + ": " + t.name();
                    statusField = "success";
                });
            }
        }
        regions.popClip();
        gfx.disableScissor();
        WbUi.drawScrollbar(gfx, x + w - 4, y, h, h, totalH, genScroll);
    }

    private void renderSelectionItemPicker(
            P2SGfx gfx, WbUi.Regions regions,
            int px, int py, int pw, int ph, int clipLeft, int clipTop, int clipRight, int clipBot,
            String activeItemId, double mx, double my
    ) {
        WbUi.card(gfx, px, py, pw, ph, "inset", "line");
        int searchW = Math.min(260, pw - 14);
        positionScrolledWidget(itemFilterBox, px + 6, py + 5, searchW, clipLeft, clipTop, clipRight, clipBot);
        itemFilterBox.renderBox(gfx, (int) mx, (int) my, 0f);

        String query = itemFilterBox.getValue().trim().toLowerCase(Locale.ROOT);
        List<Item> candidates = new ArrayList<>();
        if (query.isEmpty()) {
            candidates.addAll(quickSelectionItems());
        }
        int slotCols = Math.max(4, (pw - 12) / 21);
        int maxItems = slotCols * 3;
        for (String itemId : P2SGameCompat.allItemIds()) {
            if (candidates.size() >= maxItems) {
                break;
            }
            if ("minecraft:air".equals(itemId)) {
                continue;
            }
            Item item = P2SGameCompat.findItem(itemId);
            if (item == null) {
                continue;
            }
            if (query.isEmpty() && candidates.contains(item)) {
                continue;
            }
            String idStr = itemId.toLowerCase(Locale.ROOT);
            String nameStr = P2SGameCompat.itemDisplayName(new ItemStack(item)).toLowerCase(Locale.ROOT);
            if (query.isEmpty() || idStr.contains(query) || nameStr.contains(query)) {
                candidates.add(item);
            }
        }

        if (pw - searchW - 22 > 50) {
            String hintTxt = query.isEmpty()
                    ? P2SI18n.tr("screen.p2s.wb.settings.item_presets").getString()
                    : P2SI18n.tr("screen.p2s.wb.settings.item_matches", candidates.size()).getString();
            gfx.drawString(font, WbUi.clip(font, hintTxt, pw - searchW - 22),
                    px + searchW + 12, py + 10, WbUi.c("faint"), false);
        }

        int gridX = px + 6;
        int gridY = py + 28;
        int slotSize = 20;
        int gap = 1;
        for (int i = 0; i < Math.min(candidates.size(), maxItems); i++) {
            int col = i % slotCols;
            int row = i / slotCols;
            int sx = gridX + col * (slotSize + gap);
            int sy = gridY + row * (slotSize + gap);
            if (sy + slotSize > py + ph - 4) {
                break;
            }
            Item item = candidates.get(i);
            String id = P2SGameCompat.itemId(item);
            boolean selected = id.equals(activeItemId);
            boolean hov = WbUi.isHovered(mx, my, sx, sy, slotSize, slotSize);
            int bg = selected ? WbUi.c("selected") : (hov ? WbUi.c("raised") : WbUi.c("panel"));
            int bd = selected ? WbUi.c("accent") : (hov ? WbUi.c("focus") : WbUi.c("line"));
            WbUi.box(gfx, sx, sy, slotSize, slotSize, bg, bd);
            ItemStack stack = new ItemStack(item);
            gfx.renderItem(stack, sx + 2, sy + 2);
            if (sy >= clipTop && sy + slotSize <= clipBot) {
                regions.addTooltip(sx, sy, slotSize, slotSize,
                        P2SGameCompat.literal(P2SGameCompat.itemDisplayName(stack) + " (" + id + ")"));
                regions.addClick(sx, sy, slotSize, slotSize, () -> applySelectionItemId(id));
            }
        }
    }

    private void applySelectionItemId(String id) {
        if (P2SClientConfig.setSelectionItemId(id, true)) {
            selectionItemBox.setValue(P2SClientConfig.getSelectionItemId());
            P2SWidgetCompat.moveCursorToStart(selectionItemBox, false);
            statusMsg = P2SI18n.tr("screen.p2s.status.saved").getString() + ": " + selectionItemBox.getValue();
            statusField = "success";
        } else {
            statusMsg = P2SI18n.tr("screen.p2s.config.status.invalid_item_id").getString();
            statusField = "danger";
        }
    }

    private static Item resolveRegisteredItem(String rawId) {
        String normalized = P2SGameCompat.normalizeItemId(rawId);
        if (normalized == null) {
            return null;
        }
        Item item = P2SGameCompat.findItem(normalized);
        return item == null || "minecraft:air".equals(P2SGameCompat.itemId(item)) ? null : item;
    }

    // ========================================================================= LLM & Safety Tab

    private void renderLlmTab(P2SGfx gfx, WbUi.Regions regions, int x, int y, int w, int h, double mx, double my) {
        int footH = 28;
        llmX = x;
        llmY = y;
        llmW = w;
        llmH = Math.max(60, h - footH - 4);

        int contentW = w - 10;
        int pickerExtraH = modelPickerTarget == ModelPickerTarget.NONE ? 0 : 124;
        String activeProjId = ClientSessionState.getProjectId();
        MemoryStore.MemorySnapshot memSnap = MemoryStore.load(activeProjId);
        int memRowCount = Math.min(8, memSnap.globalEntries().size() + memSnap.projectEntries().size());
        int memListH = memRowCount == 0 ? 18 : (memRowCount * 18 + 6);
        int totalH = 684 + pickerExtraH + memListH + 14;
        llmMaxScroll = Math.max(0, totalH - llmH);
        if (llmScroll > llmMaxScroll) llmScroll = llmMaxScroll;
        modelPickerX = modelPickerY = modelPickerW = modelPickerH = 0;

        gfx.enableScissor(llmX, llmY, llmX + llmW, llmY + llmH);
        regions.pushClip(llmX, llmY, llmW, llmH);
        int curY = llmY + 2 - llmScroll;

        // Section 1: Endpoint & Model
        int s1BaseH = 156;
        int s1H = s1BaseH + (modelPickerTarget == ModelPickerTarget.LLM ? 124 : 0);
        WbUi.card(gfx, x, curY, contentW, s1H, "panel", "line");
        gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.settings.llm_conn").getString(), x + 10, curY + 7, WbUi.c("accent"), false);

        int halfW = (contentW - 28) / 2;
        labeledBox(gfx, P2SI18n.tr("screen.p2s.config.llm.api_url").getString(), apiUrlBox, x + 10, curY + 21, halfW, llmX, llmY, llmX + llmW, llmY + llmH, mx, my);

        gfx.drawString(font, P2SI18n.tr("screen.p2s.config.llm.api_key").getString(), x + 18 + halfW, curY + 21, WbUi.c("faint"), false);
        int keyBtnW = 42;
        positionScrolledWidget(apiKeyBox, x + 18 + halfW, curY + 33, Math.max(40, halfW - keyBtnW - 4), llmX, llmY, llmX + llmW, llmY + llmH);
        apiKeyBox.renderBox(gfx, (int) mx, (int) my, 0f);
        if (curY + 51 > llmY && curY + 33 < llmY + llmH) {
            WbUi.button(gfx, regions, font, mx, my, x + 18 + halfW + halfW - keyBtnW, curY + 33, keyBtnW, 18,
                    apiKeyMasked ? P2SI18n.tr("screen.p2s.wb.settings.show").getString() : P2SI18n.tr("screen.p2s.wb.settings.hide").getString(),
                    null, WbUi.ButtonStyle.SECONDARY, true, !apiKeyMasked, null, () -> {
                        apiKeyMasked = !apiKeyMasked;
                        applyApiKeyMask();
                    });
        }

        int thirdW = (contentW - 36) / 3;
        int fetchBtnW = 40;
        gfx.drawString(font, WbUi.clip(font, P2SI18n.tr("screen.p2s.config.llm.model").getString(), thirdW), x + 10, curY + 56, WbUi.c("faint"), false);
        positionScrolledWidget(modelBox, x + 10, curY + 68, Math.max(40, thirdW - fetchBtnW - 4), llmX, llmY, llmX + llmW, llmY + llmH);
        modelBox.renderBox(gfx, (int) mx, (int) my, 0f);
        if (curY + 86 > llmY && curY + 68 < llmY + llmH) {
            boolean fetchingLlm = modelFetching && modelFetchingTarget == ModelPickerTarget.LLM;
            WbUi.button(gfx, regions, font, mx, my, x + 10 + thirdW - fetchBtnW, curY + 68, fetchBtnW, 18,
                    P2SI18n.tr(fetchingLlm ? "screen.p2s.wb.settings.fetching_short" : "screen.p2s.wb.settings.fetch_models").getString(),
                    null, WbUi.ButtonStyle.SECONDARY, !fetchingLlm, modelPickerTarget == ModelPickerTarget.LLM,
                    P2SI18n.tr("screen.p2s.wb.settings.fetch_models_tip"),
                    () -> startFetchModels(ModelPickerTarget.LLM));
        }
        labeledBox(gfx, P2SI18n.tr("screen.p2s.config.llm.temperature").getString(), tempBox, x + 18 + thirdW, curY + 56, thirdW, llmX, llmY, llmX + llmW, llmY + llmH, mx, my);

        gfx.drawString(font, P2SI18n.tr("screen.p2s.config.llm.thinking").getString(), x + 26 + thirdW * 2, curY + 56, WbUi.c("faint"), false);
        if (curY + 86 > llmY && curY + 68 < llmY + llmH) {
            String thinkText = thinking == null
                    ? P2SI18n.tr("screen.p2s.config.llm.provider_default").getString()
                    : thinking.id();
            WbUi.button(gfx, regions, font, mx, my, x + 26 + thirdW * 2, curY + 68, thirdW, 18,
                    thinkText, null, WbUi.ButtonStyle.SECONDARY, true, false, null,
                    () -> thinking = ThinkingLevel.cycle(thinking));
        }

        // Standard protocol segmented bar (OpenAI Chat, Responses, Anthropic, Gemini)
        gfx.drawString(font, P2SI18n.tr("screen.p2s.config.llm.protocol").getString(), x + 10, curY + 93, WbUi.c("faint"), false);
        List<String> protoLabels = new ArrayList<>(DISPLAYED_PROTOCOLS.size());
        int activeProtoIdx = -1;
        for (int i = 0; i < DISPLAYED_PROTOCOLS.size(); i++) {
            LlmApi api = DISPLAYED_PROTOCOLS.get(i);
            protoLabels.add(shortProtocolLabel(api));
            if (api == protocol) {
                activeProtoIdx = i;
            }
        }
        if (curY + 126 > llmY && curY + 106 < llmY + llmH) {
            WbUi.drawSegmented(gfx, regions, font, mx, my, x + 10, curY + 106, contentW - 20, 20, protoLabels, activeProtoIdx,
                    idx -> {
                        protocol = DISPLAYED_PROTOCOLS.get(idx);
                        refreshProtocolHints();
                    });
        }
        int exBtnW = 54;
        String llmExUrl = ModelListClient.exampleUrl(protocol);
        gfx.drawString(font, WbUi.clip(font, P2SI18n.tr("screen.p2s.wb.settings.example_url", llmExUrl).getString(), contentW - exBtnW - 26),
                x + 10, curY + 134, WbUi.c("faint"), false);
        if (curY + 148 > llmY && curY + 130 < llmY + llmH) {
            WbUi.button(gfx, regions, font, mx, my, x + contentW - 10 - exBtnW, curY + 130, exBtnW, 16,
                    P2SI18n.tr("screen.p2s.wb.settings.fill_example").getString(),
                    null, WbUi.ButtonStyle.GHOST, true, false, null, () -> {
                        apiUrlBox.setValue(llmExUrl);
                        P2SWidgetCompat.moveCursorToStart(apiUrlBox, false);
                    });
        }
        if (modelPickerTarget == ModelPickerTarget.LLM) {
            renderModelPicker(gfx, regions, x + 10, curY + s1BaseH - 2, contentW - 20, 118, llmX, llmY, llmX + llmW, llmY + llmH, mx, my);
        }
        curY += s1H + 7;

        // Section 1B: Image Generation Model (Text-to-Image & Image-to-Image)
        int sImgBaseH = 180;
        int sImgH = sImgBaseH + (modelPickerTarget == ModelPickerTarget.IMAGE ? 124 : 0);
        WbUi.card(gfx, x, curY, contentW, sImgH, "panel", "line");
        gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.settings.img_section").getString(), x + 10, curY + 7, WbUi.c("accent"), false);

        if (curY + 42 > llmY && curY + 21 < llmY + llmH) {
            WbUi.drawToggle(gfx, regions, font, mx, my, x + 10, curY + 21, halfW, 19,
                    P2SI18n.tr("screen.p2s.wb.settings.img_enabled").getString(),
                    imgGenEnabled, null, () -> imgGenEnabled = !imgGenEnabled);
            WbUi.drawToggle(gfx, regions, font, mx, my, x + 18 + halfW, curY + 21, halfW, 19,
                    P2SI18n.tr("screen.p2s.wb.settings.img_agent_tool").getString(),
                    imgGenAgentToolEnabled, null, () -> imgGenAgentToolEnabled = !imgGenAgentToolEnabled);
        }

        gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.settings.img_protocol").getString(), x + 10, curY + 45, WbUi.c("faint"), false);
        List<String> imgProtoLabels = new ArrayList<>(DISPLAYED_IMAGE_PROTOCOLS.size());
        int activeImgProtoIdx = 0;
        for (int i = 0; i < DISPLAYED_IMAGE_PROTOCOLS.size(); i++) {
            ImageGenProtocol p = DISPLAYED_IMAGE_PROTOCOLS.get(i);
            imgProtoLabels.add(p.label());
            if (p == imgGenProtocol) {
                activeImgProtoIdx = i;
            }
        }
        if (curY + 76 > llmY && curY + 56 < llmY + llmH) {
            WbUi.drawSegmented(gfx, regions, font, mx, my, x + 10, curY + 56, contentW - 20, 19, imgProtoLabels, activeImgProtoIdx,
                    idx -> {
                        imgGenProtocol = DISPLAYED_IMAGE_PROTOCOLS.get(idx);
                        refreshProtocolHints();
                    });
        }

        labeledBox(gfx, P2SI18n.tr("screen.p2s.wb.settings.img_api_url").getString(), imgApiUrlBox,
                x + 10, curY + 81, halfW, llmX, llmY, llmX + llmW, llmY + llmH, mx, my);
        gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.settings.img_api_key").getString(), x + 18 + halfW, curY + 81, WbUi.c("faint"), false);
        positionScrolledWidget(imgApiKeyBox, x + 18 + halfW, curY + 93, Math.max(40, halfW - keyBtnW - 4), llmX, llmY, llmX + llmW, llmY + llmH);
        imgApiKeyBox.renderBox(gfx, (int) mx, (int) my, 0f);
        if (curY + 111 > llmY && curY + 93 < llmY + llmH) {
            WbUi.button(gfx, regions, font, mx, my, x + 18 + halfW + halfW - keyBtnW, curY + 93, keyBtnW, 18,
                    imgApiKeyMasked ? P2SI18n.tr("screen.p2s.wb.settings.show").getString() : P2SI18n.tr("screen.p2s.wb.settings.hide").getString(),
                    null, WbUi.ButtonStyle.SECONDARY, true, !imgApiKeyMasked, null, () -> {
                        imgApiKeyMasked = !imgApiKeyMasked;
                        applyImgApiKeyMask();
                    });
        }

        gfx.drawString(font, WbUi.clip(font, P2SI18n.tr("screen.p2s.wb.settings.img_model").getString(), thirdW), x + 10, curY + 116, WbUi.c("faint"), false);
        positionScrolledWidget(imgModelBox, x + 10, curY + 128, Math.max(40, thirdW - fetchBtnW - 4), llmX, llmY, llmX + llmW, llmY + llmH);
        imgModelBox.renderBox(gfx, (int) mx, (int) my, 0f);
        if (curY + 146 > llmY && curY + 128 < llmY + llmH) {
            boolean fetchingImg = modelFetching && modelFetchingTarget == ModelPickerTarget.IMAGE;
            WbUi.button(gfx, regions, font, mx, my, x + 10 + thirdW - fetchBtnW, curY + 128, fetchBtnW, 18,
                    P2SI18n.tr(fetchingImg ? "screen.p2s.wb.settings.fetching_short" : "screen.p2s.wb.settings.fetch_models").getString(),
                    null, WbUi.ButtonStyle.SECONDARY, !fetchingImg, modelPickerTarget == ModelPickerTarget.IMAGE,
                    P2SI18n.tr("screen.p2s.wb.settings.fetch_models_tip"),
                    () -> startFetchModels(ModelPickerTarget.IMAGE));
        }
        labeledBox(gfx, P2SI18n.tr("screen.p2s.wb.settings.img_size").getString(), imgSizeBox,
                x + 18 + thirdW, curY + 116, thirdW, llmX, llmY, llmX + llmW, llmY + llmH, mx, my);
        labeledBox(gfx, P2SI18n.tr("screen.p2s.wb.settings.img_max_edge").getString(), imgMaxEdgeBox,
                x + 26 + thirdW * 2, curY + 116, thirdW, llmX, llmY, llmX + llmW, llmY + llmH, mx, my);
        String imgExUrl = ModelListClient.exampleImageUrl(imgGenProtocol);
        gfx.drawString(font, WbUi.clip(font, P2SI18n.tr("screen.p2s.wb.settings.example_url", imgExUrl).getString(), contentW - exBtnW - 26),
                x + 10, curY + 152, WbUi.c("faint"), false);
        if (curY + 166 > llmY && curY + 148 < llmY + llmH) {
            WbUi.button(gfx, regions, font, mx, my, x + contentW - 10 - exBtnW, curY + 148, exBtnW, 16,
                    P2SI18n.tr("screen.p2s.wb.settings.fill_example").getString(),
                    null, WbUi.ButtonStyle.GHOST, true, false, null, () -> {
                        imgApiUrlBox.setValue(imgExUrl);
                        P2SWidgetCompat.moveCursorToStart(imgApiUrlBox, false);
                    });
        }
        gfx.drawString(font, WbUi.clip(font, P2SI18n.tr("screen.p2s.wb.settings.img_hint").getString(), contentW - 20),
                x + 10, curY + 166, WbUi.c("faint"), false);
        if (modelPickerTarget == ModelPickerTarget.IMAGE) {
            renderModelPicker(gfx, regions, x + 10, curY + sImgBaseH - 2, contentW - 20, 118, llmX, llmY, llmX + llmW, llmY + llmH, mx, my);
        }
        curY += sImgH + 7;

        // Section 2: Behavior Toggles & Safety Thresholds
        int s2H = 124;
        WbUi.card(gfx, x, curY, contentW, s2H, "panel", "line");
        gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.settings.llm_safety").getString(), x + 10, curY + 7, WbUi.c("accent"), false);

        if (curY + 42 > llmY && curY + 21 < llmY + llmH) {
            WbUi.drawToggle(gfx, regions, font, mx, my, x + 10, curY + 21, halfW, 19,
                    P2SI18n.tr("screen.p2s.wb.settings.tool_call").getString(), useToolCall, null, () -> useToolCall = !useToolCall);
            WbUi.drawToggle(gfx, regions, font, mx, my, x + 18 + halfW, curY + 21, halfW, 19,
                    P2SI18n.tr("screen.p2s.wb.settings.streaming").getString(), useStreaming, null, () -> useStreaming = !useStreaming);
        }

        int qW = (contentW - 44) / 4;
        labeledBox(gfx, P2SI18n.tr("screen.p2s.config.llm.timeout").getString(), httpTimeoutBox, x + 10, curY + 45, qW, llmX, llmY, llmX + llmW, llmY + llmH, mx, my);
        labeledBox(gfx, P2SI18n.tr("screen.p2s.config.llm.session_timeout").getString(), sessionTimeoutBox, x + 18 + qW, curY + 45, qW, llmX, llmY, llmX + llmW, llmY + llmH, mx, my);
        labeledBox(gfx, P2SI18n.tr("screen.p2s.config.llm.max_patch_ops").getString(), maxPatchOpsBox, x + 26 + qW * 2, curY + 45, qW, llmX, llmY, llmX + llmW, llmY + llmH, mx, my);
        labeledBox(gfx, P2SI18n.tr("screen.p2s.config.llm.max_blocks_per_commit").getString(), maxBlocksBox, x + 34 + qW * 3, curY + 45, qW, llmX, llmY, llmX + llmW, llmY + llmH, mx, my);

        labeledBox(gfx, P2SI18n.tr("screen.p2s.config.llm.auto_compact_token_limit").getString(), ctxWindowBox, x + 10, curY + 82, halfW, llmX, llmY, llmX + llmW, llmY + llmH, mx, my);
        labeledBox(gfx, P2SI18n.tr("screen.p2s.config.llm.compact_retain_user_tokens").getString(), keepRecentBox, x + 18 + halfW, curY + 82, halfW, llmX, llmY, llmX + llmW, llmY + llmH, mx, my);
        curY += s2H + 7;

        // Section 3: Durable Persistent Memory (L2 Index & Project Facts)
        int s3MemH = 74 + memListH + 10;
        WbUi.card(gfx, x, curY, contentW, s3MemH, "panel", "line");
        gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.settings.persistent_memory_section").getString(), x + 10, curY + 7, WbUi.c("accent"), false);
        int totalMemEntries = memSnap.globalEntries().size() + memSnap.projectEntries().size();
        if (totalMemEntries > 0 && curY + 24 > llmY && curY + 4 < llmY + llmH) {
            int clrW = 54;
            WbUi.button(gfx, regions, font, mx, my, x + contentW - clrW - 10, curY + 4, clrW, 15,
                    P2SI18n.tr("screen.p2s.wb.settings.mem_clear_all").getString(),
                    null, WbUi.ButtonStyle.DANGER, true, false, null, () -> {
                        MemoryStore.replaceGlobal(P2SBackport.listOf());
                        if (!P2SBackport.isBlank(activeProjId)) {
                            MemoryStore.replaceProject(activeProjId, P2SBackport.listOf());
                        }
                        statusMsg = P2SI18n.tr("screen.p2s.wb.settings.mem_cleared").getString();
                        statusField = "success";
                    });
        }
        if (curY + 50 > llmY && curY + 31 < llmY + llmH) {
            WbUi.drawToggle(gfx, regions, font, mx, my, x + 10, curY + 31, thirdW, 18,
                    P2SI18n.tr("screen.p2s.wb.settings.persistent_memory").getString(),
                    persistentMemoryEnabled, null, () -> persistentMemoryEnabled = !persistentMemoryEnabled);
        }
        labeledBox(gfx, P2SI18n.tr("screen.p2s.config.llm.max_global_memories").getString(), memGlobalBox, x + 18 + thirdW, curY + 19, thirdW, llmX, llmY, llmX + llmW, llmY + llmH, mx, my);
        labeledBox(gfx, P2SI18n.tr("screen.p2s.config.llm.max_project_memories").getString(), memProjectBox, x + 26 + thirdW * 2, curY + 19, thirdW, llmX, llmY, llmX + llmW, llmY + llmH, mx, my);
        gfx.drawString(font, WbUi.clip(font, P2SI18n.tr("screen.p2s.config.llm.persistent_memory_hint").getString(), contentW - 20),
                x + 10, curY + 55, WbUi.c("faint"), false);

        int myY = curY + 70;
        WbUi.hline(gfx, x + 10, myY, contentW - 20, WbUi.isLiquidGlass() ? WbUi.glassDividerColor() : WbUi.c("line"));
        myY += 5;
        if (totalMemEntries == 0) {
            gfx.drawString(font, WbUi.clip(font, P2SI18n.tr("screen.p2s.wb.settings.mem_empty").getString(), contentW - 20),
                    x + 10, myY + 3, WbUi.c("faint"), false);
        } else {
            int drawn = 0;
            for (MemoryStore.MemoryEntry entry : memSnap.globalEntries()) {
                if (drawn >= 8) break;
                renderMemoryRow(gfx, regions, x + 10, myY, contentW - 20, true, activeProjId, entry, mx, my);
                myY += 18;
                drawn++;
            }
            for (MemoryStore.MemoryEntry entry : memSnap.projectEntries()) {
                if (drawn >= 8) break;
                renderMemoryRow(gfx, regions, x + 10, myY, contentW - 20, false, activeProjId, entry, mx, my);
                myY += 18;
                drawn++;
            }
        }
        curY += s3MemH + 7;

        // Section 4: Custom System Instructions
        int s3H = 114;
        WbUi.card(gfx, x, curY, contentW, s3H, "panel", "line");
        gfx.drawString(font, P2SI18n.tr("screen.p2s.config.llm.system_prompt").getString(), x + 10, curY + 7, WbUi.c("accent"), false);
        gfx.drawString(font, WbUi.clip(font, P2SI18n.tr("screen.p2s.wb.settings.system_prompt_hint").getString(), contentW - 20),
                x + 10, curY + 19, WbUi.c("faint"), false);
        int edY = curY + 31;
        int edH = s3H - 37;
        if (edY + edH > llmY && edY < llmY + llmH) {
            extraInstructionsVisible = true;
            extraInstructionsEditor.setBounds(x + 8, edY, contentW - 16, edH);
            extraInstructionsEditor.render(gfx);
        }

        regions.popClip();
        gfx.disableScissor();
        WbUi.drawScrollbar(gfx, x + w - 4, llmY, llmH, llmH, totalH, llmScroll);

        // Sticky Save / Reset bar
        int fy = y + llmH + 6;
        WbUi.button(gfx, regions, font, mx, my, x, fy, 110, 20,
                P2SI18n.tr("screen.p2s.common.save").getString(),
                WbIcons.Icon.CHECK, WbUi.ButtonStyle.PRIMARY, true, false, null, this::saveLlmConfig);
        WbUi.button(gfx, regions, font, mx, my, x + 116, fy, 110, 20,
                P2SI18n.tr("screen.p2s.common.reset_default").getString(),
                WbIcons.Icon.UNDO, WbUi.ButtonStyle.SECONDARY, true, false, null, this::resetLlmConfig);
    }

    private void renderMemoryRow(
            P2SGfx gfx, WbUi.Regions regions, int rx, int ry, int rw,
            boolean isGlobal, String projectId, MemoryStore.MemoryEntry entry, double mx, double my
    ) {
        if (ry + 16 <= llmY || ry >= llmY + llmH || entry == null) {
            return;
        }
        String tag = isGlobal ? "G" : "P";
        int tagCol = WbUi.c(isGlobal ? "accent" : "info");
        int tagW = WbUi.pill(gfx, font, rx, ry + 1, tag, tagCol, WbUi.c("inset"), tagCol);
        String line = !P2SBackport.isBlank(entry.key()) ? ("[" + entry.key() + "] " + entry.text()) : entry.text();
        int delW = 16;
        gfx.drawString(font, WbUi.clip(font, line, Math.max(40, rw - tagW - delW - 12)),
                rx + tagW + 6, ry + 4, WbUi.c("text"), false);
        String keyOrText = !P2SBackport.isBlank(entry.key()) ? entry.key() : entry.text();
        WbUi.button(gfx, regions, font, mx, my, rx + rw - delW, ry + 1, delW, 14,
                "×", null, WbUi.ButtonStyle.GHOST, true, false, null, () -> {
                    boolean removed = isGlobal
                            ? MemoryStore.removeGlobal(null, keyOrText)
                            : MemoryStore.removeProject(null, projectId, keyOrText);
                    if (removed) {
                        statusMsg = P2SI18n.tr("screen.p2s.wb.settings.mem_removed").getString();
                        statusField = "success";
                    }
                });
    }

    private void labeledBox(
            P2SGfx gfx, String label, P2SThemedEditBox box,
            int bx, int by, int bw, int clipLeft, int clipTop, int clipRight, int clipBot, double mx, double my
    ) {
        gfx.drawString(font, WbUi.clip(font, label, bw), bx, by, WbUi.c("faint"), false);
        positionScrolledWidget(box, bx, by + 12, bw, clipLeft, clipTop, clipRight, clipBot);
        box.renderBox(gfx, (int) mx, (int) my, 0f);
    }

    private void positionScrolledWidget(
            P2SThemedEditBox b, int bx, int by, int bw,
            int clipLeft, int clipTop, int clipRight, int clipBot
    ) {
        P2SWidgetCompat.setX(b, bx);
        P2SWidgetCompat.setY(b, by);
        P2SWidgetCompat.setWidth(b, Math.max(30, bw));
        boolean inViewport = by + 18 > clipTop && by < clipBot;
        P2SWidgetCompat.setVisible(b, inViewport);
        if (inViewport) {
            b.setScrollClip(clipLeft, clipTop, clipRight, clipBot);
        }
    }

    private void saveLlmConfig() {
        Double temperature = null;
        try {
            String v = tempBox.getValue().trim();
            if (!v.isEmpty()) {
                temperature = Double.valueOf(v);
                if (!Double.isFinite(temperature) || temperature < 0 || temperature > 2) throw new NumberFormatException();
            }
        } catch (NumberFormatException ex) {
            statusMsg = P2SI18n.tr("screen.p2s.config.llm.invalid_temperature").getString();
            statusField = "danger";
            return;
        }
        boolean ok = P2SClientConfig.setLlmConfig(
                apiUrlBox.getValue(),
                apiKeyBox.getValue(),
                modelBox.getValue(),
                parsePosInt(httpTimeoutBox.getValue()),
                useToolCall,
                parsePosInt(sessionTimeoutBox.getValue()),
                parsePosInt(maxPatchOpsBox.getValue()),
                parsePosInt(maxBlocksBox.getValue()),
                P2SClientConfig.getConfirmRequired(),
                P2SClientConfig.getRiskAutoApplyThreshold(),
                parsePosInt(ctxWindowBox.getValue()),
                parsePosInt(keepRecentBox.getValue()),
                parsePosInt(memGlobalBox.getValue()),
                parsePosInt(memProjectBox.getValue()),
                extraInstructionsEditor.getText(),
                false
        );
        if (ok) {
            P2SClientConfig.setProtocolOptions(protocol, thinking, temperature);
            P2SClientConfig.setUseStreaming(useStreaming, false);
            P2SClientConfig.setImageGenConfig(
                    imgGenEnabled,
                    imgGenAgentToolEnabled,
                    imgGenProtocol,
                    imgApiUrlBox.getValue(),
                    imgApiKeyBox.getValue(),
                    imgModelBox.getValue(),
                    imgSizeBox.getValue(),
                    parsePosInt(imgMaxEdgeBox.getValue()),
                    false
            );
            P2SClientConfig.setPersistentMemoryEnabled(persistentMemoryEnabled, true);
            statusMsg = P2SI18n.tr("screen.p2s.status.saved").getString();
            statusField = "success";
        } else {
            statusMsg = P2SI18n.tr("screen.p2s.config.status.invalid_values").getString();
            statusField = "danger";
        }
    }

    private void resetLlmConfig() {
        P2SClientConfig.resetLlmConfigDefaults(true);
        modelPickerTarget = ModelPickerTarget.NONE;
        syncFromConfig();
        statusMsg = P2SI18n.tr("screen.p2s.status.reset_to_defaults").getString();
        statusField = "success";
    }

    private void startFetchModels(ModelPickerTarget target) {
        if (target == null || target == ModelPickerTarget.NONE) {
            return;
        }
        final int gen = modelFetchGen.incrementAndGet();
        modelFetching = true;
        modelFetchingTarget = target;
        statusMsg = P2SI18n.tr("screen.p2s.wb.settings.fetching_models").getString();
        statusField = "muted";

        final String rawUrl;
        final String rawKey;
        final LlmApi llmApi = protocol;
        final ImageGenProtocol imgProto = imgGenProtocol;
        if (target == ModelPickerTarget.IMAGE) {
            String customUrl = imgApiUrlBox.getValue().trim();
            String customKey = imgApiKeyBox.getValue().trim();
            rawUrl = customUrl.isEmpty() ? apiUrlBox.getValue().trim() : customUrl;
            rawKey = customKey.isEmpty() ? apiKeyBox.getValue().trim() : customKey;
        } else {
            rawUrl = apiUrlBox.getValue().trim();
            rawKey = apiKeyBox.getValue().trim();
        }

        Thread t = new Thread(() -> {
            ModelListClient.FetchResult res = target == ModelPickerTarget.IMAGE
                    ? ModelListClient.fetchImageModels(rawUrl, rawKey, imgProto)
                    : ModelListClient.fetchModels(rawUrl, rawKey, llmApi);
            P2SClientLifecycleCompat.execute(Minecraft.getInstance(), () -> {
                if (gen != modelFetchGen.get()) {
                    return;
                }
                modelFetching = false;
                modelFetchingTarget = ModelPickerTarget.NONE;
                if (res.ok()) {
                    fetchedModels = res.models();
                    modelPickerTarget = target;
                    modelPickerScroll = 0;
                    modelFilterBox.setValue("");
                    statusMsg = P2SI18n.tr("screen.p2s.wb.settings.models_loaded", res.models().size()).getString();
                    statusField = "success";
                } else {
                    statusMsg = P2SI18n.tr("screen.p2s.wb.settings.models_failed", res.error()).getString();
                    statusField = "danger";
                }
            });
        }, "p2s-models-fetch");
        t.setDaemon(true);
        t.start();
    }

    private void renderModelPicker(
            P2SGfx gfx, WbUi.Regions regions,
            int px, int py, int pw, int ph,
            int clipLeft, int clipTop, int clipRight, int clipBot,
            double mx, double my
    ) {
        WbUi.card(gfx, px, py, pw, ph, "inset", "accent");
        int closeW = 36;
        int filterW = Math.max(80, pw - closeW - 14);
        positionScrolledWidget(modelFilterBox, px + 5, py + 5, filterW, clipLeft, clipTop, clipRight, clipBot);
        modelFilterBox.renderBox(gfx, (int) mx, (int) my, 0f);
        if (py + 23 > clipTop && py + 5 < clipBot) {
            WbUi.button(gfx, regions, font, mx, my, px + pw - closeW - 5, py + 5, closeW, 18,
                    P2SI18n.tr("screen.p2s.wb.settings.pick_close").getString(),
                    null, WbUi.ButtonStyle.GHOST, true, false, null, () -> modelPickerTarget = ModelPickerTarget.NONE);
        }

        String q = modelFilterBox.getValue().trim().toLowerCase(Locale.ROOT);
        List<String> filtered = new ArrayList<>();
        for (String id : fetchedModels) {
            if (q.isEmpty() || id.toLowerCase(Locale.ROOT).contains(q)) {
                filtered.add(id);
            }
        }
        String currentVal = (modelPickerTarget == ModelPickerTarget.IMAGE ? imgModelBox : modelBox).getValue().trim();

        int listX = px + 5;
        int listY = py + 27;
        int listW = pw - 10;
        int listH = Math.max(20, ph - 32);
        modelPickerX = listX;
        modelPickerY = listY;
        modelPickerW = listW;
        modelPickerH = listH;

        int rowH = 16;
        int contentH = filtered.size() * rowH;
        modelPickerMaxScroll = Math.max(0, contentH - listH);
        if (modelPickerScroll > modelPickerMaxScroll) modelPickerScroll = modelPickerMaxScroll;

        int scLeft = Math.max(clipLeft, listX);
        int scTop = Math.max(clipTop, listY);
        int scRight = Math.min(clipRight, listX + listW);
        int scBot = Math.min(clipBot, listY + listH);
        if (scRight <= scLeft || scBot <= scTop) {
            return;
        }
        gfx.enableScissor(scLeft, scTop, scRight, scBot);
        regions.pushClip(scLeft, scTop, scRight - scLeft, scBot - scTop);

        if (filtered.isEmpty()) {
            gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.settings.models_empty").getString(),
                    listX + 4, listY + 4, WbUi.c("faint"), false);
        } else {
            int ry = listY - modelPickerScroll;
            for (int i = 0; i < filtered.size(); i++) {
                String modelId = filtered.get(i);
                if (ry + rowH >= scTop && ry <= scBot) {
                    boolean selected = modelId.equals(currentVal);
                    boolean hov = WbUi.isHovered(mx, my, listX, ry, listW - 6, rowH - 1);
                    if (selected || hov) {
                        WbUi.rect(gfx, listX, ry, listW - 6, rowH - 1, WbUi.c(selected ? "selected" : "raised"));
                    }
                    gfx.drawString(font, WbUi.clip(font, modelId, listW - 14),
                            listX + 5, ry + 4, WbUi.c(selected ? "accent" : "text"), false);
                    final ModelPickerTarget tgt = modelPickerTarget;
                    regions.addClick(listX, ry, listW - 6, rowH - 1, () -> {
                        P2SThemedEditBox dst = tgt == ModelPickerTarget.IMAGE ? imgModelBox : modelBox;
                        dst.setValue(modelId);
                        P2SWidgetCompat.moveCursorToStart(dst, false);
                        modelPickerTarget = ModelPickerTarget.NONE;
                        statusMsg = P2SI18n.tr("screen.p2s.wb.settings.model_selected", modelId).getString();
                        statusField = "success";
                    });
                }
                ry += rowH;
            }
        }
        regions.popClip();
        gfx.enableScissor(clipLeft, clipTop, clipRight, clipBot);
        WbUi.drawScrollbar(gfx, listX + listW - 4, listY, listH, listH, contentH, modelPickerScroll);
    }

    // ========================================================================= Skills Directory Tree & Inline Editor

    private void renderSkillsTab(P2SGfx gfx, WbUi.Regions regions, int x, int y, int w, int h, double mx, double my) {
        int listColW = Math.min(246, Math.max(150, (int) (w * 0.36)));
        int edX = x + listColW + 8;
        int edW = Math.max(120, w - listColW - 8);

        // Left: Hierarchical Skill & Subdocs Tree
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

        // List footer buttons: Set Active, Delete (skill or subdoc)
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

        // Right: Inline Markdown Editor (SKILL.md or subdoc)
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
            gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.settings.subdoc_path_label").getString(),
                    edX + 8, bodyTop + 5, WbUi.c("faint"), false);
            int lblW = font.width(P2SI18n.tr("screen.p2s.wb.settings.subdoc_path_label").getString()) + 8;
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
        subdocPathBox.setValue("subdocs/custom.md");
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

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (activeTab == SubTab.LLM && modelPickerTarget != ModelPickerTarget.NONE && keyCode == P2SInputCompat.KEY_ESCAPE) {
            modelPickerTarget = ModelPickerTarget.NONE;
            return true;
        }
        if (activeTab == SubTab.LLM && extraInstructionsEditor.isFocused()) {
            if (keyCode == P2SInputCompat.KEY_ESCAPE) {
                extraInstructionsEditor.setFocused(false);
                return true;
            }
            return extraInstructionsEditor.keyPressed(keyCode, modifiers);
        }
        if (activeTab == SubTab.SKILLS && skillBodyEditor.isFocused()) {
            if (keyCode == P2SInputCompat.KEY_ESCAPE) {
                skillBodyEditor.setFocused(false);
                return true;
            }
            return skillBodyEditor.keyPressed(keyCode, modifiers);
        }
        for (P2SThemedEditBox b : widgets()) {
            if (P2SWidgetCompat.isVisible(b) && P2SWidgetCompat.isFocused(b)) {
                return P2SWidgetCompat.keyPressed(b, keyCode, scanCode, modifiers);
            }
        }
        return false;
    }

    public boolean charTyped(char ch, int modifiers) {
        if (activeTab == SubTab.LLM && extraInstructionsEditor.isFocused()) {
            return extraInstructionsEditor.charTyped(ch, modifiers);
        }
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
        boolean inLlmViewport = mx >= llmX && mx < llmX + llmW && my >= llmY && my < llmY + llmH;
        if (activeTab == SubTab.LLM && extraInstructionsVisible && inLlmViewport
                && extraInstructionsEditor.mouseClicked(mx, my, button)) {
            unfocusBoxes();
            return true;
        }
        boolean inSkillViewport = mx >= skillEdX && mx < skillEdX + skillEdW && my >= skillEdY && my < skillEdY + skillEdH;
        if (activeTab == SubTab.SKILLS && skillBodyVisible && inSkillViewport
                && skillBodyEditor.mouseClicked(mx, my, button)) {
            unfocusBoxes();
            return true;
        }
        if (button == P2SInputCompat.MOUSE_LEFT) {
            extraInstructionsEditor.setFocused(false);
            skillBodyEditor.setFocused(false);
        }
        return false;
    }

    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (activeTab == SubTab.LLM && extraInstructionsVisible && extraInstructionsEditor.mouseDragged(mx, my, button)) return true;
        if (activeTab == SubTab.SKILLS && skillBodyVisible && skillBodyEditor.mouseDragged(mx, my, button)) return true;
        return false;
    }

    public boolean mouseReleased(double mx, double my, int button) {
        if (activeTab == SubTab.LLM && extraInstructionsVisible && extraInstructionsEditor.mouseReleased(mx, my, button)) return true;
        if (activeTab == SubTab.SKILLS && skillBodyVisible && skillBodyEditor.mouseReleased(mx, my, button)) return true;
        return false;
    }

    public boolean mouseScrolled(double mx, double my, double deltaY) {
        if (activeTab == SubTab.GENERAL && mx >= genX && mx < genX + genW && my >= genY && my < genY + genH) {
            genScroll = Math.max(0, Math.min(genMaxScroll, genScroll - (int) Math.round(deltaY * 22)));
            return true;
        }
        if (activeTab == SubTab.LLM) {
            if (modelPickerTarget != ModelPickerTarget.NONE
                    && mx >= modelPickerX && mx < modelPickerX + modelPickerW
                    && my >= modelPickerY && my < modelPickerY + modelPickerH) {
                modelPickerScroll = Math.max(0, Math.min(modelPickerMaxScroll, modelPickerScroll - (int) Math.round(deltaY * 18)));
                return true;
            }
            boolean inLlmViewport = mx >= llmX && mx < llmX + llmW && my >= llmY && my < llmY + llmH;
            if (extraInstructionsVisible && inLlmViewport && extraInstructionsEditor.contains(mx, my)
                    && extraInstructionsEditor.mouseScrolled(mx, my, deltaY)) {
                return true;
            }
            if (inLlmViewport) {
                llmScroll = Math.max(0, Math.min(llmMaxScroll, llmScroll - (int) Math.round(deltaY * 22)));
                return true;
            }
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
        return false;
    }

    private void unfocusBoxes() {
        for (P2SThemedEditBox b : widgets()) {
            P2SWidgetCompat.setFocused(b, false);
        }
    }

    private static String shortProtocolLabel(LlmApi api) {
        switch (api) {
            case OPENAI_COMPLETIONS:
                return "OpenAI Chat";
            case OPENAI_RESPONSES:
                return "Responses";
            case ANTHROPIC_MESSAGES:
                return "Anthropic";
            case GOOGLE_GENERATIVE_AI:
                return "Gemini";
            case GOOGLE_VERTEX:
                return "Vertex AI";
            case BEDROCK_CONVERSE:
                return "Bedrock";
            case MISTRAL:
                return "Mistral";
            default:
                return api.name();
        }
    }

    private static Integer parsePosInt(String raw) {
        Integer v = parseInt(raw);
        return v == null || v <= 0 ? null : v;
    }

    private static Integer parseInt(String raw) {
        if (raw == null || P2SBackport.isBlank(raw)) return null;
        try {
            return Integer.parseInt(raw.trim());
        } catch (Exception e) {
            return null;
        }
    }
}
