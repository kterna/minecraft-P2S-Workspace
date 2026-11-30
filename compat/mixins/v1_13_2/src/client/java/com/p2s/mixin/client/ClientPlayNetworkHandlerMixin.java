package com.p2s.mixin.client;

import com.p2s.compat.P2SClientLifecycleCompat;
import com.p2s.compat.P2SClientNetworkCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.packet.s2c.play.CustomPayloadS2CPacket;
import net.minecraft.network.packet.s2c.play.GameJoinS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Fires join/disconnect lifecycle events and handles S2C custom payloads in MC 1.13.2. */
@Mixin(ClientPacketListener.class)
public abstract class ClientPlayNetworkHandlerMixin {
    @Shadow
    private Minecraft client;

    @Inject(method = "onGameJoin", at = @At("RETURN"))
    private void p2s$onGameJoin(GameJoinS2CPacket packet, CallbackInfo info) {
        P2SClientLifecycleCompat.fireJoin(this.client);
    }

    @Inject(method = "onDisconnected", at = @At("HEAD"))
    private void p2s$onDisconnected(Component reason, CallbackInfo info) {
        P2SClientLifecycleCompat.fireDisconnect(this.client);
    }

    @Inject(method = "onCustomPayload", at = @At("HEAD"), cancellable = true)
    private void p2s$onCustomPayload(CustomPayloadS2CPacket packet, CallbackInfo info) {
        if (P2SClientNetworkCompat.handleCustomPayload(this.client, packet.getChannel(), packet.getData())) {
            info.cancel();
        }
    }
}
