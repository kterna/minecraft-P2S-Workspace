package com.p2s.screen.widget;

import com.p2s.compat.P2SEditBoxBase;
import com.p2s.compat.P2SGfx;
import com.p2s.compat.P2STextLine;
import com.p2s.mixin.client.P2SEditBoxAccess;
import com.p2s.workbench.LiquidGlassPainter;
import com.p2s.workbench.WbUi;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;

import static com.p2s.screen.widget.ThemePaint.color;

/** A vanilla EditBox with the current P2S palette. Rendering never changes its text, focus or scroll. */
public class P2SThemedEditBox extends P2SEditBoxBase {
    private final Font font;
    private final ThemePaint.Transition hover = new ThemePaint.Transition();
    private Component compatHint;
    private boolean hasScrollClip;
    private int clipX1;
    private int clipY1;
    private int clipX2;
    private int clipY2;

    public P2SThemedEditBox(Font font, int x, int y, int width, int height, Component message) {
        super(font, x, y, width, height, message);
        this.font = font;
    }

    public void setCompatHint(Component hint) {
        this.compatHint = hint;
    }

    public void setScrollClip(int x1, int y1, int x2, int y2) {
        this.hasScrollClip = true;
        this.clipX1 = x1;
        this.clipY1 = y1;
        this.clipX2 = x2;
        this.clipY2 = y2;
    }

    public void clearScrollClip() {
        this.hasScrollClip = false;
    }

    public boolean isInsideScrollClip(double mouseX, double mouseY) {
        return !hasScrollClip || (mouseX >= clipX1 && mouseX < clipX2 && mouseY >= clipY1 && mouseY < clipY2);
    }

    public void renderBox(P2SGfx gfx, int mouseX, int mouseY, float partialTick) {
        p2sRenderWidget(gfx, mouseX, mouseY, partialTick);
    }

    /** Inserts clipboard text at the current cursor/selection without relying on live Ctrl modifier state. */
    public void pasteText(String raw) {
        if (raw == null || raw.isEmpty()) {
            return;
        }
        String sanitized = raw.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ');
        P2SEditBoxAccess state = (P2SEditBoxAccess) this;
        String current = getValue();
        int cursor = Math.max(0, Math.min(current.length(), getCursorPosition()));
        int anchor = Math.max(0, Math.min(current.length(), state.p2s$highlightPos()));
        int start = Math.min(cursor, anchor);
        int end = Math.max(cursor, anchor);
        int maxLen = Math.max(1, state.p2s$maxLength());
        int room = Math.max(0, maxLen - (current.length() - (end - start)));
        if (room <= 0) {
            return;
        }
        String insert = sanitized.length() > room ? sanitized.substring(0, room) : sanitized;
        String next = current.substring(0, start) + insert + current.substring(end);
        setValue(next);
        com.p2s.compat.P2SWidgetCompat.moveCursorToEnd(this, false);
    }

    @Override
    protected void p2sRenderWidget(P2SGfx gfx, int mouseX, int mouseY, float partialTick) {
        if (!isVisible()) return;
        int x = p2sX(), y = p2sY();
        boolean pointerOver = p2sIsHovered() || (mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height);
        int left = p2sIsBordered() ? x + 4 : x;
        int top = p2sIsBordered() ? y + (height - 8) / 2 : y;
        if (p2sIsBordered()) {
            if (WbUi.isLiquidGlass()) {
                int fill = WbUi.glassFill(color("input-bg"), 84, 152);
                int rim = isFocused() ? WbUi.glassAccentRim(color("focus")) : WbUi.glassRim(color("input-border"));
                if (WbUi.isFastGlassMode()) {
                    gfx.fill(x, y, x + width, y + height, fill);
                    ThemePaint.border(gfx, x, y, width, height, rim);
                } else {
                    LiquidGlassPainter.drawGlass(
                            gfx, x, y, width, height, Math.min(7, Math.min(width, height) / 2),
                            fill, rim, LiquidGlassPainter.SurfaceKind.INSET, WbUi.isCurrentLightTheme()
                    );
                }
            } else {
                gfx.fill(x, y, x + width, y + height, color("input-bg"));
                gfx.fill(x, y, x + width, y + height, ThemePaint.alpha(color("hover"), hover.value(active && pointerOver)));
                ThemePaint.border(gfx, x, y, width, height, color(isFocused() ? "focus" : "input-border"));
            }
        }
        P2SEditBoxAccess state = (P2SEditBoxAccess) this;
        String value = getValue();
        int offset = state.p2s$displayPos();
        String visibleText = P2STextLine.plainSubstrByWidth(font, value.substring(offset), getInnerWidth());
        int cursor = getCursorPosition() - offset;
        int anchor = state.p2s$highlightPos() - offset;
        int cursorIndex = Math.max(0, Math.min(visibleText.length(), cursor));
        String before = visibleText.substring(0, cursorIndex);
        P2STextLine prefix = p2sFormat(before, offset);
        int caret = left + P2STextLine.width(font, prefix);
        int ink = color(active && state.p2s$isEditable() ? "text" : "faint");

        gfx.enableScissor(x, y, x + width, y + height);
        if (anchor != cursor) {
            int anchorIndex = Math.max(0, Math.min(visibleText.length(), anchor));
            int selectionEnd = left + P2STextLine.width(font, p2sFormat(visibleText.substring(0, anchorIndex), offset));
            gfx.fill(Math.min(caret, selectionEnd), top - 1, Math.max(caret, selectionEnd), top + 9, color("selected"));
        }
        ThemePaint.text(gfx, font, prefix, left, top, ink, false);
        if (cursorIndex < visibleText.length()) {
            P2STextLine suffix = p2sFormat(visibleText.substring(cursorIndex), offset + cursorIndex);
            ThemePaint.text(gfx, font, suffix, caret, top, ink, false);
        }
        Component hint = p2sHint();
        if (hint == null) {
            hint = compatHint;
        }
        if (value.isEmpty() && !isFocused() && hint != null) {
            ThemePaint.text(gfx, font, hint, left, top, color("faint"), false);
        }
        boolean insert = getCursorPosition() < value.length() || value.length() >= state.p2s$maxLength();
        if (!insert && state.p2s$suggestion() != null) {
            ThemePaint.text(gfx, font, state.p2s$suggestion(), caret, top, color("faint"), false);
        }
        if (isFocused() && cursor >= 0 && cursor <= visibleText.length() && p2sCursorVisible()) {
            if (insert) {
                gfx.fill(caret, top - 1, caret + 1, top + 9, color("focus"));
            } else {
                ThemePaint.text(gfx, font, "_", caret, top, color("focus"), false);
            }
        }
        gfx.disableScissor();
    }
}
