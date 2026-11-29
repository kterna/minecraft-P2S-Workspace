package com.p2s.workbench;

import com.p2s.ClientThemes;
import com.p2s.P2SClientConfig;
import com.p2s.P2SI18n;
import com.p2s.agent.llm.LlmApi;
import com.p2s.agent.llm.ThinkingLevel;
import com.p2s.screen.widget.P2SMultiLineTextEditor;
import com.p2s.screen.widget.P2SThemedEditBox;
import com.p2s.store.SkillStore;
import com.p2s.theme.P2STheme;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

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

    private static final List<LlmApi> DISPLAYED_PROTOCOLS = List.of(
            LlmApi.OPENAI_COMPLETIONS,
            LlmApi.OPENAI_RESPONSES,
            LlmApi.ANTHROPIC_MESSAGES,
            LlmApi.GOOGLE_GENERATIVE_AI
    );

    private static final List<Item> QUICK_SELECTION_ITEMS = List.of(
            Items.WOODEN_AXE,
            Items.WOODEN_HOE,
            Items.WOODEN_SHOVEL,
            Items.WOODEN_SWORD,
            Items.GOLDEN_AXE,
            Items.GOLDEN_HOE,
            Items.IRON_AXE,
            Items.STICK,
            Items.BLAZE_ROD,
            Items.BREEZE_ROD,
            Items.AMETHYST_SHARD,
            Items.COMPASS,
            Items.FEATHER,
            Items.SHEARS,
            Items.ENDER_EYE
    );

    private enum SkillTreeKind {
        SKILL_DIR,
        MAIN_DOC,
        SUBFOLDER,
        SUBDOC
    }

    private record SkillTreeRow(
            SkillTreeKind kind,
            String skillId,
            String folderKey,
            String pathOrLabel,
            int indent,
            int badgeCount,
            boolean expanded
    ) {}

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
    private final P2SThemedEditBox riskThresholdBox;
    private final P2SThemedEditBox ctxWindowBox;
    private final P2SThemedEditBox keepRecentBox;
    private final P2SThemedEditBox memGlobalBox;
    private final P2SThemedEditBox memProjectBox;
    private final P2SMultiLineTextEditor extraInstructionsEditor;
    private LlmApi protocol;
    private ThinkingLevel thinking;
    private boolean useToolCall;
    private boolean useStreaming;
    private boolean autoApplyPatch;
    private boolean confirmRequired;
    private boolean persistentMemoryEnabled;
    private boolean apiKeyMasked = true;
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
        this.riskThresholdBox = box(8, "3500");
        this.ctxWindowBox = box(10, "128000");
        this.keepRecentBox = box(10, "20000");
        this.memGlobalBox = box(8, "8");
        this.memProjectBox = box(8, "16");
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
        P2SThemedEditBox b = new P2SThemedEditBox(font, 0, 0, 120, 18, Component.literal(hint));
        b.setMaxLength(maxLen);
        b.setHint(Component.literal(hint));
        return b;
    }

    public List<P2SThemedEditBox> widgets() {
        return List.of(
                selectionItemBox, itemFilterBox,
                apiUrlBox, apiKeyBox, modelBox, tempBox,
                httpTimeoutBox, sessionTimeoutBox, maxPatchOpsBox, maxBlocksBox, riskThresholdBox, ctxWindowBox, keepRecentBox, memGlobalBox, memProjectBox,
                skillNameBox, skillDescBox, subdocPathBox
        );
    }

    public boolean hasFocusedInput() {
        for (P2SThemedEditBox b : widgets()) {
            if (b.isFocused()) return true;
        }
        return (activeTab == SubTab.LLM && extraInstructionsEditor.isFocused())
                || (activeTab == SubTab.SKILLS && skillBodyEditor.isFocused());
    }

    public void setActiveTab(SubTab tab) {
        this.activeTab = tab == null ? SubTab.GENERAL : tab;
        hideAllWidgets();
    }

    public void syncFromConfig() {
        selectionItemBox.setValue(P2SClientConfig.getSelectionItemId());
        selectionItemBox.moveCursorToStart(false);
        apiUrlBox.setValue(P2SClientConfig.getApiUrl());
        apiUrlBox.moveCursorToStart(false);
        apiKeyBox.setValue(P2SClientConfig.getApiKey());
        apiKeyBox.moveCursorToStart(false);
        modelBox.setValue(P2SClientConfig.getModel());
        modelBox.moveCursorToStart(false);
        tempBox.setValue(P2SClientConfig.temperature() == null ? "" : P2SClientConfig.temperature().toString());
        httpTimeoutBox.setValue(Integer.toString(P2SClientConfig.getHttpTimeoutSeconds()));
        sessionTimeoutBox.setValue(Integer.toString(P2SClientConfig.getSessionJobTimeoutSeconds()));
        maxPatchOpsBox.setValue(Integer.toString(P2SClientConfig.getMaxPatchOps()));
        maxBlocksBox.setValue(Integer.toString(P2SClientConfig.getMaxBlocksPerCommit()));
        riskThresholdBox.setValue(Integer.toString(P2SClientConfig.getRiskAutoApplyThreshold()));
        ctxWindowBox.setValue(Integer.toString(P2SClientConfig.getContextWindowTokens()));
        keepRecentBox.setValue(Integer.toString(P2SClientConfig.getCompactKeepRecentTokens()));
        memGlobalBox.setValue(Integer.toString(P2SClientConfig.getPersistentMemoryMaxGlobalEntries()));
        memProjectBox.setValue(Integer.toString(P2SClientConfig.getPersistentMemoryMaxProjectEntries()));
        extraInstructionsEditor.setText(P2SClientConfig.getExtraInstructions());
        protocol = P2SClientConfig.protocol();
        thinking = P2SClientConfig.thinking();
        useToolCall = P2SClientConfig.isUseToolCall();
        useStreaming = P2SClientConfig.getUseStreaming();
        autoApplyPatch = P2SClientConfig.getAutoApplyPatch();
        confirmRequired = P2SClientConfig.getConfirmRequired();
        persistentMemoryEnabled = P2SClientConfig.isPersistentMemoryEnabled();
    }

    private void applyApiKeyMask() {
        if (apiKeyMasked) {
            apiKeyBox.setFormatter((text, offset) ->
                    FormattedCharSequence.forward("*".repeat(text.length()), Style.EMPTY));
        } else {
            apiKeyBox.setFormatter((text, offset) ->
                    FormattedCharSequence.forward(text, Style.EMPTY));
        }
    }

    private void hideAllWidgets() {
        for (P2SThemedEditBox b : widgets()) {
            b.setVisible(false);
        }
    }

    public void render(GuiGraphics gfx, WbUi.Regions regions, int x, int y, int w, int h, double mx, double my) {
        hideAllWidgets();

        // Top sub-tabs strip
        int tabBarH = 30;
        WbUi.rect(gfx, x, y, w, tabBarH, WbUi.c("panel"));
        gfx.fill(x, y + tabBarH - 1, x + w, y + tabBarH, WbUi.c("line"));

        List<String> tabLabels = List.of(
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
        int footH = statusMsg.isEmpty() ? 0 : 18;
        int bodyH = Math.max(60, y + h - bodyY - footH - 4);

        switch (activeTab) {
            case GENERAL -> renderGeneralTab(gfx, regions, x + 10, bodyY, w - 20, bodyH, mx, my);
            case LLM -> renderLlmTab(gfx, regions, x + 10, bodyY, w - 20, bodyH, mx, my);
            case SKILLS -> renderSkillsTab(gfx, regions, x + 10, bodyY, w - 20, bodyH, mx, my);
        }

        if (footH > 0) {
            int fy = y + h - footH;
            WbUi.rect(gfx, x + 10, fy, w - 20, footH - 2, WbUi.c("inset"));
            gfx.drawString(font, WbUi.clip(font, statusMsg, w - 32), x + 16, fy + 4, WbUi.c(statusField), false);
        }
    }

    // ========================================================================= General & Appearance Tab

    private void renderGeneralTab(GuiGraphics gfx, WbUi.Regions regions, int x, int y, int w, int h, double mx, double my) {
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
        int baseCardH = 112 + pickerExtraH;
        int topSectionH = baseCardH + 10;
        int totalH = topSectionH + 26 + rows * (cardH + gap);

        genMaxScroll = Math.max(0, totalH - h);
        if (genScroll > genMaxScroll) genScroll = genMaxScroll;

        gfx.enableScissor(x, y, x + w, y + h);
        int curY = y - genScroll;

        // Selection item, visual picker & theme folder info
        WbUi.card(gfx, x, curY, w - 8, baseCardH, "panel", "line");
        String currentItemId = selectionItemBox.getValue().trim();
        Item resolvedItem = resolveRegisteredItem(currentItemId);
        String resolvedName = resolvedItem != null
                ? new ItemStack(resolvedItem).getHoverName().getString()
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
        positionScrolledWidget(selectionItemBox, x + 30, selY, boxW, y, y + h);
        selectionItemBox.render(gfx, (int) mx, (int) my, 0f);

        int bx = x + 30 + boxW + 6;
        if (selY >= y && selY + 18 <= y + h) {
            WbUi.button(gfx, regions, font, mx, my, bx, selY, pickBtnW, 18,
                    P2SI18n.tr(itemPickerOpen ? "screen.p2s.wb.settings.pick_close" : "screen.p2s.wb.settings.pick_item").getString(),
                    null, itemPickerOpen ? WbUi.ButtonStyle.ACCENT_OUTLINE : WbUi.ButtonStyle.SECONDARY, true, itemPickerOpen,
                    P2SI18n.tr("screen.p2s.wb.settings.pick_item_tip"), () -> {
                        itemPickerOpen = !itemPickerOpen;
                        if (itemPickerOpen) {
                            itemFilterBox.setFocused(true);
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
            renderSelectionItemPicker(gfx, regions, x + 10, nextInfoY, w - 28, pickerExtraH - 8, y, y + h, currentItemId, mx, my);
            nextInfoY += pickerExtraH;
        }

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
                    statusMsg = P2SI18n.tr("screen.p2s.status.saved").getString() + ": " + t.name();
                    statusField = "success";
                });
            }
        }
        gfx.disableScissor();
        WbUi.drawScrollbar(gfx, x + w - 4, y, h, h, totalH, genScroll);
    }

    private void renderSelectionItemPicker(
            GuiGraphics gfx, WbUi.Regions regions,
            int px, int py, int pw, int ph, int clipTop, int clipBot,
            String activeItemId, double mx, double my
    ) {
        WbUi.card(gfx, px, py, pw, ph, "inset", "line");
        int searchW = Math.min(260, pw - 14);
        positionScrolledWidget(itemFilterBox, px + 6, py + 5, searchW, clipTop, clipBot);
        itemFilterBox.render(gfx, (int) mx, (int) my, 0f);

        String query = itemFilterBox.getValue().trim().toLowerCase(Locale.ROOT);
        List<Item> candidates = new ArrayList<>();
        if (query.isEmpty()) {
            candidates.addAll(QUICK_SELECTION_ITEMS);
        }
        int slotCols = Math.max(4, (pw - 12) / 21);
        int maxItems = slotCols * 3;
        for (Item item : BuiltInRegistries.ITEM) {
            if (candidates.size() >= maxItems) {
                break;
            }
            if (item == Items.AIR) {
                continue;
            }
            if (query.isEmpty() && candidates.contains(item)) {
                continue;
            }
            ResourceLocation key = BuiltInRegistries.ITEM.getKey(item);
            String idStr = key.toString().toLowerCase(Locale.ROOT);
            String nameStr = new ItemStack(item).getHoverName().getString().toLowerCase(Locale.ROOT);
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
            ResourceLocation key = BuiltInRegistries.ITEM.getKey(item);
            String id = key.toString();
            boolean selected = id.equals(activeItemId);
            boolean hov = WbUi.isHovered(mx, my, sx, sy, slotSize, slotSize);
            int bg = selected ? WbUi.c("selected") : (hov ? WbUi.c("raised") : WbUi.c("panel"));
            int bd = selected ? WbUi.c("accent") : (hov ? WbUi.c("focus") : WbUi.c("line"));
            WbUi.box(gfx, sx, sy, slotSize, slotSize, bg, bd);
            ItemStack stack = new ItemStack(item);
            gfx.renderItem(stack, sx + 2, sy + 2);
            if (sy >= clipTop && sy + slotSize <= clipBot) {
                regions.addTooltip(sx, sy, slotSize, slotSize,
                        Component.literal(stack.getHoverName().getString() + " (" + id + ")"));
                regions.addClick(sx, sy, slotSize, slotSize, () -> applySelectionItemId(id));
            }
        }
    }

    private void applySelectionItemId(String id) {
        if (P2SClientConfig.setSelectionItemId(id, true)) {
            selectionItemBox.setValue(P2SClientConfig.getSelectionItemId());
            selectionItemBox.moveCursorToStart(false);
            statusMsg = P2SI18n.tr("screen.p2s.status.saved").getString() + ": " + selectionItemBox.getValue();
            statusField = "success";
        } else {
            statusMsg = P2SI18n.tr("screen.p2s.config.status.invalid_item_id").getString();
            statusField = "danger";
        }
    }

    private static Item resolveRegisteredItem(String rawId) {
        if (rawId == null || rawId.isBlank()) {
            return null;
        }
        ResourceLocation id = ResourceLocation.tryParse(rawId.trim().toLowerCase(Locale.ROOT));
        if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) {
            return null;
        }
        Item item = BuiltInRegistries.ITEM.get(id);
        return item == Items.AIR ? null : item;
    }

    // ========================================================================= LLM & Safety Tab

    private void renderLlmTab(GuiGraphics gfx, WbUi.Regions regions, int x, int y, int w, int h, double mx, double my) {
        int footH = 28;
        llmX = x;
        llmY = y;
        llmW = w;
        llmH = Math.max(60, h - footH - 4);

        int contentW = w - 10;
        int totalH = 504;
        llmMaxScroll = Math.max(0, totalH - llmH);
        if (llmScroll > llmMaxScroll) llmScroll = llmMaxScroll;

        gfx.enableScissor(llmX, llmY, llmX + llmW, llmY + llmH);
        int curY = llmY + 2 - llmScroll;

        // Section 1: Endpoint & Model
        int s1H = 142;
        WbUi.card(gfx, x, curY, contentW, s1H, "panel", "line");
        gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.settings.llm_conn").getString(), x + 10, curY + 7, WbUi.c("accent"), false);

        int halfW = (contentW - 28) / 2;
        labeledBox(gfx, P2SI18n.tr("screen.p2s.config.llm.api_url").getString(), apiUrlBox, x + 10, curY + 21, halfW, llmY, llmY + llmH, mx, my);

        gfx.drawString(font, P2SI18n.tr("screen.p2s.config.llm.api_key").getString(), x + 18 + halfW, curY + 21, WbUi.c("faint"), false);
        int keyBtnW = 42;
        positionScrolledWidget(apiKeyBox, x + 18 + halfW, curY + 33, Math.max(40, halfW - keyBtnW - 4), llmY, llmY + llmH);
        apiKeyBox.render(gfx, (int) mx, (int) my, 0f);
        if (curY + 33 >= llmY && curY + 51 <= llmY + llmH) {
            WbUi.button(gfx, regions, font, mx, my, x + 18 + halfW + halfW - keyBtnW, curY + 33, keyBtnW, 18,
                    apiKeyMasked ? P2SI18n.tr("screen.p2s.wb.settings.show").getString() : P2SI18n.tr("screen.p2s.wb.settings.hide").getString(),
                    null, WbUi.ButtonStyle.SECONDARY, true, !apiKeyMasked, null, () -> {
                        apiKeyMasked = !apiKeyMasked;
                        applyApiKeyMask();
                    });
        }

        int thirdW = (contentW - 36) / 3;
        labeledBox(gfx, P2SI18n.tr("screen.p2s.config.llm.model").getString(), modelBox, x + 10, curY + 56, thirdW, llmY, llmY + llmH, mx, my);
        labeledBox(gfx, P2SI18n.tr("screen.p2s.config.llm.temperature").getString(), tempBox, x + 18 + thirdW, curY + 56, thirdW, llmY, llmY + llmH, mx, my);

        gfx.drawString(font, P2SI18n.tr("screen.p2s.config.llm.thinking").getString(), x + 26 + thirdW * 2, curY + 56, WbUi.c("faint"), false);
        if (curY + 68 >= llmY && curY + 86 <= llmY + llmH) {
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
        if (curY + 106 >= llmY && curY + 126 <= llmY + llmH) {
            WbUi.drawSegmented(gfx, regions, font, mx, my, x + 10, curY + 106, contentW - 20, 20, protoLabels, activeProtoIdx,
                    idx -> protocol = DISPLAYED_PROTOCOLS.get(idx));
        }
        curY += s1H + 7;

        // Section 2: Behavior Toggles & Safety Thresholds
        int s2H = 148;
        WbUi.card(gfx, x, curY, contentW, s2H, "panel", "line");
        gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.settings.llm_safety").getString(), x + 10, curY + 7, WbUi.c("accent"), false);

        if (curY + 22 >= llmY && curY + 66 <= llmY + llmH) {
            WbUi.drawToggle(gfx, regions, font, mx, my, x + 10, curY + 21, halfW, 19,
                    P2SI18n.tr("screen.p2s.wb.settings.tool_call").getString(), useToolCall, null, () -> useToolCall = !useToolCall);
            WbUi.drawToggle(gfx, regions, font, mx, my, x + 18 + halfW, curY + 21, halfW, 19,
                    P2SI18n.tr("screen.p2s.wb.settings.streaming").getString(), useStreaming, null, () -> useStreaming = !useStreaming);
            WbUi.drawToggle(gfx, regions, font, mx, my, x + 10, curY + 44, halfW, 19,
                    P2SI18n.tr("screen.p2s.wb.settings.auto_apply").getString(), autoApplyPatch, null, () -> autoApplyPatch = !autoApplyPatch);
            WbUi.drawToggle(gfx, regions, font, mx, my, x + 18 + halfW, curY + 44, halfW, 19,
                    P2SI18n.tr("screen.p2s.wb.settings.confirm_req").getString(), confirmRequired, null, () -> confirmRequired = !confirmRequired);
        }

        int qW = (contentW - 44) / 4;
        labeledBox(gfx, P2SI18n.tr("screen.p2s.config.llm.timeout").getString(), httpTimeoutBox, x + 10, curY + 68, qW, llmY, llmY + llmH, mx, my);
        labeledBox(gfx, P2SI18n.tr("screen.p2s.config.llm.session_timeout").getString(), sessionTimeoutBox, x + 18 + qW, curY + 68, qW, llmY, llmY + llmH, mx, my);
        labeledBox(gfx, P2SI18n.tr("screen.p2s.config.llm.max_patch_ops").getString(), maxPatchOpsBox, x + 26 + qW * 2, curY + 68, qW, llmY, llmY + llmH, mx, my);
        labeledBox(gfx, P2SI18n.tr("screen.p2s.config.llm.max_blocks_per_commit").getString(), maxBlocksBox, x + 34 + qW * 3, curY + 68, qW, llmY, llmY + llmH, mx, my);

        labeledBox(gfx, P2SI18n.tr("screen.p2s.config.llm.risk_auto_apply_threshold").getString(), riskThresholdBox, x + 10, curY + 105, thirdW, llmY, llmY + llmH, mx, my);
        labeledBox(gfx, P2SI18n.tr("screen.p2s.config.llm.auto_compact_token_limit").getString(), ctxWindowBox, x + 18 + thirdW, curY + 105, thirdW, llmY, llmY + llmH, mx, my);
        labeledBox(gfx, P2SI18n.tr("screen.p2s.config.llm.compact_retain_user_tokens").getString(), keepRecentBox, x + 26 + thirdW * 2, curY + 105, thirdW, llmY, llmY + llmH, mx, my);
        curY += s2H + 7;

        // Section 3: Durable Persistent Memory
        int s3MemH = 71;
        WbUi.card(gfx, x, curY, contentW, s3MemH, "panel", "line");
        gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.settings.persistent_memory_section").getString(), x + 10, curY + 7, WbUi.c("accent"), false);
        if (curY + 31 >= llmY && curY + 50 <= llmY + llmH) {
            WbUi.drawToggle(gfx, regions, font, mx, my, x + 10, curY + 31, thirdW, 18,
                    P2SI18n.tr("screen.p2s.wb.settings.persistent_memory").getString(),
                    persistentMemoryEnabled, null, () -> persistentMemoryEnabled = !persistentMemoryEnabled);
        }
        labeledBox(gfx, P2SI18n.tr("screen.p2s.config.llm.max_global_memories").getString(), memGlobalBox, x + 18 + thirdW, curY + 19, thirdW, llmY, llmY + llmH, mx, my);
        labeledBox(gfx, P2SI18n.tr("screen.p2s.config.llm.max_project_memories").getString(), memProjectBox, x + 26 + thirdW * 2, curY + 19, thirdW, llmY, llmY + llmH, mx, my);
        gfx.drawString(font, WbUi.clip(font, P2SI18n.tr("screen.p2s.config.llm.persistent_memory_hint").getString(), contentW - 20),
                x + 10, curY + 55, WbUi.c("faint"), false);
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
            extraInstructionsEditor.setBounds(x + 8, edY, contentW - 16, edH);
            extraInstructionsEditor.render(gfx);
        }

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

    private void labeledBox(
            GuiGraphics gfx, String label, P2SThemedEditBox box,
            int bx, int by, int bw, int clipTop, int clipBot, double mx, double my
    ) {
        gfx.drawString(font, WbUi.clip(font, label, bw), bx, by, WbUi.c("faint"), false);
        positionScrolledWidget(box, bx, by + 12, bw, clipTop, clipBot);
        box.render(gfx, (int) mx, (int) my, 0f);
    }

    private void positionScrolledWidget(P2SThemedEditBox b, int bx, int by, int bw, int clipTop, int clipBot) {
        b.setX(bx);
        b.setY(by);
        b.setWidth(Math.max(30, bw));
        b.setVisible(by + 18 > clipTop && by < clipBot);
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
                confirmRequired,
                parseInt(riskThresholdBox.getValue()),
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
            P2SClientConfig.setPersistentMemoryEnabled(persistentMemoryEnabled, false);
            P2SClientConfig.setAutoApplyPatch(autoApplyPatch, true);
            statusMsg = P2SI18n.tr("screen.p2s.status.saved").getString();
            statusField = "success";
        } else {
            statusMsg = P2SI18n.tr("screen.p2s.config.status.invalid_values").getString();
            statusField = "danger";
        }
    }

    private void resetLlmConfig() {
        P2SClientConfig.resetLlmConfigDefaults(true);
        syncFromConfig();
        statusMsg = P2SI18n.tr("screen.p2s.status.reset_to_defaults").getString();
        statusField = "success";
    }

    // ========================================================================= Skills Directory Tree & Inline Editor

    private void renderSkillsTab(GuiGraphics gfx, WbUi.Regions regions, int x, int y, int w, int h, double mx, double my) {
        int listColW = Math.min(246, Math.max(150, (int) (w * 0.36)));
        int edX = x + listColW + 8;
        int edW = Math.max(120, w - listColW - 8);

        // Left: Hierarchical Skill & Subdocs Tree
        WbUi.card(gfx, x, y, listColW, h, "panel", "line");
        int hdrH = 24;
        WbUi.rect(gfx, x + 1, y + 1, listColW - 2, hdrH, WbUi.c("inset"));
        gfx.fill(x + 1, y + hdrH + 1, x + listColW - 1, y + hdrH + 2, WbUi.c("line"));

        boolean canCreateSubdoc = !selectedSkillId.isBlank() && !creatingSkill;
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
        int ry = skillListY - skillScroll;
        for (SkillTreeRow r : rows) {
            if (ry + rowH >= skillListY && ry <= skillListY + skillListH) {
                int indentPx = r.indent() * 10;
                int rx = skillListX + indentPx;
                int rw = Math.max(30, skillListW - 5 - indentPx);
                boolean hov = WbUi.isHovered(mx, my, skillListX, ry, skillListW - 5, rowH);
                boolean isSel = switch (r.kind()) {
                    case SKILL_DIR -> false;
                    case MAIN_DOC -> !creatingSkill && !creatingSubdoc
                            && r.skillId().equals(selectedSkillId) && selectedSubdocPath.isEmpty();
                    case SUBDOC -> !creatingSkill && !creatingSubdoc
                            && r.skillId().equals(selectedSkillId) && r.pathOrLabel().equals(selectedSubdocPath);
                    case SUBFOLDER -> false;
                };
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
                    case SKILL_DIR -> {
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
                    }
                    case MAIN_DOC -> {
                        WbIcons.draw(gfx, WbIcons.Icon.FILE, rx + 4, ry + 5, isSel ? WbUi.c("accent") : WbUi.c("muted"));
                        gfx.drawString(font, "SKILL.md", rx + 16, ry + 6,
                                isSel ? WbUi.c("accent") : WbUi.c("text"), false);
                        regions.addClick(skillListX, ry, skillListW - 5, rowH, () -> selectSkillDoc(r.skillId(), ""));
                    }
                    case SUBFOLDER -> {
                        String chev = r.expanded() ? "▾" : "▸";
                        gfx.drawString(font, chev, rx + 4, ry + 6, WbUi.c("muted"), false);
                        WbIcons.draw(gfx, WbIcons.Icon.FOLDER, rx + 13, ry + 5, WbUi.c("muted"));
                        String cntTxt = r.badgeCount() > 0 ? " (" + r.badgeCount() + ")" : "";
                        gfx.drawString(font, WbUi.clip(font, r.pathOrLabel() + cntTxt, Math.max(20, rw - 28)),
                                rx + 25, ry + 6, WbUi.c("muted"), false);
                        regions.addClick(skillListX, ry, skillListW - 5, rowH, () -> toggleFolder(r.folderKey()));
                    }
                    case SUBDOC -> {
                        WbIcons.draw(gfx, WbIcons.Icon.FILE, rx + 4, ry + 5, isSel ? WbUi.c("accent") : WbUi.c("faint"));
                        String leaf = r.pathOrLabel().contains("/")
                                ? r.pathOrLabel().substring(r.pathOrLabel().lastIndexOf('/') + 1)
                                : r.pathOrLabel();
                        gfx.drawString(font, WbUi.clip(font, leaf, Math.max(20, rw - 20)),
                                rx + 16, ry + 6, isSel ? WbUi.c("accent") : WbUi.c("text"), false);
                        regions.addTooltip(skillListX, ry, skillListW - 5, rowH,
                                Component.literal(r.skillId() + "/" + r.pathOrLabel()));
                        regions.addClick(skillListX, ry, skillListW - 5, rowH, () -> selectSkillDoc(r.skillId(), r.pathOrLabel()));
                    }
                }
            }
            ry += rowH + gap;
        }
        gfx.disableScissor();
        WbUi.drawScrollbar(gfx, skillListX + skillListW - 3, skillListY, skillListH, skillListH, totalH, skillScroll);

        // List footer buttons: Set Active, Delete (skill or subdoc)
        int lfy = y + h - listFootH + 2;
        boolean hasSkillSel = !creatingSkill && !selectedSkillId.isBlank();
        boolean editingSubdoc = !creatingSkill && !creatingSubdoc && !selectedSubdocPath.isBlank();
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
        int ehY = y + 1;
        WbUi.rect(gfx, edX + 1, ehY, edW - 2, hdrH, WbUi.c("inset"));
        gfx.fill(edX + 1, y + hdrH + 1, edX + edW - 1, y + hdrH + 2, WbUi.c("line"));

        String edTitle;
        if (creatingSkill) {
            edTitle = P2SI18n.tr("screen.p2s.wb.settings.skill_new_title").getString();
        } else if (creatingSubdoc) {
            edTitle = selectedSkillId + " / " + P2SI18n.tr("screen.p2s.wb.settings.new_subdoc_title").getString();
        } else if (!selectedSubdocPath.isBlank()) {
            edTitle = selectedSkillId + " / " + selectedSubdocPath;
        } else {
            edTitle = selectedSkillId + " / SKILL.md";
        }
        gfx.drawString(font, WbUi.clip(font, edTitle, edW - 84), edX + 8, y + 8, WbUi.c("text"), false);
        boolean canSave = creatingSubdoc
                ? !subdocPathBox.getValue().trim().isEmpty()
                : (!selectedSubdocPath.isBlank() || !skillNameBox.getValue().trim().isEmpty());
        WbUi.button(gfx, regions, font, mx, my, edX + edW - 68, y + 4, 62, 16,
                P2SI18n.tr("screen.p2s.common.save").getString(),
                WbIcons.Icon.CHECK, WbUi.ButtonStyle.PRIMARY, canSave, false, null, this::saveInlineSkill);

        int bodyTop = y + hdrH + 6;
        if (creatingSkill || (!creatingSubdoc && selectedSubdocPath.isBlank())) {
            int nHalf = (edW - 22) / 2;
            skillNameBox.setVisible(true);
            skillNameBox.setX(edX + 8);
            skillNameBox.setY(bodyTop);
            skillNameBox.setWidth(Math.max(40, nHalf));
            skillNameBox.render(gfx, (int) mx, (int) my, 0f);

            skillDescBox.setVisible(true);
            skillDescBox.setX(edX + 14 + nHalf);
            skillDescBox.setY(bodyTop);
            skillDescBox.setWidth(Math.max(40, nHalf));
            skillDescBox.render(gfx, (int) mx, (int) my, 0f);
            bodyTop += 24;
        } else if (creatingSubdoc) {
            gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.settings.subdoc_path_label").getString(),
                    edX + 8, bodyTop + 5, WbUi.c("faint"), false);
            int lblW = font.width(P2SI18n.tr("screen.p2s.wb.settings.subdoc_path_label").getString()) + 8;
            subdocPathBox.setVisible(true);
            subdocPathBox.setX(edX + 8 + lblW);
            subdocPathBox.setY(bodyTop);
            subdocPathBox.setWidth(Math.max(80, edW - 16 - lblW));
            subdocPathBox.render(gfx, (int) mx, (int) my, 0f);
            bodyTop += 24;
        }

        int bodyHeight = Math.max(40, y + h - bodyTop - 6);
        skillBodyEditor.setBounds(edX + 8, bodyTop, edW - 16, bodyHeight);
        skillBodyEditor.render(gfx);
    }

    private List<SkillTreeRow> buildSkillTreeRows() {
        List<SkillTreeRow> rows = new ArrayList<>();
        for (SkillStore.SkillMeta s : skills) {
            List<SkillStore.SubdocMeta> docs = subdocCache.getOrDefault(s.id(), List.of());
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
        if ((selectedSkillId.isBlank() || skills.stream().noneMatch(s -> s.id().equals(selectedSkillId)))
                && (selectFirstIfEmpty || selectedSkillId.isBlank()) && !skills.isEmpty()) {
            String active = SkillStore.activeSkillId();
            String pick = (active != null && !active.isBlank()) ? active : skills.get(0).id();
            selectSkillDoc(pick, "");
        } else if (!selectedSkillId.isBlank()) {
            selectSkillDoc(selectedSkillId, selectedSubdocPath);
        }
    }

    private void selectSkillDoc(String id, String subdocPath) {
        creatingSkill = false;
        creatingSubdoc = false;
        selectedSkillId = id == null ? "" : id;
        selectedSubdocPath = subdocPath == null ? "" : subdocPath;
        if (!selectedSkillId.isBlank()) {
            expandedSkills.add(selectedSkillId);
            expandedFolders.add(selectedSkillId + "/subdocs");
        }
        if (selectedSubdocPath.isBlank()) {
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
        skillNameBox.setFocused(true);
    }

    private void beginCreateSubdoc() {
        if (selectedSkillId.isBlank()) {
            return;
        }
        creatingSkill = false;
        creatingSubdoc = true;
        selectedSubdocPath = "";
        subdocPathBox.setValue("subdocs/custom.md");
        skillBodyEditor.setText("---\nname: \"New Subdoc\"\ndescription: \"\"\n---\n\n# Subdoc Template\n");
        subdocPathBox.setFocused(true);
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
        if (!selectedSubdocPath.isBlank()) {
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
        SkillStore.SkillDocument saved = creatingSkill || selectedSkillId.isBlank()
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
        if (activeTab == SubTab.LLM && extraInstructionsEditor.isFocused()) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                extraInstructionsEditor.setFocused(false);
                return true;
            }
            return extraInstructionsEditor.keyPressed(keyCode, modifiers);
        }
        if (activeTab == SubTab.SKILLS && skillBodyEditor.isFocused()) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                skillBodyEditor.setFocused(false);
                return true;
            }
            return skillBodyEditor.keyPressed(keyCode, modifiers);
        }
        for (P2SThemedEditBox b : widgets()) {
            if (b.isVisible() && b.isFocused()) {
                return b.keyPressed(keyCode, scanCode, modifiers);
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
            if (b.isVisible() && b.isFocused()) {
                return b.charTyped(ch, modifiers);
            }
        }
        return false;
    }

    public boolean mouseClicked(double mx, double my, int button) {
        if (activeTab == SubTab.LLM && extraInstructionsEditor.mouseClicked(mx, my, button)) {
            unfocusBoxes();
            return true;
        }
        if (activeTab == SubTab.SKILLS && skillBodyEditor.mouseClicked(mx, my, button)) {
            unfocusBoxes();
            return true;
        }
        if (button == 0) {
            extraInstructionsEditor.setFocused(false);
            skillBodyEditor.setFocused(false);
        }
        return false;
    }

    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (activeTab == SubTab.LLM && extraInstructionsEditor.mouseDragged(mx, my, button)) return true;
        if (activeTab == SubTab.SKILLS && skillBodyEditor.mouseDragged(mx, my, button)) return true;
        return false;
    }

    public boolean mouseReleased(double mx, double my, int button) {
        if (activeTab == SubTab.LLM && extraInstructionsEditor.mouseReleased(mx, my, button)) return true;
        if (activeTab == SubTab.SKILLS && skillBodyEditor.mouseReleased(mx, my, button)) return true;
        return false;
    }

    public boolean mouseScrolled(double mx, double my, double deltaY) {
        if (activeTab == SubTab.GENERAL && mx >= genX && mx < genX + genW && my >= genY && my < genY + genH) {
            genScroll = Math.max(0, Math.min(genMaxScroll, genScroll - (int) Math.round(deltaY * 22)));
            return true;
        }
        if (activeTab == SubTab.LLM) {
            if (extraInstructionsEditor.mouseScrolled(mx, my, deltaY)) return true;
            if (mx >= llmX && mx < llmX + llmW && my >= llmY && my < llmY + llmH) {
                llmScroll = Math.max(0, Math.min(llmMaxScroll, llmScroll - (int) Math.round(deltaY * 22)));
                return true;
            }
        }
        if (activeTab == SubTab.SKILLS) {
            if (skillBodyEditor.mouseScrolled(mx, my, deltaY)) return true;
            if (mx >= skillListX && mx < skillListX + skillListW && my >= skillListY && my < skillListY + skillListH) {
                skillScroll = Math.max(0, Math.min(skillMaxScroll, skillScroll - (int) Math.round(deltaY * 20)));
                return true;
            }
        }
        return false;
    }

    private void unfocusBoxes() {
        for (P2SThemedEditBox b : widgets()) {
            b.setFocused(false);
        }
    }

    private static String shortProtocolLabel(LlmApi api) {
        return switch (api) {
            case OPENAI_COMPLETIONS -> "OpenAI Chat";
            case OPENAI_RESPONSES -> "Responses";
            case ANTHROPIC_MESSAGES -> "Anthropic";
            case GOOGLE_GENERATIVE_AI -> "Gemini";
            case GOOGLE_VERTEX -> "Vertex AI";
            case BEDROCK_CONVERSE -> "Bedrock";
            case MISTRAL -> "Mistral";
        };
    }

    private static Integer parsePosInt(String raw) {
        Integer v = parseInt(raw);
        return v == null || v <= 0 ? null : v;
    }

    private static Integer parseInt(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return Integer.parseInt(raw.trim());
        } catch (Exception e) {
            return null;
        }
    }
}
