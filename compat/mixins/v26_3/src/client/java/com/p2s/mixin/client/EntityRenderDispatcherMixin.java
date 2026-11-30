package com.p2s.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.p2s.preview.OrbitCamera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Hides the local player model and shadow while Studio's detached region camera is active. */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private <E extends Entity> void p2s$skipLocalPlayerCheck(
            E entity, Frustum frustum, double camX, double camY, double camZ, float partialTicks,
            CallbackInfoReturnable<Boolean> cir) {
        if (!OrbitCamera.active()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null && entity == mc.player) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "submit", at = @At("HEAD"), cancellable = true)
    private <S extends EntityRenderState> void p2s$skipLocalPlayerSubmit(
            S state, CameraRenderState cameraRenderState, double x, double y, double z,
            PoseStack poseStack, SubmitNodeCollector collector, CallbackInfo ci) {
        if (!OrbitCamera.active() || !(state instanceof AvatarRenderState)) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null && ((AvatarRenderState) state).id == mc.player.getId()) {
            ci.cancel();
        }
    }
}
