package com.p2s.mixin.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.p2s.P2SWorkbenchScreen;
import com.p2s.preview.OrbitCamera;
import net.minecraft.client.Camera;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Replaces the rendered viewpoint while {@link OrbitCamera} is active; the player does not move. */
@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow
    private boolean initialized;

    @Shadow
    private BlockGetter level;

    @Shadow
    private Entity entity;

    @Shadow
    private boolean detached;

    @Shadow
    private boolean mirror;

    @Shadow
    private float xRot;

    @Shadow
    private float yRot;

    @Shadow
    protected abstract void setRotation(float yaw, float pitch);

    @Shadow
    protected abstract void setPosition(Vec3 pos);

    @Inject(method = "setup", at = @At("HEAD"), cancellable = true)
    private void p2s$orbit(BlockGetter level, Entity entity, boolean detachedView, boolean mirrored,
                           float partialTick, CallbackInfo info) {
        if (!OrbitCamera.active()) {
            return;
        }
        this.initialized = true;
        this.level = level;
        this.entity = entity;
        this.detached = true;
        this.mirror = mirrored;
        setRotation(OrbitCamera.yaw(), Mth.clamp(OrbitCamera.pitch(), -89f, 89f));
        setPosition(OrbitCamera.position());
        GlStateManager.rotatef(this.xRot, 1.0F, 0.0F, 0.0F);
        GlStateManager.rotatef(this.yRot + 180.0F, 0.0F, 1.0F, 0.0F);
        info.cancel();
    }

    @Inject(method = "setup", at = @At("TAIL"))
    private void p2s$playerViewOffset(BlockGetter level, Entity entity, boolean detachedView, boolean mirrored,
                                      float partialTick, CallbackInfo info) {
        if (OrbitCamera.active()) {
            return;
        }
        float yawOffset = P2SWorkbenchScreen.activePreviewYawOffset();
        float pitchOffset = P2SWorkbenchScreen.activePreviewPitchOffset();
        if (yawOffset != 0f || pitchOffset != 0f) {
            float oldX = this.xRot;
            float oldY = this.yRot;
            GlStateManager.rotatef(-(oldY + 180.0F), 0.0F, 1.0F, 0.0F);
            GlStateManager.rotatef(-oldX, 1.0F, 0.0F, 0.0F);
            setRotation(oldY - yawOffset, Mth.clamp(oldX + pitchOffset, -89f, 89f));
            GlStateManager.rotatef(this.xRot, 1.0F, 0.0F, 0.0F);
            GlStateManager.rotatef(this.yRot + 180.0F, 0.0F, 1.0F, 0.0F);
        }
    }
}
