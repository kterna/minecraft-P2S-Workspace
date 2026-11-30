package com.p2s.mixin.client;

import net.minecraft.client.gui.components.EditBox;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.function.BiFunction;

/** TextFieldWidget accessor for MC 1.13.2 (pre-AbstractWidget fields & mutable width). */
@Mixin(EditBox.class)
public interface P2SEditBoxAccess {
    @Accessor("displayPos") int p2s$displayPos();
    @Accessor("highlightPos") int p2s$highlightPos();
    @Accessor("frame") int p2s$frame();
    @Accessor("isEditable") boolean p2s$isEditable();
    @Accessor("maxLength") int p2s$maxLength();
    @Accessor("formatter") BiFunction<String, Integer, String> p2s$formatter();
    @Accessor("suggestion") String p2s$suggestion();
    @Accessor("p2sWidthField") int p2s$width();
    @Mutable @Accessor("p2sWidthField") void p2s$setWidth(int width);
    @Accessor("p2sHeightField") int p2s$height();
}
