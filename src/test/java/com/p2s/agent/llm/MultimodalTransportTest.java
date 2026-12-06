package com.p2s.agent.llm;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.p2s.P2SBackport;
import com.p2s.agent.core.AgentMessage;
import com.p2s.agent.core.StreamFunction;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MultimodalTransportTest {
    private static final String TINY_B64 = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+X2dIAAAAASUVORK5CYII=";

    @AfterEach
    void resetResolver() {
        ImagePayloadResolver.setLoader(null);
    }

    private static AgentMessage.ImageRef ref(String id) {
        return new AgentMessage.ImageRef(id, "image/png", 64, 64, 128, "paste", "", "");
    }

    private static LlmRequestConfig cfg(LlmApi api) {
        return new LlmRequestConfig.Builder()
                .api(api)
                .apiUrl("https://example.invalid/v1")
                .apiKey("fixture")
                .model("demo")
                .build();
    }

    @Test
    void codecPersistsMetadataWithoutBase64AndRestoresRefs() {
        AgentMessage.ImageRef withB64 = ref("img_abc").withBase64(TINY_B64);
        AgentMessage.User user = AgentMessage.User.of("build this", P2SBackport.listOf(withB64));
        AgentMessage.Assistant call = new AgentMessage.Assistant(
                "", "", P2SBackport.listOf(AgentMessage.ToolCall.valid("c1", "generate_reference_image", "{}", new JsonObject())),
                AgentMessage.StopReason.TOOL_USE, "", 1L, null, null);
        AgentMessage.ToolResult toolRes = new AgentMessage.ToolResult(
                "c1", "generate_reference_image", new JsonObject(), false, 2L, P2SBackport.listOf(ref("img_gen").withBase64(TINY_B64)));

        List<JsonObject> wire = OpenAiMessageCodec.toWire("sys", P2SBackport.listOf(user, call, toolRes));
        for (JsonObject entry : wire) {
            assertFalse(entry.toString().contains(TINY_B64), "Session JSON must never persist base64");
        }
        OpenAiMessageCodec.Decoded decoded = OpenAiMessageCodec.fromWire(wire);
        assertEquals(3, decoded.messages().size());
        AgentMessage.User restoredUser = (AgentMessage.User) decoded.messages().get(0);
        assertEquals(1, restoredUser.images().size());
        assertEquals("img_abc", restoredUser.images().get(0).id());
        assertEquals("", restoredUser.images().get(0).base64());

        AgentMessage.ToolResult restoredTool = (AgentMessage.ToolResult) decoded.messages().get(2);
        assertEquals(1, restoredTool.images().size());
        assertEquals("img_gen", restoredTool.images().get(0).id());
        assertEquals("", restoredTool.images().get(0).base64());

        for (JsonObject entry : wire) {
            assertFalse(OpenAiMessageCodec.withoutExtensions(entry).has(OpenAiMessageCodec.IMAGES_KEY));
        }
    }

    @Test
    void allFourProtocolsEncodeUserAndToolImages() {
        ImagePayloadResolver.setLoader(id -> TINY_B64);
        AgentMessage.User user = AgentMessage.User.of("look", P2SBackport.listOf(ref("u1")));
        AgentMessage.Assistant call = new AgentMessage.Assistant(
                "", "", P2SBackport.listOf(AgentMessage.ToolCall.valid("call_1", "generate_reference_image", "{}", new JsonObject())),
                AgentMessage.StopReason.TOOL_USE, "", 1L, null, null);
        AgentMessage.ToolResult toolRes = new AgentMessage.ToolResult(
                "call_1", "generate_reference_image", Json.parseObject("{\"ok\":true}"), false, 2L, P2SBackport.listOf(ref("t1")));
        StreamFunction.Context ctx = new StreamFunction.Context("sys", P2SBackport.listOf(user, call, toolRes), P2SBackport.listOf());

        // 1) OpenAI Chat Completions
        JsonObject chatBody = LlmTransports.create(cfg(LlmApi.OPENAI_COMPLETIONS)).requestBody(ctx, cfg(LlmApi.OPENAI_COMPLETIONS));
        JsonArray chatMsgs = chatBody.getAsJsonArray("messages");
        assertTrue(chatMsgs.get(1).getAsJsonObject().get("content").isJsonArray());
        assertTrue(chatMsgs.get(1).toString().contains("image_url"));
        assertTrue(chatMsgs.get(1).toString().contains(TINY_B64));
        // Synthetic user visual bridge follows tool message
        JsonObject bridge = chatMsgs.get(chatMsgs.size() - 1).getAsJsonObject();
        assertEquals("user", bridge.get("role").getAsString());
        assertTrue(bridge.toString().contains(TINY_B64));

        // 2) OpenAI Responses
        JsonObject respBody = LlmTransports.create(cfg(LlmApi.OPENAI_RESPONSES)).requestBody(ctx, cfg(LlmApi.OPENAI_RESPONSES));
        assertTrue(respBody.toString().contains("input_image"));
        assertTrue(respBody.toString().contains("data:image/png;base64," + TINY_B64));

        // 3) Anthropic Messages
        JsonObject anthBody = LlmTransports.create(cfg(LlmApi.ANTHROPIC_MESSAGES)).requestBody(ctx, cfg(LlmApi.ANTHROPIC_MESSAGES));
        JsonArray anthMsgs = anthBody.getAsJsonArray("messages");
        assertTrue(anthMsgs.get(0).toString().contains("\"type\":\"image\""));
        assertTrue(anthMsgs.get(2).toString().contains("\"type\":\"tool_result\""));
        assertTrue(anthMsgs.get(2).toString().contains("\"data\":\"" + TINY_B64 + "\""));

        // 4) Google Gemini
        JsonObject gemBody = LlmTransports.create(cfg(LlmApi.GOOGLE_GENERATIVE_AI)).requestBody(ctx, cfg(LlmApi.GOOGLE_GENERATIVE_AI));
        JsonArray contents = gemBody.getAsJsonArray("contents");
        assertTrue(contents.get(0).toString().contains("inlineData"));
        assertTrue(contents.get(2).toString().contains("functionResponse"));
        assertTrue(contents.get(2).toString().contains(TINY_B64));
    }

    private static String bodyWithImageTurns(int turns) {
        ImagePayloadResolver.setLoader(id -> "B64_" + id + "_");
        List<AgentMessage> msgs = new ArrayList<>();
        for (int i = 1; i <= turns; i++) {
            msgs.add(AgentMessage.User.of("turn " + i, P2SBackport.listOf(ref("img_" + i))));
            msgs.add(new AgentMessage.Assistant("ack " + i, "", P2SBackport.listOf(),
                    AgentMessage.StopReason.STOP, "", i, null, null));
        }
        StreamFunction.Context ctx = new StreamFunction.Context("sys", msgs, P2SBackport.listOf());
        return LlmTransports.create(cfg(LlmApi.OPENAI_COMPLETIONS)).requestBody(ctx, cfg(LlmApi.OPENAI_COMPLETIONS)).toString();
    }

    @Test
    void historyImagesStayInContextSoTheCachedPrefixIsStable() {
        String json = bodyWithImageTurns(20);
        for (int i = 1; i <= 20; i++) {
            assertTrue(json.contains("B64_img_" + i + "_"), "image " + i + " must still be sent");
        }
        // Adding images below the backstop never rewrites an earlier message.
        String next = bodyWithImageTurns(29);
        for (int i = 1; i <= 29; i++) {
            assertTrue(next.contains("B64_img_" + i + "_"), "image " + i + " must still be sent");
        }
    }

    @Test
    void backstopDegradesOldestImagesInBatches() {
        String json = bodyWithImageTurns(30);
        for (int i = 1; i <= 10; i++) {
            assertFalse(json.contains("B64_img_" + i + "_"), "image " + i + " should degrade as one batch");
        }
        assertTrue(json.contains("[Image #img_1 64x64]"), "Degraded image should retain ID/dimension placeholder");
        for (int i = 11; i <= 30; i++) {
            assertTrue(json.contains("B64_img_" + i + "_"));
        }
    }

    @Test
    void byteBackstopKeepsOnlyTheNewestTwoBucketsAndMovesRarely() {
        long mb = 1024 * 1024;
        // 1 MB screenshots: buckets of 2 MB hold two each.
        java.util.function.IntFunction<List<AgentMessage>> history = n -> {
            List<AgentMessage> out = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                out.add(AgentMessage.User.of("shot " + i, P2SBackport.listOf(
                        new AgentMessage.ImageRef("img_" + i, "image/jpeg", 1400, 1050, mb, "agent", "", ""))));
            }
            return out;
        };
        assertEquals(4, TransportSupport.activeImageMessageIndices(history.apply(4)).size(), "4 MB fits two buckets");
        java.util.Set<Integer> five = TransportSupport.activeImageMessageIndices(history.apply(5));
        assertEquals(3, five.size());
        assertFalse(five.contains(0));
        assertFalse(five.contains(1));
        // The sixth screenshot lands in the same bucket, so the cut does not move (cached prefix kept).
        java.util.Set<Integer> six = TransportSupport.activeImageMessageIndices(history.apply(6));
        assertEquals(4, six.size());
        assertFalse(six.contains(1));
        assertTrue(six.contains(2));
    }
}
