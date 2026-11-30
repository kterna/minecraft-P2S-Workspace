package com.p2s.compat;

import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/** Widget helper isolating EditBox/Button API differences across Minecraft versions. */
public final class P2SWidgetCompat {
    private P2SWidgetCompat() {
    }

    public static void setTooltip(AbstractWidget widget, Component tooltip) {
        if (widget == null) {
            return;
        }
        widget.setTooltip(tooltip == null ? null : Tooltip.create(tooltip));
    }

    public static boolean keyPressed(EditBox box, int keyCode, int scanCode, int modifiers) {
        return box != null && box.keyPressed(keyCode, scanCode, modifiers);
    }

    public static boolean charTyped(EditBox box, char codePoint, int modifiers) {
        return box != null && box.charTyped(codePoint, modifiers);
    }

    public static void moveCursorToEnd(EditBox box, boolean select) {
        if (box != null) {
            box.moveCursorToEnd(select);
        }
    }

    public static void setHint(EditBox box, Component hint) {
        if (box != null) {
            box.setHint(hint);
        }
    }

    public static void setFocused(EditBox box, boolean focused) {
        if (box != null) {
            box.setFocused(focused);
        }
    }

    public static int getX(AbstractWidget widget) {
        return widget == null ? 0 : widget.getX();
    }

    public static int getY(AbstractWidget widget) {
        return widget == null ? 0 : widget.getY();
    }

    public static void setX(AbstractWidget widget, int x) {
        if (widget != null) {
            widget.setX(x);
        }
    }

    public static void setY(AbstractWidget widget, int y) {
        if (widget != null) {
            widget.setY(y);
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
            box.moveCursorToStart(select);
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
