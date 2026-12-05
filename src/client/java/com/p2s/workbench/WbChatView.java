package com.p2s.workbench;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.p2s.ClientAgentManager;
import com.p2s.ClientSessionState;
import com.p2s.ClientToolBridge;
import com.p2s.P2SBackport;
import com.p2s.P2SClientConfig;
import com.p2s.P2SI18n;
import com.p2s.SubagentManager;
import com.p2s.compat.P2SClientLifecycleCompat;
import com.p2s.compat.P2SGameCompat;
import com.p2s.compat.P2SGfx;
import com.p2s.compat.P2SInputCompat;
import com.p2s.compat.P2SWidgetCompat;
import com.p2s.image.ClientImageStore;
import com.p2s.image.ClipboardImageReader;
import com.p2s.screen.widget.P2SThemedEditBox;
import com.p2s.store.MemoryStore;
import com.p2s.store.PrefabStore;
import com.p2s.store.SkillStore;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Studio Stage 1: Chat Build Workspace.
 * Displays message turns, live/historical consolidated Tool Progress card (steps, thinking excerpt,
 * embedded plan, nested script & subagent progress), interactive choice/pending banners, visible
 * steering queue with Withdraw, @-file context attachment picker, and message composer.
 */
public final class WbChatView {
    private static final int MAX_ATTACHED_IMAGES = 4;

    public interface Callbacks {
        void openProjects();
        void openLightbox(String imageId);
        void openInImageStudio(String imageId);
        void openKnowledgeSkills();
        void openKnowledgeMemory();
        void openKnowledgePrefabs();
        void toast(String message);
    }

    private static final class SlashOption {
        final String command;
        final String subtitle;
        final boolean fillOnly;
        final String skillId;

        SlashOption(String command, String subtitle, boolean fillOnly, String skillId) {
            this.command = command;
            this.subtitle = subtitle;
            this.fillOnly = fillOnly;
            this.skillId = skillId;
        }
    }

    private final Font font;
    private final P2SThemedEditBox inputBox;
    private final P2SThemedEditBox customChoiceBox;
    private final Set<String> expandedToolGroups = new HashSet<>();
    private final List<String> attachedPaths = new ArrayList<>();
    private final List<String> attachedImageIds = new ArrayList<>();
    private boolean pastingImage;

    private boolean thinkingExpanded;
    private boolean atPickerOpen;
    private int slashSelectedIdx;
    private String slashDismissedText = "";
    private int scrollOffset;
    private int maxScroll;
    private boolean stickToBottom = true;
    private int lastMessageCount;
    private String lastStreamingLenSignature = "";

    private int listX, listY, listW, listH;

    public WbChatView(Font font) {
        this.font = font;
        this.inputBox = new P2SThemedEditBox(font, 0, 0, 100, 20, P2SI18n.tr("screen.p2s.wb.input.hint"));
        this.inputBox.setMaxLength(4096);
        P2SWidgetCompat.setHint(this.inputBox, P2SI18n.tr("screen.p2s.wb.chat.input_hint"));

        this.customChoiceBox = new P2SThemedEditBox(font, 0, 0, 100, 18, P2SI18n.tr("screen.p2s.wb.chat.custom_choice_hint"));
        this.customChoiceBox.setMaxLength(512);
        P2SWidgetCompat.setHint(this.customChoiceBox, P2SI18n.tr("screen.p2s.wb.chat.custom_choice_hint"));
    }

    public List<P2SThemedEditBox> widgets() {
        return P2SBackport.listOf(inputBox, customChoiceBox);
    }

    public void focusInput() {
        P2SWidgetCompat.setFocused(inputBox, true);
    }

    public void prefillInput(String text) {
        inputBox.setValue(text == null ? "" : text);
        P2SWidgetCompat.moveCursorToEnd(inputBox, false);
        P2SWidgetCompat.setFocused(inputBox, true);
        slashDismissedText = inputBox.getValue();
    }

    public boolean hasFocusedInput() {
        return (P2SWidgetCompat.isVisible(inputBox) && P2SWidgetCompat.isFocused(inputBox))
                || (P2SWidgetCompat.isVisible(customChoiceBox) && P2SWidgetCompat.isFocused(customChoiceBox));
    }

    /** Attach a stored image to the composer tray (max 4, deduped, preserves draft text). */
    public boolean attachImage(String imageId) {
        if (imageId == null || P2SBackport.isBlank(imageId)) {
            return false;
        }
        String id = imageId.trim();
        if (attachedImageIds.contains(id)) {
            return true;
        }
        if (attachedImageIds.size() >= MAX_ATTACHED_IMAGES) {
            return false;
        }
        if (ClientImageStore.get(id) == null) {
            return false;
        }
        attachedImageIds.add(id);
        return true;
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
            Callbacks callbacks
    ) {
        P2SWidgetCompat.setVisible(inputBox, true);
        P2SWidgetCompat.setVisible(customChoiceBox, false);

        int topBarH = 26;
        // Stage subheader bar
        if (WbUi.isLiquidGlass()) {
            WbUi.hline(gfx, x + 8, y + topBarH - 1, Math.max(0, w - 16), WbUi.glassDividerColor());
        } else {
            WbUi.rect(gfx, x, y, w, topBarH, WbUi.c("panel"));
            gfx.fill(x, y + topBarH - 1, x + w, y + topBarH, WbUi.c("line"));
        }

        String titleText = ClientSessionState.hasProject()
                ? ClientSessionState.getProjectName()
                : P2SI18n.tr("screen.p2s.wb.chat.session_title").getString();
        String sizeMeta = ClientSessionState.hasSize()
                ? (" · " + ClientSessionState.getSizeX() + "×" + ClientSessionState.getSizeY() + "×" + ClientSessionState.getSizeZ())
                : "";

        int btnNewW = 54;
        int btnCompW = 68;
        int rightX = x + w - 8 - btnNewW;
        WbUi.button(gfx, regions, font, mx, my, rightX, y + 4, btnNewW, 18,
                P2SI18n.tr("screen.p2s.wb.menu.new_session").getString(),
                WbIcons.Icon.PLUS, WbUi.ButtonStyle.GHOST,
                ClientSessionState.hasProject(), false, null, ClientAgentManager::newSession);

        rightX -= btnCompW + 4;
        WbUi.button(gfx, regions, font, mx, my, rightX, y + 4, btnCompW, 18,
                P2SI18n.tr("screen.p2s.wb.chat.compact_short").getString(),
                WbIcons.Icon.COMPACT, WbUi.ButtonStyle.GHOST,
                ClientAgentManager.canManualCompact(), false,
                P2SI18n.tr("screen.p2s.wb.menu.compact"), ClientAgentManager::submitManualCompact);

        int titleAvail = Math.max(40, rightX - (x + 10) - 6);
        gfx.drawString(font, WbUi.clip(font, titleText + sizeMeta, titleAvail), x + 10, y + 9, WbUi.c("text"), false);

        // Compute bottom areas (Queue bar + Attachments + Choice quick bar + Composer)
        List<ClientSessionState.QueuedMessageInfo> queued = ClientSessionState.getQueuedMessages();
        boolean running = ClientAgentManager.isAgentRunning();
        boolean hasChoice = ClientSessionState.hasPendingChoice();

        int composerH = 50 + (attachedPaths.isEmpty() ? 0 : 18) + (attachedImageIds.isEmpty() ? 0 : 44);
        int queueH = queued.isEmpty() ? 0 : (16 + queued.size() * 18 + 6);
        int choiceH = hasChoice ? estimateChoiceBannerH(w - 16) : 0;

        int footerTop = y + h - composerH - queueH - choiceH;
        listX = x + 8;
        listY = y + topBarH + 4;
        listW = Math.max(80, w - 16);
        listH = Math.max(40, footerTop - listY - 4);

        // Track message updates for auto-stick
        List<ClientSessionState.ChatMessage> messages = ClientSessionState.getMessages();
        String streamSig = ClientSessionState.isStreaming()
                ? Integer.toString(ClientSessionState.getStreamingText().length())
                : "idle";
        if (messages.size() != lastMessageCount || !streamSig.equals(lastStreamingLenSignature)) {
            lastMessageCount = messages.size();
            lastStreamingLenSignature = streamSig;
            if (stickToBottom) {
                scrollOffset = Integer.MAX_VALUE;
            }
        }

        renderTimeline(gfx, regions, messages, mx, my, callbacks);

        int cursorY = listY + listH + 4;
        if (hasChoice) {
            renderChoiceBanner(gfx, regions, x + 8, cursorY, w - 16, choiceH - 4, mx, my);
            cursorY += choiceH;
        }
        if (!queued.isEmpty()) {
            renderQueueBar(gfx, regions, x + 8, cursorY, w - 16, queueH - 4, queued, mx, my);
            cursorY += queueH;
        }
        renderComposer(gfx, regions, x + 8, cursorY, w - 16, composerH - 6, running, mx, my, callbacks);

        if (atPickerOpen) {
            // Clicking anywhere outside the picker dismisses it before underlying controls fire.
            regions.addClick(x, y, w, h, () -> atPickerOpen = false);
            renderAtPickerPopup(gfx, regions, x + 8, cursorY - 2, Math.min(260, w - 24), mx, my);
        } else if (isSlashPickerActive()) {
            List<SlashOption> slashOptions = buildSlashOptions(inputBox.getValue());
            if (!slashOptions.isEmpty()) {
                renderSlashPickerPopup(gfx, regions, x + 8, cursorY - 2, Math.min(340, w - 24), slashOptions, mx, my, callbacks);
            }
        }
    }

