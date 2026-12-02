package com.p2s.network;

import com.google.gson.JsonObject;
import com.p2s.BridgeDownloads;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PacketBridgeSafetyTest {
    @Test
    void clampUtfRespectsBothCharAndUtf8ByteLimitsAndSurrogates() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 60; i++) {
            sb.append("中🏠"); // 1 char (3 bytes) + 2 chars (4 bytes)
        }
        String input = sb.toString();
        String clamped = PacketTextSafety.clampUtf(input, 30);
        assertTrue(clamped.length() <= 30);
        assertTrue(clamped.getBytes(StandardCharsets.UTF_8).length <= 30 * 3);
        assertEquals(clamped.getBytes(StandardCharsets.UTF_8).length, PacketTextSafety.utf8Length(clamped));
        // Must not leave an unpaired high surrogate at the end.
        char last = clamped.charAt(clamped.length() - 1);
        assertFalse(Character.isHighSurrogate(last));
    }

    @Test
    void splitUtfChunksReassemblesLargeMultiByteJsonWithinPacketBounds() {
        StringBuilder large = new StringBuilder("{\"data\":\"");
        for (int i = 0; i < 60_000; i++) {
            large.append(i % 10 == 0 ? "墙\n" : "a\"b");
        }
        large.append("\"}");
        String original = large.toString();

        List<String> chunks = PacketTextSafety.splitUtfChunks(
                original, BridgeDownloads.CHUNK_RAW_CHARS, BridgeDownloads.CHUNK_RAW_BYTES);
        assertTrue(chunks.size() > 1);
        for (String chunk : chunks) {
            assertTrue(chunk.length() <= BridgeDownloads.CHUNK_RAW_CHARS);
            assertTrue(chunk.getBytes(StandardCharsets.UTF_8).length <= BridgeDownloads.CHUNK_RAW_BYTES);
            String envelope = BridgeDownloads.buildChunkEnvelope("dl-test", 0, chunks.size(), chunk).toString();
            assertTrue(envelope.getBytes(StandardCharsets.UTF_8).length < 30_000,
                    "Even worst-case escaped envelope must stay well below 32 KB limit");
        }

        for (int i = 0; i < chunks.size(); i++) {
            BridgeDownloads.accept(BridgeDownloads.buildChunkEnvelope("dl-test", i, chunks.size(), chunks.get(i)).toString());
        }
        JsonObject ref = BridgeDownloads.buildReference("dl-test");
        String downloadId = BridgeDownloads.reference(ref);
        assertEquals("dl-test", downloadId);
        assertEquals(original, BridgeDownloads.take(downloadId));
        assertNull(BridgeDownloads.take("dl-test"), "Download must be single-use");
    }

    @Test
    void bridgeDownloadsRejectsIncompleteUploadCleanly() {
        BridgeDownloads.accept(BridgeDownloads.buildChunkEnvelope("dl-missing", 0, 2, "abc").toString());
        assertNull(BridgeDownloads.take("dl-missing"));
        BridgeDownloads.clear();
    }

    @Test
    void s2cToolBridgePayloadClampsOversizedFieldsBeforeWrite() {
        StringBuilder huge = new StringBuilder();
        for (int i = 0; i < S2CToolBridgePayload.MAX_RESPONSE_CHARS + 500; i++) {
            huge.append('x');
        }
        StringBuilder longError = new StringBuilder();
        for (int i = 0; i < 5000; i++) {
            longError.append('e');
        }
        StringBuilder longReq = new StringBuilder();
        for (int i = 0; i < 200; i++) {
            longReq.append('r');
        }
        S2CToolBridgePayload payload = new S2CToolBridgePayload(
                longReq.toString(), false, huge.toString(), longError.toString());

        RecordingBuf buf = new RecordingBuf();
        payload.write(buf);

        assertEquals(128, buf.strings.get(0).length());
        assertEquals(S2CToolBridgePayload.MAX_RESPONSE_CHARS, buf.strings.get(1).length());
        assertEquals(4096, buf.strings.get(2).length());
        assertTrue(buf.maxLengths.stream().allMatch(Boolean::booleanValue));
    }

    @Test
    void c2sPayloadsClampOversizedAndMultibyteFieldsBeforeWrite() {
        StringBuilder multibyte = new StringBuilder();
        for (int i = 0; i < 40_000; i++) {
            multibyte.append("墙");
        }
        StringBuilder oversizedAction = new StringBuilder();
        for (int i = 0; i < 64; i++) {
            oversizedAction.append("中");
        }
        RecordingBuf actionBuf = new RecordingBuf();
        String multibyteStr = multibyte.toString();
        new C2SSessionActionPayload(oversizedAction.toString(), multibyteStr).write(actionBuf);
        assertEquals(32, actionBuf.strings.get(0).length());
        assertTrue(actionBuf.strings.get(1).length() <= 32767, "C2SSessionActionPayload wire string must stay <= 32767");
        assertTrue(actionBuf.maxLengths.stream().allMatch(Boolean::booleanValue));
        assertTrue(actionBuf.allWithin32767());
        C2SSessionActionPayload roundTrippedAction = C2SSessionActionPayload.read(actionBuf.forRead());
        assertEquals(multibyteStr, roundTrippedAction.payload());

        RecordingBuf bridgeBuf = new RecordingBuf();
        new C2SToolBridgePayload(multibyte.substring(0, 200), multibyte.substring(0, 200), multibyteStr)
                .write(bridgeBuf);
        assertEquals(128, bridgeBuf.strings.get(0).length());
        assertEquals(128, bridgeBuf.strings.get(1).length());
        assertEquals(32767, bridgeBuf.strings.get(2).length());
        assertTrue(bridgeBuf.maxLengths.stream().allMatch(Boolean::booleanValue));
        assertTrue(bridgeBuf.allWithin32767());
    }

    @Test
    void s2cSessionSyncCompressesLargeWorkspaceTomlWithin32767WireLimit() {
        StringBuilder toml = new StringBuilder("[structure]\nname = \"cottage\"\n");
        for (int i = 0; i < 900; i++) {
            toml.append("[[parts.wall_").append(i).append(".ops]]\n")
                    .append("op = \"box\"\nblock = \"minecraft:spruce_planks\"\n")
                    .append("from = [0, 0, ").append(i).append("]\nto = [4, 3, ").append(i).append("]\n");
        }
        String largeToml = toml.toString();
        assertTrue(largeToml.length() > 42_000, "Test TOML must reproduce >42k char payload");

        S2CSessionSyncPayload original = new S2CSessionSyncPayload(
                true, true, "sess-1", "proj-1", "Cottage", "desc",
                10, 64, -20, true, 26, 31, 52, "main.toml", 12, 4200,
                "parts", "summary", "IDLE", "rev-30",
                false, "", "", "", 0,
                "[]", largeToml, "[{\"path\":\"main.toml\"}]"
        );

        RecordingBuf buf = new RecordingBuf();
        original.write(buf);
        assertTrue(buf.maxLengths.stream().allMatch(Boolean::booleanValue));
        assertTrue(buf.allWithin32767(), "Every wire string in S2CSessionSyncPayload must be <= 32767 chars");

        S2CSessionSyncPayload decoded = S2CSessionSyncPayload.read(buf.forRead());
        assertEquals(largeToml, decoded.currentWorkspaceToml());
        assertEquals("main.toml", decoded.selectedWorkspacePath());
        assertEquals("[{\"path\":\"main.toml\"}]", decoded.workspaceFilesJson());
    }

    private static final class RecordingBuf implements P2SPacketBuf {
        final List<Boolean> booleans = new ArrayList<>();
        final List<Integer> ints = new ArrayList<>();
        final List<Integer> varInts = new ArrayList<>();
        final List<String> strings = new ArrayList<>();
        final List<Integer> declaredMaxLengths = new ArrayList<>();
        final List<Boolean> maxLengths = new ArrayList<>();

        boolean allWithin32767() {
            for (int i = 0; i < strings.size(); i++) {
                String s = strings.get(i);
                int max = declaredMaxLengths.get(i);
                if (max > 32767 || s.length() > 32767 || s.getBytes(StandardCharsets.UTF_8).length > 32767 * 3) {
                    return false;
                }
            }
            return true;
        }

        P2SPacketBuf forRead() {
            return new P2SPacketBuf() {
                int bi, ii, vi, si;
                @Override public void writeBoolean(boolean value) {}
                @Override public boolean readBoolean() { return booleans.get(bi++); }
                @Override public void writeInt(int value) {}
                @Override public int readInt() { return ints.get(ii++); }
                @Override public void writeVarInt(int value) {}
                @Override public int readVarInt() { return varInts.get(vi++); }
                @Override public void writeUtf(String value, int maxLength) {}
                @Override public String readUtf(int maxLength) {
                    String s = strings.get(si++);
                    assertTrue(maxLength <= 32767, "readUtf maxLength must be <= 32767");
                    assertTrue(s.length() <= maxLength, "readUtf string exceeded maxLength");
                    return s;
                }
                @Override public void writeBlockPos(BlockPos pos) {}
                @Override public BlockPos readBlockPos() { return BlockPos.ZERO; }
            };
        }

        @Override public void writeBoolean(boolean value) { booleans.add(value); }
        @Override public boolean readBoolean() { return false; }
        @Override public void writeInt(int value) { ints.add(value); }
        @Override public int readInt() { return 0; }
        @Override public void writeVarInt(int value) { varInts.add(value); }
        @Override public int readVarInt() { return 0; }
        @Override public void writeUtf(String value, int maxLength) {
            strings.add(value);
            declaredMaxLengths.add(maxLength);
            maxLengths.add(value.length() <= maxLength
                    && value.getBytes(StandardCharsets.UTF_8).length <= maxLength * 3);
        }
        @Override public String readUtf(int maxLength) { return ""; }
        @Override public void writeBlockPos(BlockPos pos) {}
        @Override public BlockPos readBlockPos() { return BlockPos.ZERO; }
    }
}
