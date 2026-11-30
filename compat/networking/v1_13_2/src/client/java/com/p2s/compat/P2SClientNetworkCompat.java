package com.p2s.compat;

import com.p2s.network.P2SNetworkPayloads;
import com.p2s.network.P2SPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.packet.c2s.play.CustomPayloadC2SPacket;
import net.minecraft.util.Identifier;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/** Client networking compat layer for MC 1.13.2 (pure Mixin CustomPayload transport). */
public final class P2SClientNetworkCompat {
    private static final Map<Identifier, HandlerBinding<?>> RECEIVERS = new ConcurrentHashMap<>();

    private static final class HandlerBinding<T extends P2SPacket> {
        final P2SNetworkPayloads.Entry<T> entry;
        final BiConsumer<T, Minecraft> handler;

        HandlerBinding(P2SNetworkPayloads.Entry<T> entry, BiConsumer<T, Minecraft> handler) {
            this.entry = entry;
            this.handler = handler;
        }

        void dispatch(PacketByteBuf buf, Minecraft client) {
            T packet = entry.decode(buf);
            handler.accept(packet, client);
        }
    }

    private P2SClientNetworkCompat() {
    }

    public static <T extends P2SPacket> void registerReceiver(Class<T> type, BiConsumer<T, Minecraft> handler) {
        P2SNetworkPayloads.Entry<T> entry = P2SNetworkPayloads.entryFor(type);
        RECEIVERS.put(entry.channel(), new HandlerBinding<>(entry, handler));
    }

    public static boolean handleCustomPayload(Minecraft client, Identifier channel, PacketByteBuf buf) {
        if (client == null || channel == null || buf == null) {
            return false;
        }
        HandlerBinding<?> binding = RECEIVERS.get(channel);
        if (binding == null) {
            return false;
        }
        binding.dispatch(buf, client);
        return true;
    }

    public static boolean canSend(Class<? extends P2SPacket> type) {
        Minecraft client = Minecraft.getInstance();
        return client != null && client.getConnection() != null;
    }

    public static void send(P2SPacket packet) {
        if (packet == null) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        if (client != null && client.getConnection() != null) {
            client.getConnection().sendPacket(new CustomPayloadC2SPacket(
                    P2SNetworkPayloads.channelFor(packet),
                    P2SNetworkPayloads.encode(packet)
            ));
        }
    }
}
