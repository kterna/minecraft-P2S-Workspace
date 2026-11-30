package com.p2s.compat;

import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/** Widget helper for MC <= 1.16.5 (public x/y fields, no Tooltip/setHint, 0-arg moveCursorToEnd). */
public final class P2SWidgetCompat {
    private P2SWidgetCompat() {
    }

    public static void setTooltip(AbstractWidget widget, Component tooltip) {
        // Tooltip API was added in MC 1.19.3.
    }

    public static boolean keyPressed(EditBox box, int keyCode, int scanCode, int modifiers) {
        return box != null && box.keyPressed(keyCode, scanCode, modifiers);
    }

    public static boolean charTyped(EditBox box, char codePoint, int modifiers) {
        return box != null && box.charTyped(codePoint, modifiers);
    }

    public static void moveCursorToEnd(EditBox box, boolean select) {
        if (box != null) {
            box.moveCursorToEnd();
        }
    }

    public static void setHint(EditBox box, Component hint) {
        if (box instanceof com.p2s.screen.widget.P2SThemedEditBox) {
            ((com.p2s.screen.widget.P2SThemedEditBox) box).setCompatHint(hint);
        }
    }

    public static void setFocused(EditBox box, boolean focused) {
        if (box != null) {
            box.setFocus(focused);
        }
    }

    public static int getX(AbstractWidget widget) {
        return widget == null ? 0 : widget.x;
    }

    public static int getY(AbstractWidget widget) {
        return widget == null ? 0 : widget.y;
    }

    public static void setX(AbstractWidget widget, int x) {
        if (widget != null) {
            widget.x = x;
        }
    }

    public static void setY(AbstractWidget widget, int y) {
        if (widget != null) {
            widget.y = y;
        }
    }

    public static int getWidth(AbstractWidget widget) {
        return widget == null ? 0 : widget.getWidth();
    }

    public static int getHeight(AbstractWidget widget) {
        return widget == null ? 0 : widget.getHeight();
    }

    public static void setMessage(AbstractWidget widget, Component message) {
        if (widget != null) {
            widget.setMessage(message == null ? com.p2s.P2SI18n.empty() : message);
        }
    }

    public static String getMessageString(AbstractWidget widget) {
        return widget == null || widget.getMessage() == null ? "" : widget.getMessage().getString();
    }
    public static boolean isVisible(AbstractWidget widget) {
        return widget != null && widget.visible;
    }

    public static void setVisible(AbstractWidget widget, boolean visible) {
        if (widget != null) {
            widget.visible = visible;
        }
    }

    public static void setActive(AbstractWidget widget, boolean active) {
        if (widget != null) {
            widget.active = active;
        }
    }

    public static void setWidth(EditBox box, int width) {
        if (box != null) {
            box.setWidth(width);
        }
    }

    public static void setResponder(EditBox box, Consumer<String> responder) {
        if (box != null) {
            box.setResponder(responder);
        }
    }

    public static boolean isFocused(EditBox box) {
        return box != null && box.isFocused();
    }

    public static boolean mouseClicked(EditBox box, double mouseX, double mouseY, int button) {
        return box != null && box.mouseClicked(mouseX, mouseY, button);
    }

    public static void moveCursorToStart(EditBox box, boolean select) {
        if (box != null) {
            box.moveCursorToStart();
        }
    }

    public static void setPasswordMask(EditBox box, boolean masked) {
        if (box != null) {
            box.setFormatter(masked
                    ? (text, offset) -> net.minecraft.util.FormattedCharSequence.forward(
                            com.p2s.P2SBackport.repeat("*", text.length()),
                            net.minecraft.network.chat.Style.EMPTY)
                    : (text, offset) -> net.minecraft.util.FormattedCharSequence.forward(
                            text,
                            net.minecraft.network.chat.Style.EMPTY));
        }
    }
}
