package com.p2s.network;

public final class C2SSessionActionPayload implements P2SPacket {
    private final String action;
    private final String payload;

    public C2SSessionActionPayload(String action, String payload) {
        this.action = action;
        this.payload = payload;
    }

    @Override
    public void write(P2SPacketBuf buf) {
        buf.writeUtf(PacketTextSafety.clampUtf(action, 32), 32);
        buf.writeUtf(PacketTextSafety.clampUtf(payload, 65536), 65536);
    }

    public static C2SSessionActionPayload read(P2SPacketBuf buf) {
        return new C2SSessionActionPayload(buf.readUtf(32), buf.readUtf(65536));
    }

    public String action() {
        return action;
    }

    public String payload() {
        return payload;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof C2SSessionActionPayload)) return false;
        C2SSessionActionPayload other = (C2SSessionActionPayload) o;
        return java.util.Objects.equals(this.action, other.action) && java.util.Objects.equals(this.payload, other.payload);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(action, payload);
    }

    @Override
    public String toString() {
        return "C2SSessionActionPayload[action=" + this.action + ", payload=" + this.payload + "]";
    }
}
