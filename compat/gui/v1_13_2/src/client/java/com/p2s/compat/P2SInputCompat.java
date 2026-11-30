package com.p2s.compat;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.option.GameOptions;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Keyboard, mouse, clipboard, and manual KeyMapping registration compat for MC 1.13.2. */
public final class P2SInputCompat {
    public static final int KEY_ESCAPE = GLFW.GLFW_KEY_ESCAPE;
    public static final int KEY_ENTER = GLFW.GLFW_KEY_ENTER;
    public static final int KEY_KP_ENTER = GLFW.GLFW_KEY_KP_ENTER;
    public static final int KEY_BACKSPACE = GLFW.GLFW_KEY_BACKSPACE;
    public static final int KEY_DELETE = GLFW.GLFW_KEY_DELETE;
    public static final int KEY_TAB = GLFW.GLFW_KEY_TAB;
    public static final int KEY_SPACE = GLFW.GLFW_KEY_SPACE;
    public static final int KEY_UP = GLFW.GLFW_KEY_UP;
    public static final int KEY_DOWN = GLFW.GLFW_KEY_DOWN;
    public static final int KEY_LEFT = GLFW.GLFW_KEY_LEFT;
    public static final int KEY_RIGHT = GLFW.GLFW_KEY_RIGHT;
    public static final int KEY_HOME = GLFW.GLFW_KEY_HOME;
    public static final int KEY_END = GLFW.GLFW_KEY_END;
    public static final int KEY_PAGE_UP = GLFW.GLFW_KEY_PAGE_UP;
    public static final int KEY_PAGE_DOWN = GLFW.GLFW_KEY_PAGE_DOWN;
    public static final int KEY_F7 = GLFW.GLFW_KEY_F7;
    public static final int KEY_F11 = GLFW.GLFW_KEY_F11;
    public static final int KEY_O = GLFW.GLFW_KEY_O;
    public static final int DEFAULT_OPEN_CHAT_KEY = GLFW.GLFW_KEY_O;
    public static final int KEY_1 = GLFW.GLFW_KEY_1;
    public static final int KEY_3 = GLFW.GLFW_KEY_3;
    public static final int KEY_A = GLFW.GLFW_KEY_A;
    public static final int KEY_C = GLFW.GLFW_KEY_C;
    public static final int KEY_R = GLFW.GLFW_KEY_R;
    public static final int KEY_V = GLFW.GLFW_KEY_V;
    public static final int KEY_X = GLFW.GLFW_KEY_X;
    public static final int MOD_ALT = GLFW.GLFW_MOD_ALT;
    public static final int MOUSE_LEFT = GLFW.GLFW_MOUSE_BUTTON_LEFT;
    public static final int MOUSE_RIGHT = GLFW.GLFW_MOUSE_BUTTON_RIGHT;
    public static final int MOUSE_MIDDLE = GLFW.GLFW_MOUSE_BUTTON_MIDDLE;

    private static final List<KeyMapping> REGISTERED_KEYS = new CopyOnWriteArrayList<>();

    private P2SInputCompat() {
    }

    public static boolean hasShiftDown() {
        return Screen.hasShiftDown();
    }

    public static boolean hasControlDown() {
        return Screen.hasControlDown();
    }

    public static boolean isLeftMouseDown(Minecraft client) {
        if (client == null || client.window == null) {
            return false;
        }
        return GLFW.glfwGetMouseButton(client.window.getHandle(), GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
    }

    public static String getClipboard(Minecraft client) {
        return client == null || client.keyboard == null ? "" : client.keyboard.getClipboard();
    }

    public static void setClipboard(Minecraft client, String text) {
        if (client != null && client.keyboard != null) {
            client.keyboard.setClipboard(text);
        }
    }

    public static KeyMapping registerKeyMapping(String translationKey, int keyCode, String categoryKey) {
        KeyMapping mapping = new KeyMapping(translationKey, keyCode, categoryKey);
        REGISTERED_KEYS.add(mapping);
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.options != null) {
            appendMissingKeys(mc.options);
        }
        return mapping;
    }

    public static void appendMissingKeys(GameOptions options) {
        if (options == null || REGISTERED_KEYS.isEmpty()) {
            return;
        }
        KeyMapping[] current = options.allKeys;
        List<KeyMapping> merged = new java.util.ArrayList<>();
        if (current != null) {
            for (KeyMapping existing : current) {
                if (existing != null) {
                    merged.add(existing);
                }
            }
        }
        boolean changed = false;
        for (KeyMapping custom : REGISTERED_KEYS) {
            if (!merged.contains(custom)) {
                merged.add(custom);
                changed = true;
            }
        }
        if (changed) {
            options.allKeys = merged.toArray(new KeyMapping[0]);
            KeyMapping.updateKeysByCode();
        }
    }

    public static boolean matchesKey(KeyMapping mapping, int keyCode, int scanCode) {
        return mapping != null && mapping.matchesKey(keyCode, scanCode);
    }

    public static void setAllKeyStates() {
        KeyMapping.updatePressedStates();
    }

    public static void releaseAllKeys() {
        KeyMapping.unpressAll();
    }

    public static void grabMouse(Minecraft client) {
        if (client != null && client.mouse != null) {
            client.mouse.lockCursor();
        }
    }

    public static void releaseMouse(Minecraft client) {
        if (client != null && client.mouse != null) {
            client.mouse.unlockCursor();
        }
    }
}
