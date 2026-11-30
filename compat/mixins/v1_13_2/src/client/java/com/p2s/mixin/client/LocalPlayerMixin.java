package com.p2s.mixin.client;

import com.p2s.compat.P2SCommandCompat;
import net.minecraft.client.network.ClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Intercepts `/p2s ...` client chat commands in MC 1.13.2 before sending packets to the server. */
@Mixin(ClientPlayerEntity.class)
public abstract class LocalPlayerMixin {
    @Inject(method = "sendChatMessage(Ljava/lang/String;)V", at = @At("HEAD"), cancellable = true)
    private void p2s$handleClientCommand(String message, CallbackInfo info) {
        if (P2SCommandCompat.tryHandleClientCommand(message)) {
            info.cancel();
        }
    }
}
