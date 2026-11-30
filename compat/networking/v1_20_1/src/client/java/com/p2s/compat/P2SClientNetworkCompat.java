package com.p2s.compat;

import com.p2s.network.P2SNetworkPayloads;
import com.p2s.network.P2SPacket;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;

import java.util.function.BiConsumer;

/** Client networking compat layer for MC 1.14-1.20.4 PacketByteBufs transport. */
public final class P2SClientNetworkCompat {
    private P2SClientNetworkCompat() {
    }

    public static <T extends P2SPacket> void registerReceiver(Class<T> type, BiConsumer<T, Minecraft> handler) {
        P2SNetworkPayloads.Entry<T> entry = P2SNetworkPayloads.entryFor(type);
        ClientPlayNetworking.registerGlobalReceiver(entry.channel(), (client, networkHandler, buf, responseSender) -> {
            T packet = entry.decode(buf);
            handler.accept(packet, client);
        });
    }

    public static boolean canSend(Class<? extends P2SPacket> type) {
        return ClientPlayNetworking.canSend(P2SNetworkPayloads.entryFor(type).channel());
    }

    public static void send(P2SPacket packet) {
        if (packet != null) {
            ClientPlayNetworking.send(P2SNetworkPayloads.channelFor(packet), P2SNetworkPayloads.encode(packet));
        }
    }
}
