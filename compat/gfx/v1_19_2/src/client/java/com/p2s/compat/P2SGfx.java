package com.p2s.compat;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayDeque;
import java.util.Deque;

/** 2D UI graphics facade for PoseStack/GuiComponent versions (MC 1.16-1.19.4). */
public final class P2SGfx {
    private final PoseStack raw;
    private final Deque<int[]> scissorStack = new ArrayDeque<>();

    public P2SGfx(PoseStack raw) {
        this.raw = raw;
    }

    public PoseStack unwrap() {
        return raw;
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
}
