package com.p2s.workbench;

import com.p2s.P2SBackport;
import com.p2s.P2SClientConfig;
import com.p2s.compat.P2SGameCompat;
import com.p2s.compat.P2SGfx;
import com.p2s.compat.P2SInputCompat;
import com.p2s.theme.P2STheme;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Shared Studio v3 drawing primitives, theme palette accessors, layout hit-region registry,
 * text wrapping/clipping, toggle switches, segmented bars, scrollbars, and 3D wireframe cube.
 */
public final class WbUi {
    public enum ButtonStyle {
        PRIMARY,
        SECONDARY,
        DANGER,
        GHOST,
        ACCENT_OUTLINE
    }

    private static final class ClickZone {
        private final int x1;
        private final int y1;
        private final int x2;
        private final int y2;
        private final int mouseButton;
        private final Runnable onClick;

        private ClickZone(int x1, int y1, int x2, int y2, int mouseButton, Runnable onClick) {
            this.x1 = x1;
            this.y1 = y1;
            this.x2 = x2;
            this.y2 = y2;
            this.mouseButton = mouseButton;
            this.onClick = onClick;
        }

        int mouseButton() {
            return mouseButton;
        }

        Runnable onClick() {
            return onClick;
        }

        boolean contains(double mx, double my) {
            return mx >= x1 && mx < x2 && my >= y1 && my < y2;
        }
    }

    private static final class TooltipZone {
        private final int x1;
        private final int y1;
        private final int x2;
        private final int y2;
        private final Component text;

        private TooltipZone(int x1, int y1, int x2, int y2, Component text) {
            this.x1 = x1;
            this.y1 = y1;
            this.x2 = x2;
            this.y2 = y2;
            this.text = text;
        }

        Component text() {
            return text;
        }

        boolean contains(double mx, double my) {
            return mx >= x1 && mx < x2 && my >= y1 && my < y2;
        }
    }

    /** Collects click and tooltip regions generated during the current frame render pass. */
    public static final class Regions {
        private final List<ClickZone> clicks = new ArrayList<>();
        private final List<TooltipZone> tooltips = new ArrayList<>();
        private final List<int[]> clipStack = new ArrayList<>();

        public void clear() {
            clicks.clear();
            tooltips.clear();
            clipStack.clear();
        }

        public void pushClip(int x, int y, int w, int h) {
            int x1 = x;
            int y1 = y;
            int x2 = x + Math.max(0, w);
            int y2 = y + Math.max(0, h);
            if (!clipStack.isEmpty()) {
                int[] cur = clipStack.get(clipStack.size() - 1);
                x1 = Math.max(x1, cur[0]);
                y1 = Math.max(y1, cur[1]);
                x2 = Math.min(x2, cur[2]);
                y2 = Math.min(y2, cur[3]);
            }
            clipStack.add(new int[]{x1, y1, x2, y2});
        }

        public void popClip() {
            if (!clipStack.isEmpty()) {
                clipStack.remove(clipStack.size() - 1);
            }
        }

        public void addClick(int x, int y, int w, int h, Runnable action) {
            if (action == null || w <= 0 || h <= 0) {
                return;
            }
            int x1 = x;
            int y1 = y;
            int x2 = x + w;
            int y2 = y + h;
            if (!clipStack.isEmpty()) {
                int[] cur = clipStack.get(clipStack.size() - 1);
                x1 = Math.max(x1, cur[0]);
                y1 = Math.max(y1, cur[1]);
                x2 = Math.min(x2, cur[2]);
                y2 = Math.min(y2, cur[3]);
            }
            if (x2 > x1 && y2 > y1) {
                clicks.add(new ClickZone(x1, y1, x2, y2, P2SInputCompat.MOUSE_LEFT, action));
            }
        }

        public void addTooltip(int x, int y, int w, int h, Component tip) {
            if (tip == null || tip.getString().isEmpty() || w <= 0 || h <= 0) {
                return;
            }
            int x1 = x;
            int y1 = y;
            int x2 = x + w;
            int y2 = y + h;
            if (!clipStack.isEmpty()) {
                int[] cur = clipStack.get(clipStack.size() - 1);
                x1 = Math.max(x1, cur[0]);
                y1 = Math.max(y1, cur[1]);
                x2 = Math.min(x2, cur[2]);
                y2 = Math.min(y2, cur[3]);
            }
            if (x2 > x1 && y2 > y1) {
                tooltips.add(new TooltipZone(x1, y1, x2, y2, tip));
            }
        }

        public boolean handleClick(double mx, double my, int mouseButton) {
            for (int i = clicks.size() - 1; i >= 0; i--) {
                ClickZone z = clicks.get(i);
                if (z.mouseButton() == mouseButton && z.contains(mx, my)) {
                    z.onClick().run();
                    return true;
                }
            }
            return false;
        }

        public Component hoveredTooltip(double mx, double my) {
            for (int i = tooltips.size() - 1; i >= 0; i--) {
                TooltipZone z = tooltips.get(i);
                if (z.contains(mx, my)) {
                    return z.text();
                }
            }
            return null;
        }
    }

