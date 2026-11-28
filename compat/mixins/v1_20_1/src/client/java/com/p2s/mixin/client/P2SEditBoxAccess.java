package com.p2s.mixin.client;

import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.function.BiFunction;

/** EditBox accessor for MC <= 1.20.4 (includes bordered field accessor). */
@Mixin(EditBox.class)
public interface P2SEditBoxAccess {
    @Accessor("displayPos") int p2s$displayPos();
    @Accessor("highlightPos") int p2s$highlightPos();
    @Accessor("frame") int p2s$frame();
    @Accessor("isEditable") boolean p2s$isEditable();
    @Accessor("maxLength") int p2s$maxLength();
    @Accessor("formatter") BiFunction<String, Integer, FormattedCharSequence> p2s$formatter();
    @Accessor("hint") Component p2s$hint();
    @Accessor("suggestion") String p2s$suggestion();
    @Accessor("bordered") boolean p2s$bordered();
}
