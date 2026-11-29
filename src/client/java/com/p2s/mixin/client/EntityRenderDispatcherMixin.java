package com.p2s.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.p2s.preview.OrbitCamera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hides the local player model (and its shadow) while Studio's detached region camera is active.
 * Both {@code shouldRender} and {@code render} are guarded because {@code LevelRenderer} bypasses
 * {@code shouldRender} via {@code entity.hasIndirectPassenger(minecraft.player)}.
 */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private <E extends Entity> void p2s$skipLocalPlayerCheck(
            E entity, Frustum frustum, double camX, double camY, double camZ,
            CallbackInfoReturnable<Boolean> cir) {
        if (isHiddenLocalPlayer(entity)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private <E extends Entity> void p2s$skipLocalPlayerRender(
            E entity, double x, double y, double z, float rotationYaw, float partialTicks,
            PoseStack poseStack, MultiBufferSource buffer, int packedLight,
            CallbackInfo ci) {
        if (isHiddenLocalPlayer(entity)) {
            ci.cancel();
        }
    }

    private static boolean isHiddenLocalPlayer(Entity entity) {
        if (!OrbitCamera.active()) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.player != null && entity == mc.player;
    }
}
