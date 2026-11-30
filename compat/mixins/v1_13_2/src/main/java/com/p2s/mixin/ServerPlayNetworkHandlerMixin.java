package com.p2s.mixin;

import com.p2s.compat.P2SServerNetworkCompat;
import net.minecraft.network.chat.Component;
import net.minecraft.network.packet.c2s.play.CustomPayloadC2SPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerPlayNetworkHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Dispatches C2S custom payloads and player disconnect callbacks in MC 1.13.2 (no fabric-networking). */
@Mixin(ServerPlayNetworkHandler.class)
public abstract class ServerPlayNetworkHandlerMixin {
    @Shadow
    public ServerPlayer player;

    @Inject(method = "onCustomPayload", at = @At("HEAD"), cancellable = true)
    private void p2s$onCustomPayload(CustomPayloadC2SPacket packet, CallbackInfo info) {
        CustomPayloadC2SPacketAccess access = (CustomPayloadC2SPacketAccess) packet;
        if (P2SServerNetworkCompat.handleCustomPayload(this.player, access.p2s$channel(), access.p2s$data())) {
            info.cancel();
        }
    }

    @Inject(method = "onDisconnected", at = @At("HEAD"))
    private void p2s$onDisconnected(Component reason, CallbackInfo info) {
        P2SServerNetworkCompat.fireDisconnect(this.player);
    }
}
