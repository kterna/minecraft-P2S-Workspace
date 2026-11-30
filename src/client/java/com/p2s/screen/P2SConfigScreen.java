package com.p2s.screen;

import com.p2s.agent.llm.LlmApi;
import com.p2s.agent.llm.ThinkingLevel;
import com.p2s.ClientThemes;
import com.p2s.P2SClientConfig;
import com.p2s.theme.P2STheme;
import com.p2s.screen.widget.P2SFlatButton;
import com.p2s.screen.widget.P2SThemedEditBox;
import com.p2s.screen.widget.ThemePaint;
import com.p2s.P2SI18n;
import com.p2s.compat.P2SGfx;
import com.p2s.compat.P2SScreenBase;
import com.p2s.compat.P2STextLine;
import com.p2s.compat.P2SWidgetCompat;
import com.p2s.screen.widget.P2SMultiLineTextEditor;
import com.p2s.store.SkillStore;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import com.p2s.compat.P2SInputCompat;

import java.util.ArrayList;
import java.util.List;

public class P2SConfigScreen extends P2SScreenBase {
    private enum Tab { GENERAL, LLM, SKILLS }

    private static final int VISIBLE_ROWS = 8;

    private final Screen parent;
    private Tab currentTab = Tab.GENERAL;
    private Component statusText = P2SI18n.empty();
    private String statusColor = "muted";
    private Button themeButton;
    private P2STheme displayedTheme;

    // General tab
    private EditBox selectionItemInput;

    // LLM tab
    private EditBox apiUrlInput;
    private EditBox apiKeyInput;
    private EditBox modelInput;
    private EditBox temperatureInput;
    private LlmApi protocol;
    private ThinkingLevel thinking;
    private Button protocolButton;
    private Button thinkingButton;
    private EditBox timeoutInput;
    private EditBox sessionTimeoutInput;
    private EditBox maxPatchOpsInput;
    private EditBox maxBlocksPerCommitInput;
    private EditBox riskAutoApplyThresholdInput;
    private EditBox contextWindowTokensInput;
    private EditBox compactKeepRecentTokensInput;
    private EditBox persistentMemoryMaxGlobalEntriesInput;
    private EditBox persistentMemoryMaxProjectEntriesInput;
    private P2SMultiLineTextEditor systemPromptEditor;
    private final List<ScrolledBox> scrolledLlmBoxes = new ArrayList<>();
    private final List<ScrolledButton> scrolledLlmButtons = new ArrayList<>();
    private int llmScroll = 0;
    private int llmMaxScroll = 0;
    private int llmViewTop = 0;
    private int llmViewBot = 0;
    private int llmPromptBaseY = 0;
    private int llmPromptBoxHeight = 84;
    private boolean systemPromptVisible = false;
    private Button toolCallButton;
    private Button streamingButton;
    private Button autoApplyButton;
    private Button confirmRequiredButton;
    private Button persistentMemoryButton;
    private boolean useToolCall;
    private boolean useStreaming;
    private boolean autoApplyPatch;
    private boolean confirmRequired;
    private boolean persistentMemoryEnabled;

    // Skills tab
    private final List<Button> skillRowButtons = new ArrayList<>();
    private List<SkillStore.SkillMeta> skills = com.p2s.P2SBackport.listOf();
    private int scroll = 0;
    private String selectedId = "";
    private String preferredSelection = "";
    private Button upButton;
    private Button downButton;
    private Button editButton;
    private Button renameButton;
    private Button deleteButton;
    private Button activeButton;

    public P2SConfigScreen(Screen parent) {
        super(P2SI18n.tr("screen.p2s.config.title"));
        this.parent = parent;
    }

    public void setPreferredSelection(String skillId) {
        this.preferredSelection = skillId == null ? "" : skillId;
    }

    @Override
    protected void init() {
        super.init();
        statusText = P2SI18n.empty();

        int panelWidth = Math.min(760, this.width - 24);
        int left = (this.width - panelWidth) / 2;
        int tabY = Math.max(12, this.height / 10);
        int tabWidth = tabWidth(panelWidth);
        int tabGap = 4;

        // Tab buttons
        int tabX = left;
        for (Tab tab : Tab.values()) {
            final Tab t = tab;
            boolean active = (t == currentTab);
            Button tabBtn = P2SFlatButton.themed(tabLabel(t), btn -> switchTab(t))
                    .bounds(tabX, tabY, tabWidth, 20)
                    .build();
            tabBtn.active = !active;
            P2SFlatButton.setSelected(tabBtn, active);
            p2sAddRenderableWidget(tabBtn);
            tabX += tabWidth + tabGap;
        }

        int themeWidth = Math.min(168, left + panelWidth - tabX);
        themeButton = p2sAddRenderableWidget(P2SFlatButton.themed(P2SI18n.empty(), btn -> cycleTheme())
                .bounds(left + panelWidth - themeWidth, tabY, themeWidth, 20).build());
        displayedTheme = null;
        updateThemeLabel();

        int contentTop = tabY + 36;

        switch (currentTab) {
            case GENERAL:
                initGeneralTab(left, contentTop, panelWidth);
                break;
            case LLM:
                initLlmTab(left, contentTop, panelWidth);
                break;
            case SKILLS:
                initSkillsTab(left, contentTop, panelWidth);
                break;
        }
    }

    private static int tabWidth(int panelWidth) {
        // Leave room for the appearance selector on narrow windows; keep the original tab bounds elsewhere.
        return Math.min(80, Math.max(1, (panelWidth - 60 - 12) / 3));
    }

    private void cycleTheme() {
        List<P2STheme> themes = P2STheme.available();
        int index = themes.indexOf(P2STheme.current());
        int next = Math.floorMod(index + (hasShiftDown() ? -1 : 1), themes.size());
        ClientThemes.select(themes.get(next).id());
        updateThemeLabel();
    }

    private void updateThemeLabel() {
        P2STheme theme = P2STheme.current();
        if (themeButton == null || theme == displayedTheme) return;
        displayedTheme = theme;
        Component label = P2SI18n.tr("screen.p2s.config.appearance", theme.name());
        P2SWidgetCompat.setMessage(themeButton, P2STextLine.width(font, label) + 8 <= themeButton.getWidth()
                ? label : P2SI18n.lit(theme.name()));
        P2SWidgetCompat.setTooltip(themeButton, P2SI18n.tr("screen.p2s.config.appearance_hint", theme.name(), theme.id()));
    }

    private Component tabLabel(Tab tab) {
        switch (tab) {
            case GENERAL:
                return P2SI18n.tr("screen.p2s.config.tab.general");
            case LLM:
                return P2SI18n.tr("screen.p2s.config.tab.llm");
            case SKILLS:
                return P2SI18n.tr("screen.p2s.config.tab.skills");
            default:
                throw new AssertionError("Unreachable switch branch");
        }
    }

