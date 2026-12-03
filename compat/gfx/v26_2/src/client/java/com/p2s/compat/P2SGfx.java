package com.p2s.compat;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/** 2D UI graphics facade for MC 26.2+ (GuiGraphicsExtractor + GameRenderer.mainRenderTarget()). */
public final class P2SGfx {
    private static final int MAX_IMAGE_TEXTURES = 256;
    private static final Map<String, Identifier> IMAGE_TEXTURES = new LinkedHashMap<>(64, 0.75f, true);
    private static long nextId = 1L;

    private final GuiGraphicsExtractor raw;

    public P2SGfx(GuiGraphicsExtractor raw) {
        this.raw = raw;
    }

    public GuiGraphicsExtractor unwrap() {
        return raw;
    }

    public void blurBackground(float delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.level != null && mc.options != null && mc.options.getMenuBackgroundBlurriness() >= 1) {
            raw.blurBeforeThisStratum();
        }
    }

    public void fill(int x1, int y1, int x2, int y2, int argb) {
        raw.fill(x1, y1, x2, y2, argb);
    }

    public int drawString(Font font, String text, int x, int y, int argb, boolean shadow) {
        raw.text(font, text, x, y, argb, shadow);
        return x + font.width(text);
    }

    public int drawString(Font font, Component text, int x, int y, int argb, boolean shadow) {
        raw.text(font, text, x, y, argb, shadow);
        return x + font.width(text);
    }

    public int drawString(Font font, P2STextLine text, int x, int y, int argb, boolean shadow) {
        raw.text(font, text.unwrap(), x, y, argb, shadow);
        return x + P2STextLine.width(font, text);
    }

    public void enableScissor(int x1, int y1, int x2, int y2) {
        raw.enableScissor(x1, y1, x2, y2);
    }

    public void disableScissor() {
        raw.disableScissor();
    }

    public void renderOutline(int x, int y, int width, int height, int argb) {
        raw.outline(x, y, width, height, argb);
    }

    public void renderItem(ItemStack stack, int x, int y) {
        raw.item(stack, x, y);
    }

    public boolean drawImage(String imageKey, int[] argbPixels, int texW, int texH, int x, int y, int w, int h) {
        if (imageKey == null || imageKey.isEmpty() || argbPixels == null || texW <= 0 || texH <= 0 || w <= 0 || h <= 0) {
            return false;
        }
        Identifier id = ensureTexture(imageKey, argbPixels, texW, texH);
        if (id == null) {
            return false;
        }
        raw.blit(RenderPipelines.GUI_TEXTURED, id, x, y, 0f, 0f, w, h, texW, texH, texW, texH);
        return true;
    }

    public static void releaseImage(String imageKey) {
        if (imageKey == null || imageKey.isEmpty()) {
            return;
        }
        Identifier id = IMAGE_TEXTURES.remove(imageKey);
        if (id != null) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getTextureManager() != null) {
                mc.getTextureManager().release(id);
            }
        }
    }

    public static void clearImageCache() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.getTextureManager() != null) {
            for (Identifier id : IMAGE_TEXTURES.values()) {
                mc.getTextureManager().release(id);
            }
        }
        IMAGE_TEXTURES.clear();
    }

    private static Identifier ensureTexture(String imageKey, int[] argbPixels, int texW, int texH) {
        Identifier existing = IMAGE_TEXTURES.get(imageKey);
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
                img.setPixel(px, py, argbPixels[row + px]);
            }
        }
        String safe = imageKey.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_.-]", "_");
        long seq = nextId++;
        DynamicTexture tex = new DynamicTexture(() -> "p2s_img_" + seq, img);
        Identifier id = Identifier.fromNamespaceAndPath("prompt2structure", "p2s_img/" + seq + "_" + safe);
        mc.getTextureManager().register(id, tex);
        IMAGE_TEXTURES.put(imageKey, id);
        evictIfNeeded(mc);
        return id;
    }

    private static void evictIfNeeded(Minecraft mc) {
        while (IMAGE_TEXTURES.size() > MAX_IMAGE_TEXTURES) {
            Iterator<Map.Entry<String, Identifier>> it = IMAGE_TEXTURES.entrySet().iterator();
            if (!it.hasNext()) break;
            Identifier oldest = it.next().getValue();
            it.remove();
            if (oldest != null && mc.getTextureManager() != null) {
                mc.getTextureManager().release(oldest);
            }
        }
    }

    public void pushPopupLayer() {
        raw.nextStratum();
    }

    public void popPopupLayer() {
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
        RenderTarget target = (mc == null || mc.gameRenderer == null) ? null : mc.gameRenderer.mainRenderTarget();
        if (target == null) {
            onReady.accept(null);
            return;
        }
        try {
            Screenshot.takeScreenshot(target, img -> {
                if (img == null) {
                    onReady.accept(null);
                    return;
                }
                try (NativeImage autoClose = img) {
                    int w = autoClose.getWidth();
                    int h = autoClose.getHeight();
                    int[] argb = new int[w * h];
                    for (int y = 0; y < h; y++) {
                        int row = y * w;
                        for (int x = 0; x < w; x++) {
                            argb[row + x] = autoClose.getPixel(x, y) | 0xFF000000;
                        }
                    }
                    onReady.accept(new P2SCapturedFrame(w, h, argb));
                } catch (Throwable t) {
                    onReady.accept(null);
                }
            });
        } catch (Throwable t) {
            onReady.accept(null);
        }
    }
}