    private void renderTimeline(
            P2SGfx gfx,
            WbUi.Regions regions,
            List<ClientSessionState.ChatMessage> messages,
            double mx,
            double my,
            Callbacks callbacks
    ) {
        List<TimelineEntry> entries = buildTimelineEntries(messages);
        boolean showLiveProgress = ClientAgentManager.isAgentRunning()
                || !ClientSessionState.getRunToolSteps().isEmpty()
                || !ClientSessionState.getPlanItems().isEmpty()
                || ClientSessionState.getThinkingWordCount() > 0;

        int innerW = listW - 10;
        int totalH = 4;
        if (entries.isEmpty() && !showLiveProgress && !ClientSessionState.isStreaming()) {
            totalH += estimateWelcomeHeight(innerW);
        } else {
            for (TimelineEntry entry : entries) {
                totalH += estimateEntryHeight(entry, innerW) + 6;
            }
            if (showLiveProgress) {
                totalH += estimateProgressCardHeight(innerW) + 6;
            }
            if (ClientSessionState.isStreaming() && !ClientSessionState.getStreamingText().isEmpty()) {
                totalH += estimateBubbleHeight(ClientSessionState.getStreamingText(), P2SBackport.listOf(), innerW) + 6;
            }
        }
        totalH += 4;

        maxScroll = Math.max(0, totalH - listH);
        if (stickToBottom) {
            scrollOffset = maxScroll;
        } else if (scrollOffset > maxScroll) {
            scrollOffset = maxScroll;
        }
        if (scrollOffset < 0) {
            scrollOffset = 0;
        }
        if (maxScroll == 0) {
            stickToBottom = true;
        }

        gfx.enableScissor(listX, listY, listX + listW, listY + listH);
        regions.pushClip(listX, listY, listW, listH);
        int drawY = listY + 4 - scrollOffset;

        if (entries.isEmpty() && !showLiveProgress && !ClientSessionState.isStreaming()) {
            renderWelcomeCard(gfx, regions, listX + 4, drawY, innerW, mx, my, callbacks::openProjects);
        } else {
            for (TimelineEntry entry : entries) {
                int eh = estimateEntryHeight(entry, innerW);
                if (drawY + eh >= listY && drawY <= listY + listH) {
                    renderEntry(gfx, regions, entry, listX + 2, drawY, innerW, mx, my, callbacks);
                }
                drawY += eh + 6;
            }
            if (showLiveProgress) {
                int ph = estimateProgressCardHeight(innerW);
                if (drawY + ph >= listY && drawY <= listY + listH) {
                    renderProgressCard(gfx, regions, listX + 2, drawY, innerW, mx, my);
                }
                drawY += ph + 6;
            }
            if (ClientSessionState.isStreaming() && !ClientSessionState.getStreamingText().isEmpty()) {
                int sh = estimateBubbleHeight(ClientSessionState.getStreamingText(), P2SBackport.listOf(), innerW);
                if (drawY + sh >= listY && drawY <= listY + listH) {
                    renderMessageBubble(gfx, regions, "assistant", ClientSessionState.getStreamingText() + "▍",
                            P2SBackport.listOf(), listX + 2, drawY, innerW, false, callbacks);
                }
            }
        }
        regions.popClip();
        gfx.disableScissor();
        WbUi.drawScrollbar(gfx, listX + listW - 4, listY, listH, listH, totalH, scrollOffset);
    }

    private void renderWelcomeCard(
            P2SGfx gfx,
            WbUi.Regions regions,
            int x,
            int y,
            int w,
            double mx,
            double my,
            Runnable onGoProjects
    ) {
        int curY = y + 8;
        WbIcons.drawLogo(gfx, x + 2, curY, 1);
        gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.welcome.title"), x + 24, curY + 4, WbUi.c("text"), false);
        curY += 24;

        String bodyKey = ClientSessionState.hasProject() ? "screen.p2s.wb.welcome.body" : "screen.p2s.wb.welcome.no_project";
        List<String> lines = WbUi.wrapLines(font, P2SI18n.tr(bodyKey).getString(), w - 8);
        for (String line : lines) {
            gfx.drawString(font, line, x + 2, curY, WbUi.c("muted"), false);
            curY += font.lineHeight + 2;
        }
        curY += 6;

        if (!ClientSessionState.hasProject()) {
            WbUi.button(gfx, regions, font, mx, my, x + 2, curY, 130, 20,
                    P2SI18n.tr("screen.p2s.wb.nav.projects").getString(),
                    WbIcons.Icon.PROJECTS, WbUi.ButtonStyle.PRIMARY, true, false, null, onGoProjects);
            return;
        }

        gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.welcome.try"), x + 2, curY, WbUi.c("faint"), false);
        curY += font.lineHeight + 4;
        for (int i = 1; i <= 3; i++) {
            String ex = P2SI18n.tr("screen.p2s.wb.example." + i).getString();
            List<String> exLines = WbUi.wrapLines(font, ex, w - 26);
            int cardH = Math.max(20, exLines.size() * (font.lineHeight + 2) + 8);
            boolean hov = WbUi.isHovered(mx, my, x + 2, curY, w - 4, cardH);
            WbUi.card(gfx, x + 2, curY, w - 4, cardH, hov ? "raised" : "inset", hov ? "accent" : "line");
            WbIcons.draw(gfx, WbIcons.Icon.SEND, x + 8, curY + (cardH - 9) / 2, WbUi.c("accent"));
            int ly = curY + 4;
            for (String el : exLines) {
                gfx.drawString(font, el, x + 21, ly, WbUi.c("text"), false);
                ly += font.lineHeight + 2;
            }
            regions.addClick(x + 2, curY, w - 4, cardH, () -> ClientAgentManager.submitUserMessage(ex, ex));
            curY += cardH + 5;
        }
    }

    private int estimateWelcomeHeight(int w) {
        int h = 36;
        String bodyKey = ClientSessionState.hasProject() ? "screen.p2s.wb.welcome.body" : "screen.p2s.wb.welcome.no_project";
        h += WbUi.wrapLines(font, P2SI18n.tr(bodyKey).getString(), w - 8).size() * (font.lineHeight + 2) + 18;
        if (ClientSessionState.hasProject()) {
            h += 14;
            for (int i = 1; i <= 3; i++) {
                String ex = P2SI18n.tr("screen.p2s.wb.example." + i).getString();
                h += Math.max(20, WbUi.wrapLines(font, ex, w - 26).size() * (font.lineHeight + 2) + 8) + 5;
            }
        } else {
            h += 28;
        }
        return h;
    }

    private void renderEntry(
            P2SGfx gfx,
            WbUi.Regions regions,
            TimelineEntry entry,
            int x,
            int y,
            int w,
            double mx,
            double my,
            Callbacks callbacks
    ) {
        if (entry.toolGroup() != null) {
            renderToolGroupCard(gfx, regions, entry.toolGroup(), x, y, w, mx, my);
            return;
        }
        ClientSessionState.ChatMessage msg = entry.message();
        if (ClientSessionState.MESSAGE_KIND_AGENT_IMAGE.equals(msg.kind()) && !msg.imageIds().isEmpty()) {
            renderAgentImageCard(gfx, regions, msg, x, y, w, mx, my, callbacks);
            return;
        }
        boolean isUser = P2SI18n.isUserRole(msg.role());
        boolean isSystem = !isUser && !P2SI18n.ROLE_ASSISTANT.equals(msg.role()) && !"assistant".equalsIgnoreCase(msg.role());
        String roleKey = isUser ? "user" : (isSystem ? "system" : "assistant");
        renderMessageBubble(gfx, regions, roleKey, msg.text(), msg.imageIds(), x, y, w, false, callbacks);
    }

