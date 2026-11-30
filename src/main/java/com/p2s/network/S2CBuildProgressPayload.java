package com.p2s.network;

public final class S2CBuildProgressPayload implements P2SPacket {
    private final String phase;
    private final String currentPart;
    private final int progress;
    private final int blocksPlaced;

    public S2CBuildProgressPayload(String phase, String currentPart, int progress, int blocksPlaced) {
        this.phase = phase;
        this.currentPart = currentPart;
        this.progress = progress;
        this.blocksPlaced = blocksPlaced;
    }

    @Override
    public void write(P2SPacketBuf buf) {
        buf.writeUtf(PacketTextSafety.clampUtf(phase, 32), 32);
        buf.writeUtf(PacketTextSafety.clampUtf(currentPart, 64), 64);
        buf.writeVarInt(progress);
        buf.writeVarInt(blocksPlaced);
    }

    public static S2CBuildProgressPayload read(P2SPacketBuf buf) {
        return new S2CBuildProgressPayload(
                buf.readUtf(32),
                buf.readUtf(64),
                buf.readVarInt(),
                buf.readVarInt()
        );
    }

    public String phase() {
        return phase;
    }

    public String currentPart() {
        return currentPart;
    }

    public int progress() {
        return progress;
    }

    public int blocksPlaced() {
        return blocksPlaced;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof S2CBuildProgressPayload)) return false;
        S2CBuildProgressPayload other = (S2CBuildProgressPayload) o;
        return java.util.Objects.equals(this.phase, other.phase) && java.util.Objects.equals(this.currentPart, other.currentPart) && this.progress == other.progress && this.blocksPlaced == other.blocksPlaced;
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(phase, currentPart, progress, blocksPlaced);
    }

    @Override
    public String toString() {
        return "S2CBuildProgressPayload[phase=" + this.phase + ", currentPart=" + this.currentPart + ", progress=" + this.progress + ", blocksPlaced=" + this.blocksPlaced + "]";
    }
}
