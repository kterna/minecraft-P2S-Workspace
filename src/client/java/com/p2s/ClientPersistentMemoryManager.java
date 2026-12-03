package com.p2s;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.p2s.agent.core.AbortSignal;
import com.p2s.agent.llm.LlmRequestConfig;
import com.p2s.agent.llm.LlmTransports;
import com.p2s.store.MemoryStore;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

final class ClientPersistentMemoryManager {
    static final String MEMORY_SYSTEM_MARKER = "[P2S_PERSISTENT_MEMORY]";

    private static final String MEMORY_SYSTEM_PREFIX = "These durable memories are injected into the system prompt across session restore and context compaction. They primarily hold knowledge-base index pointers (topic -> skills/...), custom skill usage notes, stable player preferences, and durable project facts. Global rules in player settings are player-only; detailed Minecraft mechanics and building procedures belong in skills/<id>/subdocs/*.md and should be queried on demand via ls/find/grep/read.";
    private static final int MAX_MEMORY_TEXT_LENGTH = 240;
    private static final int MAX_TURN_TEXT_LENGTH = 4_000;

    @FunctionalInterface
    interface TextCompleter {
        String complete(List<JsonObject> messages, LlmRequestConfig config, AbortSignal signal) throws Exception;
    }

    private ClientPersistentMemoryManager() {
    }

    static final class PromptSnapshot {
        private final List<String> globalMemories;
        private final List<String> projectMemories;
        private final String systemMessage;

        PromptSnapshot(List<String> globalMemories, List<String> projectMemories, String systemMessage) {
            this.globalMemories = globalMemories;
            this.projectMemories = projectMemories;
            this.systemMessage = systemMessage;
        }

        List<String> globalMemories() { return globalMemories; }
        List<String> projectMemories() { return projectMemories; }
        String systemMessage() { return systemMessage; }

