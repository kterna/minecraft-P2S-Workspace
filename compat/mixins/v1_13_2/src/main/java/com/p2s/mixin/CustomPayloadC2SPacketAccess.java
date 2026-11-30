package com.p2s.mixin;

import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.packet.c2s.play.CustomPayloadC2SPacket;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Exposes CustomPayloadC2SPacket channel and data fields in MC 1.13.2. */
@Mixin(CustomPayloadC2SPacket.class)
public interface CustomPayloadC2SPacketAccess {
    @Accessor("channel")
    Identifier p2s$channel();

    @Accessor("data")
    PacketByteBuf p2s$data();
}