    private void renderAgentImageCard(
            P2SGfx gfx,
            WbUi.Regions regions,
            ClientSessionState.ChatMessage msg,
            int x,
            int y,
            int w,
            double mx,
            double my,
            Callbacks callbacks
    ) {
        String imageId = msg.imageIds().get(0);
        ClientImageStore.Entry img = ClientImageStore.get(imageId);
        boolean isCapture = img != null && "capture".equalsIgnoreCase(img.stylePreset());
        int cardH = 88;
        WbUi.accentCard(gfx, x, y, w, cardH, "panel", isCapture ? "info" : "accent");

        // Header line
        WbIcons.draw(gfx, isCapture ? WbIcons.Icon.PREVIEW : WbIcons.Icon.IMAGE, x + 8, y + 6, WbUi.c(isCapture ? "info" : "accent"));
        String badge = P2SI18n.tr("screen.p2s.wb.chat.agent_img_badge").getString();
        int bw = font.width(badge) + 8;
        WbUi.pill(gfx, font, x + w - bw - 8, y + 4, badge,
                WbUi.c("success"), WbPalette.mix(WbUi.c("panel"), WbUi.c("success"), 0.2f), WbUi.c("success"));
        String hdr = P2SI18n.tr(isCapture ? "screen.p2s.wb.chat.capture_img_title" : "screen.p2s.wb.chat.agent_img_title").getString();
        gfx.drawString(font, WbUi.clip(font, hdr, Math.max(40, w - bw - 34)), x + 21, y + 7, WbUi.c("text"), false);

        // Thumbnail preview on left
        int thumbW = 84;
        int thumbH = 60;
        int tx = x + 8;
        int ty = y + 21;
        WbUi.box(gfx, tx, ty, thumbW, thumbH, WbUi.c("inset"), WbUi.c("line"));
        WbUi.drawStoredImageFit(gfx, imageId, tx + 1, ty + 1, thumbW - 2, thumbH - 2, 0);
        regions.addClick(tx, ty, thumbW, thumbH, () -> callbacks.openLightbox(imageId));

        // Metadata + prompt + actions on right
        int rx = tx + thumbW + 8;
        int rw = Math.max(60, x + w - rx - 8);
        String meta = img != null
                ? (img.width() + "×" + img.height() + " · " + Math.max(1L, img.sizeBytes() / 1024L) + " KB")
                : imageId;
        gfx.drawString(font, WbUi.clip(font, meta, rw), rx, ty + 2, WbUi.c("muted"), false);
        String cap = img != null && !P2SBackport.isBlank(img.prompt()) ? img.prompt() : msg.text();
        List<String> lines = WbUi.wrapLines(font, cap, rw);
        for (int i = 0; i < Math.min(2, lines.size()); i++) {
            gfx.drawString(font, lines.get(i), rx, ty + 15 + i * (font.lineHeight + 1), WbUi.c("text"), false);
        }

        int btnY = ty + thumbH - 18;
        int b1W = Math.min(82, (rw - 4) / 2);
        int b2W = Math.min(96, rw - b1W - 4);
        WbUi.button(gfx, regions, font, mx, my, rx, btnY, b1W, 17,
                P2SI18n.tr("screen.p2s.wb.chat.agent_img_quote").getString(),
                null, WbUi.ButtonStyle.SECONDARY, true, false, null, () -> {
                    boolean added = attachImage(imageId);
                    callbacks.toast(P2SI18n.tr(added ? "screen.p2s.wb.img.toast.sent_to_chat" : "screen.p2s.wb.img.toast.chat_max_images").getString());
                });
        if (b2W >= 48) {
            WbUi.button(gfx, regions, font, mx, my, rx + b1W + 4, btnY, b2W, 17,
                    P2SI18n.tr(isCapture ? "screen.p2s.wb.chat.capture_img_i2i" : "screen.p2s.wb.chat.agent_img_i2i").getString(),
                    null, WbUi.ButtonStyle.ACCENT_OUTLINE, true, false, null,
                    () -> callbacks.openInImageStudio(imageId));
        }
    }

    private void renderMessageBubble(
            P2SGfx gfx,
            WbUi.Regions regions,
            String role,
            String text,
            List<String> imageIds,
            int x,
            int y,
            int w,
            boolean error,
            Callbacks callbacks
    ) {
        int avatarSize = 18;
        int boxX = x + avatarSize + 6;
        int boxW = Math.max(40, w - avatarSize - 6);
        boolean hasText = text != null && !P2SBackport.isBlank(text);
        List<String> lines = hasText ? WbUi.wrapLines(font, text, boxW - 14) : P2SBackport.listOf();
        boolean hasImages = imageIds != null && !imageIds.isEmpty();
        int imgRowH = hasImages ? 48 : 0;
        int textH = hasText ? lines.size() * (font.lineHeight + 2) : 0;
        int gap = (hasText && hasImages) ? 4 : 0;
        int boxH = Math.max(22, textH + imgRowH + gap + 10);

        boolean isUser = "user".equals(role);
        boolean isSystem = "system".equals(role);

        // Avatar badge
        int avBg = isUser ? WbUi.c("accent") : (isSystem ? WbUi.c("inset") : WbUi.c("panel"));
        int avBd = isUser ? WbUi.c("accent") : WbUi.c("line");
        WbUi.box(gfx, x, y + 1, avatarSize, avatarSize, avBg, avBd);
        if (isUser) {
            String u = P2SI18n.tr("screen.p2s.wb.chat.avatar_you").getString();
            String uShort = u.isEmpty() ? "U" : u.substring(0, 1);
            gfx.drawString(font, uShort, x + (avatarSize - font.width(uShort)) / 2, y + 5, WbUi.c("on-accent"), false);
        } else if (isSystem) {
            WbIcons.draw(gfx, WbIcons.Icon.WARNING, x + 4, y + 5, WbUi.c("muted"));
        } else {
            WbIcons.drawLogo(gfx, x + 1, y + 1, 1);
        }

        // Message card
        String bgField = isUser ? "raised" : (isSystem ? "inset" : "panel");
        String accentField = error ? "danger" : (isUser ? "accent" : (isSystem ? "line" : "info"));
        WbUi.accentCard(gfx, boxX, y, boxW, boxH, bgField, accentField);

        int ty = y + 5;
        if (hasImages) {
            int ix = boxX + 8;
            int thumbSize = 44;
            for (String imgId : imageIds) {
                if (ix + thumbSize > boxX + boxW - 6) break;
                WbUi.box(gfx, ix, ty, thumbSize, thumbSize, WbUi.c("inset"), WbUi.c("line"));
                WbUi.drawStoredImageFit(gfx, imgId, ix + 1, ty + 1, thumbSize - 2, thumbSize - 2, 0);
                final String zoomId = imgId;
                regions.addClick(ix, ty, thumbSize, thumbSize, () -> callbacks.openLightbox(zoomId));
                ix += thumbSize + 5;
            }
            ty += imgRowH + gap;
        }
        int ink = isSystem ? WbUi.c("muted") : WbUi.c("text");
        for (String line : lines) {
            gfx.drawString(font, line, boxX + 8, ty, ink, false);
            ty += font.lineHeight + 2;
        }
    }

    private int estimateBubbleHeight(String text, List<String> imageIds, int w) {
        int boxW = Math.max(40, w - 24);
        boolean hasText = text != null && !P2SBackport.isBlank(text);
        int textH = hasText ? WbUi.wrapLines(font, text, boxW - 14).size() * (font.lineHeight + 2) : 0;
        boolean hasImages = imageIds != null && !imageIds.isEmpty();
        int imgRowH = hasImages ? 48 : 0;
        int gap = (hasText && hasImages) ? 4 : 0;
        return Math.max(22, textH + imgRowH + gap + 10);
    }

    private void renderToolGroupCard(
            P2SGfx gfx,
            WbUi.Regions regions,
            List<ClientSessionState.ChatMessage> group,
            int x,
            int y,
            int w,
            double mx,
            double my
    ) {
        String key = group.get(0).id();
        boolean expanded = expandedToolGroups.contains(key);
        int errCount = 0;
        for (ClientSessionState.ChatMessage m : group) {
            if (ClientSessionState.MESSAGE_KIND_TOOL_ERROR.equals(m.kind())) {
                errCount++;
            }
        }
        int cardH = 20;
        List<String> detailLines = new ArrayList<>();
        if (expanded) {
            for (ClientSessionState.ChatMessage m : group) {
                detailLines.addAll(WbUi.wrapLines(font, "• " + m.text(), w - 20));
            }
            cardH += Math.min(160, detailLines.size() * (font.lineHeight + 2) + 8);
        }

        boolean hov = WbUi.isHovered(mx, my, x, y, w, 20);
        WbUi.box(gfx, x, y, w, cardH, WbUi.c("inset"), hov ? WbUi.c("focus") : WbUi.c("line"));
        int dotCol = errCount > 0 ? WbUi.c("tool-failed") : WbUi.c("tool-done");
        WbUi.rect(gfx, x + 7, y + 7, 5, 5, dotCol);

        String label = P2SI18n.tr("screen.p2s.wb.chat.tool_group", group.size(),
                errCount > 0 ? (" (" + errCount + " " + P2SI18n.tr("screen.p2s.wb.chat.errors").getString() + ")") : "").getString();
        gfx.drawString(font, WbUi.clip(font, label, w - 42), x + 17, y + 6, WbUi.c("muted"), false);
        String toggle = expanded ? "[-]" : "[+]";
        gfx.drawString(font, toggle, x + w - font.width(toggle) - 7, y + 6, WbUi.c("faint"), false);

        regions.addClick(x, y, w, 20, () -> {
            if (expanded) {
                expandedToolGroups.remove(key);
            } else {
                expandedToolGroups.add(key);
            }
        });

        if (expanded && !detailLines.isEmpty()) {
            gfx.fill(x + 1, y + 20, x + w - 1, y + 21, WbUi.c("line"));
            int ly = y + 24;
            int limitY = y + cardH - font.lineHeight - 2;
            for (String dl : detailLines) {
                if (ly > limitY) {
                    break;
                }
                gfx.drawString(font, dl, x + 10, ly, WbUi.c("faint"), false);
                ly += font.lineHeight + 2;
            }
        }
    }

