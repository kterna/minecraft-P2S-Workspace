package com.p2s.agent.llm;

import com.google.gson.JsonObject;
import com.p2s.agent.core.AgentMessage;
import com.p2s.agent.core.AgentMessage.StopReason;
import com.p2s.agent.core.AssistantMessageEvent;
import com.p2s.agent.core.StreamFunction;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class OpenAiChatCompletionsTest {
    private final List<AssistantMessageEvent> events = new ArrayList<>();

    private static String chunk(String deltaJson, String finish) {
        return "data: {\"choices\":[{\"index\":0,\"delta\":" + deltaJson
                + (finish == null ? "" : ",\"finish_reason\":\"" + finish + "\"") + "}]}\r\n\r\n";
    }

    @Test
    void assemblesTextReasoningAndFragmentedToolCalls() throws Exception {
        String body = ": ping\n\n"
                + chunk("{\"reasoning_content\":\"plan \"}", null)
                + chunk("{\"content\":\"Let me \"}", null)
                + chunk("{\"content\":\"check.\"}", null)
                + chunk("{\"tool_calls\":[{\"index\":0,\"id\":\"call_1\",\"type\":\"function\",\"function\":{\"name\":\"read_workspace_file\",\"arguments\":\"{\\\"pa\"}}]}", null)
                + chunk("{\"tool_calls\":[{\"index\":0,\"function\":{\"arguments\":\"th\\\":\\\"a.toml\\\"}\"}}]}", null)
                + chunk("{\"tool_calls\":[{\"index\":1,\"id\":\"call_2\",\"function\":{\"name\":\"get_project_state\",\"arguments\":\"\"}}]}", null)
                + chunk("{}", "tool_calls")
                + "data: [DONE]\n\n";
        AgentMessage.Assistant message = OpenAiChatCompletions.parseStream(body, events::add);

        assertEquals(StopReason.TOOL_USE, message.stopReason());
        assertEquals("Let me check.", message.text());
        assertEquals("plan ", message.thinking());
        assertEquals(2, message.toolCalls().size());
        AgentMessage.ToolCall first = message.toolCalls().get(0);
        assertEquals("call_1", first.id());
        assertTrue(first.hasValidArguments());
        assertEquals("a.toml", first.arguments().get("path").getAsString());
        assertTrue(message.toolCalls().get(1).hasValidArguments(), "Empty arguments mean {}");
        assertTrue(events.stream().anyMatch(e -> e instanceof AssistantMessageEvent.ThinkingDelta));
        assertEquals(2, events.stream().filter(e -> e instanceof AssistantMessageEvent.ToolCallStart).count());
    }

    @Test
    void streamCutBeforeCompletionNeverReturnsToolCalls() throws Exception {
        String body = chunk("{\"tool_calls\":[{\"index\":0,\"id\":\"c\",\"function\":{\"name\":\"propose_patch\",\"arguments\":\"{\\\"path\\\":\\\"a\"}}]}", null);
        AgentMessage.Assistant message = OpenAiChatCompletions.parseStream(body, events::add);
        assertEquals(StopReason.ERROR, message.stopReason());
        assertTrue(message.toolCalls().isEmpty());
        assertFalse(com.p2s.P2SBackport.isBlank(message.errorMessage()));
    }

    @Test
    void textOnlyStreamWithoutTerminatorIsKept() throws Exception {
        AgentMessage.Assistant message = OpenAiChatCompletions.parseStream(chunk("{\"content\":\"hi\"}", null), events::add);
        assertEquals(StopReason.STOP, message.stopReason());
        assertEquals("hi", message.text());
    }

    @Test
    void lengthLimitedToolCallsAreMarkedInvalidNotRepaired() throws Exception {
        String body = chunk("{\"tool_calls\":[{\"index\":0,\"id\":\"c\",\"function\":{\"name\":\"propose_patch\",\"arguments\":\"{}\"}}]}", "length");
        AgentMessage.Assistant message = OpenAiChatCompletions.parseStream(body, events::add);
        assertEquals(StopReason.LENGTH, message.stopReason());
        assertFalse(message.toolCalls().get(0).hasValidArguments());
    }

    @Test
    void malformedArgumentJsonIsInvalid() throws Exception {
        String body = chunk("{\"tool_calls\":[{\"index\":0,\"id\":\"c\",\"function\":{\"name\":\"propose_patch\",\"arguments\":\"{\\\"path\\\": }\"}}]}", "tool_calls");
        AgentMessage.ToolCall call = OpenAiChatCompletions.parseStream(body, events::add).toolCalls().get(0);
        assertFalse(call.hasValidArguments());
        assertNull(call.arguments());
    }

    @Test
    void providerErrorChunkAndMalformedChunks() throws Exception {
        String body = "data: {not json\n\n" + chunk("{\"content\":\"x\"}", null)
                + "data: {\"error\":{\"message\":\"rate limited\"}}\n\n";
        AgentMessage.Assistant message = OpenAiChatCompletions.parseStream(body, events::add);
        assertEquals(StopReason.ERROR, message.stopReason());
        assertTrue(message.errorMessage().contains("rate limited"));
    }

    @Test
    void parsesNonStreamingResponses() {
        String withTools = "{\"choices\":[{\"finish_reason\":\"tool_calls\",\"message\":{\"role\":\"assistant\",\"content\":null,"
                + "\"tool_calls\":[{\"id\":\"c1\",\"type\":\"function\",\"function\":{\"name\":\"read_skill\",\"arguments\":{\"id\":\"x\"}}}]}}]}";
        AgentMessage.Assistant message = OpenAiChatCompletions.parseResponse(withTools, events::add);
        assertEquals(StopReason.TOOL_USE, message.stopReason());
        assertEquals("x", message.toolCalls().get(0).arguments().get("id").getAsString());

        AgentMessage.Assistant empty = OpenAiChatCompletions.parseResponse(
                "{\"choices\":[{\"finish_reason\":\"stop\",\"message\":{\"content\":\"\"}}]}", events::add);
        assertEquals(StopReason.ERROR, empty.stopReason());
        assertEquals(StopReason.ERROR, OpenAiChatCompletions.parseResponse("<html>", events::add).stopReason());
    }

    @Test
    void requestBodyNeverEchoesBrokenArguments() {
        com.p2s.agent.core.AgentMessage.Assistant assistant = new AgentMessage.Assistant("", "", com.p2s.P2SBackport.listOf(AgentMessage.ToolCall.invalid("c", "propose_patch", "{\"path\":", "incomplete")),
                StopReason.TOOL_USE, "", 0L);
        com.p2s.agent.core.AgentMessage.ToolResult result = new AgentMessage.ToolResult("c", "propose_patch", new JsonObject(), true, 0L);
        JsonObject body = OpenAiChatCompletions.buildRequestBody(
                new StreamFunction.Context("sys", com.p2s.P2SBackport.listOf(AgentMessage.User.of("hi"), assistant, result), com.p2s.P2SBackport.listOf()),
                "m", true, true);
        com.google.gson.JsonArray messages = body.getAsJsonArray("messages");
        assertEquals("system", messages.get(0).getAsJsonObject().get("role").getAsString());
        String echoed = messages.get(2).getAsJsonObject().getAsJsonArray("tool_calls").get(0).getAsJsonObject()
                .getAsJsonObject("function").get("arguments").getAsString();
        assertEquals("{}", echoed);
        assertFalse(body.has("tools"), "No tools advertised when the context has none");
    }

    @Test
    void optionalParametersAreOnlySentWhenConfigured() {
        com.p2s.agent.core.StreamFunction.Context context = new StreamFunction.Context("sys", com.p2s.P2SBackport.listOf(AgentMessage.User.of("hi")), com.p2s.P2SBackport.listOf());
        JsonObject plain = OpenAiChatCompletions.buildRequestBody(context,
                new LlmRequestConfig("https://gw.example/v1/chat/completions", "k", "m", 30, true, true));
        assertFalse(plain.has("temperature"), "temperature must not be hard-coded");
        assertFalse(plain.has("max_tokens"));
        assertFalse(plain.has("max_completion_tokens"));
        assertEquals(com.p2s.P2SBackport.setOf("model", "messages", "stream"), plain.keySet());

        JsonObject gateway = OpenAiChatCompletions.buildRequestBody(context,
                new LlmRequestConfig("https://gw.example/v1/chat/completions", "k", "m", 30, true, false, 0.2, 4096));
        assertEquals(0.2, gateway.get("temperature").getAsDouble());
        assertEquals(4096, gateway.get("max_tokens").getAsInt());
        assertFalse(gateway.has("stream"));

        JsonObject openai = OpenAiChatCompletions.buildRequestBody(context,
                new LlmRequestConfig("https://api.openai.com/v1/chat/completions", "k", "m", 30, true, false, null, 2048));
        assertEquals(2048, openai.get("max_completion_tokens").getAsInt());
        assertFalse(openai.has("max_tokens"));
        assertFalse(openai.has("temperature"));
    }

    @Test
    void completionBodyHasNoHardCodedTemperatureAndDropsStoredThinking() {
        com.p2s.agent.core.AgentMessage.Assistant assistant = new AgentMessage.Assistant("ok", "thought", com.p2s.P2SBackport.listOf(), StopReason.STOP, "", 0L);
        List<JsonObject> stored = OpenAiMessageCodec.toWire("sys", com.p2s.P2SBackport.listOf(AgentMessage.User.of("hi"), assistant));
        assertEquals("thought", stored.get(2).get("reasoning_content").getAsString(), "history keeps thinking");

        JsonObject body = OpenAiChatCompletions.buildCompletionBody(stored,
                new LlmRequestConfig("https://gw.example/v1/chat/completions", "k", "m", 30, true, true));
        assertFalse(body.has("temperature"));
        assertFalse(body.has("stream"));
        assertFalse(body.getAsJsonArray("messages").get(2).getAsJsonObject().has("reasoning_content"),
                "thinking is not echoed to providers that do not ask for it");
    }

    @Test
    void deepSeekGetsReasoningContentOnEveryAssistantTurn() {
        com.p2s.agent.core.AgentMessage.Assistant withThinking = new AgentMessage.Assistant("", "plan", com.p2s.P2SBackport.listOf(AgentMessage.ToolCall.valid("c1", "read", "{}", new JsonObject())), StopReason.TOOL_USE, "", 0L);
        com.p2s.agent.core.AgentMessage.ToolResult result = new AgentMessage.ToolResult("c1", "read", new JsonObject(), false, 0L);
        com.p2s.agent.core.AgentMessage.Assistant plain = new AgentMessage.Assistant("done", "", com.p2s.P2SBackport.listOf(), StopReason.STOP, "", 0L);
        com.p2s.agent.core.StreamFunction.Context context = new StreamFunction.Context("", com.p2s.P2SBackport.listOf(AgentMessage.User.of("hi"), withThinking, result, plain, AgentMessage.User.of("again")), com.p2s.P2SBackport.listOf());
        com.google.gson.JsonArray messages = OpenAiChatCompletions.buildRequestBody(context,
                new LlmRequestConfig("https://api.deepseek.com/chat/completions", "k", "deepseek-chat", 30, true, true))
                .getAsJsonArray("messages");
        assertEquals("plan", messages.get(1).getAsJsonObject().get("reasoning_content").getAsString());
        assertEquals("", messages.get(3).getAsJsonObject().get("reasoning_content").getAsString());
    }

    @Test
    void streamSeparatesMissingIndexToolCallsWithDistinctIdsAndFlagsContentFilter() throws Exception {
        String sse = ""
                + "data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"id\":\"call_1\",\"function\":{\"name\":\"read\",\"arguments\":\"{\\\"path\\\":\\\"a\\\"}\"}}]}}]}\n\n"
                + "data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"id\":\"call_2\",\"function\":{\"name\":\"ls\",\"arguments\":\"{}\"}}]},\"finish_reason\":\"tool_calls\"}]}\n\n"
                + "data: [DONE]\n\n";
        AgentMessage.Assistant toolsReply = OpenAiChatCompletions.parseStream(sse, event -> {});
        assertEquals(StopReason.TOOL_USE, toolsReply.stopReason());
        assertEquals(2, toolsReply.toolCalls().size());
        assertEquals("read", toolsReply.toolCalls().get(0).name());
        assertEquals("ls", toolsReply.toolCalls().get(1).name());

        String filteredSse = ""
                + "data: {\"choices\":[{\"delta\":{\"content\":\"partial\"},\"finish_reason\":\"content_filter\"}]}\n\n"
                + "data: [DONE]\n\n";
        AgentMessage.Assistant filtered = OpenAiChatCompletions.parseStream(filteredSse, event -> {});
        assertEquals(StopReason.ERROR, filtered.stopReason());
        assertTrue(filtered.errorMessage().contains("content_filter"));
    }
}
