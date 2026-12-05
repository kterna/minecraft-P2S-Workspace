package com.p2s;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.p2s.agent.core.AbortSignal;
import com.p2s.agent.core.AgentTool;
import com.p2s.agent.tool.ToolCatalogV2;
import com.p2s.store.SkillStore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class PersistentKnowledgeToolsTest {
    @TempDir
    Path tempDir;

    @AfterEach
    void resetSkillStore() {
        SkillStore.setRootForTests(null);
    }

    private static Map<String, AgentTool> tools(AgentToolsV2.Host host) {
        return AgentToolsV2.create(host, null).agentTools(() -> true, null).stream()
                .collect(Collectors.toMap(AgentTool::name, tool -> tool));
    }

    private static JsonObject call(Map<String, AgentTool> tools, String name, JsonObject args) throws Exception {
        AgentTool tool = tools.get(name);
        assertNotNull(tool, "Missing tool: " + name);
        return tool.execute("call-" + name, args, AbortSignal.create()).content();
    }

    @Test
    void memoryUpsertKeepsPreferencesAndDefaultsToProjectScope() throws Exception {
        Path memRoot = tempDir.resolve("memories");
        SkillStore.setRootForTests(tempDir.resolve("skills_root"));
        AtomicInteger refreshCalls = new AtomicInteger();

        AgentToolsV2.Host host = new TestHost("proj-villa", memRoot, false, refreshCalls);
        Map<String, AgentTool> map = tools(host);

        JsonObject up1Args = new JsonObject();
        up1Args.addProperty("scope", "global");
        up1Args.addProperty("key", "pref-roof-style");
        up1Args.addProperty("value", "Player prefers a steep roof.");
        JsonObject r1 = call(map, "memory_upsert", up1Args);
        assertTrue(r1.get("ok").getAsBoolean(), r1.toString());
        assertEquals("applied", r1.get("status").getAsString());
        assertEquals(1, refreshCalls.get());

        // Same key + same value -> unchanged, no redundant prompt refresh
        JsonObject r1Dup = call(map, "memory_upsert", up1Args);
        assertTrue(r1Dup.get("ok").getAsBoolean(), r1Dup.toString());
        assertEquals("unchanged", r1Dup.get("status").getAsString());
        assertEquals(1, refreshCalls.get());

        // Project-scoped durable decision
        JsonObject up2Args = new JsonObject();
        up2Args.addProperty("key", "east-entrance");
        up2Args.addProperty("value", "本项目东侧保留主入口与石阶，不要封堵");
        JsonObject r2 = call(map, "memory_upsert", up2Args);
        assertTrue(r2.get("ok").getAsBoolean(), r2.toString());
        assertEquals("applied", r2.get("status").getAsString());
        assertEquals("project", r2.get("scope").getAsString());
        assertEquals(2, refreshCalls.get());

        ClientPersistentMemoryManager.PromptSnapshot snap =
                ClientPersistentMemoryManager.loadPromptSnapshot(memRoot, "proj-villa", 16, 16);
        assertTrue(snap.systemMessage().contains("[pref-roof-style] Player prefers a steep roof."));
        assertTrue(snap.systemMessage().contains("[east-entrance] 本项目东侧保留主入口与石阶，不要封堵"));

        // Remove by key
        JsonObject rmArgs = new JsonObject();
        rmArgs.addProperty("scope", "project");
        rmArgs.addProperty("key", "east-entrance");
        JsonObject rmRes = call(map, "memory_remove", rmArgs);
        assertTrue(rmRes.get("ok").getAsBoolean(), rmRes.toString());
        assertEquals("removed", rmRes.get("status").getAsString());

        ClientPersistentMemoryManager.PromptSnapshot afterRm =
                ClientPersistentMemoryManager.loadPromptSnapshot(memRoot, "proj-villa", 16, 16);
        assertFalse(afterRm.systemMessage().contains("east-entrance"));
        assertTrue(afterRm.systemMessage().contains("pref-roof-style"));
    }

    @Test
    void skillUpsertSubdocCreatesCustomMechanicsSkillAndIsDiscoverableByGrepAndRead() throws Exception {
        Path memRoot = tempDir.resolve("memories");
        SkillStore.setRootForTests(tempDir.resolve("skills_root"));

        AgentToolsV2.Host host = new TestHost("proj-farm", memRoot, false, new AtomicInteger());
        Map<String, AgentTool> map = tools(host);

        // Scenario: Sugar cane placement rule filed under custom skill mc-mechanics/subdocs/agriculture.md
        JsonObject agriArgs = new JsonObject();
        agriArgs.addProperty("skill_id", "mc-mechanics");
        agriArgs.addProperty("skill_name", "Minecraft 机制知识库");
        agriArgs.addProperty("skill_description", "农作物、红石、方块放置条件等可复用 Minecraft 机制小知识");
        agriArgs.addProperty("path", "subdocs/agriculture.md");
        agriArgs.addProperty("name", "农作物种植机制");
        agriArgs.addProperty("description", "甘蔗等作物的基底与水源约束");
        agriArgs.addProperty("content", "## 甘蔗 (sugar_cane)\n- 必须种植在沙子、红沙或泥土类方块上方。\n- 基底方块同层水平四邻至少有一格水源或含水方块。");
        agriArgs.addProperty("mode", "append");

        // A doc that is not in skills/INDEX.md yet needs an index_line; nothing is written without one.
        JsonObject missing = call(map, "skill_upsert_subdoc", agriArgs);
        assertFalse(missing.get("ok").getAsBoolean(), missing.toString());
        assertTrue(missing.toString().contains("index_line"), missing.toString());
        assertFalse(SkillStore.skillDocExists("skills/mc-mechanics/subdocs/agriculture.md"));

        agriArgs.addProperty("index_line", "种甘蔗、农田作物的基底与水源 → skills/whatever.md");
        JsonObject res = call(map, "skill_upsert_subdoc", agriArgs);
        assertTrue(res.get("ok").getAsBoolean(), res.toString());
        assertEquals("applied", res.get("status").getAsString());
        assertTrue(res.get("created_skill").getAsBoolean());
        assertEquals("skills/mc-mechanics/subdocs/agriculture.md", res.get("path").getAsString());
        assertEquals("added", res.get("index").getAsString());

        JsonObject indexRead = new JsonObject();
        indexRead.addProperty("path", "skills/INDEX.md");
        String index = call(map, "read", indexRead).get("content").getAsString();
        assertTrue(index.contains("- 种甘蔗、农田作物的基底与水源 → skills/mc-mechanics/subdocs/agriculture.md"), index);
        assertFalse(index.contains("whatever.md"), "A trailing → path in index_line is replaced by the real path");

        // Already indexed: a later append needs no index_line and keeps the line.
        JsonObject more = new JsonObject();
        more.addProperty("skill_id", "mc-mechanics");
        more.addProperty("path", "subdocs/agriculture.md");
        more.addProperty("content", "- 甘蔗最高长到 3 格。");
        JsonObject moreRes = call(map, "skill_upsert_subdoc", more);
        assertTrue(moreRes.get("ok").getAsBoolean(), moreRes.toString());
        assertEquals("unchanged", moreRes.get("index").getAsString());

        // Agent proactively greps skills/ for 甘蔗 and reads it back
        JsonObject grepArgs = new JsonObject();
        grepArgs.addProperty("pattern", "甘蔗");
        grepArgs.addProperty("path", "skills");
        JsonObject grepRes = call(map, "grep", grepArgs);
        assertTrue(grepRes.get("ok").getAsBoolean(), grepRes.toString());
        assertTrue(grepRes.toString().contains("skills/mc-mechanics/subdocs/agriculture.md"), grepRes.toString());

        JsonObject readArgs = new JsonObject();
        readArgs.addProperty("path", "skills/mc-mechanics/subdocs/agriculture.md");
        JsonObject readRes = call(map, "read", readArgs);
        assertTrue(readRes.get("ok").getAsBoolean(), readRes.toString());
        assertTrue(readRes.get("content").getAsString().contains("水平四邻至少有一格水源"));

        // Path traversal & SKILL.md overwrite must be rejected
        JsonObject badPath = new JsonObject();
        badPath.addProperty("skill_id", "mc-mechanics");
        badPath.addProperty("path", "../SKILL.md");
        badPath.addProperty("content", "hack");
        badPath.addProperty("index_line", "never");
        JsonObject badRes = call(map, "skill_upsert_subdoc", badPath);
        assertFalse(badRes.get("ok").getAsBoolean(), badRes.toString());
    }

    @Test
    void subagentsAndScriptsCannotMutatePersistentKnowledge() {
        AgentToolsV2.Host subHost = new TestHost("proj-1", tempDir.resolve("m"), true, new AtomicInteger());
        Map<String, AgentTool> subTools = tools(subHost);
        assertFalse(subTools.containsKey("memory_upsert"));
        assertFalse(subTools.containsKey("memory_remove"));
        assertFalse(subTools.containsKey("skill_upsert_subdoc"));

        assertTrue(ToolCatalogV2.NOT_CALLABLE_FROM_SCRIPTS.contains("memory_upsert"));
        assertTrue(ToolCatalogV2.NOT_CALLABLE_FROM_SCRIPTS.contains("memory_remove"));
        assertTrue(ToolCatalogV2.NOT_CALLABLE_FROM_SCRIPTS.contains("skill_upsert_subdoc"));
    }

    private static final class TestHost extends AgentToolsV2.Host {
        private final String projectId;
        private final Path memRoot;
        private final boolean subagent;
        private final AtomicInteger refreshes;
        private final Map<String, JsonElement> store = new HashMap<>();

        private TestHost(String projectId, Path memRoot, boolean subagent, AtomicInteger refreshes) {
            this.projectId = projectId;
            this.memRoot = memRoot;
            this.subagent = subagent;
            this.refreshes = refreshes;
        }

        @Override public JsonObject server(String tool, JsonObject args) {
            JsonObject ok = new JsonObject();
            ok.addProperty("ok", true);
            ok.addProperty("tool", tool);
            return ok;
        }
        @Override public JsonObject onClient(java.util.function.Supplier<JsonObject> action) { return action.get(); }
        @Override public String sessionId() { return "test-session"; }
        @Override public Set<String> skillScope() { return P2SBackport.setOf(); }
        @Override public Map<String, JsonElement> scriptStore() { return store; }
        @Override public boolean isSubagent() { return subagent; }
        @Override public boolean allowImageGeneration() { return false; }
        @Override public String projectId() { return projectId; }
        @Override public Path memoryRoot() { return memRoot; }
        @Override public int maxGlobalMemoryEntries() { return 16; }
        @Override public int maxProjectMemoryEntries() { return 16; }
        @Override public void onPersistentMemoryChanged() { refreshes.incrementAndGet(); }
    }
}
