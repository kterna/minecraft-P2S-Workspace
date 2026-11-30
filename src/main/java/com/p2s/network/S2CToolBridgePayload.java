package com.p2s.network;

public final class S2CToolBridgePayload implements P2SPacket {
    private final String requestId;
    private final boolean ok;
    private final String responseJson;
    private final String error;

    public S2CToolBridgePayload(String requestId, boolean ok, String responseJson, String error) {
        this.requestId = requestId;
        this.ok = ok;
        this.responseJson = responseJson;
        this.error = error;
    }

    public static final int MAX_RESPONSE_CHARS = 262_144;
    public static final int SAFE_PACKET_JSON_CHARS = 12_000;
    public static final int SAFE_PACKET_JSON_BYTES = 24_000;

    @Override
    public void write(P2SPacketBuf buf) {
        buf.writeUtf(PacketTextSafety.clampUtf(requestId, 128), 128);
        buf.writeBoolean(ok);
        buf.writeUtf(PacketTextSafety.clampUtf(responseJson, MAX_RESPONSE_CHARS), MAX_RESPONSE_CHARS);
        buf.writeUtf(PacketTextSafety.clampUtf(error, 4096), 4096);
    }

    public static S2CToolBridgePayload read(P2SPacketBuf buf) {
        return new S2CToolBridgePayload(
                buf.readUtf(128),
                buf.readBoolean(),
                buf.readUtf(MAX_RESPONSE_CHARS),
                buf.readUtf(4096)
        );
    }

    public String requestId() {
        return requestId;
    }

    public boolean ok() {
        return ok;
    }

    public String responseJson() {
        return responseJson;
    }

    public String error() {
        return error;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof S2CToolBridgePayload)) return false;
        S2CToolBridgePayload other = (S2CToolBridgePayload) o;
        return java.util.Objects.equals(this.requestId, other.requestId) && this.ok == other.ok && java.util.Objects.equals(this.responseJson, other.responseJson) && java.util.Objects.equals(this.error, other.error);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(requestId, ok, responseJson, error);
    }

    @Override
    public String toString() {
        return "S2CToolBridgePayload[requestId=" + this.requestId + ", ok=" + this.ok + ", responseJson=" + this.responseJson + ", error=" + this.error + "]";
    }
}