    private void renderProgressCard(P2SGfx gfx, WbUi.Regions regions, int x, int y, int w, double mx, double my) {
        int cardH = estimateProgressCardHeight(w);
        boolean running = ClientAgentManager.isAgentRunning();
        List<ClientSessionState.RunToolStep> steps = ClientSessionState.getRunToolSteps();
        List<ClientSessionState.PlanItem> plan = ClientSessionState.getPlanItems();
        List<SubagentManager.SubagentSummary> subagents = SubagentManager.listSubagentSummaries(ClientSessionState.getSessionId());
        int thinkWords = ClientSessionState.getThinkingWordCount();

        WbUi.accentCard(gfx, x, y, w, cardH, "panel", running ? "tool-running" : "tool-done");

        int curY = y + 6;
        // Top header row: status + elapsed + Stop button + Thinking toggle
        int dotCol = running ? WbUi.c("tool-running") : WbUi.c("tool-done");
        WbUi.rect(gfx, x + 8, curY + 3, 6, 6, dotCol);

        long startMs = ClientSessionState.getRunStartedAtMs();
        long endMs = running || ClientSessionState.getRunEndedAtMs() == 0L ? System.currentTimeMillis() : ClientSessionState.getRunEndedAtMs();
        String sec = startMs > 0L ? String.format("%.1fs", Math.max(0.0, (endMs - startMs) / 1000.0)) : "";
        String header = P2SI18n.tr(running ? "screen.p2s.wb.chat.progress_running" : "screen.p2s.wb.chat.progress_done",
                steps.size()).getString() + (sec.isEmpty() ? "" : " · " + sec);

        int rightCursor = x + w - 8;
        if (running) {
            String stopTxt = P2SI18n.tr("screen.p2s.chat.stop").getString();
            int stopW = Math.max(52, font.width(stopTxt) + 24);
            rightCursor -= stopW;
            WbUi.button(gfx, regions, font, mx, my, rightCursor, curY - 2, stopW, 15,
                    stopTxt, WbIcons.Icon.STOP, WbUi.ButtonStyle.DANGER, true, false, null, ClientAgentManager::stopCurrentRun);
            rightCursor -= 4;
        }
        if (thinkWords > 0) {
            String thinkLabel = P2SI18n.tr("screen.p2s.wb.chat.thinking_words", thinkWords).getString();
            int tw = Math.min(96, font.width(thinkLabel) + 18);
            rightCursor -= tw;
            WbUi.button(gfx, regions, font, mx, my, rightCursor, curY - 2, tw, 15,
                    thinkLabel, WbIcons.Icon.THINKING, WbUi.ButtonStyle.GHOST, true, thinkingExpanded,
                    null, () -> thinkingExpanded = !thinkingExpanded);
            rightCursor -= 4;
        }
        gfx.drawString(font, WbUi.clip(font, header, Math.max(20, rightCursor - (x + 18))), x + 18, curY + 1, WbUi.c("text"), false);
        curY += 16;

        // Segmented progress bar across tool steps
        if (!steps.isEmpty()) {
            int barW = w - 16;
            int barX = x + 8;
            int count = Math.min(steps.size(), 18);
            int gap = 2;
            int segW = Math.max(4, (barW - gap * Math.max(0, count - 1)) / count);
            for (int i = 0; i < count; i++) {
                ClientSessionState.RunToolStep s = steps.get(steps.size() - count + i);
                int col;
                switch (s.state()) {
                    case "running":
                        col = WbUi.c("tool-running");
                        break;
                    case "error":
                        col = WbUi.c("tool-failed");
                        break;
                    default:
                        col = WbUi.c("tool-done");
                        break;
                }
                WbUi.rect(gfx, barX + i * (segW + gap), curY, segW, 4, col);
            }
            curY += 8;
        }

        // Expanded Thinking excerpt
        if (thinkingExpanded && thinkWords > 0) {
            List<String> tLines = WbUi.wrapLines(font, ClientSessionState.getThinkingText(), w - 24);
            int show = Math.min(4, tLines.size());
            int th = show * (font.lineHeight + 1) + 6;
            WbUi.card(gfx, x + 8, curY, w - 16, th, "inset", "line");
            int ly = curY + 3;
            for (int i = tLines.size() - show; i < tLines.size(); i++) {
                gfx.drawString(font, tLines.get(i), x + 12, ly, WbUi.c("faint"), false);
                ly += font.lineHeight + 1;
            }
            curY += th + 4;
        }

        // Embedded Plan Checklist
        if (!plan.isEmpty()) {
            gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.chat.plan_title").getString(), x + 8, curY, WbUi.c("accent"), false);
            curY += font.lineHeight + 2;
            for (ClientSessionState.PlanItem item : plan) {
                int stCol;
                String sym;
                switch (item.status()) {
                    case "completed":
                        stCol = WbUi.c("tool-done");
                        sym = "[✓]";
                        break;
                    case "in_progress":
                        stCol = WbUi.c("tool-running");
                        sym = "[▶]";
                        break;
                    default:
                        stCol = WbUi.c("faint");
                        sym = "[ ]";
                        break;
                }
                gfx.drawString(font, sym, x + 10, curY, stCol, false);
                gfx.drawString(font, WbUi.clip(font, item.step(), w - 40), x + 32, curY, WbUi.c("text"), false);
                curY += font.lineHeight + 2;
            }
            curY += 2;
        }

        // Recent tool execution steps (up to last 6 shown concisely)
        int stepStart = Math.max(0, steps.size() - 6);
        for (int i = stepStart; i < steps.size(); i++) {
            ClientSessionState.RunToolStep st = steps.get(i);
            WbIcons.Icon icon;
            int stCol;
            switch (st.state()) {
                case "error":
                    icon = WbIcons.Icon.CROSS;
                    stCol = WbUi.c("tool-failed");
                    break;
                case "running":
                    icon = WbIcons.Icon.CLOCK;
                    stCol = WbUi.c("tool-running");
                    break;
                default:
                    icon = WbIcons.Icon.CHECK;
                    stCol = WbUi.c("tool-done");
                    break;
            }
            WbIcons.draw(gfx, icon, x + 9, curY, stCol);
            long durMs = ("running".equals(st.state()) ? System.currentTimeMillis() : st.endedAtMs()) - st.startedAtMs();
            String durTxt = st.startedAtMs() > 0 ? String.format("%.1fs", Math.max(0.0, durMs / 1000.0)) : "";
            int durW = font.width(durTxt);
            gfx.drawString(font, WbUi.clip(font, st.summary(), w - 38 - durW), x + 22, curY + 1,
                    "running".equals(st.state()) ? WbUi.c("text") : WbUi.c("muted"), false);
            if (!durTxt.isEmpty()) {
                gfx.drawString(font, durTxt, x + w - 9 - durW, curY + 1, WbUi.c("faint"), false);
            }
            curY += font.lineHeight + 2;

            // Nested script calls (max 3 shown under the script step)
            if (st.nestedLines() != null && !st.nestedLines().isEmpty()) {
                int nestedCount = Math.min(3, st.nestedLines().size());
                for (int n = 0; n < nestedCount; n++) {
                    String nl = st.nestedLines().get(n);
                    gfx.fill(x + 14, curY, x + 15, curY + font.lineHeight, WbUi.c("line"));
                    gfx.drawString(font, WbUi.clip(font, nl, w - 32), x + 20, curY, WbUi.c("faint"), false);
                    curY += font.lineHeight + 1;
                }
            }
        }

        // Subagents progress
        if (!subagents.isEmpty()) {
            int shown = 0;
            for (SubagentManager.SubagentSummary sa : subagents) {
                if (shown >= 3) {
                    break;
                }
                boolean saActive = "running".equalsIgnoreCase(sa.status()) || "queued".equalsIgnoreCase(sa.status());
                int saCol = saActive ? WbUi.c("info") : WbUi.c("muted");
                String label = "↳ [" + (P2SBackport.isBlank(sa.profileName()) ? sa.profileId() : sa.profileName()) + "] "
                        + (P2SBackport.isBlank(sa.summary()) ? sa.task() : sa.summary()) + " · " + sa.status();
                gfx.drawString(font, WbUi.clip(font, label, w - 22), x + 12, curY, saCol, false);
                curY += font.lineHeight + 2;
                shown++;
            }
        }
    }

    private int estimateProgressCardHeight(int w) {
        List<ClientSessionState.RunToolStep> steps = ClientSessionState.getRunToolSteps();
        List<ClientSessionState.PlanItem> plan = ClientSessionState.getPlanItems();
        List<SubagentManager.SubagentSummary> subagents = SubagentManager.listSubagentSummaries(ClientSessionState.getSessionId());

        int h = 24; // header
        if (!steps.isEmpty()) {
            h += 8;
        }
        if (thinkingExpanded && ClientSessionState.getThinkingWordCount() > 0) {
            int show = Math.min(4, WbUi.wrapLines(font, ClientSessionState.getThinkingText(), w - 24).size());
            h += show * (font.lineHeight + 1) + 10;
        }
        if (!plan.isEmpty()) {
            h += font.lineHeight + 4 + plan.size() * (font.lineHeight + 2);
        }
        int stepStart = Math.max(0, steps.size() - 6);
        for (int i = stepStart; i < steps.size(); i++) {
            h += font.lineHeight + 2;
            ClientSessionState.RunToolStep st = steps.get(i);
            if (st.nestedLines() != null && !st.nestedLines().isEmpty()) {
                h += Math.min(3, st.nestedLines().size()) * (font.lineHeight + 1);
            }
        }
        h += Math.min(3, subagents.size()) * (font.lineHeight + 2);
        return h + 6;
    }

    private void renderChoiceBanner(
            P2SGfx gfx,
            WbUi.Regions regions,
            int x,
            int y,
            int w,
            int h,
            double mx,
            double my
    ) {
        ClientSessionState.ChoiceRequest choice = ClientSessionState.getPendingChoice();
        if (choice == null) {
            return;
        }
        WbUi.accentCard(gfx, x, y, w, h, "inset", "info");
        int cy = y + 5;
        gfx.drawString(font, WbUi.clip(font, choice.prompt(), w - 16), x + 8, cy, WbUi.c("text"), false);
        cy += font.lineHeight + 4;

        int ox = x + 8;
        for (ClientSessionState.ChoiceOption opt : choice.options()) {
            int bw = Math.min(w - 16, Math.max(54, font.width(opt.label()) + 16));
            if (ox + bw > x + w - 8) {
                ox = x + 8;
                cy += 20;
            }
            WbUi.button(gfx, regions, font, mx, my, ox, cy, bw, 17,
                    opt.label(), null, WbUi.ButtonStyle.SECONDARY, true, false,
                    P2SBackport.isBlank(opt.description()) ? null : P2SGameCompat.literal(opt.description()),
                    () -> ClientAgentManager.submitChoiceSelection(opt.id()));
            ox += bw + 4;
        }
        cy += 20;

        // Custom choice quick reply
        int sendW = 50;
        int boxW = Math.max(60, w - 16 - sendW - 4);
        P2SWidgetCompat.setVisible(customChoiceBox, true);
        P2SWidgetCompat.setX(customChoiceBox, x + 8);
        P2SWidgetCompat.setY(customChoiceBox, cy);
        P2SWidgetCompat.setWidth(customChoiceBox, boxW);
        customChoiceBox.renderBox(gfx, (int) mx, (int) my, 0f);
        WbUi.button(gfx, regions, font, mx, my, x + 8 + boxW + 4, cy, sendW, 18,
                P2SI18n.tr("screen.p2s.wb.chat.send").getString(),
                null, WbUi.ButtonStyle.PRIMARY, !P2SBackport.isBlank(customChoiceBox.getValue()), false, null,
                () -> {
                    String val = customChoiceBox.getValue().trim();
                    if (!P2SBackport.isBlank(val)) {
                        customChoiceBox.setValue("");
                        ClientAgentManager.submitCustomChoice(val);
                    }
                });
    }