    /**
     * Reusable inline modal confirm dialog (e.g. "Unsaved changes — Save / Discard / Cancel", delete confirmations).
     * The host view renders it last inside its own area, routes clicks / keys to it first while open, and should
     * render its own content into a throwaway {@link Regions} so nothing underneath stays clickable.
     */
    public static final class ConfirmDialog {
        public static final class Choice {
            private final String label;
            private final ButtonStyle style;
            private final Runnable action;

            private Choice(String label, ButtonStyle style, Runnable action) {
                this.label = label == null ? "" : label;
                this.style = style == null ? ButtonStyle.SECONDARY : style;
                this.action = action;
            }
        }

        private final Regions regions = new Regions();
        private final List<Choice> choices = new ArrayList<>();
        private String title = "";
        private String message = "";
        private boolean open;

        public static Choice choice(String label, ButtonStyle style, Runnable action) {
            return new Choice(label, style, action);
        }

        public boolean isOpen() {
            return open;
        }

        public void open(String title, String message, List<Choice> options) {
            this.title = title == null ? "" : title;
            this.message = message == null ? "" : message;
            this.choices.clear();
            if (options != null) {
                for (Choice c : options) {
                    if (c != null) {
                        this.choices.add(c);
                    }
                }
            }
            this.regions.clear();
            this.open = true;
        }

        public void close() {
            open = false;
            choices.clear();
            regions.clear();
        }

        private void choose(Choice c) {
            close();
            if (c != null && c.action != null) {
                c.action.run();
            }
        }

        public void render(P2SGfx gfx, Font font, int ax, int ay, int aw, int ah, double mx, double my) {
            if (!open) {
                return;
            }
            regions.clear();
            gfx.pushPopupLayer();
            rect(gfx, ax, ay, aw, ah, withAlpha(c("backdrop"), isCurrentLightTheme() ? 120 : 150));

            int w = Math.max(120, Math.min(340, aw - 24));
            int inner = w - 20;
            int btnH = 18;
            int gap = 6;
            int[] widths = new int[choices.size()];
            int total = 0;
            for (int i = 0; i < choices.size(); i++) {
                widths[i] = Math.max(44, font.width(choices.get(i).label) + 18);
                total += widths[i] + (i > 0 ? gap : 0);
            }
            boolean stack = total > inner;
            int btnBlockH = choices.isEmpty() ? 0 : (stack ? choices.size() * (btnH + 4) - 4 : btnH);
            int lineStep = font.lineHeight + 2;
            int titleH = title.isEmpty() ? 0 : font.lineHeight + 8;
            List<String> lines = wrapLines(font, message, inner);
            int maxLines = Math.max(1, (ah - 16 - titleH - btnBlockH - 30) / lineStep);
            if (lines.size() > maxLines) {
                List<String> cut = new ArrayList<>(lines.subList(0, maxLines));
                cut.set(maxLines - 1, clip(font, cut.get(maxLines - 1) + "…", inner));
                lines = cut;
            }
            int h = 10 + titleH + lines.size() * lineStep + 10 + btnBlockH + 10;
            int x = ax + (aw - w) / 2;
            int y = ay + Math.max(4, (ah - h) / 2);
            popupCard(gfx, x, y, w, h, "panel", "accent");

            int cy = y + 10;
            if (!title.isEmpty()) {
                WbIcons.draw(gfx, WbIcons.Icon.WARNING, x + 10, cy - 1, c("warning"));
                gfx.drawString(font, clip(font, title, inner - 14), x + 24, cy, c("text"), false);
                cy += titleH;
            }
            for (String line : lines) {
                gfx.drawString(font, line, x + 10, cy, c("muted"), false);
                cy += lineStep;
            }
            cy += 10;
            if (stack) {
                for (Choice ch : choices) {
                    button(gfx, regions, font, mx, my, x + 10, cy, inner, btnH, ch.label, null, ch.style,
                            true, false, null, () -> choose(ch));
                    cy += btnH + 4;
                }
            } else {
                int bx = x + w - 10 - total;
                for (int i = 0; i < choices.size(); i++) {
                    Choice ch = choices.get(i);
                    button(gfx, regions, font, mx, my, bx, cy, widths[i], btnH, ch.label, null, ch.style,
                            true, false, null, () -> choose(ch));
                    bx += widths[i] + gap;
                }
            }
            gfx.popPopupLayer();
        }

        /** While open, swallows every click (modal); buttons are dispatched through the dialog's own regions. */
        public boolean mouseClicked(double mx, double my, int button) {
            if (!open) {
                return false;
            }
            regions.handleClick(mx, my, button);
            return true;
        }

        /** Esc cancels, Enter runs the first PRIMARY choice (never a DANGER one). Swallows all keys while open. */
        public boolean keyPressed(int keyCode) {
            if (!open) {
                return false;
            }
            if (keyCode == P2SInputCompat.KEY_ESCAPE) {
                close();
                return true;
            }
            if (keyCode == P2SInputCompat.KEY_ENTER || keyCode == P2SInputCompat.KEY_KP_ENTER) {
                for (Choice ch : choices) {
                    if (ch.style == ButtonStyle.PRIMARY) {
                        choose(ch);
                        return true;
                    }
                }
            }
            return true;
        }
    }

