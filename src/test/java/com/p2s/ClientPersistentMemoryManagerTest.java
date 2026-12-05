package com.p2s;

import com.p2s.agent.llm.LlmApi;
import com.p2s.agent.llm.LlmRequestConfig;
import com.p2s.store.MemoryStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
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

    @Test
    void keyedEntriesRoundTripAndConcurrentEditsSurviveWriteBack(@TempDir Path memoryRoot) throws Exception {
        MemoryStore.upsertGlobal(memoryRoot, "idx-roof", "roof stair rules -> skills/component-library/subdocs/roof-gable.md", 8);
        MemoryStore.upsertGlobal(memoryRoot, "", "Obsolete preference", 8);
        ClientPersistentMemoryManager.UpdateInput input = new ClientPersistentMemoryManager.UpdateInput(
                "", "", "", "", "Use birch for interiors from now on.", "Noted.");

        String response = "{\"global_memories\":["
                + "\"[idx-roof] roof stair rules -> skills/component-library/subdocs/roof-gable.md\","
                + "\"Prefer birch for interiors\"],"
                + "\"project_memories\":[],\"summary\":\"ok\"}";
        ClientPersistentMemoryManager.UpdateResult result = ClientPersistentMemoryManager.updateFromTurn(
                input, sampleConfig(), 30L, memoryRoot, 8, 8,
                (messages, cfg, signal) -> {
                    assertTrue(messages.get(1).get("content").getAsString()
                            .contains("[idx-roof] roof stair rules -> skills/component-library/subdocs/roof-gable.md"));
                    // Player edits memory while the extraction request is in flight.
                    MemoryStore.upsertGlobal(memoryRoot, "manual", "Player added this during the request", 8);
                    return response;
                });

        assertTrue(result.changed());
        List<MemoryStore.MemoryEntry> entries = MemoryStore.load(memoryRoot, "").globalEntries();
        MemoryStore.MemoryEntry roof = entries.stream().filter(e -> "idx-roof".equals(e.key())).findFirst().orElse(null);
        assertNotNull(roof, "keyed entry must keep its key");
        assertFalse(roof.text().startsWith("["), roof.text());
        assertTrue(entries.stream().anyMatch(e -> "manual".equals(e.key())), "concurrent manual edit must survive");
        assertTrue(entries.stream().anyMatch(e -> e.text().equals("Prefer birch for interiors")));
        assertFalse(entries.stream().anyMatch(e -> e.text().equals("Obsolete preference")), "dropped entry is removed");
        assertEquals(3, entries.size());
    }

    @Test
    void promptSnapshotKeepsFullTextAndPrefersMostRecentEntries(@TempDir Path memoryRoot) throws Exception {
        StringBuilder longText = new StringBuilder("Roof rule");
        while (longText.length() < 150) {
            longText.append(" detail");
        }
        longText.append(" -> skills/component-library/subdocs/roof-gable.md");
        String text = longText.toString();
        assertTrue(text.length() <= MemoryStore.MAX_ENTRY_TEXT_LENGTH);
        Files.createDirectories(memoryRoot);
        Files.write(memoryRoot.resolve("global.json"), ("{\"entries\":["
                + "{\"key\":\"old\",\"text\":\"oldest entry\",\"createdAt\":1,\"updatedAt\":10},"
                + "{\"key\":\"idx-a-very-long-key-name\",\"text\":\"" + text + "\",\"createdAt\":2,\"updatedAt\":30},"
                + "{\"key\":\"mid\",\"text\":\"middle entry\",\"createdAt\":3,\"updatedAt\":20}]}").getBytes(StandardCharsets.UTF_8));

        ClientPersistentMemoryManager.PromptSnapshot snap = ClientPersistentMemoryManager.loadPromptSnapshot(memoryRoot, "", 2, 2);
        assertEquals(2, snap.globalMemories().size());
        assertTrue(snap.systemMessage().contains("[idx-a-very-long-key-name] " + text), snap.systemMessage());
        assertTrue(snap.systemMessage().contains("middle entry"));
        assertFalse(snap.systemMessage().contains("oldest entry"));
    }
}
