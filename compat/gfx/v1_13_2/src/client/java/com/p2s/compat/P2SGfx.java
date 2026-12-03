package com.p2s.compat;

import net.minecraft.client.GlStateManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.DrawableHelper;
import net.minecraft.client.gui.Font;
import net.minecraft.client.util.Window;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/** 2D UI graphics facade for MC 1.13.2 (DrawableHelper, GlStateManager, Minecraft.window, GL11 scissor & textures). */
public final class P2SGfx {
    private static final int MAX_IMAGE_TEXTURES = 256;
    private static final Map<String, Integer> GL_TEXTURES = new LinkedHashMap<>(64, 0.75f, true);

    private final Deque<int[]> scissorStack = new ArrayDeque<>();

    public P2SGfx() {
    }

    public void blurBackground(float delta) {
    }

    public void fill(int x1, int y1, int x2, int y2, int argb) {
        DrawableHelper.fill(x1, y1, x2, y2, argb);
    }

    public int drawString(Font font, String text, int x, int y, int argb, boolean shadow) {
        String s = text == null ? "" : text;
        return shadow ? font.drawShadow(s, x, y, argb) : font.draw(s, x, y, argb);
    }

    public int drawString(Font font, Component text, int x, int y, int argb, boolean shadow) {
        return drawString(font, text == null ? "" : text.getColoredString(), x, y, argb, shadow);
    }

    public int drawString(Font font, P2STextLine text, int x, int y, int argb, boolean shadow) {
        return drawString(font, text == null ? "" : text.unwrap(), x, y, argb, shadow);
    }

    public void enableScissor(int x1, int y1, int x2, int y2) {
        Window window = Minecraft.getInstance().window;
        if (window == null) {
            scissorStack.push(new int[]{0, 0, 0, 0});
            return;
        }
        double scale = window.getScaleFactor();
        int sx = (int) Math.round(x1 * scale);
        int sy = (int) Math.round(window.getFramebufferHeight() - y2 * scale);
        int sw = (int) Math.max(0L, Math.round((x2 - x1) * scale));
        int sh = (int) Math.max(0L, Math.round((y2 - y1) * scale));
        int left = sx;
        int bottom = sy;
        int right = sx + sw;
        int top = sy + sh;
        if (!scissorStack.isEmpty()) {
            int[] parent = scissorStack.peek();
            left = Math.max(left, parent[0]);
            bottom = Math.max(bottom, parent[1]);
            right = Math.max(left, Math.min(right, parent[2]));
            top = Math.max(bottom, Math.min(top, parent[3]));
        }
        scissorStack.push(new int[]{left, bottom, right, top});
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(left, bottom, Math.max(0, right - left), Math.max(0, top - bottom));
    }

    public void disableScissor() {
        if (!scissorStack.isEmpty()) {
            scissorStack.pop();
        }
        if (scissorStack.isEmpty()) {
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
        } else {
            int[] cur = scissorStack.peek();
            GL11.glEnable(GL11.GL_SCISSOR_TEST);
            GL11.glScissor(cur[0], cur[1], Math.max(0, cur[2] - cur[0]), Math.max(0, cur[3] - cur[1]));
        }
    }

    public void renderOutline(int x, int y, int width, int height, int argb) {
        fill(x, y, x + width, y + 1, argb);
        fill(x, y + height - 1, x + width, y + height, argb);
        fill(x, y + 1, x + 1, y + height - 1, argb);
        fill(x + width - 1, y + 1, x + width, y + height - 1, argb);
    }

    public void renderItem(ItemStack stack, int x, int y) {
        Minecraft.getInstance().getItemRenderer().renderInGuiWithOverrides(stack, x, y);
    }

