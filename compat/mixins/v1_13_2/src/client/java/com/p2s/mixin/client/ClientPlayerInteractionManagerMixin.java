package com.p2s.mixin.client;

import com.p2s.compat.P2SClientLifecycleCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Dispatches block left/right click selection callbacks in MC 1.13.2 without fabric-events-interaction. */
@Mixin(ClientPlayerInteractionManager.class)
public abstract class ClientPlayerInteractionManagerMixin {
    @Shadow
    @Final
    private Minecraft client;

    @Inject(method = "attackBlock", at = @At("HEAD"), cancellable = true)
    private void p2s$attackBlock(BlockPos pos, Direction direction, CallbackInfoReturnable<Boolean> cir) {
        if (this.client != null && P2SClientLifecycleCompat.fireAttackBlock((Player) (Object) this.client.player, pos)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "method_2896", at = @At("HEAD"), cancellable = true)
    private void p2s$interactBlock(
            ClientPlayerEntity player,
            ClientWorld world,
            BlockPos pos,
            Direction direction,
            Vec3 hitVec,
            Hand hand,
            CallbackInfoReturnable<ActionResult> cir
    ) {
        if (P2SClientLifecycleCompat.fireUseBlock((Player) (Object) player, pos)) {
            cir.setReturnValue(ActionResult.SUCCESS);
        }
    }
}