    private void switchTab(Tab tab) {
        if (tab == currentTab) return;
        currentTab = tab;
        llmScroll = 0;
        statusText = P2SI18n.empty();
        p2sRebuildWidgets();
    }

    // ──────────────────────── General Tab ────────────────────────

    private void initGeneralTab(int left, int top, int panelWidth) {
        int inputWidth = panelWidth - 20;

        selectionItemInput = new P2SThemedEditBox(this.font, left + 10, top + 14, inputWidth, 20, P2SI18n.tr("screen.p2s.config.selection_item"));
        selectionItemInput.setMaxLength(128);
        selectionItemInput.setValue(P2SClientConfig.getSelectionItemId());
        com.p2s.compat.P2SWidgetCompat.setFocused(selectionItemInput, true);
        p2sAddRenderableWidget(selectionItemInput);

        p2sAddRenderableWidget(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.common.save"), btn -> saveSelectionItem())
                .bounds(left + 10, top + 50, 80, 20).build());

        p2sAddRenderableWidget(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.common.reset_default"), btn -> resetSelectionItem())
                .bounds(left + 98, top + 50, 130, 20).build());

        p2sAddRenderableWidget(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.common.back"), btn -> onClose())
                .bounds(left + 10, top + 110, 80, 20).build());
    }

    private void saveSelectionItem() {
        if (selectionItemInput == null) return;
        String inputValue = selectionItemInput.getValue();
        if (P2SClientConfig.setSelectionItemId(inputValue, true)) {
            selectionItemInput.setValue(P2SClientConfig.getSelectionItemId());
            statusText = P2SI18n.tr("screen.p2s.status.saved");
            statusColor = "success";
        } else {
            statusText = P2SI18n.tr("screen.p2s.config.status.invalid_item_id");
            statusColor = "danger";
        }
    }

    private void resetSelectionItem() {
        P2SClientConfig.setSelectionItemId(P2SClientConfig.defaultSelectionItemId(), true);
        if (selectionItemInput != null) {
            selectionItemInput.setValue(P2SClientConfig.getSelectionItemId());
        }
        statusText = P2SI18n.tr("screen.p2s.status.reset_to_default");
        statusColor = "success";
    }

    // ──────────────────────── LLM Tab ────────────────────────