    private static boolean fastGlassMode;

    private WbUi() {
    }

    /** Draws single-line text ellipsized to maxW; when clipped, registers a tooltip with the full text. */
    public static int drawClipped(P2SGfx gfx, Regions regions, Font font, String text, int x, int y, int maxW, int color) {
        if (text == null || text.isEmpty() || maxW <= 0) {
            return 0;
        }
        String clipped = clip(font, text, maxW);
        gfx.drawString(font, clipped, x, y, color, false);
        if (regions != null && !clipped.equals(text)) {
            regions.addTooltip(x, y - 2, Math.min(maxW, font.width(clipped)), font.lineHeight + 4, P2SGameCompat.literal(text));
        }
        return font.width(clipped);
    }

    public static void setFastGlassMode(boolean fast) {
        fastGlassMode = fast;
    }

    public static boolean isFastGlassMode() {
        return fastGlassMode;
    }

    public static int c(String field) {
        return WbPalette.color(field);
    }

    public static int c(P2STheme theme, String field) {
        return theme == null ? c(field) : theme.color(field);
    }

    public static int fade(String field, float opacity) {
        return WbPalette.fade(c(field), opacity);
    }

    public static int mix(String baseField, String topField, float t) {
        return WbPalette.mix(c(baseField), c(topField), t);
    }

    public static int withAlpha(int argb, int alpha255) {
        int a = Math.max(0, Math.min(255, alpha255));
        return (a << 24) | (argb & 0x00FFFFFF);
    }

