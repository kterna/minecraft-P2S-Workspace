package com.p2s.compat;

import com.p2s.network.P2SNetworkPayloads;
import com.p2s.network.P2SPacket;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Server networking compat layer for MC 1.14-1.20.4 PacketByteBufs transport. */
public final class P2SServerNetworkCompat {
    private P2SServerNetworkCompat() {
    }

    public static void registerDisconnect(Consumer<ServerPlayer> onDisconnect) {
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> onDisconnect.accept(handler.player));
    }

    public static <T extends P2SPacket> void registerReceiver(Class<T> type, BiConsumer<T, ServerPlayer> handler) {
        P2SNetworkPayloads.Entry<T> entry = P2SNetworkPayloads.entryFor(type);
        ServerPlayNetworking.registerGlobalReceiver(entry.channel(), (server, player, networkHandler, buf, responseSender) -> {
            T packet = entry.decode(buf);
            handler.accept(packet, player);
        });
    }

    public static void sendToClient(ServerPlayer player, P2SPacket packet) {
        if (player == null || packet == null) {
            return;
        }
        net.minecraft.resources.ResourceLocation channel = P2SNetworkPayloads.channelFor(packet);
        if (ServerPlayNetworking.canSend(player, channel)) {
            ServerPlayNetworking.send(player, channel, P2SNetworkPayloads.encode(packet));
        }
    }
}