    private int estimateChoiceBannerH(int w) {
        ClientSessionState.ChoiceRequest choice = ClientSessionState.getPendingChoice();
        if (choice == null || choice.options() == null) {
            return 0;
        }
        int rows = 1;
        int ox = 8;
        for (ClientSessionState.ChoiceOption opt : choice.options()) {
            int bw = Math.min(w - 16, Math.max(54, font.width(opt.label()) + 16));
            if (ox + bw > w - 8) {
                ox = 8;
                rows++;
            }
            ox += bw + 4;
        }
        return 14 + font.lineHeight + rows * 20 + 24;
    }

    private void renderQueueBar(
            P2SGfx gfx,
            WbUi.Regions regions,
            int x,
            int y,
            int w,
            int h,
            List<ClientSessionState.QueuedMessageInfo> queued,
            double mx,
            double my
    ) {
        WbUi.accentCard(gfx, x, y, w, h, "inset", "warning");
        String hdr = P2SI18n.tr("screen.p2s.wb.chat.queue_header", queued.size()).getString();
        gfx.drawString(font, WbUi.clip(font, hdr, w - 16), x + 8, y + 4, WbUi.c("warning"), false);

        int ry = y + 16;
        for (int i = 0; i < queued.size(); i++) {
            ClientSessionState.QueuedMessageInfo q = queued.get(i);
            int idx = i;
            int wdW = 42;
            String line = (i + 1) + ". " + q.displayText();
            gfx.drawString(font, WbUi.clip(font, line, w - wdW - 22), x + 10, ry + 3, WbUi.c("text"), false);
            WbUi.button(gfx, regions, font, mx, my, x + w - wdW - 6, ry, wdW, 15,
                    P2SI18n.tr("screen.p2s.wb.chat.withdraw").getString(),
                    null, WbUi.ButtonStyle.DANGER, true, false, null, () -> {
                        String withdrawn = ClientAgentManager.withdrawQueuedMessage(idx);
                        if (withdrawn != null && !P2SBackport.isBlank(withdrawn)) {
                            inputBox.setValue(withdrawn);
                            P2SWidgetCompat.setFocused(inputBox, true);
                        }
                    });
            ry += 18;
        }
    }

    private void renderComposer(
            P2SGfx gfx,
            WbUi.Regions regions,
            int x,
            int y,
            int w,
            int h,
            boolean running,
            double mx,
            double my,
            Callbacks callbacks
    ) {
        WbUi.card(gfx, x, y, w, h, "panel", "line");
        int curY = y + 4;

        // Attached images thumbnail tray
        if (!attachedImageIds.isEmpty()) {
            int ix = x + 6;
            int cardH = 38;
            for (int i = 0; i < attachedImageIds.size(); i++) {
                String imgId = attachedImageIds.get(i);
                ClientImageStore.Entry entry = ClientImageStore.get(imgId);
                int cardW = w < 280 ? 52 : 96;
                if (ix + cardW > x + w - 6) {
                    break;
                }
                WbUi.box(gfx, ix, curY, cardW, cardH, WbUi.c("inset"), WbUi.c("accent"));
                WbUi.drawStoredImageFit(gfx, imgId, ix + 2, curY + 2, 34, 34, WbUi.c("backdrop"));
                final String zoomId = imgId;
                regions.addClick(ix + 2, curY + 2, 34, 34, () -> callbacks.openLightbox(zoomId));

                if (cardW >= 80 && entry != null) {
                    String dim = entry.width() + "×" + entry.height();
                    String kb = Math.max(1L, entry.sizeBytes() / 1024L) + "KB";
                    gfx.drawString(font, WbUi.clip(font, dim, cardW - 48), ix + 39, curY + 7, WbUi.c("text"), false);
                    gfx.drawString(font, kb, ix + 39, curY + 20, WbUi.c("faint"), false);
                }
                int rx = ix + cardW - 12;
                int ry = curY + 2;
                WbUi.rect(gfx, rx, ry, 10, 10, WbPalette.fade(WbUi.c("backdrop"), 0.8f));
                gfx.drawString(font, "×", rx + 2, ry + 1, WbUi.c("danger"), false);
                final int rmIdx = i;
                regions.addClick(rx, ry, 10, 10, () -> {
                    if (rmIdx >= 0 && rmIdx < attachedImageIds.size()) {
                        attachedImageIds.remove(rmIdx);
                    }
                });
                ix += cardW + 5;
            }
            curY += 44;
        }

        // Attached @file chips strip
        if (!attachedPaths.isEmpty()) {
            int cx = x + 6;
            for (int i = 0; i < attachedPaths.size(); i++) {
                String path = attachedPaths.get(i);
                String chip = "@" + (path.contains("/") ? path.substring(path.lastIndexOf('/') + 1) : path) + " ×";
                int cw = font.width(chip) + 8;
                if (cx + cw > x + w - 6) {
                    break;
                }
                WbUi.box(gfx, cx, curY, cw, 13, WbUi.c("selected"), WbUi.c("accent"));
                gfx.drawString(font, chip, cx + 4, curY + 3, WbUi.c("accent"), false);
                final int rmIdx = i;
                regions.addClick(cx, curY, cw, 13, () -> attachedPaths.remove(rmIdx));
                cx += cw + 4;
            }
            curY += 17;
        }

        int atW = w < 230 ? 24 : 52;
        int imgBtnW = 22;
        int sendW = w < 210 ? 46 : 56;
        int boxW = Math.max(36, w - 24 - atW - imgBtnW - sendW);

        WbUi.button(gfx, regions, font, mx, my, x + 6, curY + 1, atW, 20,
                w < 230 ? "" : P2SI18n.tr("screen.p2s.wb.chat.attach").getString(),
                WbIcons.Icon.AT, WbUi.ButtonStyle.SECONDARY,
                !ClientSessionState.getWorkspaceFiles().isEmpty(), atPickerOpen,
                P2SI18n.tr("screen.p2s.wb.chat.attach_tip"),
                () -> atPickerOpen = !atPickerOpen);

        WbUi.button(gfx, regions, font, mx, my, x + 6 + atW + 4, curY + 1, imgBtnW, 20,
                "", WbIcons.Icon.IMAGE, WbUi.ButtonStyle.SECONDARY,
                !pastingImage && attachedImageIds.size() < MAX_ATTACHED_IMAGES, !attachedImageIds.isEmpty(),
                P2SI18n.tr("screen.p2s.wb.chat.paste_img_tip"),
                () -> pasteImageFromClipboard(false, 0, callbacks));

        int boxX = x + 6 + atW + 4 + imgBtnW + 4;
        P2SWidgetCompat.setX(inputBox, boxX);
        P2SWidgetCompat.setY(inputBox, curY + 1);
        P2SWidgetCompat.setWidth(inputBox, boxW);
        inputBox.renderBox(gfx, (int) mx, (int) my, 0f);

        boolean canSend = !inputBox.getValue().trim().isEmpty() || !attachedImageIds.isEmpty();
        String sendLabel = P2SI18n.tr(running ? "screen.p2s.wb.chat.queue_btn" : "screen.p2s.wb.chat.send").getString();
        WbUi.button(gfx, regions, font, mx, my, boxX + boxW + 4, curY + 1, sendW, 20,
                sendLabel, WbIcons.Icon.SEND,
                running ? WbUi.ButtonStyle.ACCENT_OUTLINE : WbUi.ButtonStyle.PRIMARY,
                canSend, false, null, () -> submitComposer(callbacks));

        // Context usage mini bar at bottom of composer
        int footY = curY + 25;
        int used = ClientSessionState.getContextUsedTokens();
        int max = Math.max(1000, ClientSessionState.getContextMaxTokens());
        if (used > 0) {
            String ctxTxt = "Ctx " + formatTokens(used) + " / " + formatTokens(max);
            gfx.drawString(font, ctxTxt, x + 8, footY, WbUi.c("faint"), false);
            int barX = x + 12 + font.width(ctxTxt);
            int barW = Math.min(90, Math.max(30, w - (barX - x) - 10));
            WbUi.drawProgressBar(gfx, barX, footY + 2, barW, 5, Math.min(1f, (float) used / max),
                    ((float) used / max) > 0.78f ? WbUi.c("warning") : WbUi.c("accent"));
        } else {
            gfx.drawString(font, WbUi.clip(font, P2SI18n.tr("screen.p2s.wb.chat.composer_tip").getString(), Math.max(20, w - 16)),
                    x + 8, footY, WbUi.c("faint"), false);
        }
    }