    public static boolean isLightTheme(P2STheme theme) {
        int bg = c(theme, "backdrop");
        int r = (bg >> 16) & 0xFF;
        int g = (bg >> 8) & 0xFF;
        int b = bg & 0xFF;
        double lum = (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255.0;
        return lum > 0.45;
    }

    public static boolean isCurrentLightTheme() {
        return isLightTheme(P2STheme.current());
    }

    public static boolean isLiquidGlass() {
        return P2SClientConfig.isLiquidGlassEnabled();
    }

    public static int glassFill(int argb, int darkAlpha, int lightAlpha) {
        int a = (argb >>> 24) & 0xFF;
        if (a == 0) {
            return 0;
        }
        int target = isCurrentLightTheme() ? lightAlpha : darkAlpha;
        int outA = a >= 250 ? target : Math.min(a, target);
        return (outA << 24) | (argb & 0x00FFFFFF);
    }

    public static int glassRim(int argb) {
        int a = (argb >>> 24) & 0xFF;
        if (a == 0) {
            return 0;
        }
        int target = isCurrentLightTheme() ? 148 : 88;
        int outA = a >= 250 ? target : Math.min(255, Math.max(a / 2, target / 2));
        return (outA << 24) | (argb & 0x00FFFFFF);
    }

    public static int glassAccentRim(int argb) {
        int a = (argb >>> 24) & 0xFF;
        if (a == 0) {
            return 0;
        }
        int target = isCurrentLightTheme() ? 200 : 165;
        return (target << 24) | (argb & 0x00FFFFFF);
    }

    public static int glassDividerColor() {
        return isCurrentLightTheme() ? withAlpha(0xFF0F2033, 30) : withAlpha(0xFFFFFFFF, 28);
    }

    /** Renders a crisp sub-card header strip that preserves rounded glass corners cleanly. */
    public static void cardHeader(P2SGfx gfx, int x, int y, int w, int h) {
        if (w <= 2 || h <= 0) {
            return;
        }
        if (isLiquidGlass()) {
            hline(gfx, x + 6, y + h, Math.max(0, w - 12), glassDividerColor());
        } else {
            rect(gfx, x + 1, y + 1, w - 2, h, c("inset"));
            hline(gfx, x + 1, y + 1 + h, w - 2, c("line"));
        }
    }

    /** Higher-density frosted glass surface for floating popovers and tooltips. */
    public static void popupCard(P2SGfx gfx, int x, int y, int w, int h, String bgField, String borderField) {
        if (isLiquidGlass() && !fastGlassMode && w >= 8 && h >= 8) {
            int radius = Math.min(10, Math.min(w, h) / 3);
            LiquidGlassPainter.drawGlass(
                    gfx, x, y, w, h, radius,
                    glassFill(c(bgField), 224, 240),
                    glassAccentRim(c(borderField)),
                    LiquidGlassPainter.SurfaceKind.SHELL,
                    isCurrentLightTheme()
            );
            return;
        }
        box(gfx, x, y, w, h, c(bgField), c(borderField));
    }

    public static void glassSurface(
            P2SGfx gfx,
            int x,
            int y,
            int w,
            int h,
            int radius,
            int fill,
            int rim,
            LiquidGlassPainter.SurfaceKind kind
    ) {
        if (isLiquidGlass()) {
            LiquidGlassPainter.drawGlass(gfx, x, y, w, h, radius, fill, rim, kind, isCurrentLightTheme());
        } else {
            rect(gfx, x, y, w, h, fill);
            if ((rim >>> 24) != 0) {
                border(gfx, x, y, w, h, rim);
            }
        }
    }

    public static boolean isHovered(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    public static void rect(P2SGfx gfx, int x, int y, int w, int h, int color) {
        if (w > 0 && h > 0) {
            gfx.fill(x, y, x + w, y + h, color);
        }
    }

    public static void border(P2SGfx gfx, int x, int y, int w, int h, int color) {
        if (w <= 1 || h <= 1) {
            rect(gfx, x, y, w, h, color);
            return;
        }
        gfx.fill(x, y, x + w, y + 1, color);
        gfx.fill(x, y + h - 1, x + w, y + h, color);
        gfx.fill(x, y, x + 1, y + h, color);
        gfx.fill(x + w - 1, y, x + w, y + h, color);
    }

    public static void box(P2SGfx gfx, int x, int y, int w, int h, int fill, int border) {
        if (isLiquidGlass() && w >= 6 && h >= 6) {
            int gFill = glassFill(fill, 78, 146);
            int gRim = glassRim(border);
            if (fastGlassMode) {
                rect(gfx, x, y, w, h, gFill);
                if ((gRim >>> 24) != 0) border(gfx, x, y, w, h, gRim);
                return;
            }
            int radius = Math.min(7, Math.min(w, h) / 3);
            LiquidGlassPainter.drawGlass(
                    gfx, x, y, w, h, radius,
                    gFill, gRim,
                    LiquidGlassPainter.SurfaceKind.INSET,
                    isCurrentLightTheme()
            );
            return;
        }
        rect(gfx, x, y, w, h, fill);
        border(gfx, x, y, w, h, border);
    }

    public static void card(P2SGfx gfx, int x, int y, int w, int h, String bgField, String borderField) {
        if (isLiquidGlass() && w >= 8 && h >= 8) {
            int gFill = glassFill(c(bgField), 56, 118);
            int gRim = "accent".equals(borderField) ? glassAccentRim(c(borderField)) : glassRim(c(borderField));
            if (fastGlassMode) {
                rect(gfx, x, y, w, h, gFill);
                if ((gRim >>> 24) != 0) border(gfx, x, y, w, h, gRim);
                return;
            }
            int radius = Math.min(10, Math.min(w, h) / 3);
            LiquidGlassPainter.drawGlass(
                    gfx, x, y, w, h, radius,
                    gFill, gRim,
                    LiquidGlassPainter.SurfaceKind.CARD,
                    isCurrentLightTheme()
            );
            return;
        }
        box(gfx, x, y, w, h, c(bgField), c(borderField));
    }

    public static void accentCard(P2SGfx gfx, int x, int y, int w, int h, String bgField, String accentField) {
        if (isLiquidGlass() && w >= 8 && h >= 8) {
            int gFill = glassFill(c(bgField), 78, 144);
            int gRim = glassAccentRim(c(accentField));
            if (fastGlassMode) {
                rect(gfx, x, y, w, h, gFill);
                border(gfx, x, y, w, h, gRim);
                return;
            }
            int radius = Math.min(9, Math.min(w, h) / 2);
            LiquidGlassPainter.drawGlass(
                    gfx, x, y, w, h, radius,
                    gFill, gRim,
                    LiquidGlassPainter.SurfaceKind.CARD,
                    isCurrentLightTheme()
            );
            return;
        }
        card(gfx, x, y, w, h, bgField, "line");
        if (w > 2 && h > 2) {
            gfx.fill(x, y + 1, x + 2, y + h - 1, c(accentField));
        }
    }

    public static int pill(P2SGfx gfx, Font font, int x, int y, String text, int fg, int bg, int border) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        int tw = font.width(text);
        int pw = tw + 8;
        int ph = 13;
        if (isLiquidGlass() && !fastGlassMode) {
            LiquidGlassPainter.drawGlass(
                    gfx, x, y, pw, ph, ph / 2,
                    glassFill(bg, 72, 138),
                    glassRim(border),
                    LiquidGlassPainter.SurfaceKind.CAPSULE,
                    isCurrentLightTheme()
            );
        } else {
            box(gfx, x, y, pw, ph, bg, border);
        }
        gfx.drawString(font, text, x + 4, y + 3, fg, false);
        return pw;
    }

    public static void button(
            P2SGfx gfx,
            Regions regions,
            Font font,
            double mx,
            double my,
            int x,
            int y,
            int w,
            int h,
            String label,
            WbIcons.Icon icon,
            ButtonStyle style,
            boolean enabled,
            boolean selected,
            Component tooltip,
            Runnable onClick
    ) {
        if (w <= 0 || h <= 0) {
            return;
        }
        boolean hover = enabled && isHovered(mx, my, x, y, w, h);
        int bg;
        int bd;
        int fg;
        switch (style) {
            case PRIMARY:
                bg = enabled ? (hover ? WbPalette.mix(c("accent"), c("text"), 0.14f) : c("accent")) : c("inset");
                bd = enabled ? c("accent") : c("line");
                fg = enabled ? c("on-accent") : c("faint");
                break;
            case DANGER:
                bg = enabled ? (hover ? WbPalette.mix(c("raised"), c("danger"), 0.25f) : c("raised")) : c("inset");
                bd = enabled ? c("danger") : c("line");
                fg = enabled ? c("danger") : c("faint");
                break;
            case ACCENT_OUTLINE:
                bg = selected ? WbPalette.mix(c("panel"), c("accent"), 0.18f) : (hover ? c("raised") : c("inset"));
                bd = (selected || hover) ? c("accent") : c("line");
                fg = !enabled ? c("faint") : (selected ? c("accent") : c("text"));
                break;
            case GHOST:
                bg = selected ? c("selected") : (hover ? c("hover") : 0);
                bd = selected ? c("accent") : (hover ? c("line") : 0);
                fg = !enabled ? c("faint") : (selected ? c("accent") : c("muted"));
                break;
            default:
                bg = selected ? c("selected") : (enabled ? (hover ? WbPalette.mix(c("raised"), c("hover"), 0.65f) : c("raised")) : c("inset"));
                bd = selected ? c("accent") : c("line");
                fg = !enabled ? c("faint") : (selected ? c("accent") : c("text"));
                break;
        }
        if (isLiquidGlass() && ((bg >>> 24) != 0 || (bd >>> 24) != 0)) {
            int radius = Math.min(h / 2, 9);
            LiquidGlassPainter.SurfaceKind kind;
            int fillCol;
            int rimCol;
            if (style == ButtonStyle.PRIMARY && enabled) {
                kind = LiquidGlassPainter.SurfaceKind.ACCENT;
                fillCol = glassFill(bg, 242, 246);
                rimCol = glassAccentRim(bd);
            } else if (style == ButtonStyle.GHOST) {
                kind = LiquidGlassPainter.SurfaceKind.GHOST;
                fillCol = glassFill(bg, hover ? 64 : 44, hover ? 102 : 76);
                rimCol = selected ? glassAccentRim(bd) : glassRim(bd);
            } else {
                kind = LiquidGlassPainter.SurfaceKind.CAPSULE;
                fillCol = glassFill(bg, selected ? 98 : (hover ? 82 : 58), selected ? 158 : (hover ? 142 : 118));
                rimCol = (selected || style == ButtonStyle.ACCENT_OUTLINE) ? glassAccentRim(bd) : glassRim(bd);
            }
            if (fastGlassMode) {
                rect(gfx, x, y, w, h, fillCol);
                if ((rimCol >>> 24) != 0) border(gfx, x, y, w, h, rimCol);
            } else {
                LiquidGlassPainter.drawGlass(gfx, x, y, w, h, radius, fillCol, rimCol, kind, isCurrentLightTheme());
            }
        } else {
            if ((bg >>> 24) != 0) {
                rect(gfx, x, y, w, h, bg);
            }
            if ((bd >>> 24) != 0) {
                border(gfx, x, y, w, h, bd);
            }
        }

        int contentW = 0;
        if (icon != null) {
            contentW += 9;
        }
        String safeLabel = label == null ? "" : label;
        int availLabelW = Math.max(0, w - 8 - (icon != null ? 13 : 0));
        String clipped = safeLabel.isEmpty() ? "" : clip(font, safeLabel, availLabelW);
        int textW = clipped.isEmpty() ? 0 : font.width(clipped);
        if (icon != null && textW > 0) {
            contentW += 4;
        }
        contentW += textW;

        int startX = x + Math.max(4, (w - contentW) / 2);
        int iconY = y + Math.max(0, (h - 9) / 2);
        int textY = y + Math.max(0, (h - font.lineHeight) / 2);

        if (icon != null) {
            WbIcons.draw(gfx, icon, startX, iconY, fg);
            startX += 13;
        }
        if (!clipped.isEmpty()) {
            gfx.drawString(font, clipped, startX, textY, fg, false);
        }
        if (enabled && onClick != null) {
            regions.addClick(x, y, w, h, onClick);
        }
        if (tooltip != null && !tooltip.getString().isEmpty()) {
            regions.addTooltip(x, y, w, h, tooltip);
        }
    }

    public static void drawToggle(
            P2SGfx gfx,
            Regions regions,
            Font font,
            double mx,
            double my,
            int x,
            int y,
            int w,
            int h,
            String label,
            boolean value,
            Component tooltip,
            Runnable onToggle
    ) {
        boolean hover = isHovered(mx, my, x, y, w, h);
        box(gfx, x, y, w, h, hover ? WbPalette.mix(c("inset"), c("raised"), 0.5f) : c("inset"), hover ? c("focus") : c("line"));
        int swW = 24;
        int swH = 12;
        int swX = x + w - swW - 6;
        int swY = y + (h - swH) / 2;
        int textMax = Math.max(20, swX - x - 10);
        String clipped = clip(font, label, textMax);
        gfx.drawString(font, clipped, x + 7, y + (h - font.lineHeight) / 2, c("text"), false);

        int trackBg = value ? c("accent") : c("panel");
        int trackBd = value ? c("accent") : c("input-border");
        int knobX = value ? swX + swW - 10 : swX + 2;
        if (isLiquidGlass()) {
            LiquidGlassPainter.drawGlass(
                    gfx, swX, swY, swW, swH, swH / 2,
                    glassFill(trackBg, value ? 235 : 185, value ? 240 : 210),
                    glassRim(trackBd),
                    value ? LiquidGlassPainter.SurfaceKind.ACCENT : LiquidGlassPainter.SurfaceKind.CAPSULE,
                    isCurrentLightTheme()
            );
            LiquidGlassPainter.drawKnob(gfx, knobX, swY + 2, 8,
                    value ? c("on-accent") : c("text"),
                    withAlpha(0xFFFFFFFF, 190),
                    isCurrentLightTheme());
        } else {
            box(gfx, swX, swY, swW, swH, trackBg, trackBd);
            rect(gfx, knobX, swY + 2, 8, 8, value ? c("on-accent") : c("muted"));
        }

        regions.addClick(x, y, w, h, onToggle);
        if (tooltip != null && !tooltip.getString().isEmpty()) {
            regions.addTooltip(x, y, w, h, tooltip);
        }
    }

    public static void drawSegmented(
            P2SGfx gfx,
            Regions regions,
            Font font,
            double mx,
            double my,
            int x,
            int y,
            int w,
            int h,
            List<String> labels,
            int activeIndex,
            java.util.function.IntConsumer onSelect
    ) {
        if (labels == null || labels.isEmpty() || w <= 0 || h <= 0) {
            return;
        }
        boolean glass = isLiquidGlass();
        if (glass && !fastGlassMode) {
            LiquidGlassPainter.drawGlass(
                    gfx, x, y, w, h, Math.min(9, h / 2),
                    glassFill(c("inset"), 68, 128),
                    glassRim(c("line")),
                    LiquidGlassPainter.SurfaceKind.CAPSULE,
                    isCurrentLightTheme()
            );
        } else {
            box(gfx, x, y, w, h, c("inset"), c("line"));
        }
        int count = labels.size();
        int innerW = w - 2;
        for (int i = 0; i < count; i++) {
            int sx = x + 1 + (innerW * i) / count;
            int ex = x + 1 + (innerW * (i + 1)) / count;
            int sw = Math.max(1, ex - sx);
            boolean active = i == activeIndex;
            boolean hover = isHovered(mx, my, sx, y + 1, sw, h - 2);
            if (active) {
                if (glass && !fastGlassMode) {
                    LiquidGlassPainter.drawGlass(
                            gfx, sx + 1, y + 2, Math.max(2, sw - 2), Math.max(2, h - 4),
                            Math.min(8, Math.max(2, (h - 4) / 2)),
                            glassFill(c("accent"), 244, 248),
                            glassAccentRim(c("accent")),
                            LiquidGlassPainter.SurfaceKind.ACCENT,
                            isCurrentLightTheme()
                    );
                } else {
                    rect(gfx, sx, y + 1, sw, h - 2, c("accent"));
                }
            } else if (hover) {
                if (glass && !fastGlassMode) {
                    LiquidGlassPainter.drawGlass(
                            gfx, sx + 1, y + 2, Math.max(2, sw - 2), Math.max(2, h - 4),
                            Math.min(8, Math.max(2, (h - 4) / 2)),
                            glassFill(c("hover"), 52, 84),
                            0,
                            LiquidGlassPainter.SurfaceKind.GHOST,
                            isCurrentLightTheme()
                    );
                } else {
                    rect(gfx, sx, y + 1, sw, h - 2, c("hover"));
                }
            }
            if (!glass && i > 0 && !active && (i - 1) != activeIndex) {
                gfx.fill(sx, y + 3, sx + 1, y + h - 3, c("line"));
            }
            String txt = clip(font, labels.get(i), Math.max(8, sw - 6));
            int tw = font.width(txt);
            gfx.drawString(font, txt, sx + (sw - tw) / 2, y + (h - font.lineHeight) / 2,
                    active ? c("on-accent") : (hover ? c("text") : c("muted")), false);
            int idx = i;
            regions.addClick(sx, y, sw, h, () -> onSelect.accept(idx));
        }
    }

    public static void drawScrollbar(P2SGfx gfx, int x, int y, int h, int viewportH, int contentH, int scrollY) {
        if (contentH <= viewportH || h <= 6 || viewportH <= 0) {
            return;
        }
        rect(gfx, x, y, 3, h, WbPalette.fade(c("line"), 0.45f));
        int maxScroll = Math.max(1, contentH - viewportH);
        int thumbH = Math.max(14, (int) Math.round(h * ((double) viewportH / contentH)));
        thumbH = Math.min(h, thumbH);
        int trackRange = Math.max(1, h - thumbH);
        int thumbY = y + (int) Math.round(trackRange * (Math.max(0, Math.min(maxScroll, scrollY)) / (double) maxScroll));
        rect(gfx, x, thumbY, 3, thumbH, c("scrollbar"));
    }

    public static void drawProgressBar(P2SGfx gfx, int x, int y, int w, int h, float ratio, int fillColor) {
        box(gfx, x, y, w, h, c("inset"), c("line"));
        int innerW = Math.max(0, w - 2);
        int filled = Math.max(0, Math.min(innerW, Math.round(innerW * ratio)));
        if (filled > 0 && h > 2) {
            rect(gfx, x + 1, y + 1, filled, h - 2, fillColor);
        }
    }

    public static void hline(P2SGfx gfx, int x, int y, int w, int argb) {
        if (w > 0) {
            gfx.fill(x, y, x + w, y + 1, argb);
        }
    }

    public static void vline(P2SGfx gfx, int x, int y, int h, int argb) {
        if (h > 0) {
            gfx.fill(x, y, x + 1, y + h, argb);
        }
    }

    /**
     * Draws an image from {@link com.p2s.image.ClientImageStore} preserving aspect ratio inside (x, y, w, h).
     * Returns true if the image pixels were drawn, false if missing/unreadable (placeholder drawn).
     */
    public static boolean drawStoredImageFit(P2SGfx gfx, String imageId, int x, int y, int w, int h, int bgColor) {
        if (w <= 0 || h <= 0) {
            return false;
        }
        if ((bgColor >>> 24) != 0) {
            rect(gfx, x, y, w, h, bgColor);
        }
        com.p2s.image.ClientImageStore.DecodedPixels px = com.p2s.image.ClientImageStore.loadPixels(imageId);
        if (px == null || px.width() <= 0 || px.height() <= 0) {
            WbIcons.draw(gfx, WbIcons.Icon.IMAGE, x + (w - 9) / 2, y + (h - 9) / 2, c("faint"));
            return false;
        }
        double scale = Math.min((double) w / px.width(), (double) h / px.height());
        int dw = Math.max(1, (int) Math.round(px.width() * scale));
        int dh = Math.max(1, (int) Math.round(px.height() * scale));
        int dx = x + (w - dw) / 2;
        int dy = y + (h - dh) / 2;
        return gfx.drawImage(imageId, px.argb(), px.width(), px.height(), dx, dy, dw, dh);
    }

    public static String clip(Font font, String text, int maxW) {
        if (text == null || text.isEmpty() || maxW <= 0) {
            return "";
        }
        if (font.width(text) <= maxW) {
            return text;
        }
        String ellipsis = "…";
        int ew = font.width(ellipsis);
        if (maxW <= ew) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        int used = 0;
        for (int i = 0; i < text.length(); i++) {
            String ch = String.valueOf(text.charAt(i));
            int cw = font.width(ch);
            if (used + cw + ew > maxW) {
                break;
            }
            sb.append(ch);
            used += cw;
        }
        return sb.append(ellipsis).toString();
    }

    public static List<String> wrapLines(Font font, String text, int maxW) {
        List<String> out = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            out.add("");
            return out;
        }
        int limit = Math.max(24, maxW);
        String[] paragraphs = text.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        for (String para : paragraphs) {
            if (para.isEmpty()) {
                out.add("");
                continue;
            }
            StringBuilder line = new StringBuilder();
            for (int i = 0; i < para.length(); i++) {
                char ch = para.charAt(i);
                line.append(ch);
                if (font.width(line.toString()) > limit) {
                    if (line.length() == 1) {
                        out.add(line.toString());
                        line.setLength(0);
                    } else {
                        String candidate = line.substring(0, line.length() - 1);
                        int breakAt = -1;
                        for (int k = candidate.length() - 1; k > 0; k--) {
                            if (candidate.charAt(k) == ' ') {
                                breakAt = k;
                                break;
                            }
                        }
                        if (breakAt > candidate.length() / 2) {
                            out.add(P2SBackport.stripTrailing(candidate.substring(0, breakAt)));
                            String carry = candidate.substring(breakAt + 1) + ch;
                            line.setLength(0);
                            line.append(carry);
                        } else {
                            out.add(candidate);
                            line.setLength(0);
                            line.append(ch);
                        }
                    }
                }
            }
            if (line.length() > 0) {
                out.add(line.toString());
            }
        }
        return out;
    }