    private void initLlmTab(int left, int top, int panelWidth) {
        scrolledLlmBoxes.clear();
        scrolledLlmButtons.clear();
        int inputWidth = panelWidth - 20;
        int footerY = Math.max(top + 60, this.height - 44);
        llmViewTop = top;
        llmViewBot = footerY - 8;
        int y = top;

        apiUrlInput = new P2SThemedEditBox(this.font, left + 10, y + 14, inputWidth, 20, P2SI18n.tr("screen.p2s.config.llm.api_url"));
        apiUrlInput.setMaxLength(512);
        apiUrlInput.setValue(P2SClientConfig.getApiUrl());
        com.p2s.compat.P2SWidgetCompat.setFocused(apiUrlInput, true);
        addScrolledLlmBox(apiUrlInput, y + 14, 20);
        y += 50;

        apiKeyInput = new P2SThemedEditBox(this.font, left + 10, y + 14, inputWidth, 20, P2SI18n.tr("screen.p2s.config.llm.api_key"));
        apiKeyInput.setMaxLength(1024);
        apiKeyInput.setValue(P2SClientConfig.getApiKey());
        addScrolledLlmBox(apiKeyInput, y + 14, 20);
        y += 50;

        int column = (inputWidth - 12) / 4;
        modelInput = new P2SThemedEditBox(this.font, left + 10, y + 14, column, 20, P2SI18n.tr("screen.p2s.config.llm.model"));
        modelInput.setMaxLength(256);
        modelInput.setValue(P2SClientConfig.getModel());
        addScrolledLlmBox(modelInput, y + 14, 20);
        protocol = P2SClientConfig.protocol();
        thinking = P2SClientConfig.thinking();
        protocolButton = addScrolledLlmButton(P2SFlatButton.themed(P2SI18n.lit(protocol.label()), btn -> {
            protocol = protocol.next();
            P2SWidgetCompat.setMessage(btn, P2SI18n.lit(protocol.label()));
        }).bounds(left + 14 + column, y + 14, column, 20).build(), y + 14, 20);
        thinkingButton = addScrolledLlmButton(P2SFlatButton.themed(thinkingLabel(), btn -> {
            thinking = ThinkingLevel.cycle(thinking);
            P2SWidgetCompat.setMessage(btn, thinkingLabel());
        }).bounds(left + 18 + 2 * column, y + 14, column, 20).build(), y + 14, 20);
        temperatureInput = new P2SThemedEditBox(this.font, left + 22 + 3 * column, y + 14, column, 20,
                P2SI18n.tr("screen.p2s.config.llm.temperature"));
        temperatureInput.setValue(P2SClientConfig.temperature() == null ? "" : P2SClientConfig.temperature().toString());
        addScrolledLlmBox(temperatureInput, y + 14, 20);
        y += 50;

        int row4W = Math.min(120, Math.max(70, (inputWidth - 24) / 5));
        int row4ToggleW = Math.max(90, (inputWidth - row4W - 24) / 3);
        timeoutInput = new P2SThemedEditBox(this.font, left + 10, y + 14, row4W, 20, P2SI18n.tr("screen.p2s.config.llm.timeout"));
        timeoutInput.setMaxLength(8);
        timeoutInput.setValue(Integer.toString(P2SClientConfig.getHttpTimeoutSeconds()));
        addScrolledLlmBox(timeoutInput, y + 14, 20);

        useToolCall = P2SClientConfig.isUseToolCall();
        toolCallButton = addScrolledLlmButton(P2SFlatButton.themed(toolCallLabel(), btn -> {
            useToolCall = !useToolCall;
            P2SWidgetCompat.setMessage(btn, toolCallLabel());
        }).bounds(left + 18 + row4W, y + 14, row4ToggleW, 20).build(), y + 14, 20);

        useStreaming = P2SClientConfig.getUseStreaming();
        streamingButton = addScrolledLlmButton(P2SFlatButton.themed(streamingLabel(), btn -> {
            useStreaming = !useStreaming;
            P2SWidgetCompat.setMessage(btn, streamingLabel());
        }).bounds(left + 26 + row4W + row4ToggleW, y + 14, row4ToggleW, 20).build(), y + 14, 20);

        autoApplyPatch = P2SClientConfig.getAutoApplyPatch();
        autoApplyButton = addScrolledLlmButton(P2SFlatButton.themed(autoApplyLabel(), btn -> {
            autoApplyPatch = !autoApplyPatch;
            P2SWidgetCompat.setMessage(btn, autoApplyLabel());
        }).bounds(left + 34 + row4W + 2 * row4ToggleW, y + 14, Math.max(90, inputWidth - row4W - 2 * row4ToggleW - 24), 20).build(), y + 14, 20);
        y += 50;

        int r5Col = Math.max(70, (inputWidth - 24) / 4);
        sessionTimeoutInput = new P2SThemedEditBox(this.font, left + 10, y + 14, r5Col, 20, P2SI18n.tr("screen.p2s.config.llm.session_timeout"));
        sessionTimeoutInput.setMaxLength(8);
        sessionTimeoutInput.setValue(Integer.toString(P2SClientConfig.getSessionJobTimeoutSeconds()));
        addScrolledLlmBox(sessionTimeoutInput, y + 14, 20);

        maxPatchOpsInput = new P2SThemedEditBox(this.font, left + 18 + r5Col, y + 14, r5Col, 20, P2SI18n.tr("screen.p2s.config.llm.max_patch_ops"));
        maxPatchOpsInput.setMaxLength(8);
        maxPatchOpsInput.setValue(Integer.toString(P2SClientConfig.getMaxPatchOps()));
        addScrolledLlmBox(maxPatchOpsInput, y + 14, 20);

        maxBlocksPerCommitInput = new P2SThemedEditBox(this.font, left + 26 + 2 * r5Col, y + 14, r5Col, 20, P2SI18n.tr("screen.p2s.config.llm.max_blocks_per_commit"));
        maxBlocksPerCommitInput.setMaxLength(8);
        maxBlocksPerCommitInput.setValue(Integer.toString(P2SClientConfig.getMaxBlocksPerCommit()));
        addScrolledLlmBox(maxBlocksPerCommitInput, y + 14, 20);

        confirmRequired = P2SClientConfig.getConfirmRequired();
        confirmRequiredButton = addScrolledLlmButton(P2SFlatButton.themed(confirmRequiredLabel(), btn -> {
            confirmRequired = !confirmRequired;
            P2SWidgetCompat.setMessage(btn, confirmRequiredLabel());
        }).bounds(left + 34 + 3 * r5Col, y + 14, Math.max(80, inputWidth - 3 * r5Col - 24), 20).build(), y + 14, 20);
        y += 50;

        int thirdCol = Math.max(80, (inputWidth - 16) / 3);
        riskAutoApplyThresholdInput = new P2SThemedEditBox(this.font, left + 10, y + 14, thirdCol, 20, P2SI18n.tr("screen.p2s.config.llm.risk_auto_apply_threshold"));
        riskAutoApplyThresholdInput.setMaxLength(8);
        riskAutoApplyThresholdInput.setValue(Integer.toString(P2SClientConfig.getRiskAutoApplyThreshold()));
        addScrolledLlmBox(riskAutoApplyThresholdInput, y + 14, 20);

        contextWindowTokensInput = new P2SThemedEditBox(this.font, left + 18 + thirdCol, y + 14, thirdCol, 20, P2SI18n.tr("screen.p2s.config.llm.auto_compact_token_limit"));
        contextWindowTokensInput.setMaxLength(8);
        contextWindowTokensInput.setValue(Integer.toString(P2SClientConfig.getContextWindowTokens()));
        addScrolledLlmBox(contextWindowTokensInput, y + 14, 20);

        compactKeepRecentTokensInput = new P2SThemedEditBox(this.font, left + 26 + 2 * thirdCol, y + 14, Math.max(80, inputWidth - 2 * thirdCol - 16), 20, P2SI18n.tr("screen.p2s.config.llm.compact_retain_user_tokens"));
        compactKeepRecentTokensInput.setMaxLength(8);
        compactKeepRecentTokensInput.setValue(Integer.toString(P2SClientConfig.getCompactKeepRecentTokens()));
        addScrolledLlmBox(compactKeepRecentTokensInput, y + 14, 20);
        y += 50 + compactHintHeight(panelWidth);

        persistentMemoryEnabled = P2SClientConfig.isPersistentMemoryEnabled();
        persistentMemoryButton = addScrolledLlmButton(P2SFlatButton.themed(persistentMemoryLabel(), btn -> {
            persistentMemoryEnabled = !persistentMemoryEnabled;
            P2SWidgetCompat.setMessage(btn, persistentMemoryLabel());
        }).bounds(left + 10, y + 14, thirdCol, 20).build(), y + 14, 20);

        persistentMemoryMaxGlobalEntriesInput = new P2SThemedEditBox(this.font, left + 18 + thirdCol, y + 14, thirdCol, 20, P2SI18n.tr("screen.p2s.config.llm.max_global_memories"));
        persistentMemoryMaxGlobalEntriesInput.setMaxLength(8);
        persistentMemoryMaxGlobalEntriesInput.setValue(Integer.toString(P2SClientConfig.getPersistentMemoryMaxGlobalEntries()));
        addScrolledLlmBox(persistentMemoryMaxGlobalEntriesInput, y + 14, 20);

        persistentMemoryMaxProjectEntriesInput = new P2SThemedEditBox(this.font, left + 26 + 2 * thirdCol, y + 14, Math.max(80, inputWidth - 2 * thirdCol - 16), 20, P2SI18n.tr("screen.p2s.config.llm.max_project_memories"));
        persistentMemoryMaxProjectEntriesInput.setMaxLength(8);
        persistentMemoryMaxProjectEntriesInput.setValue(Integer.toString(P2SClientConfig.getPersistentMemoryMaxProjectEntries()));
        addScrolledLlmBox(persistentMemoryMaxProjectEntriesInput, y + 14, 20);
        y += 50 + persistentMemoryHintHeight(panelWidth);

        int promptY = y + 14;
        llmPromptBaseY = promptY;
        llmPromptBoxHeight = Math.max(68, Math.min(140, llmPromptHeight(promptY)));
        systemPromptEditor = new P2SMultiLineTextEditor(this.font);
        systemPromptEditor.setMaxLength(2048);
        systemPromptEditor.setBounds(left + 10, promptY, inputWidth, llmPromptBoxHeight);
        systemPromptEditor.setText(P2SClientConfig.getExtraInstructions());
        int totalBottom = promptY + llmPromptBoxHeight + 8;
        int viewH = Math.max(40, llmViewBot - llmViewTop);
        llmMaxScroll = Math.max(0, totalBottom - top - viewH);
        if (llmScroll > llmMaxScroll) {
            llmScroll = llmMaxScroll;
        }
        applyLlmScroll(left, panelWidth);

        p2sAddRenderableWidget(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.common.save"), btn -> saveLlmConfig())
                .bounds(left + 10, footerY, 80, 20).build());
        p2sAddRenderableWidget(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.common.reset_default"), btn -> resetLlmDefaults())
                .bounds(left + 98, footerY, 130, 20).build());
        p2sAddRenderableWidget(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.common.back"), btn -> onClose())
                .bounds(left + panelWidth - 80, footerY, 70, 20).build());
    }