    private void renderAtPickerPopup(P2SGfx gfx, WbUi.Regions regions, int x, int bottomY, int w, double mx, double my) {
        List<ClientSessionState.WorkspaceFileInfo> files = ClientSessionState.getWorkspaceFiles();
        int count = Math.min(8, files.size());
        int rowH = 18;
        int popH = Math.max(26, count * rowH + 22);
        int topY = Math.max(40, bottomY - popH);
        WbUi.card(gfx, x, topY, w, popH, "panel", "accent");
        regions.addClick(x, topY, w, popH, () -> {});
        gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.chat.pick_file").getString(), x + 8, topY + 5, WbUi.c("accent"), false);
        WbUi.button(gfx, regions, font, mx, my, x + w - 18, topY + 3, 14, 14, "×", null,
                WbUi.ButtonStyle.GHOST, true, false, null, () -> atPickerOpen = false);

        int ry = topY + 20;
        for (int i = 0; i < count; i++) {
            ClientSessionState.WorkspaceFileInfo f = files.get(i);
            boolean sel = attachedPaths.contains(f.path());
            boolean hov = WbUi.isHovered(mx, my, x + 4, ry, w - 8, rowH - 1);
            WbUi.box(gfx, x + 4, ry, w - 8, rowH - 2, sel ? WbUi.c("selected") : (hov ? WbUi.c("hover") : WbUi.c("inset")),
                    sel ? WbUi.c("accent") : WbUi.c("line"));
            WbIcons.draw(gfx, WbIcons.Icon.FILE, x + 8, ry + 4, sel ? WbUi.c("accent") : WbUi.c("muted"));
            gfx.drawString(font, WbUi.clip(font, f.path(), w - 34), x + 22, ry + 4, WbUi.c("text"), false);
            regions.addClick(x + 4, ry, w - 8, rowH - 2, () -> {
                if (attachedPaths.contains(f.path())) {
                    attachedPaths.remove(f.path());
                } else {
                    attachedPaths.add(f.path());
                }
            });
            ry += rowH;
        }
    }

    private boolean isSlashPickerActive() {
        if (!P2SWidgetCompat.isVisible(inputBox) || !P2SWidgetCompat.isFocused(inputBox)) {
            return false;
        }
        String raw = inputBox.getValue();
        if (raw == null || !raw.startsWith("/") || raw.contains(" ")) {
            return false;
        }
        return !raw.equals(slashDismissedText);
    }

    private List<SlashOption> buildSlashOptions(String rawInput) {
        String q = rawInput == null ? "/" : rawInput.trim().toLowerCase(Locale.ROOT);
        List<SlashOption> all = new ArrayList<>();
        all.add(new SlashOption("/skills", P2SI18n.tr("screen.p2s.wb.chat.slash.skills").getString(), false, ""));
        all.add(new SlashOption("/memory", P2SI18n.tr("screen.p2s.wb.chat.slash.memory").getString(), false, ""));
        all.add(new SlashOption("/prefabs", P2SI18n.tr("screen.p2s.wb.chat.slash.prefabs").getString(), false, ""));
        if (P2SClientConfig.isPersistentMemoryEnabled()) {
            all.add(new SlashOption("/remember ", P2SI18n.tr("screen.p2s.wb.chat.slash.remember").getString(), true, ""));
        }
        all.add(new SlashOption("/audit", P2SI18n.tr("screen.p2s.wb.chat.slash.audit").getString(), false, ""));
        all.add(new SlashOption("/audit light", P2SI18n.tr("screen.p2s.wb.chat.slash.audit_light").getString(), false, ""));
        String activeSkill = SkillStore.activeSkillId();
        for (SkillStore.SkillMeta meta : SkillStore.listSkills()) {
            if (meta == null || P2SBackport.isBlank(meta.id())) continue;
            boolean active = meta.id().equals(activeSkill);
            String desc = !P2SBackport.isBlank(meta.description()) ? meta.description() : meta.name();
            String sub = (active ? "★ " : "") + desc;
            all.add(new SlashOption("/skill:" + meta.id(), sub, false, meta.id()));
        }
        for (PrefabStore.PrefabSummary pref : PrefabStore.listPrefabs("", "")) {
            if (pref == null || P2SBackport.isBlank(pref.id())) continue;
            all.add(new SlashOption("/prefab:" + pref.id() + " ",
                    pref.name() + " [" + pref.sizeLabel() + "]", true, ""));
        }
        List<SlashOption> filtered = new ArrayList<>();
        for (SlashOption opt : all) {
            if (q.equals("/") || opt.command.toLowerCase(Locale.ROOT).startsWith(q)
                    || opt.command.toLowerCase(Locale.ROOT).contains(q.substring(1))) {
                filtered.add(opt);
            }
        }
        return filtered;
    }

    private void renderSlashPickerPopup(
            P2SGfx gfx,
            WbUi.Regions regions,
            int x,
            int bottomY,
            int w,
            List<SlashOption> options,
            double mx,
            double my,
            Callbacks callbacks
    ) {
        int count = Math.min(8, options.size());
        if (slashSelectedIdx >= count) slashSelectedIdx = Math.max(0, count - 1);
        if (slashSelectedIdx < 0) slashSelectedIdx = 0;
        int rowH = 19;
        int popH = Math.max(28, count * rowH + 22);
        int topY = Math.max(40, bottomY - popH);
        WbUi.popupCard(gfx, x, topY, w, popH, "panel", "accent");
        regions.addClick(x, topY, w, popH, () -> {});
        gfx.drawString(font, P2SI18n.tr("screen.p2s.wb.chat.slash.header").getString(), x + 8, topY + 5, WbUi.c("accent"), false);

        int ry = topY + 20;
        for (int i = 0; i < count; i++) {
            SlashOption opt = options.get(i);
            boolean sel = (i == slashSelectedIdx);
            boolean hov = WbUi.isHovered(mx, my, x + 4, ry, w - 8, rowH - 1);
            WbUi.box(gfx, x + 4, ry, w - 8, rowH - 2,
                    sel ? WbUi.c("selected") : (hov ? WbUi.c("hover") : WbUi.c("inset")),
                    sel ? WbUi.c("accent") : WbUi.c("line"));
            int cmdW = font.width(opt.command.trim());
            gfx.drawString(font, opt.command.trim(), x + 9, ry + 5, sel ? WbUi.c("accent") : WbUi.c("text"), false);
            int subX = x + 16 + cmdW;
            int subAvail = x + w - 10 - subX;
            if (subAvail > 24) {
                gfx.drawString(font, WbUi.clip(font, opt.subtitle, subAvail), subX, ry + 5, WbUi.c("muted"), false);
            }
            final SlashOption picked = opt;
            regions.addClick(x + 4, ry, w - 8, rowH - 2, () -> applySlashOption(picked, callbacks));
            ry += rowH;
        }
    }

    private void applySlashOption(SlashOption opt, Callbacks callbacks) {
        if (opt == null) {
            return;
        }
        slashDismissedText = "";
        slashSelectedIdx = 0;
        if (opt.fillOnly) {
            inputBox.setValue(opt.command);
            P2SWidgetCompat.moveCursorToEnd(inputBox, false);
            P2SWidgetCompat.setFocused(inputBox, true);
            return;
        }
        inputBox.setValue("");
        executeSlashCommand(opt.command, callbacks);
    }

