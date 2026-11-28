package com.p2s.network;

import net.minecraft.core.BlockPos;

public final class C2SSetSelectionPayload implements P2SPacket {
    private final int pointIndex;
    private final BlockPos pos;

    public C2SSetSelectionPayload(int pointIndex, BlockPos pos) {
        this.pointIndex = pointIndex;
        this.pos = pos;
    }

    @Override
    public void write(P2SPacketBuf buf) {
        buf.writeVarInt(pointIndex);
        buf.writeBlockPos(pos);
    }

    public static C2SSetSelectionPayload read(P2SPacketBuf buf) {
        return new C2SSetSelectionPayload(buf.readVarInt(), buf.readBlockPos());
    }

    public int pointIndex() {
        return pointIndex;
    }

    public BlockPos pos() {
        return pos;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof C2SSetSelectionPayload)) return false;
        C2SSetSelectionPayload other = (C2SSetSelectionPayload) o;
        return this.pointIndex == other.pointIndex && java.util.Objects.equals(this.pos, other.pos);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(pointIndex, pos);
    }

    @Override
    public String toString() {
        return "C2SSetSelectionPayload[pointIndex=" + this.pointIndex + ", pos=" + this.pos + "]";
    }
}
