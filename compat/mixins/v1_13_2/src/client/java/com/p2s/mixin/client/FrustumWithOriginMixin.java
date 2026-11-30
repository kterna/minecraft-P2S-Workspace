package com.p2s.mixin.client;

import com.p2s.preview.OrbitCamera;
import net.minecraft.client.render.FrustumWithOrigin;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps chunk frustum culling aligned with OrbitCamera in MC 1.13.2. */
@Mixin(FrustumWithOrigin.class)
public abstract class FrustumWithOriginMixin {
    @Shadow
    private double originX;

    @Shadow
    private double originY;

    @Shadow
    private double originZ;

    @Inject(method = "setOrigin(DDD)V", at = @At("HEAD"), cancellable = true)
    private void p2s$orbitOrigin(double x, double y, double z, CallbackInfo info) {
        if (!OrbitCamera.active()) {
            return;
        }
        Vec3 orbit = OrbitCamera.position();
        this.originX = orbit.x;
        this.originY = orbit.y;
        this.originZ = orbit.z;
        info.cancel();
    }
}