    private void addScrolledLlmBox(EditBox box, int baseY, int height) {
        p2sAddRenderableWidget(box);
        scrolledLlmBoxes.add(new ScrolledBox(box, baseY, height));
    }

    private Button addScrolledLlmButton(Button button, int baseY, int height) {
        p2sAddRenderableWidget(button);
        scrolledLlmButtons.add(new ScrolledButton(button, baseY, height));
        return button;
    }

    private void applyLlmScroll(int left, int panelWidth) {
        for (ScrolledBox entry : scrolledLlmBoxes) {
            int wy = entry.baseY - llmScroll;
            P2SWidgetCompat.setY(entry.box, wy);
            P2SWidgetCompat.setVisible(entry.box, wy >= llmViewTop && wy + entry.height <= llmViewBot);
        }
        for (ScrolledButton entry : scrolledLlmButtons) {
            int wy = entry.baseY - llmScroll;
            P2SWidgetCompat.setY(entry.button, wy);
            P2SWidgetCompat.setVisible(entry.button, wy >= llmViewTop && wy + entry.height <= llmViewBot);
        }
        if (systemPromptEditor != null) {
            int py = llmPromptBaseY - llmScroll;
            systemPromptVisible = py + llmPromptBoxHeight > llmViewTop && py < llmViewBot;
            systemPromptEditor.setBounds(left + 10, py, Math.max(40, panelWidth - 20), llmPromptBoxHeight);
        } else {
            systemPromptVisible = false;
        }
    }

    private Component thinkingLabel() {
        return thinking == null ? P2SI18n.tr("screen.p2s.config.llm.provider_default") : P2SI18n.lit(thinking.id());
    }

    private Component toolCallLabel() {
        return P2SI18n.tr("screen.p2s.config.toggle.use_tool_call",
                P2SI18n.tr(useToolCall ? "screen.p2s.common.on" : "screen.p2s.common.off"));
    }

    private Component streamingLabel() {
        return P2SI18n.tr("screen.p2s.config.toggle.use_streaming",
                P2SI18n.tr(useStreaming ? "screen.p2s.common.on" : "screen.p2s.common.off"));
    }

    private Component autoApplyLabel() {
        return P2SI18n.tr("screen.p2s.config.toggle.auto_apply",
                P2SI18n.tr(autoApplyPatch ? "screen.p2s.common.on" : "screen.p2s.common.off"));
    }

    private Component confirmRequiredLabel() {
        return P2SI18n.tr("screen.p2s.config.toggle.confirm_required",
                P2SI18n.tr(confirmRequired ? "screen.p2s.common.on" : "screen.p2s.common.off"));
    }

    private Component persistentMemoryLabel() {
        return P2SI18n.tr("screen.p2s.config.toggle.persistent_memory",
                P2SI18n.tr(persistentMemoryEnabled ? "screen.p2s.common.on" : "screen.p2s.common.off"));
    }

    private int llmPromptHeight(int promptY) {
        int available = this.height - promptY - 60;
        if (available <= 0) {
            return 40;
        }
        return Math.max(40, Math.min(180, available));
    }

    private int compactHintHeight(int panelWidth) {
        return Math.max(this.font.lineHeight, P2STextLine.split(this.font, P2SI18n.tr("screen.p2s.config.llm.compact_threshold_hint"), panelWidth - 20).size() * (this.font.lineHeight + 1));
    }

    private int persistentMemoryHintHeight(int panelWidth) {
        return Math.max(this.font.lineHeight, P2STextLine.split(this.font, P2SI18n.tr("screen.p2s.config.llm.persistent_memory_hint"), panelWidth - 20).size() * (this.font.lineHeight + 1));
    }

    private void saveLlmConfig() {
        Double temperature = null;
        try {
            String value = temperatureInput.getValue().trim();
            if (!value.isEmpty()) {
                temperature = Double.valueOf(value);
                if (!Double.isFinite(temperature) || temperature < 0 || temperature > 2) throw new NumberFormatException();
            }
        } catch (NumberFormatException ex) {
            statusText = P2SI18n.tr("screen.p2s.config.llm.invalid_temperature");
            statusColor = "danger";
            return;
        }
        Integer timeout = parsePositiveInt(timeoutInput == null ? "" : timeoutInput.getValue());
        Integer sessionTimeout = parsePositiveInt(sessionTimeoutInput == null ? "" : sessionTimeoutInput.getValue());
        Integer maxPatchOps = parsePositiveInt(maxPatchOpsInput == null ? "" : maxPatchOpsInput.getValue());
        Integer maxBlocksPerCommit = parsePositiveInt(maxBlocksPerCommitInput == null ? "" : maxBlocksPerCommitInput.getValue());
        Integer riskAutoApplyThreshold = parseInteger(riskAutoApplyThresholdInput == null ? "" : riskAutoApplyThresholdInput.getValue());
        Integer contextWindowTokens = parsePositiveInt(contextWindowTokensInput == null ? "" : contextWindowTokensInput.getValue());
        Integer compactKeepRecentTokens = parsePositiveInt(compactKeepRecentTokensInput == null ? "" : compactKeepRecentTokensInput.getValue());
        Integer persistentMemoryMaxGlobalEntries = parsePositiveInt(persistentMemoryMaxGlobalEntriesInput == null ? "" : persistentMemoryMaxGlobalEntriesInput.getValue());
        Integer persistentMemoryMaxProjectEntries = parsePositiveInt(persistentMemoryMaxProjectEntriesInput == null ? "" : persistentMemoryMaxProjectEntriesInput.getValue());
        boolean ok = P2SClientConfig.setLlmConfig(
                apiUrlInput == null ? "" : apiUrlInput.getValue(),
                apiKeyInput == null ? "" : apiKeyInput.getValue(),
                modelInput == null ? "" : modelInput.getValue(),
                timeout,
                useToolCall,
                sessionTimeout,
                maxPatchOps,
                maxBlocksPerCommit,
                confirmRequired,
                riskAutoApplyThreshold,
                contextWindowTokens,
                compactKeepRecentTokens,
                persistentMemoryMaxGlobalEntries,
                persistentMemoryMaxProjectEntries,
                systemPromptEditor == null ? "" : systemPromptEditor.getText(),
                false
        );
        if (ok) {
            P2SClientConfig.setProtocolOptions(protocol, thinking, temperature);
            P2SClientConfig.setUseStreaming(useStreaming, false);
            P2SClientConfig.setAutoApplyPatch(autoApplyPatch, true);
            P2SClientConfig.setPersistentMemoryEnabled(persistentMemoryEnabled, true);
            statusText = P2SI18n.tr("screen.p2s.status.saved");
            statusColor = "success";
        } else {
            statusText = P2SI18n.tr("screen.p2s.config.status.invalid_values");
            statusColor = "danger";
        }
    }

