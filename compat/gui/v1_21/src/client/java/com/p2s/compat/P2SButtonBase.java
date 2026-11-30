package com.p2s.compat;

import com.p2s.screen.widget.ThemePaint;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

/** Base Button adapter isolating Button constructor, click event, and render signature changes. */
public abstract class P2SButtonBase extends Button {
    protected P2SButtonBase(int x, int y, int width, int height, Component message, OnPress onPress) {
        super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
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
    protected void renderWidget(GuiGraphics gfx, int mouseX, int mouseY, float partialTick) {
        p2sRenderWidget(new P2SGfx(gfx), mouseX, mouseY, partialTick);
    }

    protected abstract void p2sRenderWidget(P2SGfx gfx, int mouseX, int mouseY, float partialTick);

    protected int p2sX() {
        return getX();
    }

    protected int p2sY() {
        return getY();
    }

    protected boolean p2sIsHovered() {
        return super.isHovered();
    }

    public void p2sSetTooltip(Component tip) {
        setTooltip(tip == null ? null : Tooltip.create(tip));
    }

    protected int p2sMessageWidth(Font font) {
        return font == null || getMessage() == null ? 0 : P2STextLine.width(font, getMessage());
    }

    protected int p2sDrawMessage(P2SGfx gfx, Font font, int x, int y, int ink, boolean shadow) {
        return ThemePaint.text(gfx, font, getMessage(), x, y, ink, shadow);
    }
}
