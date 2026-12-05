package com.p2s.store;

import com.p2s.P2SMod;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class SessionPersistence {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final int MAX_SAVED_SESSIONS = 100;
    private static Path baseDirOverride = null;
    private static boolean legacyWarned = false;

    private SessionPersistence() {
    }

    static synchronized void setBaseDirForTesting(Path baseDir) {
        baseDirOverride = baseDir;
    }

    private static Path baseDir() {
        return baseDirOverride != null
                ? baseDirOverride
                : FabricLoader.getInstance().getConfigDir().resolve("p2s_sessions_v2");
    }

    public static boolean isSafeSessionId(String id) {
        if (id == null || com.p2s.P2SBackport.isBlank(id)) {
            return false;
        }
        String trimmed = id.trim();
        if (!trimmed.equals(id) || ".".equals(trimmed) || "..".equals(trimmed) || trimmed.length() > 128) {
            return false;
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            boolean ok = (ch >= 'a' && ch <= 'z')
                    || (ch >= 'A' && ch <= 'Z')
                    || (ch >= '0' && ch <= '9')
                    || ch == '.' || ch == '_' || ch == '-';
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    private static Path resolveSessionFile(String id) {
        if (!isSafeSessionId(id)) {
            return null;
        }
        Path root = sessionsDir().toAbsolutePath().normalize();
        Path resolved = root.resolve(id + ".json").normalize();
        return resolved.getParent() != null && resolved.getParent().equals(root) ? resolved : null;
    }

    private static Path indexPath() {
        return baseDir().resolve("index.json");
    }

    private static Path sessionsDir() {
        return baseDir().resolve("sessions");
    }

    private static Path legacyDir() {
        return baseDirOverride != null
                ? baseDirOverride.resolve("legacy_unused")
                : FabricLoader.getInstance().getConfigDir().resolve("p2s_sessions");
    }

    public static final class SessionIndexEntry {
        private final String id;
        private final String projectId;
        private final String title;
        private final long createdAt;
        private final long updatedAt;
        private final int messageCount;

        public SessionIndexEntry(String id, String projectId, String title, long createdAt, long updatedAt, int messageCount) {
            this.id = id;
            this.projectId = projectId;
            this.title = title;
            this.createdAt = createdAt;
            this.updatedAt = updatedAt;
            this.messageCount = messageCount;
        }

        public String id() {
            return id;
        }

        public String projectId() {
            return projectId;
        }

        public String title() {
            return title;
        }

        public long createdAt() {
            return createdAt;
        }

        public long updatedAt() {
            return updatedAt;
        }

        public int messageCount() {
            return messageCount;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof SessionIndexEntry)) return false;
            SessionIndexEntry other = (SessionIndexEntry) o;
            return java.util.Objects.equals(this.id, other.id) && java.util.Objects.equals(this.projectId, other.projectId) && java.util.Objects.equals(this.title, other.title) && this.createdAt == other.createdAt && this.updatedAt == other.updatedAt && this.messageCount == other.messageCount;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(id, projectId, title, createdAt, updatedAt, messageCount);
        }

        @Override
        public String toString() {
            return "SessionIndexEntry[id=" + this.id + ", projectId=" + this.projectId + ", title=" + this.title + ", createdAt=" + this.createdAt + ", updatedAt=" + this.updatedAt + ", messageCount=" + this.messageCount + "]";
        }
    }

    public static final class SavedSession {
        private final String id;
        private final String projectId;
        private final String title;
        private final long createdAt;
        private final long updatedAt;
        private final int messageCount;
        private final List<JsonObject> llmHistory;
        private final List<ChatMessageEntry> chatLog;
        private final List<PlanItemEntry> planItems;
        private final String planExplanation;
        private final String selectedWorkspacePath;
        private final ChoiceRequestEntry pendingChoice;
        private final JsonObject scriptStore;
        private final int firstKept;
        private final String contextSummary;

        public SavedSession(String id, String projectId, String title, long createdAt, long updatedAt, int messageCount, List<JsonObject> llmHistory, List<ChatMessageEntry> chatLog, List<PlanItemEntry> planItems, String planExplanation, String selectedWorkspacePath, ChoiceRequestEntry pendingChoice, JsonObject scriptStore, int firstKept, String contextSummary) {
            scriptStore = scriptStore == null ? new JsonObject() : scriptStore.deepCopy();
            this.id = id;
            this.projectId = projectId;
            this.title = title;
            this.createdAt = createdAt;
            this.updatedAt = updatedAt;
            this.messageCount = messageCount;
            this.llmHistory = llmHistory;
            this.chatLog = chatLog;
            this.planItems = planItems;
            this.planExplanation = planExplanation;
            this.selectedWorkspacePath = selectedWorkspacePath;
            this.pendingChoice = pendingChoice;
            this.scriptStore = scriptStore;
            this.firstKept = firstKept;
            this.contextSummary = contextSummary;
        }

        public String id() {
            return id;
        }

        public String projectId() {
            return projectId;
        }

        public String title() {
            return title;
        }

        public long createdAt() {
            return createdAt;
        }

        public long updatedAt() {
            return updatedAt;
        }

        public int messageCount() {
            return messageCount;
        }

        public List<JsonObject> llmHistory() {
            return llmHistory;
        }

        public List<ChatMessageEntry> chatLog() {
            return chatLog;
        }

        public List<PlanItemEntry> planItems() {
            return planItems;
        }

        public String planExplanation() {
            return planExplanation;
        }

        public String selectedWorkspacePath() {
            return selectedWorkspacePath;
        }

        public ChoiceRequestEntry pendingChoice() {
            return pendingChoice;
        }

        public JsonObject scriptStore() {
            return scriptStore;
        }

        public int firstKept() {
            return firstKept;
        }

        public String contextSummary() {
            return contextSummary;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof SavedSession)) return false;
            SavedSession other = (SavedSession) o;
            return java.util.Objects.equals(this.id, other.id) && java.util.Objects.equals(this.projectId, other.projectId) && java.util.Objects.equals(this.title, other.title) && this.createdAt == other.createdAt && this.updatedAt == other.updatedAt && this.messageCount == other.messageCount && java.util.Objects.equals(this.llmHistory, other.llmHistory) && java.util.Objects.equals(this.chatLog, other.chatLog) && java.util.Objects.equals(this.planItems, other.planItems) && java.util.Objects.equals(this.planExplanation, other.planExplanation) && java.util.Objects.equals(this.selectedWorkspacePath, other.selectedWorkspacePath) && java.util.Objects.equals(this.pendingChoice, other.pendingChoice) && java.util.Objects.equals(this.scriptStore, other.scriptStore) && this.firstKept == other.firstKept && java.util.Objects.equals(this.contextSummary, other.contextSummary);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(id, projectId, title, createdAt, updatedAt, messageCount, llmHistory, chatLog, planItems, planExplanation, selectedWorkspacePath, pendingChoice, scriptStore, firstKept, contextSummary);
        }

        @Override
        public String toString() {
            return "SavedSession[id=" + this.id + ", projectId=" + this.projectId + ", title=" + this.title + ", createdAt=" + this.createdAt + ", updatedAt=" + this.updatedAt + ", messageCount=" + this.messageCount + ", llmHistory=" + this.llmHistory + ", chatLog=" + this.chatLog + ", planItems=" + this.planItems + ", planExplanation=" + this.planExplanation + ", selectedWorkspacePath=" + this.selectedWorkspacePath + ", pendingChoice=" + this.pendingChoice + ", scriptStore=" + this.scriptStore + ", firstKept=" + this.firstKept + ", contextSummary=" + this.contextSummary + "]";
        }
    }

    public static final class ChatMessageEntry {
        private final String id;
        private final String role;
        private final String text;
        private final String kind;
        private final String detail;
        private final List<String> imageIds;

        public ChatMessageEntry(String id, String role, String text, String kind, String detail) {
            this(id, role, text, kind, detail, com.p2s.P2SBackport.listOf());
        }

        public ChatMessageEntry(String id, String role, String text, String kind, String detail, List<String> imageIds) {
            this.id = id;
            this.role = role;
            this.text = text;
            this.kind = kind;
            this.detail = detail;
            this.imageIds = imageIds == null ? com.p2s.P2SBackport.listOf() : com.p2s.P2SBackport.listCopyOf(imageIds);
        }

        public String id() {
            return id;
        }

        public String role() {
            return role;
        }

        public String text() {
            return text;
        }

        public String kind() {
            return kind;
        }

        public String detail() {
            return detail;
        }

        public List<String> imageIds() {
            return imageIds;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ChatMessageEntry)) return false;
            ChatMessageEntry other = (ChatMessageEntry) o;
            return java.util.Objects.equals(this.id, other.id) && java.util.Objects.equals(this.role, other.role) && java.util.Objects.equals(this.text, other.text) && java.util.Objects.equals(this.kind, other.kind) && java.util.Objects.equals(this.detail, other.detail) && java.util.Objects.equals(this.imageIds, other.imageIds);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(id, role, text, kind, detail, imageIds);
        }

        @Override
        public String toString() {
            return "ChatMessageEntry[id=" + this.id + ", role=" + this.role + ", text=" + this.text + ", kind=" + this.kind + ", detail=" + this.detail + ", imageIds=" + this.imageIds + "]";
        }
    }

    public static final class PlanItemEntry {
        private final String step;
        private final String status;

        public PlanItemEntry(String step, String status) {
            this.step = step;
            this.status = status;
        }

        public String step() {
            return step;
        }

        public String status() {
            return status;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof PlanItemEntry)) return false;
            PlanItemEntry other = (PlanItemEntry) o;
            return java.util.Objects.equals(this.step, other.step) && java.util.Objects.equals(this.status, other.status);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(step, status);
        }

        @Override
        public String toString() {
            return "PlanItemEntry[step=" + this.step + ", status=" + this.status + "]";
        }
    }

    public static final class ChoiceRequestEntry {
        private final String requestId;
        private final String prompt;
        private final List<ChoiceOptionEntry> options;
        private final String tableJson;

        public ChoiceRequestEntry(String requestId, String prompt, List<ChoiceOptionEntry> options) {
            this(requestId, prompt, options, "");
        }

        public ChoiceRequestEntry(String requestId, String prompt, List<ChoiceOptionEntry> options, String tableJson) {
            this.requestId = requestId;
            this.prompt = prompt;
            this.options = options;
            this.tableJson = tableJson == null ? "" : tableJson;
        }

        /** Serialized variant table of a pending confirm_variants request, or empty. */
        public String tableJson() {
            return tableJson;
        }

        public String requestId() {
            return requestId;
        }

        public String prompt() {
            return prompt;
        }

        public List<ChoiceOptionEntry> options() {
            return options;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ChoiceRequestEntry)) return false;
            ChoiceRequestEntry other = (ChoiceRequestEntry) o;
            return java.util.Objects.equals(this.requestId, other.requestId) && java.util.Objects.equals(this.prompt, other.prompt) && java.util.Objects.equals(this.options, other.options)
                    && java.util.Objects.equals(this.tableJson, other.tableJson);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(requestId, prompt, options);
        }

        @Override
        public String toString() {
            return "ChoiceRequestEntry[requestId=" + this.requestId + ", prompt=" + this.prompt + ", options=" + this.options + "]";
        }
    }

    public static final class ChoiceOptionEntry {
        private final String id;
        private final String label;
        private final String description;

        public ChoiceOptionEntry(String id, String label, String description) {
            this.id = id;
            this.label = label;
            this.description = description;
        }

        public String id() {
            return id;
        }

        public String label() {
            return label;
        }

        public String description() {
            return description;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ChoiceOptionEntry)) return false;
            ChoiceOptionEntry other = (ChoiceOptionEntry) o;
            return java.util.Objects.equals(this.id, other.id) && java.util.Objects.equals(this.label, other.label) && java.util.Objects.equals(this.description, other.description);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(id, label, description);
        }

        @Override
        public String toString() {
            return "ChoiceOptionEntry[id=" + this.id + ", label=" + this.label + ", description=" + this.description + "]";
        }
    }

    public static synchronized void saveSession(SavedSession session) {
        warnIfLegacyDataExists();
        if (session == null || session.id() == null || com.p2s.P2SBackport.isBlank(session.id())) {
            return;
        }
        try {
            ensureDirectories();
            JsonObject sessionJson = new JsonObject();
            sessionJson.addProperty("id", session.id());
            sessionJson.addProperty("projectId", session.projectId() == null ? "" : session.projectId());
            sessionJson.addProperty("title", session.title() == null ? "" : session.title());
            sessionJson.addProperty("createdAt", session.createdAt());
            sessionJson.addProperty("updatedAt", session.updatedAt());
            sessionJson.addProperty("messageCount", session.messageCount());
            String planExplanation = session.planExplanation() == null ? "" : session.planExplanation();
            sessionJson.addProperty("planExplanation", planExplanation);
            sessionJson.addProperty("selectedWorkspacePath", session.selectedWorkspacePath() == null ? "" : session.selectedWorkspacePath());

            JsonArray historyArray = new JsonArray();
            if (session.llmHistory() != null) {
                for (JsonObject msg : session.llmHistory()) {
                    historyArray.add(msg == null ? new JsonObject() : msg.deepCopy());
                }
            }
            sessionJson.add("llmHistory", historyArray);
            if (session.firstKept() > 0) {
                sessionJson.addProperty("firstKept", session.firstKept());
                sessionJson.addProperty("contextSummary", session.contextSummary());
            }

            JsonArray chatArray = new JsonArray();
            if (session.chatLog() != null) {
                for (ChatMessageEntry entry : session.chatLog()) {
                    JsonObject obj = new JsonObject();
                    obj.addProperty("id", entry.id() == null ? "" : entry.id());
                    obj.addProperty("role", entry.role() == null ? "" : entry.role());
                    obj.addProperty("text", entry.text() == null ? "" : entry.text());
                    obj.addProperty("kind", entry.kind() == null ? "" : entry.kind());
                    obj.addProperty("detail", entry.detail() == null ? "" : entry.detail());
                    if (entry.imageIds() != null && !entry.imageIds().isEmpty()) {
                        JsonArray imgs = new JsonArray();
                        for (String imgId : entry.imageIds()) {
                            if (imgId != null && !com.p2s.P2SBackport.isBlank(imgId)) {
                                imgs.add(imgId);
                            }
                        }
                        if (imgs.size() > 0) {
                            obj.add("imageIds", imgs);
                        }
                    }
                    chatArray.add(obj);
                }
            }
            sessionJson.add("chatLog", chatArray);

            JsonArray planArray = new JsonArray();
            if (session.planItems() != null) {
                for (PlanItemEntry item : session.planItems()) {
                    JsonObject obj = new JsonObject();
                    obj.addProperty("step", item.step() == null ? "" : item.step());
                    obj.addProperty("status", item.status() == null ? "pending" : item.status());
                    planArray.add(obj);
                }
            }
            sessionJson.add("planItems", planArray);

            if (session.pendingChoice() != null) {
                JsonObject pendingChoice = new JsonObject();
                pendingChoice.addProperty("requestId", session.pendingChoice().requestId() == null ? "" : session.pendingChoice().requestId());
                pendingChoice.addProperty("prompt", session.pendingChoice().prompt() == null ? "" : session.pendingChoice().prompt());
                JsonArray optionsArray = new JsonArray();
                if (session.pendingChoice().options() != null) {
                    for (ChoiceOptionEntry option : session.pendingChoice().options()) {
                        if (option == null) {
                            continue;
                        }
                        JsonObject optionJson = new JsonObject();
                        optionJson.addProperty("id", option.id() == null ? "" : option.id());
                        optionJson.addProperty("label", option.label() == null ? "" : option.label());
                        optionJson.addProperty("description", option.description() == null ? "" : option.description());
                        optionsArray.add(optionJson);
                    }
                }
                pendingChoice.add("options", optionsArray);
                if (session.pendingChoice().tableJson() != null && !session.pendingChoice().tableJson().isEmpty()) {
                    pendingChoice.addProperty("table", session.pendingChoice().tableJson());
                }
                sessionJson.add("pendingChoice", pendingChoice);
            }
            if (session.scriptStore() != null && !session.scriptStore().entrySet().isEmpty()) {
                sessionJson.add("scriptStore", session.scriptStore());
            }

            Path sessionFile = resolveSessionFile(session.id());
            if (sessionFile == null) {
                P2SMod.LOGGER.warn("Rejected unsafe session id during save: {}", session.id());
                return;
            }
            com.p2s.P2SBackport.writeString(sessionFile, GSON.toJson(sessionJson));
            updateIndex(session);
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed saving session {}: {}", session.id(), e.getMessage());
        }
    }

    public static synchronized List<SessionIndexEntry> listSessions() {
        warnIfLegacyDataExists();
        ensureDirectories();
        List<SessionIndexEntry> entries = new ArrayList<>();
        try {
            if (!Files.exists(indexPath())) {
                return entries;
            }
            JsonElement root = com.p2s.P2SJson.parse(com.p2s.P2SBackport.readString(indexPath()));
            if (!root.isJsonArray()) {
                return entries;
            }
            for (JsonElement elem : root.getAsJsonArray()) {
                if (!elem.isJsonObject()) {
                    continue;
                }
                JsonObject obj = elem.getAsJsonObject();
                String id = getStr(obj, "id");
                if (com.p2s.P2SBackport.isBlank(id)) {
                    continue;
                }
                entries.add(new SessionIndexEntry(
                        id,
                        getStr(obj, "projectId"),
                        getStr(obj, "title"),
                        getLong(obj, "createdAt"),
                        getLong(obj, "updatedAt"),
                        getInt(obj, "messageCount")
                ));
            }
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed reading session index: {}", e.getMessage());
        }
        entries.sort(Comparator.comparingLong(SessionIndexEntry::updatedAt).reversed());
        return entries;
    }

    public static synchronized List<SessionIndexEntry> listSessions(String projectId) {
        String normalizedProjectId = projectId == null ? "" : projectId.trim();
        if (com.p2s.P2SBackport.isBlank(normalizedProjectId)) {
            return com.p2s.P2SBackport.listOf();
        }
        List<SessionIndexEntry> filtered = new ArrayList<>();
        for (SessionIndexEntry entry : listSessions()) {
            if (entry != null && normalizedProjectId.equals(entry.projectId())) {
                filtered.add(entry);
            }
        }
        return filtered;
    }

    public static synchronized SavedSession loadSession(String id) {
        warnIfLegacyDataExists();
        ensureDirectories();
        if (id == null || com.p2s.P2SBackport.isBlank(id)) {
            return null;
        }
        try {
            Path sessionFile = resolveSessionFile(id);
            if (sessionFile == null || !Files.exists(sessionFile)) {
                return null;
            }
            JsonObject root = com.p2s.P2SJson.parse(com.p2s.P2SBackport.readString(sessionFile)).getAsJsonObject();

            List<JsonObject> llmHistory = new ArrayList<>();
            if (root.has("llmHistory") && root.get("llmHistory").isJsonArray()) {
                for (JsonElement elem : root.getAsJsonArray("llmHistory")) {
                    if (elem.isJsonObject()) {
                        llmHistory.add(elem.getAsJsonObject().deepCopy());
                    }
                }
            }

            List<ChatMessageEntry> chatLog = new ArrayList<>();
            if (root.has("chatLog") && root.get("chatLog").isJsonArray()) {
                for (JsonElement elem : root.getAsJsonArray("chatLog")) {
                    if (!elem.isJsonObject()) {
                        continue;
                    }
                    JsonObject obj = elem.getAsJsonObject();
                    List<String> imageIds = new ArrayList<>();
                    if (obj.has("imageIds") && obj.get("imageIds").isJsonArray()) {
                        for (JsonElement imgEl : obj.getAsJsonArray("imageIds")) {
                            if (imgEl != null && imgEl.isJsonPrimitive()) {
                                String imgId = imgEl.getAsString();
                                if (!com.p2s.P2SBackport.isBlank(imgId)) {
                                    imageIds.add(imgId.trim());
                                }
                            }
                        }
                    }
                    chatLog.add(new ChatMessageEntry(
                            getStr(obj, "id"),
                            getStr(obj, "role"),
                            getStr(obj, "text"),
                            getStr(obj, "kind"),
                            getStr(obj, "detail"),
                            imageIds
                    ));
                }
            }

            List<PlanItemEntry> planItems = new ArrayList<>();
            if (root.has("planItems") && root.get("planItems").isJsonArray()) {
                for (JsonElement elem : root.getAsJsonArray("planItems")) {
                    if (!elem.isJsonObject()) {
                        continue;
                    }
                    JsonObject obj = elem.getAsJsonObject();
                    planItems.add(new PlanItemEntry(getStr(obj, "step"), getStr(obj, "status")));
                }
            }

            ChoiceRequestEntry pendingChoice = null;
            if (root.has("pendingChoice") && root.get("pendingChoice").isJsonObject()) {
                JsonObject choiceObj = root.getAsJsonObject("pendingChoice");
                List<ChoiceOptionEntry> options = new ArrayList<>();
                if (choiceObj.has("options") && choiceObj.get("options").isJsonArray()) {
                    for (JsonElement elem : choiceObj.getAsJsonArray("options")) {
                        if (!elem.isJsonObject()) {
                            continue;
                        }
                        JsonObject optionObj = elem.getAsJsonObject();
                        options.add(new ChoiceOptionEntry(
                                getStr(optionObj, "id"),
                                getStr(optionObj, "label"),
                                getStr(optionObj, "description")
                        ));
                    }
                }
                pendingChoice = new ChoiceRequestEntry(
                        getStr(choiceObj, "requestId"),
                        getStr(choiceObj, "prompt"),
                        options,
                        getStr(choiceObj, "table")
                );
            }

            return new SavedSession(
                    getStr(root, "id"),
                    getStr(root, "projectId"),
                    getStr(root, "title"),
                    getLong(root, "createdAt"),
                    getLong(root, "updatedAt"),
                    getInt(root, "messageCount"),
                    llmHistory,
                    chatLog,
                    planItems,
                    getStr(root, "planExplanation"),
                    getStr(root, "selectedWorkspacePath"),
                    pendingChoice,
                    root.has("scriptStore") && root.get("scriptStore").isJsonObject()
                            ? root.getAsJsonObject("scriptStore") : new JsonObject(),
                    getInt(root, "firstKept"), getStr(root, "contextSummary")
            );
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed loading session {}: {}", id, e.getMessage());
            return null;
        }
    }

    public static synchronized boolean deleteSession(String id) {
        warnIfLegacyDataExists();
        ensureDirectories();
        if (id == null || com.p2s.P2SBackport.isBlank(id)) {
            return false;
        }
        try {
            Path sessionFile = resolveSessionFile(id);
            if (sessionFile == null) {
                return false;
            }
            Files.deleteIfExists(sessionFile);
            List<SessionIndexEntry> entries = listSessions();
            entries.removeIf(entry -> id.equals(entry.id()));
            writeIndex(entries);
            return true;
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed deleting session {}: {}", id, e.getMessage());
            return false;
        }
    }

    public static synchronized boolean hasLegacyData() {
        try {
            Path legacy = legacyDir();
            if (!Files.exists(legacy) || !Files.isDirectory(legacy)) {
                return false;
            }
            try (java.util.stream.Stream<java.nio.file.Path> entries = Files.list(legacy)) {
                return entries.findAny().isPresent();
            }
        } catch (Exception ignored) {
            return false;
        }
    }

    public static synchronized String legacyWarningMessage() {
        return "Legacy P2S session data is not supported by this version. Clear old p2s session data before use.";
    }

    private static void updateIndex(SavedSession session) {
        List<SessionIndexEntry> entries = listSessions();
        entries.removeIf(entry -> session.id().equals(entry.id()));
        entries.add(new SessionIndexEntry(
                session.id(),
                session.projectId() == null ? "" : session.projectId(),
                session.title() == null ? "" : session.title(),
                session.createdAt(),
                session.updatedAt(),
                session.messageCount()
        ));
        entries.sort(Comparator.comparingLong(SessionIndexEntry::updatedAt).reversed());
        while (entries.size() > MAX_SAVED_SESSIONS) {
            SessionIndexEntry oldest = entries.remove(entries.size() - 1);
            try {
                Path oldFile = resolveSessionFile(oldest.id());
                if (oldFile != null) {
                    Files.deleteIfExists(oldFile);
                }
            } catch (Exception ignored) {
            }
        }
        writeIndex(entries);
    }

    private static void writeIndex(List<SessionIndexEntry> entries) {
        try {
            ensureDirectories();
            JsonArray arr = new JsonArray();
            entries.stream()
                    .sorted(Comparator.comparingLong(SessionIndexEntry::updatedAt).reversed())
                    .forEach(entry -> {
                        JsonObject obj = new JsonObject();
                        obj.addProperty("id", entry.id());
                        obj.addProperty("projectId", entry.projectId());
                        obj.addProperty("title", entry.title());
                        obj.addProperty("createdAt", entry.createdAt());
                        obj.addProperty("updatedAt", entry.updatedAt());
                        obj.addProperty("messageCount", entry.messageCount());
                        arr.add(obj);
                    });
            com.p2s.P2SBackport.writeString(indexPath(), GSON.toJson(arr));
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed writing session index: {}", e.getMessage());
        }
    }

    private static void ensureDirectories() {
        try {
            Files.createDirectories(sessionsDir());
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed creating session directories: {}", e.getMessage());
        }
    }

    private static void warnIfLegacyDataExists() {
        if (legacyWarned || !hasLegacyData()) {
            return;
        }
        legacyWarned = true;
        P2SMod.LOGGER.warn(legacyWarningMessage());
    }

    private static String getStr(JsonObject obj, String key) {
        if (obj == null || key == null || !obj.has(key) || !obj.get(key).isJsonPrimitive()) {
            return "";
        }
        try {
            return obj.get(key).getAsString();
        } catch (Exception e) {
            return "";
        }
    }

    private static int getInt(JsonObject obj, String key) {
        if (obj == null || key == null || !obj.has(key) || !obj.get(key).isJsonPrimitive()) {
            return 0;
        }
        try {
            return obj.get(key).getAsInt();
        } catch (Exception e) {
            return 0;
        }
    }

    private static long getLong(JsonObject obj, String key) {
        if (obj == null || key == null || !obj.has(key) || !obj.get(key).isJsonPrimitive()) {
            return 0L;
        }
        try {
            return obj.get(key).getAsLong();
        } catch (Exception e) {
            return 0L;
        }
    }
}