    private void resetLlmDefaults() {
        P2SClientConfig.resetLlmConfigDefaults(true);
        protocol = P2SClientConfig.protocol();
        thinking = P2SClientConfig.thinking();
        P2SWidgetCompat.setMessage(protocolButton, P2SI18n.lit(protocol.label()));
        P2SWidgetCompat.setMessage(thinkingButton, thinkingLabel());
        temperatureInput.setValue("");
        if (apiUrlInput != null) apiUrlInput.setValue(P2SClientConfig.getApiUrl());
        if (apiKeyInput != null) apiKeyInput.setValue(P2SClientConfig.getApiKey());
        if (modelInput != null) modelInput.setValue(P2SClientConfig.getModel());
        if (timeoutInput != null) timeoutInput.setValue(Integer.toString(P2SClientConfig.getHttpTimeoutSeconds()));
        if (sessionTimeoutInput != null) sessionTimeoutInput.setValue(Integer.toString(P2SClientConfig.getSessionJobTimeoutSeconds()));
        if (maxPatchOpsInput != null) maxPatchOpsInput.setValue(Integer.toString(P2SClientConfig.getMaxPatchOps()));
        if (maxBlocksPerCommitInput != null) maxBlocksPerCommitInput.setValue(Integer.toString(P2SClientConfig.getMaxBlocksPerCommit()));
        if (riskAutoApplyThresholdInput != null) riskAutoApplyThresholdInput.setValue(Integer.toString(P2SClientConfig.getRiskAutoApplyThreshold()));
        if (contextWindowTokensInput != null) contextWindowTokensInput.setValue(Integer.toString(P2SClientConfig.getContextWindowTokens()));
        if (compactKeepRecentTokensInput != null) compactKeepRecentTokensInput.setValue(Integer.toString(P2SClientConfig.getCompactKeepRecentTokens()));
        if (persistentMemoryMaxGlobalEntriesInput != null) persistentMemoryMaxGlobalEntriesInput.setValue(Integer.toString(P2SClientConfig.getPersistentMemoryMaxGlobalEntries()));
        if (persistentMemoryMaxProjectEntriesInput != null) persistentMemoryMaxProjectEntriesInput.setValue(Integer.toString(P2SClientConfig.getPersistentMemoryMaxProjectEntries()));
        if (systemPromptEditor != null) systemPromptEditor.setText(P2SClientConfig.getExtraInstructions());
        useToolCall = P2SClientConfig.isUseToolCall();
        if (toolCallButton != null) P2SWidgetCompat.setMessage(toolCallButton, toolCallLabel());
        useStreaming = P2SClientConfig.getUseStreaming();
        if (streamingButton != null) P2SWidgetCompat.setMessage(streamingButton, streamingLabel());
        autoApplyPatch = P2SClientConfig.getAutoApplyPatch();
        if (autoApplyButton != null) P2SWidgetCompat.setMessage(autoApplyButton, autoApplyLabel());
        confirmRequired = P2SClientConfig.getConfirmRequired();
        if (confirmRequiredButton != null) P2SWidgetCompat.setMessage(confirmRequiredButton, confirmRequiredLabel());
        persistentMemoryEnabled = P2SClientConfig.isPersistentMemoryEnabled();
        if (persistentMemoryButton != null) P2SWidgetCompat.setMessage(persistentMemoryButton, persistentMemoryLabel());
        statusText = P2SI18n.tr("screen.p2s.status.reset_to_defaults");
        statusColor = "success";
    }

    private Integer parsePositiveInt(String raw) {
        Integer value = parseInteger(raw);
        return value == null || value <= 0 ? null : value;
    }

    private Integer parseInteger(String raw) {
        if (raw == null || com.p2s.P2SBackport.isBlank(raw)) return null;
        try {
            return Integer.parseInt(raw.trim());
        } catch (Exception e) {
            return null;
        }
    }

    // ──────────────────────── Skills Tab ────────────────────────

