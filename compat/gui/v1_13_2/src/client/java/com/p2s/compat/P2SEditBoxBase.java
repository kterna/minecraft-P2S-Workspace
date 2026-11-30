package com.p2s.compat;

import com.p2s.mixin.client.P2SEditBoxAccess;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.util.concurrent.atomic.AtomicInteger;

/** Base EditBox adapter for MC 1.13.2 (adds active/width/height/hover tracking around TextFieldWidget). */
public class P2SEditBoxBase extends EditBox {
    private static final AtomicInteger NEXT_ID = new AtomicInteger(20000);

    protected int width;
    protected int height;
    protected boolean active = true;
    private boolean hovered;

    public P2SEditBoxBase(Font font, int x, int y, int width, int height, Component message) {
        super(NEXT_ID.getAndIncrement(), font, x, y, width, height);
        this.width = width;
        this.height = height;
    }

    public void p2sSyncWidth(int width) {
        this.width = width;
        ((P2SEditBoxAccess) this).p2s$setWidth(width);
    }

    public boolean p2sIsActive() {
        return active;
    }

    public void p2sSetActive(boolean active) {
        this.active = active;
        if (!active && isFocused()) {
            setFocus(false);
        }
    }

    @Override
    public void p2sRenderBoxVanilla(int mouseX, int mouseY, float partialTick) {
        int bx = p2sX();
        int by = p2sY();
        this.hovered = isVisible() && mouseX >= bx && mouseY >= by
                && mouseX < bx + this.width && mouseY < by + this.height;
        p2sRenderWidget(new P2SGfx(), mouseX, mouseY, partialTick);
    }

    protected void p2sRenderWidget(P2SGfx gfx, int mouseX, int mouseY, float partialTick) {
        super.p2sRenderBoxVanilla(mouseX, mouseY, partialTick);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return this.active && isVisible() && super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return this.active && isVisible() && super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        return this.active && isVisible() && super.charTyped(codePoint, modifiers);
    }

    protected int p2sX() {
        return this.p2sXField;
    }

    protected int p2sY() {
        return this.p2sYField;
    }

    protected boolean p2sIsHovered() {
        return this.hovered;
    }

    protected Component p2sHint() {
        return null;
    }

    protected boolean p2sIsBordered() {
        return isBordered();
    }

    protected boolean p2sCursorVisible() {
        return ((P2SEditBoxAccess) this).p2s$frame() / 6 % 2 == 0;
    }

    protected P2STextLine p2sFormat(String text, int offset) {
        return new P2STextLine(((P2SEditBoxAccess) this).p2s$formatter().apply(text, offset));
    }
}