    public boolean drawImage(String imageKey, int[] argbPixels, int texW, int texH, int x, int y, int w, int h) {
        if (imageKey == null || imageKey.isEmpty() || argbPixels == null || texW <= 0 || texH <= 0 || w <= 0 || h <= 0) {
            return false;
        }
        int glId = ensureTexture(imageKey, argbPixels, texW, texH);
        if (glId <= 0) {
            return false;
        }
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_TEXTURE_BIT | GL11.GL_CURRENT_BIT);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, glId);
        GL11.glColor4f(1f, 1f, 1f, 1f);
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glTexCoord2f(0f, 0f);
        GL11.glVertex2f(x, y);
        GL11.glTexCoord2f(0f, 1f);
        GL11.glVertex2f(x, y + h);
        GL11.glTexCoord2f(1f, 1f);
        GL11.glVertex2f(x + w, y + h);
        GL11.glTexCoord2f(1f, 0f);
        GL11.glVertex2f(x + w, y);
        GL11.glEnd();
        GL11.glPopAttrib();
        return true;
    }

    public static void releaseImage(String imageKey) {
        if (imageKey == null || imageKey.isEmpty()) {
            return;
        }
        Integer id = GL_TEXTURES.remove(imageKey);
        if (id != null && id > 0) {
            GL11.glDeleteTextures(id);
        }
    }

    public static void clearImageCache() {
        for (Integer id : GL_TEXTURES.values()) {
            if (id != null && id > 0) {
                GL11.glDeleteTextures(id);
            }
        }
        GL_TEXTURES.clear();
    }

    private static int ensureTexture(String imageKey, int[] argbPixels, int texW, int texH) {
        Integer existing = GL_TEXTURES.get(imageKey);
        if (existing != null && existing > 0) {
            return existing;
        }
        if (argbPixels.length < texW * texH) {
            return 0;
        }
        ByteBuffer buf = BufferUtils.createByteBuffer(texW * texH * 4);
        for (int i = 0; i < texW * texH; i++) {
            int p = argbPixels[i];
            buf.put((byte) ((p >>> 16) & 0xFF));
            buf.put((byte) ((p >>> 8) & 0xFF));
            buf.put((byte) (p & 0xFF));
            buf.put((byte) ((p >>> 24) & 0xFF));
        }
        buf.flip();
        int glId = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, glId);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, texW, texH, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buf);
        GL_TEXTURES.put(imageKey, glId);
        while (GL_TEXTURES.size() > MAX_IMAGE_TEXTURES) {
            Iterator<Map.Entry<String, Integer>> it = GL_TEXTURES.entrySet().iterator();
            if (!it.hasNext()) break;
            Integer oldest = it.next().getValue();
            it.remove();
            if (oldest != null && oldest > 0) {
                GL11.glDeleteTextures(oldest);
            }
        }
        return glId;
    }

    public void pushPopupLayer() {
        GlStateManager.pushMatrix();
        GlStateManager.method_4348(0f, 0f, 400f);
    }

    public void popPopupLayer() {
        GlStateManager.popMatrix();
    }

    public static int guiScaledWidth(Minecraft client) {
        return client == null || client.window == null ? 0 : client.window.getScaledWidth();
    }

    public static int guiScaledHeight(Minecraft client) {
        return client == null || client.window == null ? 0 : client.window.getScaledHeight();
    }

    public static void captureFramebuffer(Consumer<P2SCapturedFrame> onReady) {
        if (onReady == null) {
            return;
        }
        try {
            IntBuffer vp = BufferUtils.createIntBuffer(16);
            GL11.glGetIntegerv(GL11.GL_VIEWPORT, vp);
            int w = vp.get(2);
            int h = vp.get(3);
            if (w <= 0 || h <= 0) {
                onReady.accept(null);
                return;
            }
            ByteBuffer buf = BufferUtils.createByteBuffer(w * h * 4);
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
            GL11.glReadPixels(0, 0, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buf);
            int[] argb = new int[w * h];
            for (int y = 0; y < h; y++) {
                int srcRow = (h - 1 - y) * w * 4;
                int dstRow = y * w;
                for (int x = 0; x < w; x++) {
                    int idx = srcRow + x * 4;
                    int r = buf.get(idx) & 0xFF;
                    int g = buf.get(idx + 1) & 0xFF;
                    int b = buf.get(idx + 2) & 0xFF;
                    argb[dstRow + x] = 0xFF000000 | (r << 16) | (g << 8) | b;
                }
            }
            onReady.accept(new P2SCapturedFrame(w, h, argb));
        } catch (Throwable t) {
            onReady.accept(null);
        }
    }
}
