package com.p2s;

import com.p2s.agent.llm.LlmApi;
import com.p2s.agent.llm.LlmRequestConfig;
import com.p2s.store.MemoryStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class ClientPersistentMemoryManagerTest {
    private static LlmRequestConfig sampleConfig() {
        return new LlmRequestConfig(
                LlmApi.OPENAI_COMPLETIONS,
                "default",
                "https://api.example.com/v1",
                "sk-test",
                "gpt-test",
                60,
                true,
                true,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null
        );
    }

    @Test
    void extractsNormalizesCapsAndPersistsAcrossSessions(@TempDir Path memoryRoot) throws Exception {
        ClientPersistentMemoryManager.UpdateInput input = new ClientPersistentMemoryManager.UpdateInput(
                "proj-alpha",
                "Watchtower",
                "Stone keep",
                "main.toml",
                "Please always use spruce wood and deepslate trim.",
                "Understood, using spruce slabs and deepslate brick accents for the keep."
        );
        AtomicReference<LlmRequestConfig> seenConfig = new AtomicReference<>();
        String modelResponse =
                "```json\n"
                + "{\n"
                + "  \"global_memories\": [\n"
                + "    \"- Prefer spruce and deepslate palette\",\n"
                + "    \"*  prefer   spruce AND deepslate palette \",\n"
                + "    \"Keep builds symmetric\",\n"
                + "    \"Extra capped entry\"\n"
                + "  ],\n"
                + "  \"project_memories\": [\n"
                + "    \"1. Keep north gate 5 blocks wide\",\n"
                + "    \"Keep center axis at x=0\"\n"
                + "  ],\n"
                + "  \"summary\": \"Saved palette and gate constraints.\"\n"
                + "}\n"
                + "```\n";

        ClientPersistentMemoryManager.UpdateResult first = ClientPersistentMemoryManager.updateFromTurn(
                input,
                sampleConfig(),
                90L,
                memoryRoot,
                2,
                4,
                (messages, cfg, signal) -> {
                    seenConfig.set(cfg);
                    assertEquals(2, messages.size());
                    assertEquals("system", messages.get(0).get("role").getAsString());
                    assertTrue(messages.get(1).get("content").getAsString().contains("proj-alpha"));
                    return modelResponse;
                }
        );

        assertTrue(first.changed());
        assertEquals(90, seenConfig.get().timeoutSeconds());
        assertEquals(
                P2SBackport.listOf("Prefer spruce and deepslate palette", "Keep builds symmetric"),
                first.promptSnapshot().globalMemories()
        );
        assertEquals(
                P2SBackport.listOf("Keep north gate 5 blocks wide", "Keep center axis at x=0"),
                first.promptSnapshot().projectMemories()
        );
        assertTrue(first.promptSnapshot().systemMessage().startsWith(ClientPersistentMemoryManager.MEMORY_SYSTEM_MARKER + "\n"));
        assertTrue(first.promptSnapshot().systemMessage().contains("Global durable memories:"));
        assertTrue(first.promptSnapshot().systemMessage().contains("Project durable memories:"));

        // Case-insensitive semantic match should report unchanged on a repeated response.
        ClientPersistentMemoryManager.UpdateResult unchanged = ClientPersistentMemoryManager.updateFromTurn(
                input,
                sampleConfig(),
                45L,
                memoryRoot,
                2,
                4,
                (messages, cfg, signal) -> modelResponse
        );
        assertFalse(unchanged.changed());

        // Reloading directly from MemoryStore preserves project separation.
        ClientPersistentMemoryManager.PromptSnapshot loadedAlpha = ClientPersistentMemoryManager.loadPromptSnapshot(memoryRoot, "proj-alpha", 2, 4);
        assertEquals(2, loadedAlpha.globalMemories().size());
        assertEquals(2, loadedAlpha.projectMemories().size());

        ClientPersistentMemoryManager.PromptSnapshot loadedBeta = ClientPersistentMemoryManager.loadPromptSnapshot(memoryRoot, "proj-beta", 2, 4);
        assertEquals(2, loadedBeta.globalMemories().size());
        assertTrue(loadedBeta.projectMemories().isEmpty());
        assertFalse(MemoryStore.replaceProject(memoryRoot, "", P2SBackport.listOf("ignored")));
    }

    @Test
    void skipsExtractionWhenConfigOrTurnInputMissing(@TempDir Path memoryRoot) throws Exception {
        AtomicInteger calls = new AtomicInteger();
        ClientPersistentMemoryManager.UpdateInput input = new ClientPersistentMemoryManager.UpdateInput("p1", "P1", "", "", "hello", "hi");
        LlmRequestConfig incompleteConfig = sampleConfig().toBuilder().apiUrl("").build();

        ClientPersistentMemoryManager.UpdateResult result = ClientPersistentMemoryManager.updateFromTurn(
                input,
                incompleteConfig,
                30L,
                memoryRoot,
                8,
                16,
                (messages, cfg, signal) -> {
                    calls.incrementAndGet();
                    return "{}";
                }
        );

        assertFalse(result.changed());
        assertEquals(0, calls.get());
        assertFalse(result.promptSnapshot().hasContent());
    }
}