    public static void drawLine(P2SGfx gfx, int x1, int y1, int x2, int y2, int color) {
        int dx = Math.abs(x2 - x1);
        int dy = Math.abs(y2 - y1);
        int sx = x1 < x2 ? 1 : -1;
        int sy = y1 < y2 ? 1 : -1;
        int err = dx - dy;
        int cx = x1;
        int cy = y1;
        while (true) {
            gfx.fill(cx, cy, cx + 1, cy + 1, color);
            if (cx == x2 && cy == y2) {
                break;
            }
            int e2 = err * 2;
            if (e2 > -dy) {
                err -= dy;
                cx += sx;
            }
            if (e2 < dx) {
                err += dx;
                cy += sy;
            }
        }
    }

    /** Draws a crisp isometric selection wireframe matching studio.html's project cube preview. */
    public static void drawIsoCube(P2SGfx gfx, int cx, int cy, int rx, int ry, int hz, boolean complete) {
        int topN_x = cx;
        int topN_y = cy - hz / 2 - ry;
        int topE_x = cx + rx;
        int topE_y = cy - hz / 2;
        int topS_x = cx;
        int topS_y = cy - hz / 2 + ry;
        int topW_x = cx - rx;
        int topW_y = cy - hz / 2;

        int botN_y = topN_y + hz;
        int botE_y = topE_y + hz;
        int botS_y = topS_y + hz;
        int botW_y = topW_y + hz;

        int edgeCol = complete ? c("accent") : c("line");
        int backCol = complete ? fade("info", 0.55f) : fade("faint", 0.45f);
        int frontCol = complete ? c("accent") : c("faint");

        // Back / bottom dashed-look edges
        drawLine(gfx, topN_x, topN_y, topN_x, botN_y, backCol);
        drawLine(gfx, topN_x, botN_y, topE_x, botE_y, backCol);
        drawLine(gfx, topN_x, botN_y, topW_x, botW_y, backCol);

        // Top face
        drawLine(gfx, topN_x, topN_y, topE_x, topE_y, edgeCol);
        drawLine(gfx, topE_x, topE_y, topS_x, topS_y, edgeCol);
        drawLine(gfx, topS_x, topS_y, topW_x, topW_y, edgeCol);
        drawLine(gfx, topW_x, topW_y, topN_x, topN_y, edgeCol);

        // Vertical front edges
        drawLine(gfx, topW_x, topW_y, topW_x, botW_y, frontCol);
        drawLine(gfx, topS_x, topS_y, topS_x, botS_y, frontCol);
        drawLine(gfx, topE_x, topE_y, topE_x, botE_y, frontCol);

        // Bottom front edges
        drawLine(gfx, topW_x, botW_y, topS_x, botS_y, frontCol);
        drawLine(gfx, topS_x, botS_y, topE_x, botE_y, frontCol);

        // Corner markers
        if (complete) {
            rect(gfx, topS_x - 1, topS_y - 1, 3, 3, c("success"));
            rect(gfx, topN_x - 1, botN_y - 1, 3, 3, c("warning"));
        }
    }

