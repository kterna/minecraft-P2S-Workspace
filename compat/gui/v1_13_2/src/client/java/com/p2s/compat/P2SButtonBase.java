package com.p2s.compat;

import com.p2s.screen.widget.ThemePaint;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.AbstractContainerEventHandler;
import net.minecraft.network.chat.Component;

import java.util.concurrent.atomic.AtomicInteger;

/** Base Button adapter for MC 1.13.2 (wraps ClickableWidget with synthetic widget ID & OnPress callback). */
public abstract class P2SButtonBase extends Button {
    private static final AtomicInteger NEXT_ID = new AtomicInteger(10000);

    @FunctionalInterface
    public interface OnPress {
        void onPress(Button button);
    }

    private final OnPress p2sOnPressCallback;

    protected P2SButtonBase(int x, int y, int width, int height, Component message, OnPress onPress) {
        super(NEXT_ID.getAndIncrement(), x, y, width, height, message == null ? "" : message.getColoredString());
        this.p2sOnPressCallback = onPress;
    }

    @Override
    public void p2sOnClickVanilla(double mouseX, double mouseY) {
        p2sOnClick(mouseX, mouseY);
    }

    protected void p2sOnClick(double mouseX, double mouseY) {
        p2sSuperOnClick(mouseX, mouseY);
    }

    protected final void p2sSuperOnClick(double mouseX, double mouseY) {
        p2sOnPress();
    }

    public void onPress() {
        p2sOnPress();
    }

    protected void p2sOnPress() {
        p2sSuperOnPress();
    }

    protected final void p2sSuperOnPress() {
        if (p2sOnPressCallback != null) {
            p2sOnPressCallback.onPress(this);
        }
    }

    @Override
    public void p2sRenderButtonVanilla(int mouseX, int mouseY, float partialTick) {
        if (!this.visible) {
            this.hovered = false;
            return;
        }
        this.hovered = mouseX >= this.x && mouseY >= this.y
                && mouseX < this.x + this.width && mouseY < this.y + this.height;
        p2sRenderWidget(new P2SGfx(), mouseX, mouseY, partialTick);
    }

    protected abstract void p2sRenderWidget(P2SGfx gfx, int mouseX, int mouseY, float partialTick);

    public boolean isFocused() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.screen instanceof AbstractContainerEventHandler) {
            return ((AbstractContainerEventHandler) mc.screen).getFocused() == this;
        }
        return false;
    }

    protected int p2sX() {
        return this.x;
    }

    protected int p2sY() {
        return this.y;
    }

    protected boolean p2sIsHovered() {
        return this.hovered;
    }

    public void p2sSetTooltip(Component tip) {
        // Tooltip API was introduced in MC 1.19.3.
    }

    protected int p2sMessageWidth(Font font) {
        return font == null || this.message == null ? 0 : font.width(this.message);
    }

    protected int p2sDrawMessage(P2SGfx gfx, Font font, int x, int y, int ink, boolean shadow) {
        return ThemePaint.text(gfx, font, this.message == null ? "" : this.message, x, y, ink, shadow);
    }
}
