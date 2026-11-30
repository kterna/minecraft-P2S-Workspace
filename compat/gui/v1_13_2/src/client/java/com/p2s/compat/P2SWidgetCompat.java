package com.p2s.compat;

import com.p2s.mixin.client.P2SButtonAccess;
import com.p2s.mixin.client.P2SEditBoxAccess;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/** Widget helper for MC 1.13.2 (Button/ClickableWidget and EditBox/TextFieldWidget are separate hierarchies). */
public final class P2SWidgetCompat {
    private P2SWidgetCompat() {
    }

    public static void setTooltip(Button widget, Component tooltip) {
        // Tooltip API was added in MC 1.19.3.
    }

    public static void setMessage(Button widget, Component message) {
        if (widget != null) {
            widget.message = message == null ? "" : message.getColoredString();
        }
    }

    public static String getMessageString(Button widget) {
        return widget == null || widget.message == null ? "" : widget.message;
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

    public static int getX(Button widget) {
        return widget == null ? 0 : widget.x;
    }

    public static int getY(Button widget) {
        return widget == null ? 0 : widget.y;
    }

    public static void setX(Button widget, int x) {
        if (widget != null) {
            widget.x = x;
        }
    }

    public static void setY(Button widget, int y) {
        if (widget != null) {
            widget.y = y;
        }
    }

    public static int getWidth(Button widget) {
        return widget == null ? 0 : widget.getWidth();
    }

    public static int getHeight(Button widget) {
        return widget == null ? 0 : ((P2SButtonAccess) widget).p2s$height();
    }

    public static boolean isVisible(Button widget) {
        return widget != null && widget.visible;
    }

    public static void setVisible(Button widget, boolean visible) {
        if (widget != null) {
            widget.visible = visible;
        }
    }

    public static void setActive(Button widget, boolean active) {
        if (widget != null) {
            widget.active = active;
        }
    }

    public static int getX(EditBox box) {
        return box == null ? 0 : box.p2sXField;
    }

    public static int getY(EditBox box) {
        return box == null ? 0 : box.p2sYField;
    }

    public static void setX(EditBox box, int x) {
        if (box != null) {
            box.p2sXField = x;
        }
    }

    public static void setY(EditBox box, int y) {
        if (box != null) {
            box.p2sYField = y;
        }
    }

    public static int getWidth(EditBox box) {
        return box == null ? 0 : ((P2SEditBoxAccess) box).p2s$width();
    }

    public static int getHeight(EditBox box) {
        return box == null ? 0 : ((P2SEditBoxAccess) box).p2s$height();
    }

    public static boolean isVisible(EditBox box) {
        return box != null && box.isVisible();
    }

    public static void setVisible(EditBox box, boolean visible) {
        if (box != null) {
            box.setVisible(visible);
        }
    }

    public static void setActive(EditBox box, boolean active) {
        if (box instanceof P2SEditBoxBase) {
            ((P2SEditBoxBase) box).p2sSetActive(active);
        }
    }

    public static void setWidth(EditBox box, int width) {
        if (box instanceof P2SEditBoxBase) {
            ((P2SEditBoxBase) box).p2sSyncWidth(width);
        } else if (box != null) {
            ((P2SEditBoxAccess) box).p2s$setWidth(width);
        }
    }

    public static void setResponder(EditBox box, Consumer<String> responder) {
        if (box != null) {
            box.p2sSetResponderBi((id, value) -> {
                if (responder != null) {
                    responder.accept(value);
                }
            });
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
            box.setCursorToStart();
        }
    }

    public static void setPasswordMask(EditBox box, boolean masked) {
        if (box != null) {
            box.setRenderTextProvider(masked
                    ? (text, offset) -> com.p2s.P2SBackport.repeat("*", text.length())
                    : (text, offset) -> text);
        }
    }
}
