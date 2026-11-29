package com.p2s.mixin.client;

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
    private boolean detached;

    @Shadow
    protected abstract void setRotation(float yaw, float pitch);

    @Shadow
    protected abstract void setPosition(Vec3 pos);

    @Inject(method = "setup", at = @At("TAIL"))
    private void p2s$orbit(BlockGetter level, Entity entity, boolean detachedView, boolean mirrored,
                           float partialTick, CallbackInfo info) {
        float yawOffset = P2SWorkbenchScreen.activePreviewYawOffset();
        float pitchOffset = P2SWorkbenchScreen.activePreviewPitchOffset();
        if (OrbitCamera.active()) {
            setRotation(OrbitCamera.yaw() - yawOffset, Mth.clamp(OrbitCamera.pitch() + pitchOffset, -89f, 89f));
            setPosition(OrbitCamera.position());
            // Render the player's body and hide the first-person hand.
            detached = true;
        } else if (yawOffset != 0f || pitchOffset != 0f) {
            Camera self = (Camera) (Object) this;
            setRotation(self.getYRot() - yawOffset, Mth.clamp(self.getXRot() + pitchOffset, -89f, 89f));
        }
    }
}
