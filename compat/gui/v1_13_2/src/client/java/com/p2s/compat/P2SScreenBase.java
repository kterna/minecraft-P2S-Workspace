package com.p2s.compat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Base Screen adapter for MC 1.13.2 (separates EditBox rendering/ticking from ClickableWidget list). */
public abstract class P2SScreenBase extends Screen {
    protected final Component title;
    private final List<EditBox> p2sEditBoxes = new ArrayList<>();
    private double p2sLastMouseX;
    private double p2sLastMouseY;

    protected P2SScreenBase(Component title) {
        super();
        this.title = title == null ? P2SGameCompat.emptyText() : title;
    }

    public static boolean hasShiftDown() {
        return P2SInputCompat.hasShiftDown();
    }

    public static boolean hasControlDown() {
        return P2SInputCompat.hasControlDown();
    }

    @Override
    public void resize(Minecraft client, int width, int height) {
        p2sResize(client, width, height);
    }

    protected void p2sResize(Minecraft client, int width, int height) {
        p2sSuperResize(client, width, height);
    }

    protected final void p2sSuperResize(Minecraft client, int width, int height) {
        super.resize(client, width, height);
    }

    @Override
    public void renderBackground(int vOffset) {
        p2sRenderBackground(new P2SGfx(), 0, 0, 0f);
    }

    public void p2sRenderBackground(P2SGfx gfx, int mouseX, int mouseY, float delta) {
        p2sSuperRenderBackground(gfx, mouseX, mouseY, delta);
    }

    protected final void p2sSuperRenderBackground(P2SGfx gfx, int mouseX, int mouseY, float delta) {
        super.renderBackground(0);
    }

    @Override
    public void render(int mouseX, int mouseY, float delta) {
        this.p2sLastMouseX = mouseX;
        this.p2sLastMouseY = mouseY;
        p2sRender(new P2SGfx(), mouseX, mouseY, delta);
    }

    public void p2sRender(P2SGfx gfx, int mouseX, int mouseY, float delta) {
        p2sSuperRender(gfx, mouseX, mouseY, delta);
    }

    protected final void p2sSuperRender(P2SGfx gfx, int mouseX, int mouseY, float delta) {
        super.render(mouseX, mouseY, delta);
        for (int i = 0; i < p2sEditBoxes.size(); i++) {
            p2sEditBoxes.get(i).p2sRenderBoxVanilla(mouseX, mouseY, delta);
        }
    }

    @Override
    public void tick() {
        super.tick();
        for (int i = 0; i < p2sEditBoxes.size(); i++) {
            p2sEditBoxes.get(i).tick();
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return p2sKeyPressed(keyCode, scanCode, modifiers);
    }

    public boolean p2sKeyPressed(int keyCode, int scanCode, int modifiers) {
        return p2sSuperKeyPressed(keyCode, scanCode, modifiers);
    }

    protected final boolean p2sSuperKeyPressed(int keyCode, int scanCode, int modifiers) {
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        return p2sCharTyped(codePoint, modifiers);
    }

    public boolean p2sCharTyped(char codePoint, int modifiers) {
        return p2sSuperCharTyped(codePoint, modifiers);
    }

    protected final boolean p2sSuperCharTyped(char codePoint, int modifiers) {
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        this.p2sLastMouseX = mouseX;
        this.p2sLastMouseY = mouseY;
        return p2sMouseClicked(mouseX, mouseY, button);
    }

    public boolean p2sMouseClicked(double mouseX, double mouseY, int button) {
        return p2sSuperMouseClicked(mouseX, mouseY, button);
    }

    protected final boolean p2sSuperMouseClicked(double mouseX, double mouseY, int button) {
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        this.p2sLastMouseX = mouseX;
        this.p2sLastMouseY = mouseY;
        return p2sMouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    public boolean p2sMouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return p2sSuperMouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    protected final boolean p2sSuperMouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        this.p2sLastMouseX = mouseX;
        this.p2sLastMouseY = mouseY;
        return p2sMouseReleased(mouseX, mouseY, button);
    }

    public boolean p2sMouseReleased(double mouseX, double mouseY, int button) {
        return p2sSuperMouseReleased(mouseX, mouseY, button);
    }

    protected final boolean p2sSuperMouseReleased(double mouseX, double mouseY, int button) {
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double verticalAmount) {
        double mouseX = p2sLastMouseX;
        double mouseY = p2sLastMouseY;
        Minecraft mc = this.minecraft != null ? this.minecraft : Minecraft.getInstance();
        if (mc != null && mc.mouse != null && mc.window != null && mc.window.getWidth() > 0 && mc.window.getHeight() > 0) {
            mouseX = mc.mouse.getX() * (double) this.width / (double) mc.window.getWidth();
            mouseY = mc.mouse.getY() * (double) this.height / (double) mc.window.getHeight();
        }
        return p2sMouseScrolled(mouseX, mouseY, 0.0, verticalAmount);
    }

    public boolean p2sMouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        return p2sSuperMouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    protected final boolean p2sSuperMouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        return super.mouseScrolled(verticalAmount);
    }

    protected final void setInitialFocus(GuiEventListener listener) {
        setFocused(listener);
    }

    @Override
    public void setFocused(GuiEventListener listener) {
        GuiEventListener prev = getFocused();
        if (prev instanceof EditBox && prev != listener) {
            ((EditBox) prev).setFocus(false);
        }
        super.setFocused(listener);
        if (listener instanceof EditBox) {
            ((EditBox) listener).setFocus(true);
        }
    }

    protected final void p2sRebuildWidgets() {
        p2sClearWidgets();
        setFocused(null);
        init();
    }

    protected final void p2sClearWidgets() {
        this.buttons.clear();
        this.children.clear();
        this.p2sEditBoxes.clear();
    }

    protected final <T extends Button> T p2sAddRenderableWidget(T widget) {
        return addButton(widget);
    }

    protected final <T extends EditBox> T p2sAddRenderableWidget(T editBox) {
        if (editBox != null) {
            this.children.add(editBox);
            this.p2sEditBoxes.add(editBox);
        }
        return editBox;
    }

    protected final <T extends EditBox> T p2sAddWidget(T widget) {
        if (widget != null && !this.children.contains(widget)) {
            this.children.add(widget);
        }
        return widget;
    }

    protected final void p2sFocusWidget(EditBox widget) {
        if (widget != null) {
            P2SWidgetCompat.setFocused(widget, true);
        }
        setFocused(widget);
    }

    protected final boolean p2sFocusedKeyPressed(int keyCode, int scanCode, int modifiers) {
        GuiEventListener focused = getFocused();
        return focused != null && focused.keyPressed(keyCode, scanCode, modifiers);
    }
}
