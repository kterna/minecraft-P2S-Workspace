package com.p2s.compat;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/** 2D UI graphics facade isolating GuiGraphics / PoseStack / Matrix3x2fStack differences (MC 1.20.1-1.21.1). */
public final class P2SGfx {
    private static final int MAX_IMAGE_TEXTURES = 256;
    private static final Map<String, ResourceLocation> IMAGE_TEXTURES = new LinkedHashMap<>(64, 0.75f, true);

    private final GuiGraphics raw;

    public P2SGfx(GuiGraphics raw) {
        this.raw = raw;
    }

    public GuiGraphics unwrap() {
        return raw;
    }

    public void blurBackground(float delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.level != null && mc.gameRenderer != null) {
            mc.gameRenderer.processBlurEffect(delta);
            mc.getMainRenderTarget().bindWrite(false);
        }
    }

    public void fill(int x1, int y1, int x2, int y2, int argb) {
        raw.fill(x1, y1, x2, y2, argb);
    }

    public int drawString(Font font, String text, int x, int y, int argb, boolean shadow) {
        return raw.drawString(font, text, x, y, argb, shadow);
    }

    public int drawString(Font font, Component text, int x, int y, int argb, boolean shadow) {
        return raw.drawString(font, text, x, y, argb, shadow);
    }

    public int drawString(Font font, P2STextLine text, int x, int y, int argb, boolean shadow) {
        return raw.drawString(font, text.unwrap(), x, y, argb, shadow);
    }

    public void enableScissor(int x1, int y1, int x2, int y2) {
        raw.enableScissor(x1, y1, x2, y2);
    }

    public void disableScissor() {
        raw.disableScissor();
    }

    public void renderOutline(int x, int y, int width, int height, int argb) {
        raw.renderOutline(x, y, width, height, argb);
    }

    public void renderItem(ItemStack stack, int x, int y) {
        raw.renderItem(stack, x, y);
    }

    public boolean drawImage(String imageKey, int[] argbPixels, int texW, int texH, int x, int y, int w, int h) {
        if (imageKey == null || imageKey.isEmpty() || argbPixels == null || texW <= 0 || texH <= 0 || w <= 0 || h <= 0) {
            return false;
        }
        ResourceLocation loc = ensureTexture(imageKey, argbPixels, texW, texH);
        if (loc == null) {
            return false;
        }
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        raw.blit(loc, x, y, w, h, 0f, 0f, texW, texH, texW, texH);
        RenderSystem.disableBlend();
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
        raw.pose().pushPose();
        raw.pose().translate(0, 0, 400);
    }

    public void popPopupLayer() {
        raw.pose().popPose();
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
        try (NativeImage img = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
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
