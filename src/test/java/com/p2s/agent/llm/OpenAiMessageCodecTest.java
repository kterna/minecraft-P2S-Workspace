package com.p2s.agent.llm;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.p2s.agent.core.AgentMessage;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class OpenAiMessageCodecTest {
    /** History in the exact format the previous harness persisted. */
    private static final String LEGACY = "[\n"
            + "  {\"role\":\"system\",\"content\":\"You are a builder.\"},\n"
            + "  {\"role\":\"user\",\"content\":\"Build a hut\"},\n"
            + "  {\"role\":\"assistant\",\"content\":null,\"tool_calls\":[\n"
            + "    {\"id\":\"call_1\",\"type\":\"function\",\"function\":{\"name\":\"read_workspace_file\",\"arguments\":\"{\\\"path\\\":\\\"a.toml\\\"}\"}}]},\n"
            + "  {\"role\":\"tool\",\"tool_call_id\":\"call_1\",\"content\":\"{\\\"ok\\\":true,\\\"tool\\\":\\\"read_workspace_file\\\"}\"},\n"
            + "  {\"role\":\"assistant\",\"content\":\"Done.\"}\n"
            + "]";

    private static List<JsonObject> legacy() {
        List<JsonObject> messages = new ArrayList<>();
        com.p2s.P2SJson.parse(LEGACY).getAsJsonArray().forEach(e -> messages.add(e.getAsJsonObject()));
        return messages;
    }

    @Test
    void legacyHistoryRoundTripsUnchanged() {
        OpenAiMessageCodec.Decoded decoded = OpenAiMessageCodec.fromWire(legacy());
        assertEquals("You are a builder.", decoded.systemPrompt());
        assertEquals(4, decoded.messages().size());
        com.p2s.agent.core.AgentMessage.ToolResult result = (AgentMessage.ToolResult) decoded.messages().get(2);
        assertEquals("read_workspace_file", result.toolName());
        assertFalse(result.isError());

        assertEquals(legacy(), OpenAiMessageCodec.toWire(decoded.systemPrompt(), decoded.messages()));
    }

    @Test
    void oldFormsDecodeToValidMessages() {
        String old = "[\n"
                + "  {\"role\":\"user\",\"content\":[{\"type\":\"text\",\"text\":\"multi\"},{\"type\":\"text\",\"text\":\"part\"}]},\n"
                + "  {\"role\":\"assistant\",\"content\":\"\",\"function_call\":{\"name\":\"get_project_state\",\"arguments\":\"{}\"}},\n"
                + "  {\"role\":\"tool\",\"content\":\"plain text result\"}\n"
                + "]";
        List<JsonObject> wire = new ArrayList<>();
        com.p2s.P2SJson.parse(old).getAsJsonArray().forEach(e -> wire.add(e.getAsJsonObject()));
        OpenAiMessageCodec.Decoded decoded = OpenAiMessageCodec.fromWire(wire);

        assertEquals("multipart", ((AgentMessage.User) decoded.messages().get(0)).content());
        com.p2s.agent.core.AgentMessage.Assistant assistant = (AgentMessage.Assistant) decoded.messages().get(1);
        assertEquals("get_project_state", assistant.toolCalls().get(0).name());
        assertFalse(com.p2s.P2SBackport.isBlank(assistant.toolCalls().get(0).id()), "Calls without ids get a synthetic id");
        com.p2s.agent.core.AgentMessage.ToolResult result = (AgentMessage.ToolResult) decoded.messages().get(2);
        assertEquals("plain text result", result.content().get("text").getAsString());
    }

    @Test
    void storedThinkingRoundTrips() {
        com.p2s.agent.core.AgentMessage.Assistant assistant = new AgentMessage.Assistant("answer", "because", com.p2s.P2SBackport.listOf(), AgentMessage.StopReason.STOP, "", 0L);
        List<JsonObject> wire = OpenAiMessageCodec.toWire("sys", com.p2s.P2SBackport.listOf(AgentMessage.User.of("q"), assistant));
        OpenAiMessageCodec.Decoded decoded = OpenAiMessageCodec.fromWire(wire);
        assertEquals("because", ((AgentMessage.Assistant) decoded.messages().get(1)).thinking());
        assertEquals(wire, OpenAiMessageCodec.toWire(decoded.systemPrompt(), decoded.messages()));
    }
}
