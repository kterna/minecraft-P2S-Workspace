package com.p2s.mixin.client;

import com.p2s.compat.P2SClientLifecycleCompat;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Fires end-of-client-tick listeners in MC 1.13.2 without fabric-lifecycle-events. */
@Mixin(Minecraft.class)
public abstract class MinecraftTickMixin {
    @Inject(method = "tick()V", at = @At("RETURN"))
    private void p2s$onEndTick(CallbackInfo info) {
        P2SClientLifecycleCompat.fireEndClientTick((Minecraft) (Object) this);
    }
}