    /** Infers a representative Minecraft ItemStack icon for a workspace file / material hint. */
    public static ItemStack hintBlockItem(String pathOrHint) {
        if (pathOrHint == null || P2SBackport.isBlank(pathOrHint)) {
            return stackOrFallback("minecraft:stone_bricks");
        }
        String s = pathOrHint.toLowerCase(Locale.ROOT);
        Item candidate = P2SGameCompat.findItem(s.contains(":") ? s : "minecraft:" + s.replaceAll("[^a-z0-9_]", ""));
        if (candidate != null) {
            ItemStack candidateStack = new ItemStack(candidate);
            if (!candidateStack.isEmpty()) {
                return candidateStack;
            }
        }
        if (s.contains("roof") || s.contains("dark_oak") || s.contains("eave")) return stackOrFallback("minecraft:dark_oak_stairs");
        if (s.contains("oak") || s.contains("timber") || s.contains("frame") || s.contains("wood")) return stackOrFallback("minecraft:oak_planks");
        if (s.contains("spruce")) return stackOrFallback("minecraft:spruce_planks");
        if (s.contains("glass") || s.contains("window")) return stackOrFallback("minecraft:glass_pane");
        if (s.contains("lantern") || s.contains("light") || s.contains("lamp")) return stackOrFallback("minecraft:lantern", "minecraft:torch");
        if (s.contains("door") || s.contains("gate")) return stackOrFallback("minecraft:oak_door");
        if (s.contains("garden") || s.contains("courtyard") || s.contains("leaf")) return stackOrFallback("minecraft:azalea_leaves", "minecraft:oak_leaves");
        if (s.contains("wall") || s.contains("stone") || s.contains("foundation") || s.contains("plinth")) return stackOrFallback("minecraft:stone_bricks");
        if (s.contains("copper")) return stackOrFallback("minecraft:copper_block", "minecraft:iron_block");
        if (s.contains("red") || s.contains("brick") || s.contains("terr")) return stackOrFallback("minecraft:bricks");
        return stackOrFallback("minecraft:chiseled_stone_bricks", "minecraft:stone_bricks");
    }

    private static ItemStack stackOrFallback(String... ids) {
        for (String id : ids) {
            Item item = P2SGameCompat.findItem(id);
            if (item != null) {
                ItemStack stack = new ItemStack(item);
                if (!stack.isEmpty()) {
                    return stack;
                }
            }
        }
        return ItemStack.EMPTY;
    }
}
