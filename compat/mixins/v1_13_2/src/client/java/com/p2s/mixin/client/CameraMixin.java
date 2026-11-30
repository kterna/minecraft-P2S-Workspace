package com.p2s.mixin.client;

import com.p2s.preview.OrbitCamera;
import net.minecraft.client.GlStateManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Replaces GameRenderer camera rotation/offset while OrbitCamera is active in MC 1.13.2. */
@Mixin(GameRenderer.class)
public abstract class CameraMixin {
    @Shadow
    @Final
    private Minecraft client;

    @Inject(method = "method_3197(F)V", at = @At("HEAD"), cancellable = true)
    private void p2s$orbit(float partialTick, CallbackInfo info) {
        if (!OrbitCamera.active() || this.client == null) {
            return;
        }
        Entity entity = this.client.getCameraEntity();
        if (entity == null) {
            return;
        }
        double feetX = entity.lastRenderX + (entity.x - entity.lastRenderX) * partialTick;
        double feetY = entity.lastRenderY + (entity.y - entity.lastRenderY) * partialTick;
        double feetZ = entity.lastRenderZ + (entity.z - entity.lastRenderZ) * partialTick;
        Vec3 orbit = OrbitCamera.position();
        float pitch = Math.max(-89.0F, Math.min(89.0F, OrbitCamera.pitch()));
        GlStateManager.method_4445(pitch, 1.0F, 0.0F, 0.0F);
        GlStateManager.method_4445(OrbitCamera.yaw() + 180.0F, 0.0F, 1.0F, 0.0F);
        GlStateManager.method_4412(feetX - orbit.x, feetY - orbit.y, feetZ - orbit.z);
        info.cancel();
    }
}