    /** Handles client-side pi-style slash commands; returns true if fully consumed without sending to LLM. */
    private boolean executeSlashCommand(String rawText, Callbacks callbacks) {
        String trimmed = rawText == null ? "" : rawText.trim();
        if (!trimmed.startsWith("/")) {
            return false;
        }
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if ("/skills".equals(lower) || "/skill".equals(lower)) {
            if (callbacks != null) callbacks.openKnowledgeSkills();
            return true;
        }
        if ("/memory".equals(lower) || "/memories".equals(lower) || "/mem".equals(lower)) {
            if (callbacks != null) callbacks.openKnowledgeMemory();
            return true;
        }
        if ("/prefabs".equals(lower) || "/prefab".equals(lower)) {
            if (callbacks != null) callbacks.openKnowledgePrefabs();
            return true;
        }
        if (lower.startsWith("/prefab:")) {
            String rest = trimmed.substring("/prefab:".length()).trim();
            int sp = rest.indexOf(' ');
            String prefabId = (sp >= 0 ? rest.substring(0, sp) : rest).trim();
            String extra = sp >= 0 ? rest.substring(sp + 1).trim() : "";
            if (prefabId.isEmpty()) {
                if (callbacks != null) callbacks.openKnowledgePrefabs();
                return true;
            }
            String expanded = "Use prefab '" + prefabId + "' via place_prefab (call read_prefab if needed)"
                    + (extra.isEmpty() ? " and place it cleanly in the current project." : (": " + extra));
            inputBox.setValue(expanded);
            return false;
        }
        if ("/audit".equals(lower) || lower.startsWith("/audit ")) {
            String rest = trimmed.length() > "/audit".length() ? trimmed.substring("/audit".length()).trim().toLowerCase(Locale.ROOT) : "";
            boolean checkLight = rest.contains("light") || rest.contains("dark");
            runInstantBuildAudit(checkLight, callbacks);
            return true;
        }
        if ("/remember".equals(lower) || lower.startsWith("/remember ")) {
            if (!P2SClientConfig.isPersistentMemoryEnabled()) {
                if (callbacks != null) {
                    callbacks.toast(trOr("screen.p2s.wb.chat.slash.remember_disabled",
                            "Persistent memory is disabled; enable it in Settings to use /remember."));
                }
                return true;
            }
            String body = trimmed.substring("/remember".length()).trim();
            if (body.isEmpty()) {
                if (callbacks != null) callbacks.toast(P2SI18n.tr("screen.p2s.wb.chat.slash.remember_usage").getString());
                return true;
            }
            boolean forceGlobal = false;
            if (body.toLowerCase(Locale.ROOT).startsWith("global:")) {
                forceGlobal = true;
                body = body.substring("global:".length()).trim();
            }
            String projId = ClientSessionState.getProjectId();
            boolean useGlobal = forceGlobal || P2SBackport.isBlank(projId);
            MemoryStore.UpsertResult res = useGlobal
                    ? MemoryStore.upsertGlobal(null, "", body, P2SClientConfig.getPersistentMemoryMaxGlobalEntries(), MemoryStore.SOURCE_USER)
                    : MemoryStore.upsertProject(null, projId, "", body, P2SClientConfig.getPersistentMemoryMaxProjectEntries(), MemoryStore.SOURCE_USER);
            if (callbacks != null) {
                if (res != null && res.ok()) {
                    String msg = P2SI18n.tr("screen.p2s.wb.chat.slash.remembered",
                            useGlobal ? "G" : "P", res.key()).getString();
                    if (!res.evicted().isEmpty()) {
                        int n = res.evicted().size();
                        msg = msg + " " + trOr("screen.p2s.wb.chat.slash.remember_evicted",
                                "(" + n + " least recently updated memory entries were evicted to stay within the cap)", n);
                    }
                    callbacks.toast(msg);
                } else {
                    callbacks.toast(res != null && !P2SBackport.isBlank(res.error()) ? res.error() : "Failed saving memory");
                }
            }
            return true;
        }
        if (lower.startsWith("/skill:")) {
            String rest = trimmed.substring("/skill:".length()).trim();
            int sp = rest.indexOf(' ');
            String targetId = (sp >= 0 ? rest.substring(0, sp) : rest).trim();
            String trailingPrompt = sp >= 0 ? rest.substring(sp + 1).trim() : "";
            if (targetId.isEmpty()) {
                if (callbacks != null) callbacks.openKnowledgeSkills();
                return true;
            }
            for (SkillStore.SkillMeta meta : SkillStore.listSkills()) {
                if (meta != null && meta.id() != null && meta.id().equalsIgnoreCase(targetId)) {
                    targetId = meta.id();
                    break;
                }
            }
            if (!SkillStore.setActiveSkill(targetId)) {
                if (callbacks != null) {
                    callbacks.toast(P2SI18n.tr("screen.p2s.wb.chat.slash.skill_missing", targetId).getString());
                }
                return true;
            }
            if (callbacks != null) {
                callbacks.toast(P2SI18n.tr("screen.p2s.config.skills.status.active_set", targetId).getString());
            }
            if (!trailingPrompt.isEmpty()) {
                inputBox.setValue(trailingPrompt);
                return false;
            }
            return true;
        }
        return false;
    }

    /** Translated text, or {@code fallback} while the key is missing from the language files. */
    private static String trOr(String key, String fallback, Object... args) {
        String translated = P2SI18n.tr(key, args).getString();
        return translated == null || translated.equals(key) ? fallback : translated;
    }

    private void runInstantBuildAudit(boolean checkLighting, Callbacks callbacks) {
        if (!ClientSessionState.hasProject()) {
            if (callbacks != null) {
                callbacks.toast(P2SI18n.tr("screen.p2s.wb.chat.slash.audit_no_project").getString());
            }
            return;
        }
        if (callbacks != null) {
            callbacks.toast(P2SI18n.tr("screen.p2s.wb.chat.slash.audit_running").getString());
        }
        JsonObject args = new JsonObject();
        args.addProperty("check_lighting", checkLighting);
        com.p2s.agent.script.ScriptSandbox.WorldApi world = (scanArgs, signal) ->
                ClientToolBridge.call("scan_region", scanArgs).get(60, java.util.concurrent.TimeUnit.SECONDS);
        java.util.concurrent.CompletableFuture.supplyAsync(() -> com.p2s.ClientBuildAudit.run(args, world,
                com.p2s.agent.core.AbortSignal.create())).whenComplete((res, ex) -> P2SClientLifecycleCompat.execute(Minecraft.getInstance(), () -> {
            if (ex != null || res == null) {
                String msg = ex != null && ex.getMessage() != null ? ex.getMessage() : "Audit failed";
                ClientSessionState.addSystemMessage("[audit_build] " + msg);
                if (callbacks != null) callbacks.toast(msg);
                return;
            }
            if (!res.has("ok") || !res.get("ok").getAsBoolean()) {
                String err = res.has("error") ? res.get("error").getAsString() : "Audit failed";
                ClientSessionState.addSystemMessage("[audit_build] " + err);
                if (callbacks != null) callbacks.toast(err);
                return;
            }
            String report = formatAuditReport(res);
            ClientSessionState.addSystemMessage(report);
            stickToBottom = true;
            if (callbacks != null) {
                int issues = res.has("issue_count") ? res.get("issue_count").getAsInt() : 0;
                callbacks.toast(issues == 0
                        ? P2SI18n.tr("screen.p2s.wb.chat.slash.audit_clean").getString()
                        : P2SI18n.tr("screen.p2s.wb.chat.slash.audit_found", issues).getString());
            }
        }));
    }

    private static String formatAuditReport(JsonObject res) {
        StringBuilder sb = new StringBuilder();
        String summary = res.has("summary") ? res.get("summary").getAsString() : "Audit complete";
        sb.append("[audit_build] ").append(summary);
        appendBlockIssueSamples(sb, "\n- Unsupported: ", res.getAsJsonArray("unsupported_blocks"));
        appendBlockIssueSamples(sb, "\n- Broken multiblocks: ", res.getAsJsonArray("broken_multiblocks"));
        appendClusterSamples(sb, "\n- Looks floating: ", res.getAsJsonArray("visual_floating"), "size", " blk @ ");
        JsonArray overlaps = res.getAsJsonArray("file_overlaps");
        if (overlaps != null && overlaps.size() > 0) {
            sb.append("\n- File overlaps: ");
            int n = Math.min(4, overlaps.size());
            for (int i = 0; i < n; i++) {
                JsonObject o = overlaps.get(i).getAsJsonObject();
                if (i > 0) sb.append("; ");
                sb.append(o.get("cells").getAsInt()).append(" cells ").append(o.get("files"));
            }
        }
        if (res.has("check_errors")) {
            sb.append("\n- Check errors: ").append(res.get("check_errors"));
        }
        JsonArray islands = res.getAsJsonArray("floating_islands");
        if (islands != null && islands.size() > 0) {
            sb.append("\n- Floating islands: ");
            int n = Math.min(4, islands.size());
            for (int i = 0; i < n; i++) {
                JsonObject c = islands.get(i).getAsJsonObject();
                if (i > 0) sb.append("; ");
                sb.append(c.get("size").getAsInt()).append(" blk @ ").append(c.get("sample"));
            }
        }
        JsonArray dark = res.getAsJsonArray("dark_interiors");
        if (dark != null && dark.size() > 0) {
            sb.append("\n- Dark interiors: ");
            int n = Math.min(4, dark.size());
            for (int i = 0; i < n; i++) {
                JsonObject z = dark.get(i).getAsJsonObject();
                if (i > 0) sb.append("; ");
                sb.append(z.get("cells").getAsInt()).append(" cells @ ").append(z.get("sample"));
            }
        }
        return sb.toString();
    }

    private static void appendClusterSamples(StringBuilder sb, String prefix, JsonArray items, String countKey, String sep) {
        if (items == null || items.size() == 0) {
            return;
        }
        sb.append(prefix);
        int n = Math.min(4, items.size());
        for (int i = 0; i < n; i++) {
            JsonElement el = items.get(i);
            if (!el.isJsonObject()) continue;
            JsonObject obj = el.getAsJsonObject();
            if (i > 0) sb.append("; ");
            sb.append(obj.has(countKey) ? obj.get(countKey).getAsInt() : 0).append(sep).append(obj.get("sample"));
        }
    }

    private static void appendBlockIssueSamples(StringBuilder sb, String prefix, JsonArray items) {
        if (items == null || items.size() == 0) {
            return;
        }
        sb.append(prefix);
        int n = Math.min(4, items.size());
        for (int i = 0; i < n; i++) {
            JsonElement el = items.get(i);
            if (!el.isJsonObject()) continue;
            JsonObject obj = el.getAsJsonObject();
            if (i > 0) sb.append("; ");
            sb.append(obj.has("block") ? obj.get("block").getAsString() : "?")
                    .append(" @ ").append(obj.get("pos"));
        }
    }

    private void submitComposer(Callbacks callbacks) {
        String text = inputBox.getValue().trim();
        if (text.isEmpty() && attachedImageIds.isEmpty()) {
            return;
        }
        if (text.startsWith("/") && attachedImageIds.isEmpty()) {
            if (executeSlashCommand(text, callbacks)) {
                inputBox.setValue("");
                slashDismissedText = "";
                return;
            }
            text = inputBox.getValue().trim();
            if (text.isEmpty()) {
                return;
            }
        }
        StringBuilder fullPrompt = new StringBuilder();
        StringBuilder visible = new StringBuilder();
        if (!attachedPaths.isEmpty()) {
            fullPrompt.append("Referenced workspace files:\n");
            for (String p : attachedPaths) {
                fullPrompt.append("- @workspace/").append(p).append('\n');
                visible.append('@').append(p.contains("/") ? p.substring(p.lastIndexOf('/') + 1) : p).append(' ');
            }
            fullPrompt.append('\n');
            if (!text.isEmpty()) {
                visible.append("· ");
            }
        }
        fullPrompt.append(text);
        visible.append(text);
        List<String> imagesToSend = new ArrayList<>(attachedImageIds);
        inputBox.setValue("");
        attachedPaths.clear();
        attachedImageIds.clear();
        atPickerOpen = false;
        stickToBottom = true;
        ClientAgentManager.submitUserMessage(fullPrompt.toString(), visible.toString(), imagesToSend);
    }