        boolean hasContent() {
            return (globalMemories != null && !globalMemories.isEmpty())
                    || (projectMemories != null && !projectMemories.isEmpty());
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof PromptSnapshot)) return false;
            PromptSnapshot other = (PromptSnapshot) o;
            return Objects.equals(globalMemories, other.globalMemories)
                    && Objects.equals(projectMemories, other.projectMemories)
                    && Objects.equals(systemMessage, other.systemMessage);
        }

        @Override
        public int hashCode() {
            return Objects.hash(globalMemories, projectMemories, systemMessage);
        }
    }

    static final class UpdateInput {
        private final String projectId;
        private final String projectName;
        private final String projectDescription;
        private final String selectedWorkspacePath;
        private final String userText;
        private final String assistantText;

        UpdateInput(
                String projectId,
                String projectName,
                String projectDescription,
                String selectedWorkspacePath,
                String userText,
                String assistantText
        ) {
            this.projectId = projectId;
            this.projectName = projectName;
            this.projectDescription = projectDescription;
            this.selectedWorkspacePath = selectedWorkspacePath;
            this.userText = userText;
            this.assistantText = assistantText;
        }

        String projectId() { return projectId; }
        String projectName() { return projectName; }
        String projectDescription() { return projectDescription; }
        String selectedWorkspacePath() { return selectedWorkspacePath; }
        String userText() { return userText; }
        String assistantText() { return assistantText; }
    }

    static final class UpdateResult {
        private final boolean changed;
        private final PromptSnapshot promptSnapshot;
        private final String summary;

        UpdateResult(boolean changed, PromptSnapshot promptSnapshot, String summary) {
            this.changed = changed;
            this.promptSnapshot = promptSnapshot;
            this.summary = summary;
        }

        boolean changed() { return changed; }
        PromptSnapshot promptSnapshot() { return promptSnapshot; }
        String summary() { return summary; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof UpdateResult)) return false;
            UpdateResult other = (UpdateResult) o;
            return changed == other.changed
                    && Objects.equals(promptSnapshot, other.promptSnapshot)
                    && Objects.equals(summary, other.summary);
        }

        @Override
        public int hashCode() {
            return Objects.hash(changed, promptSnapshot, summary);
        }
    }

    static PromptSnapshot loadPromptSnapshot(String projectId) {
        return loadPromptSnapshot(
                null,
                projectId,
                P2SClientConfig.getPersistentMemoryMaxGlobalEntries(),
                P2SClientConfig.getPersistentMemoryMaxProjectEntries()
        );
    }

    static PromptSnapshot loadPromptSnapshot(Path memoryRoot, String projectId, int maxGlobal, int maxProject) {
        MemoryStore.MemorySnapshot snapshot = MemoryStore.load(memoryRoot, projectId);
        List<String> global = normalizeMemories(texts(snapshot.globalEntries()), maxGlobal);
        List<String> project = normalizeMemories(texts(snapshot.projectEntries()), maxProject);
        return new PromptSnapshot(global, project, buildSystemMessage(global, project));
    }

    static UpdateResult updateFromTurn(
            UpdateInput input,
            LlmRequestConfig config,
            long timeoutSeconds
    ) throws Exception {
        return updateFromTurn(
                input,
                config,
                timeoutSeconds,
                null,
                P2SClientConfig.getPersistentMemoryMaxGlobalEntries(),
                P2SClientConfig.getPersistentMemoryMaxProjectEntries(),
                LlmTransports::completeText
        );
    }

    static UpdateResult updateFromTurn(
            UpdateInput input,
            LlmRequestConfig config,
            long timeoutSeconds,
            Path memoryRoot,
            int maxGlobal,
            int maxProject,
            TextCompleter completer
    ) throws Exception {
        if (input == null || P2SBackport.isBlank(input.userText()) || config == null) {
            return new UpdateResult(false, loadPromptSnapshot(memoryRoot, input == null ? "" : input.projectId(), maxGlobal, maxProject), "");
        }
        if (P2SBackport.isBlank(config.apiUrl()) || P2SBackport.isBlank(config.model())) {
            return new UpdateResult(false, loadPromptSnapshot(memoryRoot, input.projectId(), maxGlobal, maxProject), "");
        }

        PromptSnapshot current = loadPromptSnapshot(memoryRoot, input.projectId(), maxGlobal, maxProject);
        List<JsonObject> messages = new ArrayList<>();
        messages.add(buildMessage("system", buildExtractionSystemPrompt()));
        messages.add(buildMessage("user", buildExtractionUserPrompt(input, current, maxGlobal, maxProject)));

        int requestTimeout = (int) Math.max(1L, Math.min(Integer.MAX_VALUE, timeoutSeconds));
        String raw = completer.complete(messages, config.withTimeoutSeconds(requestTimeout), AbortSignal.none());

        MemoryPayload payload = parsePayload(raw);
        if (payload == null) {
            return new UpdateResult(false, current, "");
        }

        List<String> nextGlobal = normalizeMemories(payload.globalMemories(), maxGlobal);
        List<String> nextProject = P2SBackport.isBlank(input.projectId())
                ? Collections.emptyList()
                : normalizeMemories(payload.projectMemories(), maxProject);

        boolean changed = !sameMemories(current.globalMemories(), nextGlobal)
                || !sameMemories(current.projectMemories(), nextProject);
        if (!changed) {
            return new UpdateResult(false, current, normalizeSummary(payload.summary()));
        }

        MemoryStore.replaceGlobal(memoryRoot, nextGlobal);
        if (!P2SBackport.isBlank(input.projectId())) {
            MemoryStore.replaceProject(memoryRoot, input.projectId(), nextProject);
        }

        PromptSnapshot updated = loadPromptSnapshot(memoryRoot, input.projectId(), maxGlobal, maxProject);
        return new UpdateResult(true, updated, normalizeSummary(payload.summary()));
    }

    private static String buildExtractionSystemPrompt() {
        return ""
                + "You maintain durable memories for a Prompt2Structure client session.\n"
                + "Durable memories survive context compaction and restored sessions.\n"
                + "\n"
                + "Update the full memory lists using the latest completed turn plus the existing memories.\n"
                + "\n"
                + "Keep only:\n"
                + "- stable user preferences\n"
                + "- long-lived constraints\n"
                + "- reusable project facts\n"
                + "- naming conventions, chosen workspace focus, or architectural decisions likely to matter later\n"
                + "\n"
                + "Do not keep:\n"
                + "- one-off requests for just this turn\n"
                + "- transient plans, temporary TODOs, or progress updates\n"
                + "- raw tool output, stack traces, or patch previews\n"
                + "- secrets, tokens, or credentials\n"
                + "\n"
                + "If a new fact conflicts with an old memory, replace the old memory.\n"
                + "Return strict JSON only, with this exact shape:\n"
                + "{\n"
                + "  \"global_memories\": [\"...\"],\n"
                + "  \"project_memories\": [\"...\"],\n"
                + "  \"summary\": \"one short sentence\"\n"
                + "}\n"
                + "Each memory item must be a single concise sentence.\n";
    }

    private static String buildExtractionUserPrompt(UpdateInput input, PromptSnapshot current, int maxGlobal, int maxProject) {
        StringBuilder sb = new StringBuilder();
        sb.append("Project Id: ").append(blankFallback(input.projectId(), "(none)")).append('\n');
        sb.append("Project Name: ").append(blankFallback(input.projectName(), "(none)")).append('\n');
        sb.append("Project Description: ").append(blankFallback(input.projectDescription(), "(none)")).append('\n');
        sb.append("Selected Workspace: ").append(blankFallback(input.selectedWorkspacePath(), "(none)")).append('\n');
        sb.append("Global memory cap: ").append(Math.max(1, maxGlobal)).append('\n');
        sb.append("Project memory cap: ").append(Math.max(1, maxProject)).append('\n');
        sb.append('\n');
        sb.append("Existing global memories:\n");
        appendMemoryList(sb, current.globalMemories());
        sb.append('\n');
        sb.append("Existing project memories:\n");
        appendMemoryList(sb, current.projectMemories());
        sb.append('\n');
        sb.append("Latest completed user message:\n");
        sb.append(limitText(input.userText(), MAX_TURN_TEXT_LENGTH)).append('\n');
        sb.append('\n');
        sb.append("Latest assistant response:\n");
        sb.append(limitText(input.assistantText(), MAX_TURN_TEXT_LENGTH)).append('\n');
        return sb.toString();
    }

    private static void appendMemoryList(StringBuilder sb, List<String> memories) {
        if (memories == null || memories.isEmpty()) {
            sb.append("- (none)\n");
            return;
        }
        for (String memory : memories) {
            sb.append("- ").append(memory).append('\n');
        }
    }

    private static String buildSystemMessage(List<String> globalMemories, List<String> projectMemories) {
        if ((globalMemories == null || globalMemories.isEmpty())
                && (projectMemories == null || projectMemories.isEmpty())) {
            return "";
        }

        StringBuilder sb = new StringBuilder();
        sb.append(MEMORY_SYSTEM_MARKER).append('\n');
        sb.append(MEMORY_SYSTEM_PREFIX).append('\n');
        if (globalMemories != null && !globalMemories.isEmpty()) {
            sb.append('\n').append("Global durable memories:\n");
            for (String memory : globalMemories) {
                sb.append("- ").append(memory).append('\n');
            }
        }
        if (projectMemories != null && !projectMemories.isEmpty()) {
            sb.append('\n').append("Project durable memories:\n");
            for (String memory : projectMemories) {
                sb.append("- ").append(memory).append('\n');
            }
        }
        return sb.toString().trim();
    }

    static MemoryPayload parsePayload(String raw) {
        if (P2SBackport.isBlank(raw)) {
            return null;
        }

        String jsonText = extractJsonObject(raw);
        if (P2SBackport.isBlank(jsonText)) {
            return null;
        }
        try {
            JsonObject root = P2SJson.parse(jsonText).getAsJsonObject();
            return new MemoryPayload(
                    readStringArray(root, "global_memories"),
                    readStringArray(root, "project_memories"),
                    getString(root, "summary")
            );
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed parsing persistent memory payload: {}", e.getMessage());
            return null;
        }
    }

    private static String extractJsonObject(String text) {
        String trimmed = text == null ? "" : text.trim();
        if (trimmed.startsWith("```")) {
            trimmed = trimmed.replaceFirst("^```(?:json)?\\s*", "");
            trimmed = trimmed.replaceFirst("\\s*```$", "");
        }
        int start = trimmed.indexOf('{');
        int end = trimmed.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return "";
        }
        return trimmed.substring(start, end + 1);
    }

    private static List<String> readStringArray(JsonObject obj, String key) {
        List<String> values = new ArrayList<>();
        if (obj == null || key == null || !obj.has(key) || !obj.get(key).isJsonArray()) {
            return values;
        }
        JsonArray array = obj.getAsJsonArray(key);
        for (JsonElement element : array) {
            if (element == null || !element.isJsonPrimitive()) {
                continue;
            }
            values.add(element.getAsString());
        }
        return values;
    }

    private static List<String> texts(List<MemoryStore.MemoryEntry> entries) {
        List<String> values = new ArrayList<>();
        if (entries == null) {
            return values;
        }
        for (MemoryStore.MemoryEntry entry : entries) {
            if (entry == null || P2SBackport.isBlank(entry.text())) {
                continue;
            }
            if (!P2SBackport.isBlank(entry.key())) {
                values.add("[" + entry.key() + "] " + entry.text());
            } else {
                values.add(entry.text());
            }
        }
        return values;
    }

    private static List<String> normalizeMemories(List<String> memories, int maxEntries) {
        Map<String, String> deduped = new LinkedHashMap<>();
        if (memories != null) {
            for (String memory : memories) {
                String normalized = normalizeMemoryText(memory);
                if (P2SBackport.isBlank(normalized)) {
                    continue;
                }
                String key = normalized.toLowerCase(Locale.ROOT);
                if (!deduped.containsKey(key)) {
                    deduped.put(key, normalized);
                }
                if (deduped.size() >= Math.max(1, maxEntries)) {
                    break;
                }
            }
        }
        return P2SBackport.listCopyOf(deduped.values());
    }

    private static String normalizeMemoryText(String text) {
        if (text == null) {
            return "";
        }
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n').trim();
        normalized = normalized.replaceAll("[\\t\\n ]+", " ");
        normalized = normalized.replaceAll("^[\\-•*\\d.()\\s]+", "");
        normalized = normalized.trim();
        if (normalized.length() > MAX_MEMORY_TEXT_LENGTH) {
            normalized = normalized.substring(0, MAX_MEMORY_TEXT_LENGTH - 3).trim() + "...";
        }
        return normalized;
    }

    private static boolean sameMemories(List<String> left, List<String> right) {
        List<String> a = left == null ? Collections.emptyList() : left;
        List<String> b = right == null ? Collections.emptyList() : right;
        if (a.size() != b.size()) {
            return false;
        }
        for (int i = 0; i < a.size(); i++) {
            if (!normalizeMemoryText(a.get(i)).equalsIgnoreCase(normalizeMemoryText(b.get(i)))) {
                return false;
            }
        }
        return true;
    }

    private static JsonObject buildMessage(String role, String content) {
        JsonObject message = new JsonObject();
        message.addProperty("role", role);
        message.addProperty("content", content == null ? "" : content);
        return message;
    }

    private static String limitText(String text, int maxLength) {
        String normalized = text == null ? "" : text.trim();
        if (normalized.length() <= maxLength) {
            return normalized;
        }
        return normalized.substring(0, Math.max(1, maxLength - 3)).trim() + "...";
    }

    private static String normalizeSummary(String summary) {
        if (summary == null) {
            return "";
        }
        String normalized = summary.replace("\r\n", "\n").replace('\r', '\n').trim();
        normalized = normalized.replaceAll("[\\t\\n ]+", " ");
        if (normalized.length() > 180) {
            normalized = normalized.substring(0, 177).trim() + "...";
        }
        return normalized;
    }

    private static String blankFallback(String value, String fallback) {
        return P2SBackport.isBlank(value) ? fallback : value.trim();
    }

    private static String getString(JsonObject obj, String key) {
        if (obj == null || key == null || !obj.has(key) || !obj.get(key).isJsonPrimitive()) {
            return "";
        }
        try {
            return obj.get(key).getAsString();
        } catch (Exception ignored) {
            return "";
        }
    }

    private static final class MemoryPayload {
        private final List<String> globalMemories;
        private final List<String> projectMemories;
        private final String summary;

        private MemoryPayload(List<String> globalMemories, List<String> projectMemories, String summary) {
            this.globalMemories = globalMemories;
            this.projectMemories = projectMemories;
            this.summary = summary;
        }

        List<String> globalMemories() { return globalMemories; }
        List<String> projectMemories() { return projectMemories; }
        String summary() { return summary; }
    }
}
