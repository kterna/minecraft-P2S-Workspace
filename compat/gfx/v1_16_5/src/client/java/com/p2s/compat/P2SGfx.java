package com.p2s.compat;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiComponent;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/** 2D UI graphics facade for MC 1.16.5 (PoseStack + TextureManager.bind + GuiComponent.blit). */
public final class P2SGfx {
    private static final int MAX_IMAGE_TEXTURES = 256;
    private static final Map<String, ResourceLocation> IMAGE_TEXTURES = new LinkedHashMap<>(64, 0.75f, true);

    private final PoseStack raw;
    private final Deque<int[]> scissorStack = new ArrayDeque<>();

    public P2SGfx(PoseStack raw) {
        this.raw = raw;
    }

    public PoseStack unwrap() {
        return raw;
    }

    public void blurBackground(float delta) {
    }

    public void fill(int x1, int y1, int x2, int y2, int argb) {
        GuiComponent.fill(raw, x1, y1, x2, y2, argb);
    }

    public int drawString(Font font, String text, int x, int y, int argb, boolean shadow) {
        return shadow ? font.drawShadow(raw, text, x, y, argb) : font.draw(raw, text, x, y, argb);
    }

    public int drawString(Font font, Component text, int x, int y, int argb, boolean shadow) {
        return shadow ? font.drawShadow(raw, text, x, y, argb) : font.draw(raw, text, x, y, argb);
    }

    public int drawString(Font font, P2STextLine text, int x, int y, int argb, boolean shadow) {
        return shadow ? font.drawShadow(raw, text.unwrap(), x, y, argb) : font.draw(raw, text.unwrap(), x, y, argb);
    }

    public void enableScissor(int x1, int y1, int x2, int y2) {
        Window window = Minecraft.getInstance().getWindow();
        double scale = window.getGuiScale();
        int sx = (int) Math.round(x1 * scale);
        int sy = (int) Math.round(window.getHeight() - y2 * scale);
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
        RenderSystem.enableScissor(left, bottom, Math.max(0, right - left), Math.max(0, top - bottom));
    }

    public void disableScissor() {
        if (!scissorStack.isEmpty()) {
            scissorStack.pop();
        }
        if (scissorStack.isEmpty()) {
            RenderSystem.disableScissor();
        } else {
            int[] cur = scissorStack.peek();
            RenderSystem.enableScissor(cur[0], cur[1], Math.max(0, cur[2] - cur[0]), Math.max(0, cur[3] - cur[1]));
        }
    }

    public void renderOutline(int x, int y, int width, int height, int argb) {
        fill(x, y, x + width, y + 1, argb);
        fill(x, y + height - 1, x + width, y + height, argb);
        fill(x, y + 1, x + 1, y + height - 1, argb);
        fill(x + width - 1, y + 1, x + width, y + height - 1, argb);
    }

    public void renderItem(ItemStack stack, int x, int y) {
        Minecraft.getInstance().getItemRenderer().renderAndDecorateItem(stack, x, y);
    }

    public boolean drawImage(String imageKey, int[] argbPixels, int texW, int texH, int x, int y, int w, int h) {
        if (imageKey == null || imageKey.isEmpty() || argbPixels == null || texW <= 0 || texH <= 0 || w <= 0 || h <= 0) {
            return false;
        }
        ResourceLocation loc = ensureTexture(imageKey, argbPixels, texW, texH);
        if (loc == null) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getTextureManager() == null) {
            return false;
        }
        RenderSystem.color4f(1f, 1f, 1f, 1f);
        RenderSystem.enableBlend();
        mc.getTextureManager().bind(loc);
        GuiComponent.blit(raw, x, y, w, h, 0f, 0f, texW, texH, texW, texH);
        return true;
    }

    public static void releaseImage(String imageKey) {
        if (imageKey == null || imageKey.isEmpty()) {
            return;
        }
        ResourceLocation loc = IMAGE_TEXTURES.remove(imageKey);
        if (loc != null) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getTextureManager() != null) {
                mc.getTextureManager().release(loc);
            }
        }
    }

    public static void clearImageCache() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.getTextureManager() != null) {
            for (ResourceLocation loc : IMAGE_TEXTURES.values()) {
                mc.getTextureManager().release(loc);
            }
        }
        IMAGE_TEXTURES.clear();
    }

    private static ResourceLocation ensureTexture(String imageKey, int[] argbPixels, int texW, int texH) {
        ResourceLocation existing = IMAGE_TEXTURES.get(imageKey);
        if (existing != null) {
            return existing;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getTextureManager() == null || argbPixels.length < texW * texH) {
            return null;
        }
        NativeImage img = new NativeImage(texW, texH, false);
        for (int py = 0; py < texH; py++) {
            int row = py * texW;
            for (int px = 0; px < texW; px++) {
                img.setPixelRGBA(px, py, argbToAbgr(argbPixels[row + px]));
            }
        }
        DynamicTexture tex = new DynamicTexture(img);
        ResourceLocation loc = mc.getTextureManager().register("p2s_img", tex);
        IMAGE_TEXTURES.put(imageKey, loc);
        evictIfNeeded(mc);
        return loc;
    }

    private static void evictIfNeeded(Minecraft mc) {
        while (IMAGE_TEXTURES.size() > MAX_IMAGE_TEXTURES) {
            Iterator<Map.Entry<String, ResourceLocation>> it = IMAGE_TEXTURES.entrySet().iterator();
            if (!it.hasNext()) break;
            ResourceLocation oldest = it.next().getValue();
            it.remove();
            if (oldest != null && mc.getTextureManager() != null) {
                mc.getTextureManager().release(oldest);
            }
        }
    }

    private static int argbToAbgr(int argb) {
        return (argb & 0xFF00FF00) | ((argb & 0x00FF0000) >>> 16) | ((argb & 0x000000FF) << 16);
    }

    public void pushPopupLayer() {
        raw.pushPose();
        raw.translate(0, 0, 400);
    }

    public void popPopupLayer() {
        raw.popPose();
    }

    public static int guiScaledWidth(Minecraft client) {
        return client == null || client.getWindow() == null ? 0 : client.getWindow().getGuiScaledWidth();
    }

    public static int guiScaledHeight(Minecraft client) {
        return client == null || client.getWindow() == null ? 0 : client.getWindow().getGuiScaledHeight();
    }

    public static void captureFramebuffer(Consumer<P2SCapturedFrame> onReady) {
        if (onReady == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getMainRenderTarget() == null) {
            onReady.accept(null);
            return;
        }
        RenderTarget rt = mc.getMainRenderTarget();
        try (NativeImage img = Screenshot.takeScreenshot(rt.width, rt.height, rt)) {
            int w = img.getWidth();
            int h = img.getHeight();
            int[] argb = new int[w * h];
            for (int y = 0; y < h; y++) {
                int row = y * w;
                for (int x = 0; x < w; x++) {
                    int abgr = img.getPixelRGBA(x, y);
                    argb[row + x] = 0xFF000000 | ((abgr & 0x000000FF) << 16) | (abgr & 0x0000FF00) | ((abgr & 0x00FF0000) >>> 16);
                }
            }
            onReady.accept(new P2SCapturedFrame(w, h, argb));
        } catch (Throwable t) {
            onReady.accept(null);
        }
    }
}