    private void initSkillsTab(int left, int top, int panelWidth) {
        skillRowButtons.clear();
        reloadSkills();

        int listWidth = panelWidth - 220;
        int rowX = left + 8;
        int rowY = top + 30;
        int rowH = 20;

        for (int i = 0; i < VISIBLE_ROWS; i++) {
            final int row = i;
            Button rowBtn = P2SFlatButton.themed(P2SI18n.empty(), btn -> selectRow(row))
                    .bounds(rowX, rowY + i * (rowH + 2), listWidth, rowH)
                    .build();
            skillRowButtons.add(rowBtn);
            p2sAddRenderableWidget(rowBtn);
        }

        upButton = p2sAddRenderableWidget(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.common.up"), btn -> {
            if (scroll > 0) {
                scroll -= 1;
                refreshRows();
            }
        }).bounds(rowX, rowY + VISIBLE_ROWS * (rowH + 2), 48, 20).build());

        downButton = p2sAddRenderableWidget(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.common.down"), btn -> {
            int maxScroll = Math.max(0, skills.size() - VISIBLE_ROWS);
            if (scroll < maxScroll) {
                scroll += 1;
                refreshRows();
            }
        }).bounds(rowX + 56, rowY + VISIBLE_ROWS * (rowH + 2), 58, 20).build());

        int actionX = left + panelWidth - 200;
        int actionY = rowY;
        p2sAddRenderableWidget(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.common.new"), btn -> openEditor(P2SSkillEditorScreen.Mode.CREATE))
                .bounds(actionX, actionY, 180, 20).build());

        editButton = p2sAddRenderableWidget(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.common.edit"), btn -> openEditor(P2SSkillEditorScreen.Mode.EDIT))
                .bounds(actionX, actionY + 24, 180, 20).build());

        renameButton = p2sAddRenderableWidget(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.common.rename"), btn -> openEditor(P2SSkillEditorScreen.Mode.RENAME))
                .bounds(actionX, actionY + 48, 180, 20).build());

        activeButton = p2sAddRenderableWidget(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.config.skills.set_active"), btn -> setActiveSelected())
                .bounds(actionX, actionY + 72, 180, 20).build());

        deleteButton = p2sAddRenderableWidget(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.common.delete"), btn -> deleteSelected())
                .bounds(actionX, actionY + 96, 180, 20).build());

        p2sAddRenderableWidget(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.common.refresh"), btn -> {
            reloadSkills();
            refreshRows();
        }).bounds(actionX, actionY + 120, 180, 20).build());

        p2sAddRenderableWidget(P2SFlatButton.themed(P2SI18n.tr("screen.p2s.common.back"), btn -> onClose())
                .bounds(actionX, actionY + 168, 180, 20).build());

        refreshRows();
    }

    private void reloadSkills() {
        this.skills = SkillStore.listSkills();

        String active = SkillStore.activeSkillId();
        if (!com.p2s.P2SBackport.isBlank(preferredSelection)) {
            selectedId = preferredSelection;
            preferredSelection = "";
        } else if (com.p2s.P2SBackport.isBlank(selectedId) && !com.p2s.P2SBackport.isBlank(active)) {
            selectedId = active;
        } else if (com.p2s.P2SBackport.isBlank(selectedId) && !skills.isEmpty()) {
            selectedId = skills.get(0).id();
        }

        if (!com.p2s.P2SBackport.isBlank(selectedId) && skills.stream().noneMatch(s -> s.id().equals(selectedId))) {
            selectedId = active;
        }
        if (com.p2s.P2SBackport.isBlank(selectedId) && !skills.isEmpty()) {
            selectedId = skills.get(0).id();
        }

        int selectedIndex = indexOfSelected();
        if (selectedIndex >= 0) {
            if (selectedIndex < scroll) {
                scroll = selectedIndex;
            } else if (selectedIndex >= scroll + VISIBLE_ROWS) {
                scroll = Math.max(0, selectedIndex - VISIBLE_ROWS + 1);
            }
        } else {
            scroll = 0;
        }
    }

    private void refreshRows() {
        String active = SkillStore.activeSkillId();
        for (int i = 0; i < skillRowButtons.size(); i++) {
            int idx = scroll + i;
            Button btn = skillRowButtons.get(i);
            if (idx >= 0 && idx < skills.size()) {
                SkillStore.SkillMeta meta = skills.get(idx);
                String marker = meta.id().equals(active) ? "*" : " ";
                String selected = meta.id().equals(selectedId) ? ">" : " ";
                String label = selected + marker + " " + meta.name();
                P2SFlatButton.setSelected(btn, meta.id().equals(selectedId));
                P2SWidgetCompat.setMessage(btn, P2SI18n.lit(label));
                btn.visible = true;
                btn.active = true;
            } else {
                P2SWidgetCompat.setMessage(btn, P2SI18n.lit(""));
                btn.visible = false;
                btn.active = false;
            }
        }

        int maxScroll = Math.max(0, skills.size() - VISIBLE_ROWS);
        if (upButton != null) upButton.active = scroll > 0;
        if (downButton != null) downButton.active = scroll < maxScroll;

        boolean hasSelection = !com.p2s.P2SBackport.isBlank(selectedId) && skills.stream().anyMatch(s -> s.id().equals(selectedId));
        if (editButton != null) editButton.active = hasSelection;
        if (renameButton != null) renameButton.active = hasSelection;
        if (deleteButton != null) deleteButton.active = hasSelection;
        if (activeButton != null) activeButton.active = hasSelection && !selectedId.equals(active);
    }

    private void selectRow(int row) {
        int idx = scroll + row;
        if (idx < 0 || idx >= skills.size()) return;
        selectedId = skills.get(idx).id();
        refreshRows();
    }

    private int indexOfSelected() {
        if (selectedId == null || com.p2s.P2SBackport.isBlank(selectedId)) return -1;
        for (int i = 0; i < skills.size(); i++) {
            if (selectedId.equals(skills.get(i).id())) return i;
        }
        return -1;
    }

    private void openEditor(P2SSkillEditorScreen.Mode mode) {
        String editingId = mode == P2SSkillEditorScreen.Mode.CREATE ? "" : selectedId;
        if (mode != P2SSkillEditorScreen.Mode.CREATE && (editingId == null || com.p2s.P2SBackport.isBlank(editingId))) return;
        if (this.minecraft != null) {
            com.p2s.compat.P2SClientLifecycleCompat.setScreen(this.minecraft, new P2SSkillEditorScreen(this, mode, editingId));
        }
    }

    private void setActiveSelected() {
        if (selectedId == null || com.p2s.P2SBackport.isBlank(selectedId)) return;
        boolean ok = SkillStore.setActiveSkill(selectedId);
        if (ok) {
            statusText = P2SI18n.tr("screen.p2s.config.skills.status.active_set", selectedId);
            statusColor = "success";
        } else {
            statusText = P2SI18n.tr("screen.p2s.config.skills.status.active_failed");
            statusColor = "danger";
        }
        reloadSkills();
        refreshRows();
    }

    private void deleteSelected() {
        if (selectedId == null || com.p2s.P2SBackport.isBlank(selectedId)) return;
        String deleting = selectedId;
        boolean ok = SkillStore.deleteSkill(deleting);
        if (ok) {
            statusText = P2SI18n.tr("screen.p2s.config.skills.status.deleted", deleting);
            statusColor = "success";
            selectedId = "";
        } else {
            statusText = P2SI18n.tr("screen.p2s.config.skills.status.delete_failed", deleting);
            statusColor = "danger";
        }
        reloadSkills();
        refreshRows();
    }

    public void onSkillSaved(String skillId) {
        setPreferredSelection(skillId);
        currentTab = Tab.SKILLS;
        statusText = P2SI18n.tr("screen.p2s.status.saved");
        statusColor = "success";
    }

    // ──────────────────────── Input handling ────────────────────────

    @Override
    public boolean p2sKeyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == P2SInputCompat.KEY_ESCAPE) {
            onClose();
            return true;
        }
        if (currentTab == Tab.LLM && systemPromptVisible && systemPromptEditor != null && systemPromptEditor.keyPressed(keyCode, modifiers)) {
            return true;
        }
        for (EditBox box : collectEditBoxes()) {
            if (P2SWidgetCompat.isVisible(box) && P2SWidgetCompat.keyPressed(box, keyCode, scanCode, modifiers)) return true;
        }
        return p2sSuperKeyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean p2sCharTyped(char codePoint, int modifiers) {
        if (currentTab == Tab.LLM && systemPromptVisible && systemPromptEditor != null && systemPromptEditor.charTyped(codePoint, modifiers)) {
            return true;
        }
        for (EditBox box : collectEditBoxes()) {
            if (P2SWidgetCompat.isVisible(box) && P2SWidgetCompat.charTyped(box, codePoint, modifiers)) return true;
        }
        return p2sSuperCharTyped(codePoint, modifiers);
    }

    @Override
    public boolean p2sMouseClicked(double mouseX, double mouseY, int button) {
        if (currentTab == Tab.LLM && systemPromptVisible
                && mouseY >= llmViewTop && mouseY < llmViewBot
                && systemPromptEditor != null && systemPromptEditor.mouseClicked(mouseX, mouseY, button)) {
            P2SWidgetCompat.setFocused(apiUrlInput, false);
            P2SWidgetCompat.setFocused(apiKeyInput, false);
            P2SWidgetCompat.setFocused(modelInput, false);
            P2SWidgetCompat.setFocused(temperatureInput, false);
            P2SWidgetCompat.setFocused(timeoutInput, false);
            P2SWidgetCompat.setFocused(sessionTimeoutInput, false);
            P2SWidgetCompat.setFocused(maxPatchOpsInput, false);
            P2SWidgetCompat.setFocused(maxBlocksPerCommitInput, false);
            P2SWidgetCompat.setFocused(riskAutoApplyThresholdInput, false);
            P2SWidgetCompat.setFocused(contextWindowTokensInput, false);
            P2SWidgetCompat.setFocused(compactKeepRecentTokensInput, false);
            P2SWidgetCompat.setFocused(persistentMemoryMaxGlobalEntriesInput, false);
            P2SWidgetCompat.setFocused(persistentMemoryMaxProjectEntriesInput, false);
            return true;
        }
        if (button == 0 && systemPromptEditor != null) {
            systemPromptEditor.setFocused(false);
        }
        return p2sSuperMouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean p2sMouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (currentTab == Tab.LLM && systemPromptVisible && systemPromptEditor != null && systemPromptEditor.mouseDragged(mouseX, mouseY, button)) {
            return true;
        }
        return p2sSuperMouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean p2sMouseReleased(double mouseX, double mouseY, int button) {
        if (currentTab == Tab.LLM && systemPromptVisible && systemPromptEditor != null && systemPromptEditor.mouseReleased(mouseX, mouseY, button)) {
            return true;
        }
        return p2sSuperMouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean p2sMouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (currentTab == Tab.LLM) {
            if (systemPromptVisible && mouseY >= llmViewTop && mouseY < llmViewBot
                    && systemPromptEditor != null && systemPromptEditor.contains(mouseX, mouseY)
                    && systemPromptEditor.mouseScrolled(mouseX, mouseY, verticalAmount)) {
                return true;
            }
            if (llmMaxScroll > 0 && mouseY >= llmViewTop && mouseY < llmViewBot) {
                llmScroll = Math.max(0, Math.min(llmMaxScroll, llmScroll - (int) Math.round(verticalAmount * 22)));
                int panelWidth = Math.min(760, this.width - 24);
                int left = (this.width - panelWidth) / 2;
                applyLlmScroll(left, panelWidth);
                return true;
            }
        }
        return p2sSuperMouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    private List<EditBox> collectEditBoxes() {
        switch (currentTab) {
            case GENERAL:
                return selectionItemInput == null ? com.p2s.P2SBackport.listOf() : com.p2s.P2SBackport.listOf(selectionItemInput);
            case LLM:
                return com.p2s.P2SBackport.listOf(apiUrlInput, apiKeyInput, modelInput, temperatureInput, timeoutInput, sessionTimeoutInput, maxPatchOpsInput, maxBlocksPerCommitInput, riskAutoApplyThresholdInput, contextWindowTokensInput, compactKeepRecentTokensInput, persistentMemoryMaxGlobalEntriesInput, persistentMemoryMaxProjectEntriesInput);
            case SKILLS:
                return com.p2s.P2SBackport.listOf();
            default:
                throw new AssertionError("Unreachable switch branch");
        }
    }

    // ──────────────────────── Render ────────────────────────

    @Override
    public void p2sRenderBackground(P2SGfx gfx, int mouseX, int mouseY, float delta) {
        int panelWidth = Math.min(760, this.width - 24);
        int left = (this.width - panelWidth) / 2;
        gfx.fill(0, 0, this.width, this.height, ThemePaint.color("backdrop"));
        gfx.fill(left, 0, left + panelWidth, this.height, ThemePaint.color("panel"));
    }

    @Override
    public void p2sRender(P2SGfx gfx, int mouseX, int mouseY, float delta) {
        updateThemeLabel();
        p2sSuperRender(gfx, mouseX, mouseY, delta);

        int panelWidth = Math.min(760, this.width - 24);
        int left = (this.width - panelWidth) / 2;
        int tabY = Math.max(12, this.height / 10);
        int contentTop = tabY + 36;

        // Draw active tab indicator
        int tabWidth = tabWidth(panelWidth);
        int tabGap = 4;
        int activeIndex = currentTab.ordinal();
        int indicatorX = left + activeIndex * (tabWidth + tabGap);
        gfx.fill(indicatorX, tabY + 20, indicatorX + tabWidth, tabY + 22, ThemePaint.color("accent"));

        switch (currentTab) {
            case GENERAL:
                renderGeneralTab(gfx, left, contentTop);
                break;
            case LLM:
                renderLlmTab(gfx, left, contentTop, panelWidth);
                break;
            case SKILLS:
                renderSkillsTab(gfx, left, contentTop, panelWidth);
                break;
        }

        // Status text at bottom
        if (statusText != null && !com.p2s.P2SBackport.isBlank(statusText.getString())) {
            ThemePaint.text(gfx, this.font, statusText, left + 10, this.height - 20, ThemePaint.color(statusColor), false);
        }
    }

    private void renderGeneralTab(P2SGfx gfx, int left, int top) {
        ThemePaint.text(gfx, this.font, P2SI18n.tr("screen.p2s.config.general.selection_item"), left + 10, top, ThemePaint.color("text"), false);
        ThemePaint.text(gfx, this.font, P2SI18n.tr("screen.p2s.config.general.default_value", P2SClientConfig.defaultSelectionItemId()), left + 10, top + 38, ThemePaint.color("faint"), false);
        ThemePaint.text(gfx, this.font, P2SI18n.tr("screen.p2s.config.general.skills_path"), left + 10, top + 76, ThemePaint.color("faint"), false);
        ThemePaint.text(gfx, this.font, P2SI18n.tr("screen.p2s.config.general.llm_path"), left + 10, top + 88, ThemePaint.color("faint"), false);
    }

    private void renderLlmTab(P2SGfx gfx, int left, int top, int panelWidth) {
        int inputWidth = panelWidth - 20;
        int column = (inputWidth - 12) / 4;
        int r5Col = Math.max(70, (inputWidth - 24) / 4);
        int thirdCol = Math.max(80, (inputWidth - 16) / 3);
        int viewH = Math.max(40, llmViewBot - llmViewTop);

        gfx.enableScissor(left, llmViewTop, left + panelWidth, llmViewBot);
        int y = top - llmScroll;
        ThemePaint.text(gfx, this.font, P2SI18n.tr("screen.p2s.config.llm.api_url"), left + 10, y, ThemePaint.color("muted"), false);
        y += 50;
        ThemePaint.text(gfx, this.font, P2SI18n.tr("screen.p2s.config.llm.api_key"), left + 10, y, ThemePaint.color("muted"), false);
        y += 50;
        ThemePaint.text(gfx, this.font, P2SI18n.tr("screen.p2s.config.llm.protocol"), left + 14 + column, y, ThemePaint.color("muted"), false);
        ThemePaint.text(gfx, this.font, P2SI18n.tr("screen.p2s.config.llm.thinking"), left + 18 + 2 * column, y, ThemePaint.color("muted"), false);
        ThemePaint.text(gfx, this.font, P2SI18n.tr("screen.p2s.config.llm.temperature"), left + 22 + 3 * column, y, ThemePaint.color("muted"), false);
        ThemePaint.text(gfx, this.font, P2SI18n.tr("screen.p2s.config.llm.model"), left + 10, y, ThemePaint.color("muted"), false);
        y += 50;
        ThemePaint.text(gfx, this.font, P2SI18n.tr("screen.p2s.config.llm.timeout"), left + 10, y, ThemePaint.color("muted"), false);
        y += 50;
        ThemePaint.text(gfx, this.font, P2SI18n.tr("screen.p2s.config.llm.session_timeout"), left + 10, y, ThemePaint.color("muted"), false);
        ThemePaint.text(gfx, this.font, P2SI18n.tr("screen.p2s.config.llm.max_patch_ops"), left + 18 + r5Col, y, ThemePaint.color("muted"), false);
        ThemePaint.text(gfx, this.font, P2SI18n.tr("screen.p2s.config.llm.max_blocks_per_commit"), left + 26 + 2 * r5Col, y, ThemePaint.color("muted"), false);
        y += 50;
        ThemePaint.text(gfx, this.font, P2SI18n.tr("screen.p2s.config.llm.risk_auto_apply_threshold"), left + 10, y, ThemePaint.color("muted"), false);
        ThemePaint.text(gfx, this.font, P2SI18n.tr("screen.p2s.config.llm.auto_compact_token_limit"), left + 18 + thirdCol, y, ThemePaint.color("muted"), false);
        ThemePaint.text(gfx, this.font, P2SI18n.tr("screen.p2s.config.llm.compact_retain_user_tokens"), left + 26 + 2 * thirdCol, y, ThemePaint.color("muted"), false);
        int hintY = y + 38;
        for (P2STextLine line : P2STextLine.split(this.font, P2SI18n.tr("screen.p2s.config.llm.compact_threshold_hint"), panelWidth - 20)) {
            ThemePaint.text(gfx, this.font, line, left + 10, hintY, ThemePaint.color("faint"), false);
            hintY += this.font.lineHeight + 1;
        }
        y += 50 + compactHintHeight(panelWidth);
        ThemePaint.text(gfx, this.font, P2SI18n.tr("screen.p2s.config.llm.max_global_memories"), left + 18 + thirdCol, y, ThemePaint.color("muted"), false);
        ThemePaint.text(gfx, this.font, P2SI18n.tr("screen.p2s.config.llm.max_project_memories"), left + 26 + 2 * thirdCol, y, ThemePaint.color("muted"), false);
        hintY = y + 38;
        for (P2STextLine line : P2STextLine.split(this.font, P2SI18n.tr("screen.p2s.config.llm.persistent_memory_hint"), panelWidth - 20)) {
            ThemePaint.text(gfx, this.font, line, left + 10, hintY, ThemePaint.color("faint"), false);
            hintY += this.font.lineHeight + 1;
        }
        y += 50 + persistentMemoryHintHeight(panelWidth);
        ThemePaint.text(gfx, this.font, P2SI18n.tr("screen.p2s.config.llm.system_prompt"), left + 10, y, ThemePaint.color("muted"), false);
        if (systemPromptVisible && systemPromptEditor != null) {
            systemPromptEditor.render(gfx);
        }
        gfx.disableScissor();

        if (llmMaxScroll > 0 && viewH > 8) {
            int trackX = left + panelWidth - 5;
            gfx.fill(trackX, llmViewTop, trackX + 2, llmViewBot, ThemePaint.color("line"));
            int totalH = viewH + llmMaxScroll;
            int thumbH = Math.max(16, (int) Math.round(viewH * ((double) viewH / totalH)));
            thumbH = Math.min(viewH, thumbH);
            int thumbY = llmViewTop + (int) Math.round((viewH - thumbH) * ((double) llmScroll / llmMaxScroll));
            gfx.fill(trackX, thumbY, trackX + 2, thumbY + thumbH, ThemePaint.color("accent"));
        }
    }

    private void renderSkillsTab(P2SGfx gfx, int left, int top, int panelWidth) {
        ThemePaint.text(gfx, this.font, P2SI18n.tr("screen.p2s.config.skills.path"), left + 8, top + 6, ThemePaint.color("muted"), false);
        ThemePaint.text(gfx, this.font, P2SI18n.tr("screen.p2s.config.skills.total", skills.size()), left + 8, top + 18, ThemePaint.color("muted"), false);

        SkillStore.SkillMeta selected = skills.stream().filter(s -> s.id().equals(selectedId)).findFirst().orElse(null);
        int detailsX = left + panelWidth - 200;
        int detailsY = top + 220;
        ThemePaint.text(gfx, this.font, P2SI18n.tr("screen.p2s.config.skills.selected"), detailsX, detailsY, ThemePaint.color("text"), true);
        detailsY += this.font.lineHeight + 2;
        if (selected == null) {
            ThemePaint.text(gfx, this.font, P2SI18n.lit("-"), detailsX, detailsY, ThemePaint.color("muted"), false);
        } else {
            ThemePaint.text(gfx, this.font, P2SI18n.tr("screen.p2s.config.skills.id", selected.id()), detailsX, detailsY, ThemePaint.color("text"), false);
            detailsY += this.font.lineHeight + 2;
            ThemePaint.text(gfx, this.font, P2SI18n.tr("screen.p2s.config.skills.name", selected.name()), detailsX, detailsY, ThemePaint.color("text"), false);
            detailsY += this.font.lineHeight + 2;
            ThemePaint.text(gfx, this.font, P2SI18n.tr("screen.p2s.config.skills.desc", selected.description()), detailsX, detailsY, ThemePaint.color("muted"), false);
        }
    }

    // ──────────────────────── Lifecycle ────────────────────────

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

    private static final class ScrolledBox {
        private final EditBox box;
        private final int baseY;
        private final int height;

        private ScrolledBox(EditBox box, int baseY, int height) {
            this.box = box;
            this.baseY = baseY;
            this.height = height;
        }
    }

    private static final class ScrolledButton {
        private final Button button;
        private final int baseY;
        private final int height;

        private ScrolledButton(Button button, int baseY, int height) {
            this.button = button;
            this.baseY = baseY;
            this.height = height;
        }
    }
}
