package com.p2s.mixin.client;

import com.p2s.compat.P2SCommandCompat;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Intercepts `/p2s ...` client chat commands on MC <= 1.15.2 before sending packets to the server. */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {
    @Inject(method = "chat", at = @At("HEAD"), cancellable = true)
    private void p2s$handleClientCommand(String message, CallbackInfo info) {
        if (P2SCommandCompat.tryHandleClientCommand(message)) {
            info.cancel();
        }
    }
}