    private void pasteImageFromClipboard(boolean fallbackToTextPaste, int pasteModifiers, Callbacks callbacks) {
        if (pastingImage) {
            return;
        }
        if (attachedImageIds.size() >= MAX_ATTACHED_IMAGES) {
            if (fallbackToTextPaste && P2SWidgetCompat.isVisible(inputBox) && P2SWidgetCompat.isFocused(inputBox)) {
                inputBox.pasteText(P2SInputCompat.getClipboard(Minecraft.getInstance()));
            } else {
                callbacks.toast(P2SI18n.tr("screen.p2s.wb.img.toast.chat_max_images").getString());
            }
            return;
        }
        pastingImage = true;
        ClipboardImageReader.readImageAsync().whenComplete((result, err) -> {
            Minecraft mc = Minecraft.getInstance();
            P2SClientLifecycleCompat.execute(mc, () -> {
                pastingImage = false;
                if (err == null && result != null && result.status() == ClipboardImageReader.Status.OK) {
                    try {
                        ClientImageStore.Entry saved = ClientImageStore.saveImageBytes(
                                result.pngBytes(), "image/png", "paste", "", "", "", P2SBackport.listOf(), 0.0, "",
                                P2SClientConfig.getImageGenMaxEdge(), false);
                        if (attachImage(saved.id())) {
                            callbacks.toast(P2SI18n.tr("screen.p2s.wb.chat.toast.pasted_img",
                                    saved.width(), saved.height()).getString());
                        } else {
                            callbacks.toast(P2SI18n.tr("screen.p2s.wb.img.toast.chat_max_images").getString());
                        }
                    } catch (Exception ex) {
                        callbacks.toast(ex.getMessage());
                    }
                    return;
                }
                if (fallbackToTextPaste && P2SWidgetCompat.isVisible(inputBox) && P2SWidgetCompat.isFocused(inputBox)) {
                    String clip = P2SInputCompat.getClipboard(mc);
                    if (clip != null && !clip.isEmpty()) {
                        inputBox.pasteText(clip);
                    } else if (result != null && result.status() == ClipboardImageReader.Status.ERROR) {
                        callbacks.toast(result.message());
                    }
                } else if (result != null && result.status() == ClipboardImageReader.Status.ERROR) {
                    callbacks.toast(result.message());
                } else {
                    callbacks.toast(P2SI18n.tr("screen.p2s.wb.img.toast.clipboard_no_image").getString());
                }
            });
        });
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers, Callbacks callbacks) {
        if (atPickerOpen && keyCode == P2SInputCompat.KEY_ESCAPE) {
            atPickerOpen = false;
            return true;
        }
        if (P2SWidgetCompat.isVisible(customChoiceBox) && P2SWidgetCompat.isFocused(customChoiceBox)) {
            if (keyCode == P2SInputCompat.KEY_ENTER || keyCode == P2SInputCompat.KEY_KP_ENTER) {
                String val = customChoiceBox.getValue().trim();
                if (!P2SBackport.isBlank(val)) {
                    customChoiceBox.setValue("");
                    P2SWidgetCompat.setFocused(customChoiceBox, false);
                    ClientAgentManager.submitCustomChoice(val);
                }
                return true;
            }
            return P2SWidgetCompat.keyPressed(customChoiceBox, keyCode, scanCode, modifiers);
        }
        if (P2SInputCompat.hasControlDown() && keyCode == P2SInputCompat.KEY_V) {
            boolean inputFocused = P2SWidgetCompat.isVisible(inputBox) && P2SWidgetCompat.isFocused(inputBox);
            pasteImageFromClipboard(inputFocused, modifiers, callbacks);
            return true;
        }
        if (P2SWidgetCompat.isVisible(inputBox) && P2SWidgetCompat.isFocused(inputBox)) {
            if (isSlashPickerActive()) {
                List<SlashOption> opts = buildSlashOptions(inputBox.getValue());
                int count = Math.min(8, opts.size());
                if (count > 0) {
                    if (keyCode == P2SInputCompat.KEY_ESCAPE) {
                        slashDismissedText = inputBox.getValue();
                        return true;
                    }
                    if (keyCode == P2SInputCompat.KEY_UP) {
                        slashSelectedIdx = (slashSelectedIdx - 1 + count) % count;
                        return true;
                    }
                    if (keyCode == P2SInputCompat.KEY_DOWN) {
                        slashSelectedIdx = (slashSelectedIdx + 1) % count;
                        return true;
                    }
                    if (keyCode == P2SInputCompat.KEY_TAB) {
                        SlashOption pick = opts.get(Math.max(0, Math.min(slashSelectedIdx, count - 1)));
                        inputBox.setValue(pick.command);
                        P2SWidgetCompat.moveCursorToEnd(inputBox, false);
                        return true;
                    }
                    if (keyCode == P2SInputCompat.KEY_ENTER || keyCode == P2SInputCompat.KEY_KP_ENTER) {
                        SlashOption pick = opts.get(Math.max(0, Math.min(slashSelectedIdx, count - 1)));
                        applySlashOption(pick, callbacks);
                        return true;
                    }
                }
            }
            if (keyCode == P2SInputCompat.KEY_ENTER || keyCode == P2SInputCompat.KEY_KP_ENTER) {
                submitComposer(callbacks);
                return true;
            }
            return P2SWidgetCompat.keyPressed(inputBox, keyCode, scanCode, modifiers);
        }
        return false;
    }

    public boolean charTyped(char ch, int modifiers) {
        if (P2SWidgetCompat.isVisible(customChoiceBox) && P2SWidgetCompat.isFocused(customChoiceBox)) {
            return P2SWidgetCompat.charTyped(customChoiceBox, ch, modifiers);
        }
        if (P2SWidgetCompat.isVisible(inputBox) && P2SWidgetCompat.isFocused(inputBox)) {
            return P2SWidgetCompat.charTyped(inputBox, ch, modifiers);
        }
        return false;
    }

    public boolean mouseScrolled(double mx, double my, double deltaY) {
        if (mx < listX || mx >= listX + listW || my < listY || my >= listY + listH) {
            return false;
        }
        scrollOffset = Math.max(0, Math.min(maxScroll, scrollOffset - (int) Math.round(deltaY * 22)));
        stickToBottom = (maxScroll == 0 || scrollOffset >= maxScroll - 6);
        return true;
    }

    private List<TimelineEntry> buildTimelineEntries(List<ClientSessionState.ChatMessage> messages) {
        List<TimelineEntry> out = new ArrayList<>();
        List<ClientSessionState.ChatMessage> toolRun = new ArrayList<>();
        for (ClientSessionState.ChatMessage msg : messages) {
            if (msg == null) {
                continue;
            }
            boolean hasText = msg.text() != null && !P2SBackport.isBlank(msg.text());
            boolean hasImgs = msg.imageIds() != null && !msg.imageIds().isEmpty();
            if (!hasText && !hasImgs) {
                continue;
            }
            boolean isTool = ClientSessionState.MESSAGE_KIND_TOOL_CALL.equals(msg.kind())
                    || ClientSessionState.MESSAGE_KIND_TOOL_ERROR.equals(msg.kind());
            if (isTool) {
                toolRun.add(msg);
            } else {
                if (!toolRun.isEmpty()) {
                    out.add(new TimelineEntry(null, P2SBackport.listCopyOf(toolRun)));
                    toolRun.clear();
                }
                out.add(new TimelineEntry(msg, null));
            }
        }
        if (!toolRun.isEmpty()) {
            out.add(new TimelineEntry(null, P2SBackport.listCopyOf(toolRun)));
        }
        return out;
    }

    private int estimateEntryHeight(TimelineEntry entry, int w) {
        if (entry.toolGroup() != null) {
            List<ClientSessionState.ChatMessage> g = entry.toolGroup();
            if (!expandedToolGroups.contains(g.get(0).id())) {
                return 20;
            }
            int lines = 0;
            for (ClientSessionState.ChatMessage m : g) {
                lines += WbUi.wrapLines(font, "• " + m.text(), w - 20).size();
            }
            return 20 + Math.min(160, lines * (font.lineHeight + 2) + 8);
        }
        ClientSessionState.ChatMessage msg = entry.message();
        if (ClientSessionState.MESSAGE_KIND_AGENT_IMAGE.equals(msg.kind()) && !msg.imageIds().isEmpty()) {
            return 88;
        }
        return estimateBubbleHeight(msg.text(), msg.imageIds(), w);
    }

    private static String formatTokens(int tokens) {
        return tokens >= 1000 ? (tokens / 1000) + "k" : Integer.toString(tokens);
    }

    private static final class TimelineEntry {
        private final ClientSessionState.ChatMessage message;
        private final List<ClientSessionState.ChatMessage> toolGroup;

        private TimelineEntry(ClientSessionState.ChatMessage message, List<ClientSessionState.ChatMessage> toolGroup) {
            this.message = message;
            this.toolGroup = toolGroup;
        }

        public ClientSessionState.ChatMessage message() {
            return message;
        }

        public List<ClientSessionState.ChatMessage> toolGroup() {
            return toolGroup;
        }
    }
}
