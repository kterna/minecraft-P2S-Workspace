package com.p2s.mixin.client;

import com.p2s.compat.P2SInputCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.option.GameOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.io.File;

/** Appends custom P2S KeyMappings to GameOptions.allKeys in MC 1.13.2 (no fabric-keybindings). */
@Mixin(GameOptions.class)
public abstract class GameOptionsMixin {
    @Inject(method = "<init>(Lnet/minecraft/client/Minecraft;Ljava/io/File;)V", at = @At("RETURN"))
    private void p2s$appendCustomKeys(Minecraft client, File optionsFile, CallbackInfo info) {
        P2SInputCompat.appendMissingKeys((GameOptions) (Object) this);
    }
}
