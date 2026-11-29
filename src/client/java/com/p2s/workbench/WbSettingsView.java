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
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Studio Stage 6: Unified Settings Hub.
 * 3 inline sub-tabs without popup jumps:
 *   1. General & Appearance (selection wand item, themes directory reload, 8-theme visual mini-UI grid)
 *   2. LLM Protocol & Safety Limits (API URL, masked key toggle, segmented protocol/thinking, switches, extra prompt editor)
 *   3. Skills Manager (left skill list + right inline Markdown SKILL.md editor)
 */
public final class WbSettingsView {
    public enum SubTab {
        GENERAL,
        LLM,
        SKILLS
    }

    private final Font font;
    private SubTab activeTab = SubTab.GENERAL;
    private String statusMsg = "";
    private String statusField = "muted";

    // General & Appearance
    private final P2SThemedEditBox selectionItemBox;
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
    private final P2SMultiLineTextEditor extraInstructionsEditor;
    private LlmApi protocol;
    private ThinkingLevel thinking;
    private boolean useToolCall;
    private boolean useStreaming;
    private boolean autoApplyPatch;
    private boolean confirmRequired;
    private boolean apiKeyMasked = true;
    private int llmScroll;
    private int llmMaxScroll;
    private int llmX, llmY, llmW, llmH;

    // Skills inline manager & editor
    private final P2SThemedEditBox skillNameBox;
    private final P2SThemedEditBox skillDescBox;
    private final P2SMultiLineTextEditor skillBodyEditor;
    private List<SkillStore.SkillMeta> skills = new ArrayList<>();
    private String selectedSkillId = "";
    private boolean creatingSkill;
    private int skillScroll;
    private int skillMaxScroll;
    private int skillListX, skillListY, skillListW, skillListH;

    public WbSettingsView(Font font) {
        this.font = font;

        this.selectionItemBox = box(128, P2SI18n.tr("screen.p2s.config.selection_item").getString());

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
        this.extraInstructionsEditor = new P2SMultiLineTextEditor(font);
        this.extraInstructionsEditor.setMaxLength(16384);
        this.extraInstructionsEditor.setShowLineNumbers(false);

        this.skillNameBox = box(80, P2SI18n.tr("screen.p2s.skill_editor.name").getString());
        this.skillDescBox = box(256, P2SI18n.tr("screen.p2s.skill_editor.description").getString());
        this.skillBodyEditor = new P2SMultiLineTextEditor(font);
        this.skillBodyEditor.setMaxLength(65536);

        syncFromConfig();
        reloadSkills(false);
    }

    private P2SThemedEditBox box(int maxLen, String hint) {
        P2SThemedEditBox b = new P2SThemedEditBox(font, 0, 0, 120, 18, net.minecraft.network.chat.Component.literal(hint));
        b.setMaxLength(maxLen);
        b.setHint(net.minecraft.network.chat.Component.literal(hint));
        return b;
    }

