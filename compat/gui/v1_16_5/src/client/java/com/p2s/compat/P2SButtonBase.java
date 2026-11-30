package com.p2s.compat;

import com.mojang.blaze3d.vertex.PoseStack;
import com.p2s.screen.widget.ThemePaint;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Base Button adapter for MC <= 1.16.5 (PoseStack renderButton, public x/y, no DEFAULT_NARRATION/Tooltip). */
public abstract class P2SButtonBase extends Button {
    protected P2SButtonBase(int x, int y, int width, int height, Component message, OnPress onPress) {
        super(x, y, width, height, message, onPress);
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        p2sOnClick(mouseX, mouseY);
    }

    protected void p2sOnClick(double mouseX, double mouseY) {
        p2sSuperOnClick(mouseX, mouseY);
    }

    protected final void p2sSuperOnClick(double mouseX, double mouseY) {
        super.onClick(mouseX, mouseY);
    }

    @Override
    public void onPress() {
        p2sOnPress();
    }

    protected void p2sOnPress() {
        p2sSuperOnPress();
    }

    protected final void p2sSuperOnPress() {
        super.onPress();
    }

    @Override
    public void renderButton(PoseStack pose, int mouseX, int mouseY, float partialTick) {
        p2sRenderWidget(new P2SGfx(pose), mouseX, mouseY, partialTick);
    }

    protected abstract void p2sRenderWidget(P2SGfx gfx, int mouseX, int mouseY, float partialTick);

    protected int p2sX() {
        return this.x;
    }

    protected int p2sY() {
        return this.y;
    }

    protected boolean p2sIsHovered() {
        return this.isHovered;
    }

    public void p2sSetTooltip(Component tip) {
        // Tooltip API was introduced in MC 1.19.3.
    }

    protected int p2sMessageWidth(Font font) {
        return font == null || getMessage() == null ? 0 : P2STextLine.width(font, getMessage());
    }

    protected int p2sDrawMessage(P2SGfx gfx, Font font, int x, int y, int ink, boolean shadow) {
        return ThemePaint.text(gfx, font, getMessage(), x, y, ink, shadow);
    }
}
