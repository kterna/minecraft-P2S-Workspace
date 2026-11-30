package com.p2s.mixin.client;

import com.p2s.preview.OrbitCamera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.VisibleRegion;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Hides the local player entity and shadow while Studio's detached region camera is active. */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private void p2s$skipLocalPlayerCheck(
            Entity entity, VisibleRegion visibleRegion, double camX, double camY, double camZ,
            CallbackInfoReturnable<Boolean> cir) {
        if (isHiddenLocalPlayer(entity)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "render(Lnet/minecraft/world/entity/Entity;DDDFFZ)V", at = @At("HEAD"), cancellable = true)
    private void p2s$skipLocalPlayerRender(
            Entity entity, double x, double y, double z, float yaw, float partialTicks, boolean showHitbox,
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
        return mc != null && mc.player != null && entity == (Entity) (Object) mc.player;
    }
}