    public List<P2SThemedEditBox> widgets() {
        return List.of(
                selectionItemBox,
                apiUrlBox, apiKeyBox, modelBox, tempBox,
                httpTimeoutBox, sessionTimeoutBox, maxPatchOpsBox, maxBlocksBox, riskThresholdBox, ctxWindowBox, keepRecentBox,
                skillNameBox, skillDescBox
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
        extraInstructionsEditor.setText(P2SClientConfig.getExtraInstructions());
        protocol = P2SClientConfig.protocol();
        thinking = P2SClientConfig.thinking();
        useToolCall = P2SClientConfig.isUseToolCall();
        useStreaming = P2SClientConfig.getUseStreaming();
        autoApplyPatch = P2SClientConfig.getAutoApplyPatch();
        confirmRequired = P2SClientConfig.getConfirmRequired();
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
        int topSectionH = 114;
        int totalH = topSectionH + 26 + rows * (cardH + gap);

        genMaxScroll = Math.max(0, totalH - h);
        if (genScroll > genMaxScroll) genScroll = genMaxScroll;

        gfx.enableScissor(x, y, x + w, y + h);
        int curY = y - genScroll;

        // Selection item & config paths card
        WbUi.card(gfx, x, curY, w - 8, 104, "panel", "line");
        gfx.drawString(font, P2SI18n.tr("screen.p2s.config.selection_item").getString(), x + 10, curY + 8, WbUi.c("text"), false);
        int selY = curY + 21;
        gfx.renderItem(WbUi.hintBlockItem(selectionItemBox.getValue()), x + 10, selY + 1);
        int resetW = 66;
        int saveW = 54;
        int boxW = Math.max(80, w - 10 - 30 - resetW - saveW - 22);
        positionScrolledWidget(selectionItemBox, x + 30, selY, boxW, y, y + h);
        selectionItemBox.render(gfx, (int) mx, (int) my, 0f);

        WbUi.button(gfx, regions, font, mx, my, x + 30 + boxW + 6, selY, saveW, 18,
                P2SI18n.tr("screen.p2s.common.save").getString(), null, WbUi.ButtonStyle.PRIMARY, true, false, null, () -> {
                    if (P2SClientConfig.setSelectionItemId(selectionItemBox.getValue(), true)) {
                        selectionItemBox.setValue(P2SClientConfig.getSelectionItemId());
                        statusMsg = P2SI18n.tr("screen.p2s.status.saved").getString();
                        statusField = "success";
                    } else {
                        statusMsg = P2SI18n.tr("screen.p2s.config.status.invalid_item_id").getString();
                        statusField = "danger";
                    }
                });
        WbUi.button(gfx, regions, font, mx, my, x + 30 + boxW + saveW + 12, selY, resetW, 18,
                P2SI18n.tr("screen.p2s.common.reset_default").getString(), null, WbUi.ButtonStyle.SECONDARY, true, false, null, () -> {
                    P2SClientConfig.setSelectionItemId(P2SClientConfig.defaultSelectionItemId(), true);
                    selectionItemBox.setValue(P2SClientConfig.getSelectionItemId());
                    statusMsg = P2SI18n.tr("screen.p2s.status.reset_to_default").getString();
                    statusField = "success";
                });

        // Config / theme directory info + Reload Themes
        Path cfgDir = FabricLoader.getInstance().getConfigDir();
        gfx.drawString(font, WbUi.clip(font, "Config: " + cfgDir.resolve("p2s_client.json"), w - 130),
                x + 10, curY + 50, WbUi.c("faint"), false);
        gfx.drawString(font, WbUi.clip(font, "Themes: " + cfgDir.resolve("p2s_themes"), w - 130),
                x + 10, curY + 64, WbUi.c("faint"), false);
        gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.settings.theme_hint").getString(),
                x + 10, curY + 80, WbUi.c("muted"), false);
        WbUi.button(gfx, regions, font, mx, my, x + w - 114, curY + 52, 98, 20,
                P2SI18n.tr("screen.p2s.wb.settings.reload_themes").getString(),
                WbIcons.Icon.PALETTE, WbUi.ButtonStyle.SECONDARY, true, false, null, () -> {
                    P2STheme.reload(cfgDir.resolve("p2s_themes"), P2SClientConfig.getThemeId(), err -> {});
                    statusMsg = P2SI18n.tr("screen.p2s.wb.settings.themes_reloaded", P2STheme.available().size()).getString();
                    statusField = "success";
                });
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

            // Mini Studio UI preview thumbnail inside top half of swatch card
            int px = cx + 6;
            int py = cy + 6;
            int pw = cardW - 12;
            int ph = 34;
            WbUi.box(gfx, px, py, pw, ph, t.color("backdrop"), t.color("line"));
            WbUi.rect(gfx, px + 1, py + 1, pw - 2, 7, t.color("panel")); // mini topbar
            WbUi.rect(gfx, px + 1, py + 8, Math.max(12, pw / 4), ph - 9, t.color("inset")); // mini left rail
            WbUi.rect(gfx, px + 4, py + 12, Math.max(8, pw / 4 - 6), 3, t.color("accent")); // active nav
            WbUi.rect(gfx, px + Math.max(14, pw / 4) + 3, py + 12, Math.max(18, pw / 2), 8, t.color("raised")); // chat bubble
            WbUi.rect(gfx, px + Math.max(14, pw / 4) + 3, py + 23, Math.max(14, pw / 3), 6, t.color("accent")); // cta pill
            // Accent / success / warning dots
            WbUi.rect(gfx, px + pw - 22, py + 3, 4, 3, t.color("accent"));
            WbUi.rect(gfx, px + pw - 16, py + 3, 4, 3, t.color("success"));
            WbUi.rect(gfx, px + pw - 10, py + 3, 4, 3, t.color("warning"));

            // Label & active pill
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

    // ========================================================================= LLM & Safety Tab

    private void renderLlmTab(GuiGraphics gfx, WbUi.Regions regions, int x, int y, int w, int h, double mx, double my) {
        int footH = 28;
        llmX = x;
        llmY = y;
        llmW = w;
        llmH = Math.max(60, h - footH - 4);

        int contentW = w - 10;
        int totalH = 446;
        llmMaxScroll = Math.max(0, totalH - llmH);
        if (llmScroll > llmMaxScroll) llmScroll = llmMaxScroll;

        gfx.enableScissor(llmX, llmY, llmX + llmW, llmY + llmH);
        int curY = llmY + 2 - llmScroll;

        // Section 1: Endpoint & Model
        int s1H = 148;
        WbUi.card(gfx, x, curY, contentW, s1H, "panel", "line");
        gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.settings.llm_conn").getString(), x + 10, curY + 7, WbUi.c("accent"), false);

        int halfW = (contentW - 28) / 2;
        labeledBox(gfx, P2SI18n.tr("screen.p2s.config.llm.api_url").getString(), apiUrlBox, x + 10, curY + 22, halfW, llmY, llmY + llmH, mx, my);

        // API Key with Mask/Reveal button
        gfx.drawString(font, P2SI18n.tr("screen.p2s.config.llm.api_key").getString(), x + 18 + halfW, curY + 22, WbUi.c("faint"), false);
        int keyBtnW = 42;
        positionScrolledWidget(apiKeyBox, x + 18 + halfW, curY + 34, Math.max(40, halfW - keyBtnW - 4), llmY, llmY + llmH);
        apiKeyBox.render(gfx, (int) mx, (int) my, 0f);
        if (curY + 34 >= llmY && curY + 52 <= llmY + llmH) {
            WbUi.button(gfx, regions, font, mx, my, x + 18 + halfW + halfW - keyBtnW, curY + 34, keyBtnW, 18,
                    apiKeyMasked ? P2SI18n.tr("screen.p2s.wb.settings.show").getString() : P2SI18n.tr("screen.p2s.wb.settings.hide").getString(),
                    null, WbUi.ButtonStyle.SECONDARY, true, !apiKeyMasked, null, () -> {
                        apiKeyMasked = !apiKeyMasked;
                        applyApiKeyMask();
                    });
        }

        // Model + Temperature + Thinking
        int thirdW = (contentW - 36) / 3;
        labeledBox(gfx, P2SI18n.tr("screen.p2s.config.llm.model").getString(), modelBox, x + 10, curY + 58, thirdW, llmY, llmY + llmH, mx, my);
        labeledBox(gfx, P2SI18n.tr("screen.p2s.config.llm.temperature").getString(), tempBox, x + 18 + thirdW, curY + 58, thirdW, llmY, llmY + llmH, mx, my);

        gfx.drawString(font, P2SI18n.tr("screen.p2s.config.llm.thinking").getString(), x + 26 + thirdW * 2, curY + 58, WbUi.c("faint"), false);
        if (curY + 70 >= llmY && curY + 88 <= llmY + llmH) {
            String thinkText = thinking == null
                    ? P2SI18n.tr("screen.p2s.config.llm.provider_default").getString()
                    : thinking.id();
            WbUi.button(gfx, regions, font, mx, my, x + 26 + thirdW * 2, curY + 70, thirdW, 18,
                    thinkText, null, WbUi.ButtonStyle.SECONDARY, true, false, null,
                    () -> thinking = ThinkingLevel.cycle(thinking));
        }

        // Protocol segmented bar
        gfx.drawString(font, P2SI18n.tr("screen.p2s.config.llm.protocol").getString(), x + 10, curY + 96, WbUi.c("faint"), false);
        LlmApi[] apis = LlmApi.values();
        List<String> protoLabels = new ArrayList<>();
        int activeProtoIdx = 0;
        for (int i = 0; i < apis.length; i++) {
            protoLabels.add(shortProtocolLabel(apis[i]));
            if (apis[i] == protocol) activeProtoIdx = i;
        }
        if (curY + 109 >= llmY && curY + 129 <= llmY + llmH) {
            WbUi.drawSegmented(gfx, regions, font, mx, my, x + 10, curY + 109, contentW - 20, 20, protoLabels, activeProtoIdx,
                    idx -> protocol = apis[idx]);
        }
        curY += s1H + 8;

        // Section 2: Behavior Toggles & Safety Thresholds
        int s2H = 152;
        WbUi.card(gfx, x, curY, contentW, s2H, "panel", "line");
        gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.settings.llm_safety").getString(), x + 10, curY + 7, WbUi.c("accent"), false);

        if (curY + 22 >= llmY && curY + 66 <= llmY + llmH) {
            WbUi.drawToggle(gfx, regions, font, mx, my, x + 10, curY + 22, halfW, 19,
                    P2SI18n.tr("screen.p2s.wb.settings.tool_call").getString(), useToolCall, null, () -> useToolCall = !useToolCall);
            WbUi.drawToggle(gfx, regions, font, mx, my, x + 18 + halfW, curY + 22, halfW, 19,
                    P2SI18n.tr("screen.p2s.wb.settings.streaming").getString(), useStreaming, null, () -> useStreaming = !useStreaming);
            WbUi.drawToggle(gfx, regions, font, mx, my, x + 10, curY + 45, halfW, 19,
                    P2SI18n.tr("screen.p2s.wb.settings.auto_apply").getString(), autoApplyPatch, null, () -> autoApplyPatch = !autoApplyPatch);
            WbUi.drawToggle(gfx, regions, font, mx, my, x + 18 + halfW, curY + 45, halfW, 19,
                    P2SI18n.tr("screen.p2s.wb.settings.confirm_req").getString(), confirmRequired, null, () -> confirmRequired = !confirmRequired);
        }

        int qW = (contentW - 44) / 4;
        labeledBox(gfx, P2SI18n.tr("screen.p2s.config.llm.timeout").getString(), httpTimeoutBox, x + 10, curY + 70, qW, llmY, llmY + llmH, mx, my);
        labeledBox(gfx, P2SI18n.tr("screen.p2s.config.llm.session_timeout").getString(), sessionTimeoutBox, x + 18 + qW, curY + 70, qW, llmY, llmY + llmH, mx, my);
        labeledBox(gfx, P2SI18n.tr("screen.p2s.config.llm.max_patch_ops").getString(), maxPatchOpsBox, x + 26 + qW * 2, curY + 70, qW, llmY, llmY + llmH, mx, my);
        labeledBox(gfx, P2SI18n.tr("screen.p2s.config.llm.max_blocks_per_commit").getString(), maxBlocksBox, x + 34 + qW * 3, curY + 70, qW, llmY, llmY + llmH, mx, my);

        labeledBox(gfx, P2SI18n.tr("screen.p2s.config.llm.risk_auto_apply_threshold").getString(), riskThresholdBox, x + 10, curY + 108, thirdW, llmY, llmY + llmH, mx, my);
        labeledBox(gfx, P2SI18n.tr("screen.p2s.config.llm.auto_compact_token_limit").getString(), ctxWindowBox, x + 18 + thirdW, curY + 108, thirdW, llmY, llmY + llmH, mx, my);
        labeledBox(gfx, P2SI18n.tr("screen.p2s.config.llm.compact_retain_user_tokens").getString(), keepRecentBox, x + 26 + thirdW * 2, curY + 108, thirdW, llmY, llmY + llmH, mx, my);
        curY += s2H + 8;

        // Section 3: Extra System Instructions inline editor
        int s3H = 104;
        WbUi.card(gfx, x, curY, contentW, s3H, "panel", "line");
        gfx.drawString(font, P2SI18n.tr("screen.p2s.config.llm.system_prompt").getString(), x + 10, curY + 7, WbUi.c("accent"), false);
        int edY = curY + 20;
        int edH = s3H - 26;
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
                extraInstructionsEditor.getText(),
                false
        );
        if (ok) {
            P2SClientConfig.setProtocolOptions(protocol, thinking, temperature);
            P2SClientConfig.setUseStreaming(useStreaming, false);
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

    // ========================================================================= Inline Skills Manager Tab

    private void renderSkillsTab(GuiGraphics gfx, WbUi.Regions regions, int x, int y, int w, int h, double mx, double my) {
        int listColW = Math.min(210, Math.max(135, (int) (w * 0.34)));
        int edX = x + listColW + 8;
        int edW = Math.max(120, w - listColW - 8);

        // Left: Skill Master List
        WbUi.card(gfx, x, y, listColW, h, "panel", "line");
        int hdrH = 24;
        WbUi.rect(gfx, x + 1, y + 1, listColW - 2, hdrH, WbUi.c("inset"));
        gfx.fill(x + 1, y + hdrH + 1, x + listColW - 1, y + hdrH + 2, WbUi.c("line"));
        gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.settings.skills_list", skills.size()).getString(),
                x + 8, y + 8, WbUi.c("text"), false);
        WbUi.button(gfx, regions, font, mx, my, x + listColW - 46, y + 4, 40, 16,
                P2SI18n.tr("screen.p2s.common.new").getString(), WbIcons.Icon.PLUS, WbUi.ButtonStyle.PRIMARY,
                true, creatingSkill, null, this::beginCreateSkill);

        skillListX = x + 4;
        skillListY = y + hdrH + 4;
        skillListW = listColW - 8;
        int listFootH = 26;
        skillListH = Math.max(40, h - hdrH - listFootH - 10);

        String activeSkillId = SkillStore.activeSkillId();
        int rowH = 30;
        int totalH = Math.max(1, skills.size()) * (rowH + 4);
        skillMaxScroll = Math.max(0, totalH - skillListH);
        if (skillScroll > skillMaxScroll) skillScroll = skillMaxScroll;

        gfx.enableScissor(skillListX, skillListY, skillListX + skillListW, skillListY + skillListH);
        int ry = skillListY - skillScroll;
        for (SkillStore.SkillMeta s : skills) {
            if (ry + rowH >= skillListY && ry <= skillListY + skillListH) {
                boolean sel = !creatingSkill && s.id().equals(selectedSkillId);
                boolean act = s.id().equals(activeSkillId);
                boolean hov = WbUi.isHovered(mx, my, skillListX, ry, skillListW - 5, rowH);
                if (sel) {
                    WbUi.accentCard(gfx, skillListX, ry, skillListW - 5, rowH, "selected", "accent");
                } else {
                    WbUi.card(gfx, skillListX, ry, skillListW - 5, rowH, hov ? "raised" : "inset", hov ? "focus" : "line");
                }
                String title = (act ? "★ " : "") + s.name();
                gfx.drawString(font, WbUi.clip(font, title, skillListW - 18), skillListX + 6, ry + 5,
                        act ? WbUi.c("accent") : WbUi.c("text"), false);
                gfx.drawString(font, WbUi.clip(font, s.description(), skillListW - 18), skillListX + 6, ry + 17,
                        WbUi.c("faint"), false);
                regions.addClick(skillListX, ry, skillListW - 5, rowH, () -> selectSkill(s.id()));
            }
            ry += rowH + 4;
        }
        gfx.disableScissor();
        WbUi.drawScrollbar(gfx, skillListX + skillListW - 3, skillListY, skillListH, skillListH, totalH, skillScroll);

        // List footer buttons: Set Active, Delete
        int lfy = y + h - listFootH + 2;
        boolean hasSel = !creatingSkill && !selectedSkillId.isBlank();
        int halfBtn = (listColW - 14) / 2;
        WbUi.button(gfx, regions, font, mx, my, x + 5, lfy, halfBtn, 19,
                P2SI18n.tr("screen.p2s.wb.settings.skill_activate").getString(),
                WbIcons.Icon.CHECK, WbUi.ButtonStyle.ACCENT_OUTLINE, hasSel && !selectedSkillId.equals(activeSkillId), false, null, () -> {
                    if (SkillStore.setActiveSkill(selectedSkillId)) {
                        statusMsg = P2SI18n.tr("screen.p2s.config.skills.status.active_set", selectedSkillId).getString();
                        statusField = "success";
                    }
                });
        WbUi.button(gfx, regions, font, mx, my, x + 9 + halfBtn, lfy, halfBtn, 19,
                P2SI18n.tr("screen.p2s.workspace.delete_short").getString(),
                WbIcons.Icon.CROSS, WbUi.ButtonStyle.DANGER, hasSel, false, null, () -> {
                    if (SkillStore.deleteSkill(selectedSkillId)) {
                        selectedSkillId = "";
                        reloadSkills(true);
                        statusMsg = P2SI18n.tr("screen.p2s.config.skills.status.deleted", selectedSkillId).getString();
                        statusField = "success";
                    }
                });

        // Right: Inline Markdown Skill Editor
        WbUi.card(gfx, edX, y, edW, h, "panel", "line");
        int ehY = y + 1;
        WbUi.rect(gfx, edX + 1, ehY, edW - 2, hdrH, WbUi.c("inset"));
        gfx.fill(edX + 1, y + hdrH + 1, edX + edW - 1, y + hdrH + 2, WbUi.c("line"));
        String edTitle = creatingSkill
                ? P2SI18n.tr("screen.p2s.wb.settings.skill_new_title").getString()
                : P2SI18n.tr("screen.p2s.wb.settings.skill_edit_title", selectedSkillId).getString();
        gfx.drawString(font, WbUi.clip(font, edTitle, edW - 84), edX + 8, y + 8, WbUi.c("text"), false);
        WbUi.button(gfx, regions, font, mx, my, edX + edW - 68, y + 4, 62, 16,
                P2SI18n.tr("screen.p2s.common.save").getString(),
                WbIcons.Icon.CHECK, WbUi.ButtonStyle.PRIMARY, !skillNameBox.getValue().trim().isEmpty(), false, null,
                this::saveInlineSkill);

        int fy = y + hdrH + 6;
        int nHalf = (edW - 22) / 2;
        skillNameBox.setVisible(true);
        skillNameBox.setX(edX + 8);
        skillNameBox.setY(fy);
        skillNameBox.setWidth(Math.max(40, nHalf));
        skillNameBox.render(gfx, (int) mx, (int) my, 0f);

        skillDescBox.setVisible(true);
        skillDescBox.setX(edX + 14 + nHalf);
        skillDescBox.setY(fy);
        skillDescBox.setWidth(Math.max(40, nHalf));
        skillDescBox.render(gfx, (int) mx, (int) my, 0f);

        int bodyTop = fy + 24;
        int bodyHeight = Math.max(40, y + h - bodyTop - 6);
        skillBodyEditor.setBounds(edX + 8, bodyTop, edW - 16, bodyHeight);
        skillBodyEditor.render(gfx);
    }

    private void reloadSkills(boolean selectFirstIfEmpty) {
        skills = SkillStore.listSkills();
        if (creatingSkill) return;
        if ((selectedSkillId.isBlank() || skills.stream().noneMatch(s -> s.id().equals(selectedSkillId)))
                && (selectFirstIfEmpty || selectedSkillId.isBlank()) && !skills.isEmpty()) {
            String active = SkillStore.activeSkillId();
            String pick = (active != null && !active.isBlank()) ? active : skills.get(0).id();
            selectSkill(pick);
        } else if (!selectedSkillId.isBlank()) {
            selectSkill(selectedSkillId);
        }
    }

    private void selectSkill(String id) {
        creatingSkill = false;
        selectedSkillId = id == null ? "" : id;
        SkillStore.SkillDocument doc = SkillStore.readSkill(selectedSkillId);
        if (doc != null) {
            skillNameBox.setValue(doc.meta().name());
            skillDescBox.setValue(doc.meta().description());
            skillBodyEditor.setText(doc.body() == null ? "" : doc.body());
        }
    }

    private void beginCreateSkill() {
        creatingSkill = true;
        selectedSkillId = "";
        skillNameBox.setValue("");
        skillDescBox.setValue("");
        skillBodyEditor.setText("# New Building Skill\n\n");
        skillNameBox.setFocused(true);
    }

    private void saveInlineSkill() {
        String name = skillNameBox.getValue().trim();
        String desc = skillDescBox.getValue().trim();
        String body = skillBodyEditor.getText();
        if (name.isEmpty()) {
            statusMsg = P2SI18n.tr("screen.p2s.skill_editor.status.name_required").getString();
            statusField = "danger";
            return;
        }
        SkillStore.SkillDocument saved;
        if (creatingSkill || selectedSkillId.isBlank()) {
            saved = SkillStore.createSkill(name, desc, body);
        } else {
            saved = SkillStore.updateSkill(selectedSkillId, name, desc, body);
        }
        if (saved == null) {
            statusMsg = P2SI18n.tr("screen.p2s.skill_editor.status.save_failed").getString();
            statusField = "danger";
            return;
        }
        creatingSkill = false;
        selectedSkillId = saved.meta().id();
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
            case OPENAI_COMPLETIONS -> "Chat Comp.";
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
