package com.p2s;

import com.google.gson.Gson;
import com.p2s.agent.llm.ModelListClient;
import com.p2s.agent.llm.ImageGenClient;
import com.p2s.agent.llm.ImageGenProtocol;
import com.p2s.agent.llm.LlmApi;
import com.p2s.agent.llm.LlmRequestConfig;
import com.p2s.agent.llm.ThinkingLevel;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.p2s.compat.P2SGameCompat;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.item.Item;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class P2SClientConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("p2s_client.json");
    private static final String DEFAULT_SELECTION_ITEM_ID = "minecraft:spectral_arrow";
    private static final String DEFAULT_API_URL = P2SDefaults.DEFAULT_API_URL;
    private static final String DEFAULT_API_KEY = P2SDefaults.DEFAULT_API_KEY;
    private static final String DEFAULT_MODEL = P2SDefaults.DEFAULT_MODEL;
    private static final int DEFAULT_TIMEOUT_SECONDS = P2SDefaults.DEFAULT_TIMEOUT_SECONDS;
    private static final boolean DEFAULT_USE_TOOL_CALL = P2SDefaults.DEFAULT_USE_TOOL_CALL;
    private static final boolean DEFAULT_USE_STREAMING = true;
    private static final boolean DEFAULT_AUTO_APPLY_PATCH = false;
    private static final boolean DEFAULT_AUTO_COMPACT_ENABLED = true;
    private static final int DEFAULT_CONTEXT_WINDOW_TOKENS = 128_000;
    private static final int DEFAULT_COMPACT_KEEP_RECENT_TOKENS = 20_000;
    private static final boolean DEFAULT_PERSISTENT_MEMORY_ENABLED = true;
    private static final int DEFAULT_PERSISTENT_MEMORY_MAX_GLOBAL_ENTRIES = 16;
    private static final int DEFAULT_PERSISTENT_MEMORY_MAX_PROJECT_ENTRIES = 24;
    private static final int DEFAULT_SESSION_JOB_TIMEOUT_SECONDS = P2SDefaults.DEFAULT_SESSION_JOB_TIMEOUT_SECONDS;
    private static final int DEFAULT_MAX_PATCH_OPS = P2SDefaults.DEFAULT_MAX_PATCH_OPS;
    private static final int DEFAULT_MAX_BLOCKS_PER_COMMIT = P2SDefaults.DEFAULT_MAX_BLOCKS_PER_COMMIT;
    private static final boolean DEFAULT_CONFIRM_REQUIRED = P2SDefaults.DEFAULT_CONFIRM_REQUIRED;
    private static final int DEFAULT_RISK_AUTO_APPLY_THRESHOLD = P2SDefaults.DEFAULT_RISK_AUTO_APPLY_THRESHOLD;
    private static final boolean DEFAULT_IMAGE_GEN_ENABLED = false;
    private static final boolean DEFAULT_IMAGE_GEN_AGENT_TOOL_ENABLED = true;
    private static final String DEFAULT_IMAGE_GEN_PROTOCOL = ImageGenProtocol.OPENAI_IMAGES.id();
    private static final String DEFAULT_IMAGE_GEN_SIZE = "1024x1024";
    private static final int DEFAULT_IMAGE_GEN_MAX_EDGE = 1024;
    private static final int DEFAULT_IMAGE_GEN_TIMEOUT_SECONDS = 120;
    private static final String DEFAULT_COMPACT_PROMPT = "You are performing a CONTEXT CHECKPOINT COMPACTION for a Prompt2Structure client session.\n"
            + "Create a concise handoff summary for another model that will continue the same task.\n"
            + "\n"
            + "Include:\n"
            + "- Current progress and key decisions already made\n"
            + "- User preferences, constraints, and current project/workspace context if available\n"
            + "- Pending patch or pending choice details if they exist\n"
            + "- Important coordinates, paths, block IDs, tool results, or references needed to continue\n"
            + "- Clear next steps for the next model\n"
            + "\n"
            + "Be concise, structured, and focused on helping the next model continue without redoing completed work.\n";

    private static String selectionItemId = DEFAULT_SELECTION_ITEM_ID;
    private static String apiUrl = DEFAULT_API_URL;
    private static String apiKey = DEFAULT_API_KEY;
    private static String model = DEFAULT_MODEL;
    private static int httpTimeoutSeconds = DEFAULT_TIMEOUT_SECONDS;
    private static boolean useToolCall = DEFAULT_USE_TOOL_CALL;
    private static boolean useStreaming = DEFAULT_USE_STREAMING;
    /** Optional sampling settings; null means the field is not sent to the provider. */
    private static Double temperature;
    private static JsonObject protocolSettings = new JsonObject();
    private static Integer maxTokens;
    private static boolean autoApplyPatch = DEFAULT_AUTO_APPLY_PATCH;
    /** "v2" (default) or "legacy": which agent tool set the client uses. */
    private static final String DEFAULT_TOOLSET = "v2";
    private static final boolean DEFAULT_LIQUID_GLASS = true;
    private static String toolset = DEFAULT_TOOLSET;
    private static String themeId = "";
    private static boolean liquidGlass = DEFAULT_LIQUID_GLASS;
    private static String extraInstructions = "";
    private static boolean autoCompactEnabled = DEFAULT_AUTO_COMPACT_ENABLED;
    private static int contextWindowTokens = DEFAULT_CONTEXT_WINDOW_TOKENS;
    private static int compactKeepRecentTokens = DEFAULT_COMPACT_KEEP_RECENT_TOKENS;
    private static boolean persistentMemoryEnabled = DEFAULT_PERSISTENT_MEMORY_ENABLED;
    private static int persistentMemoryMaxGlobalEntries = DEFAULT_PERSISTENT_MEMORY_MAX_GLOBAL_ENTRIES;
    private static int persistentMemoryMaxProjectEntries = DEFAULT_PERSISTENT_MEMORY_MAX_PROJECT_ENTRIES;
    private static String compactPrompt = DEFAULT_COMPACT_PROMPT;
    private static int sessionJobTimeoutSeconds = DEFAULT_SESSION_JOB_TIMEOUT_SECONDS;
    private static int maxPatchOps = DEFAULT_MAX_PATCH_OPS;
    private static int maxBlocksPerCommit = DEFAULT_MAX_BLOCKS_PER_COMMIT;
    private static boolean confirmRequired = DEFAULT_CONFIRM_REQUIRED;
    private static int riskAutoApplyThreshold = DEFAULT_RISK_AUTO_APPLY_THRESHOLD;
    private static boolean imageGenEnabled = DEFAULT_IMAGE_GEN_ENABLED;
    private static boolean imageGenAgentToolEnabled = DEFAULT_IMAGE_GEN_AGENT_TOOL_ENABLED;
    private static String imageGenProtocol = DEFAULT_IMAGE_GEN_PROTOCOL;
    private static String imageGenApiUrl = "";
    private static String imageGenApiKey = "";
    private static String imageGenModel = "";
    private static String imageGenSize = DEFAULT_IMAGE_GEN_SIZE;
    private static int imageGenMaxEdge = DEFAULT_IMAGE_GEN_MAX_EDGE;
    private static int imageGenTimeoutSeconds = DEFAULT_IMAGE_GEN_TIMEOUT_SECONDS;
    private static final Map<String, List<String>> workspaceFoldersByProject = new LinkedHashMap<>();

    private P2SClientConfig() {
    }

    public static synchronized void reload() {
        load();
    }

    public static synchronized String getThemeId() {
        return themeId;
    }

    public static synchronized void setThemeId(String id) {
        if (!id.equals(themeId)) {
            themeId = id;
            save();
        }
    }

    public static synchronized boolean isLiquidGlassEnabled() {
        return liquidGlass;
    }

    public static synchronized void setLiquidGlassEnabled(boolean enabled) {
        if (liquidGlass != enabled) {
            liquidGlass = enabled;
            save();
        }
    }

    public static synchronized String getSelectionItemId() {
        return selectionItemId;
    }

    public static synchronized boolean setSelectionItemId(String rawItemId, boolean persist) {
        String normalized = normalizeItemId(rawItemId);
        if (normalized == null) {
            return false;
        }
        selectionItemId = normalized;
        if (persist) {
            save();
        }
        return true;
    }

    public static String defaultSelectionItemId() {
        return DEFAULT_SELECTION_ITEM_ID;
    }

    public static synchronized String getApiUrl() {
        return apiUrl;
    }

    public static synchronized String getApiKey() {
        return apiKey;
    }

    public static synchronized LlmApi protocol() {
        return LlmApi.parse(setting("api"));
    }

    public static synchronized ThinkingLevel thinking() {
        return ThinkingLevel.parse(setting("thinking"));
    }

    public static synchronized Double temperature() {
        return temperature;
    }

    public static synchronized Integer getMaxTokens() {
        return maxTokens;
    }

    public static synchronized void setProtocolOptions(LlmApi api, ThinkingLevel thinking, Double value, Integer outputLimit) {
        setProtocolOptions(api, thinking, value);
        maxTokens = normalizePositiveInt(outputLimit);
    }

    public static synchronized void setProtocolOptions(LlmApi api, ThinkingLevel thinking, Double value) {
        protocolSettings.addProperty("api", api.id());
        if (thinking == null) protocolSettings.remove("thinking");
        else protocolSettings.addProperty("thinking", thinking.id());
        temperature = value;
    }

    private static String setting(String key) {
        return protocolSettings.has(key) && protocolSettings.get(key).isJsonPrimitive()
                ? protocolSettings.get(key).getAsString() : "";
    }

    private static JsonObject options(String key) {
        return protocolSettings.has(key) && protocolSettings.get(key).isJsonObject()
                ? protocolSettings.getAsJsonObject(key) : new JsonObject();
    }

    public static synchronized String getModel() {
        return model;
    }

    public static synchronized int getHttpTimeoutSeconds() {
        return httpTimeoutSeconds;
    }

    public static synchronized boolean isUseToolCall() {
        return useToolCall;
    }

    public static synchronized String getSystemPrompt() {
        return AgentPrompt.compose(isToolsetV2(), extraInstructions);
    }

    public static synchronized String getExtraInstructions() {
        return extraInstructions;
    }

    public static synchronized boolean getUseStreaming() {
        return useStreaming;
    }

    public static synchronized boolean isToolsetV2() {
        return !"legacy".equals(toolset);
    }

    public static synchronized String getToolset() {
        return toolset;
    }

    public static synchronized boolean getAutoApplyPatch() {
        return autoApplyPatch;
    }

    public static synchronized boolean isAutoCompactEnabled() {
        return autoCompactEnabled;
    }

    public static synchronized int getContextWindowTokens() {
        return contextWindowTokens;
    }

    public static synchronized int getCompactKeepRecentTokens() {
        return compactKeepRecentTokens;
    }

    public static synchronized boolean isPersistentMemoryEnabled() {
        return persistentMemoryEnabled;
    }

    public static synchronized int getPersistentMemoryMaxGlobalEntries() {
        return persistentMemoryMaxGlobalEntries;
    }

    public static synchronized int getPersistentMemoryMaxProjectEntries() {
        return persistentMemoryMaxProjectEntries;
    }

    public static synchronized String getCompactPrompt() {
        return compactPrompt;
    }

    public static synchronized int getSessionJobTimeoutSeconds() {
        return sessionJobTimeoutSeconds;
    }

    public static synchronized int getMaxPatchOps() {
        return maxPatchOps;
    }

    public static synchronized int getMaxBlocksPerCommit() {
        return maxBlocksPerCommit;
    }

    public static synchronized boolean getConfirmRequired() {
        return confirmRequired;
    }

    public static synchronized int getRiskAutoApplyThreshold() {
        return riskAutoApplyThreshold;
    }

    public static synchronized boolean isImageGenEnabled() {
        return imageGenEnabled;
    }

    public static synchronized boolean isImageGenAgentToolEnabled() {
        return imageGenAgentToolEnabled;
    }

    public static synchronized ImageGenProtocol getImageGenProtocol() {
        return ImageGenProtocol.parse(imageGenProtocol);
    }

    public static synchronized String getImageGenApiUrl() {
        return imageGenApiUrl;
    }

    public static synchronized String getImageGenApiKey() {
        return imageGenApiKey;
    }

    public static synchronized String getImageGenModel() {
        return imageGenModel;
    }

    public static synchronized String getImageGenSize() {
        return imageGenSize;
    }

    public static synchronized int getImageGenMaxEdge() {
        return imageGenMaxEdge;
    }

    public static synchronized int getImageGenTimeoutSeconds() {
        return imageGenTimeoutSeconds;
    }

    public static synchronized String resolveEffectiveImageGenApiUrl() {
        return P2SBackport.isBlank(imageGenApiUrl) ? ModelListClient.apiBaseUrl(apiUrl) : imageGenApiUrl;
    }

    public static synchronized String resolveEffectiveImageGenApiKey() {
        return ModelListClient.imageApiKey(imageGenApiKey, imageGenApiUrl, apiKey, apiUrl);
    }

    public static synchronized boolean isImageGenReady() {
        return imageGenEnabled && !P2SBackport.isBlank(imageGenModel);
    }

    public static synchronized boolean isAgentImageGenAvailable() {
        return isImageGenReady() && imageGenAgentToolEnabled;
    }

    public static synchronized ImageGenClient.Config imageGenClientConfig() {
        return new ImageGenClient.Config(
                getImageGenProtocol(),
                resolveEffectiveImageGenApiUrl(),
                resolveEffectiveImageGenApiKey(),
                imageGenModel,
                imageGenSize,
                imageGenTimeoutSeconds
        );
    }

    public static synchronized boolean setImageGenConfig(
            boolean enabled,
            boolean agentToolEnabled,
            ImageGenProtocol protocol,
            String rawApiUrl,
            String rawApiKey,
            String rawModel,
            String rawSize,
            Integer rawMaxEdge,
            boolean persist
    ) {
        int nextMaxEdge = rawMaxEdge == null ? imageGenMaxEdge : Math.max(256, Math.min(2048, rawMaxEdge));
        String nextSize = rawSize == null || P2SBackport.isBlank(rawSize) ? DEFAULT_IMAGE_GEN_SIZE : rawSize.trim();
        imageGenEnabled = enabled;
        imageGenAgentToolEnabled = agentToolEnabled;
        imageGenProtocol = (protocol == null ? ImageGenProtocol.OPENAI_IMAGES : protocol).id();
        imageGenApiUrl = rawApiUrl == null ? "" : rawApiUrl.trim();
        imageGenApiKey = rawApiKey == null ? "" : rawApiKey.trim();
        imageGenModel = rawModel == null ? "" : rawModel.trim();
        imageGenSize = nextSize;
        imageGenMaxEdge = nextMaxEdge;
        if (persist) {
            save();
        }
        return true;
    }

    public static synchronized JsonObject patchRuntimeSettingsPayload() {
        JsonObject payload = new JsonObject();
        payload.addProperty("maxPatchOps", maxPatchOps);
        payload.addProperty("maxBlocksPerCommit", maxBlocksPerCommit);
        payload.addProperty("confirmRequired", confirmRequired);
        payload.addProperty("riskAutoApplyThreshold", riskAutoApplyThreshold);
        return payload;
    }

    public static synchronized void setAutoApplyPatch(boolean value, boolean persist) {
        autoApplyPatch = value;
        if (persist) {
            save();
        }
    }

    public static synchronized void setUseStreaming(boolean value, boolean persist) {
        useStreaming = value;
        if (persist) {
            save();
        }
    }

    public static synchronized void setPersistentMemoryEnabled(boolean value, boolean persist) {
        persistentMemoryEnabled = value;
        if (persist) {
            save();
        }
    }

    public static synchronized List<String> getWorkspaceFolders(String projectId) {
        String key = normalizeProjectKey(projectId);
        if (key == null) {
            return P2SBackport.listOf();
        }
        List<String> folders = workspaceFoldersByProject.get(key);
        return folders == null ? P2SBackport.listOf() : P2SBackport.listCopyOf(folders);
    }

    public static synchronized void addWorkspaceFolder(String projectId, String folderPath, boolean persist) {
        String key = normalizeProjectKey(projectId);
        String normalizedFolder = normalizeFolderPath(folderPath);
        if (key == null || normalizedFolder == null) {
            return;
        }
        List<String> current = new ArrayList<>(workspaceFoldersByProject.getOrDefault(key, P2SBackport.listOf()));
        LinkedHashSet<String> merged = new LinkedHashSet<>(normalizeFolderList(current));
        merged.add(normalizedFolder);
        workspaceFoldersByProject.put(key, new ArrayList<>(merged));
        if (persist) {
            save();
        }
    }

    public static synchronized void ensureWorkspaceFoldersForPath(String projectId, String workspacePath, boolean persist) {
        String key = normalizeProjectKey(projectId);
        String normalizedPath = normalizeFolderPath(workspacePath);
        if (key == null || normalizedPath == null) {
            return;
        }
        int slash = normalizedPath.lastIndexOf('/');
        if (slash <= 0) {
            return;
        }
        Set<String> folders = new LinkedHashSet<>(workspaceFoldersByProject.getOrDefault(key, P2SBackport.listOf()));
        while (slash > 0) {
            folders.add(normalizedPath.substring(0, slash));
            slash = normalizedPath.lastIndexOf('/', slash - 1);
        }
        workspaceFoldersByProject.put(key, new ArrayList<>(normalizeFolderList(folders)));
        if (persist) {
            save();
        }
    }

    public static synchronized void removeWorkspaceFolder(String projectId, String folderPath, boolean persist) {
        String key = normalizeProjectKey(projectId);
        String normalizedFolder = normalizeFolderPath(folderPath);
        if (key == null || normalizedFolder == null) {
            return;
        }
        List<String> current = new ArrayList<>(workspaceFoldersByProject.getOrDefault(key, P2SBackport.listOf()));
        current.removeIf(folder -> folder.equals(normalizedFolder) || folder.startsWith(normalizedFolder + "/"));
        if (current.isEmpty()) {
            workspaceFoldersByProject.remove(key);
        } else {
            workspaceFoldersByProject.put(key, new ArrayList<>(normalizeFolderList(current)));
        }
        if (persist) {
            save();
        }
    }

    public static synchronized boolean setLlmConfig(
            String rawApiUrl,
            String rawApiKey,
            String rawModel,
            Integer rawTimeoutSeconds,
            Boolean rawUseToolCall,
            Integer rawSessionJobTimeoutSeconds,
            Integer rawMaxPatchOps,
            Integer rawMaxBlocksPerCommit,
            Boolean rawConfirmRequired,
            Integer rawRiskAutoApplyThreshold,
            Integer rawContextWindowTokens,
            Integer rawCompactKeepRecentTokens,
            Integer rawPersistentMemoryMaxGlobalEntries,
            Integer rawPersistentMemoryMaxProjectEntries,
            String rawSystemPrompt,
            boolean persist
    ) {
        String nextApiUrl = normalizeNonBlank(rawApiUrl);
        String nextApiKey = normalizeNonBlank(rawApiKey);
        String nextModel = normalizeNonBlank(rawModel);
        Integer nextTimeout = normalizePositiveInt(rawTimeoutSeconds);
        Boolean nextToolCall = rawUseToolCall;
        Integer nextSessionJobTimeoutSeconds = normalizePositiveInt(rawSessionJobTimeoutSeconds);
        Integer nextMaxPatchOps = normalizePositiveInt(rawMaxPatchOps);
        Integer nextMaxBlocksPerCommit = normalizePositiveInt(rawMaxBlocksPerCommit);
        Boolean nextConfirmRequired = rawConfirmRequired;
        Integer nextRiskAutoApplyThreshold = normalizeThreshold(rawRiskAutoApplyThreshold);
        Integer nextContextWindowTokens = normalizePositiveInt(rawContextWindowTokens);
        Integer nextCompactKeepRecentTokens = normalizePositiveInt(rawCompactKeepRecentTokens);
        Integer nextPersistentMemoryMaxGlobalEntries = normalizePositiveInt(rawPersistentMemoryMaxGlobalEntries);
        Integer nextPersistentMemoryMaxProjectEntries = normalizePositiveInt(rawPersistentMemoryMaxProjectEntries);
        String nextSystemPrompt = rawSystemPrompt == null ? "" : rawSystemPrompt.trim();

        if (nextApiUrl == null
                || nextModel == null
                || nextTimeout == null
                || nextToolCall == null
                || nextSessionJobTimeoutSeconds == null
                || nextMaxPatchOps == null
                || nextMaxBlocksPerCommit == null
                || nextConfirmRequired == null
                || nextRiskAutoApplyThreshold == null
                || nextContextWindowTokens == null
                || nextCompactKeepRecentTokens == null
                || nextPersistentMemoryMaxGlobalEntries == null
                || nextPersistentMemoryMaxProjectEntries == null) {
            return false;
        }

        apiUrl = nextApiUrl;
        apiKey = nextApiKey == null ? "" : nextApiKey;
        model = nextModel;
        httpTimeoutSeconds = nextTimeout;
        useToolCall = nextToolCall;
        sessionJobTimeoutSeconds = nextSessionJobTimeoutSeconds;
        maxPatchOps = nextMaxPatchOps;
        maxBlocksPerCommit = nextMaxBlocksPerCommit;
        confirmRequired = nextConfirmRequired;
        riskAutoApplyThreshold = nextRiskAutoApplyThreshold;
        contextWindowTokens = nextContextWindowTokens;
        compactKeepRecentTokens = nextCompactKeepRecentTokens;
        persistentMemoryMaxGlobalEntries = nextPersistentMemoryMaxGlobalEntries;
        persistentMemoryMaxProjectEntries = nextPersistentMemoryMaxProjectEntries;
        extraInstructions = nextSystemPrompt;
        if (persist) {
            save();
        }
        return true;
    }

    public static synchronized void resetLlmConfigDefaults(boolean persist) {
        protocolSettings = new JsonObject();
        temperature = null;
        maxTokens = null;
        apiUrl = DEFAULT_API_URL;
        apiKey = DEFAULT_API_KEY;
        model = DEFAULT_MODEL;
        httpTimeoutSeconds = DEFAULT_TIMEOUT_SECONDS;
        useToolCall = DEFAULT_USE_TOOL_CALL;
        useStreaming = DEFAULT_USE_STREAMING;
        autoApplyPatch = DEFAULT_AUTO_APPLY_PATCH;
        extraInstructions = "";
        autoCompactEnabled = DEFAULT_AUTO_COMPACT_ENABLED;
        contextWindowTokens = DEFAULT_CONTEXT_WINDOW_TOKENS;
        compactKeepRecentTokens = DEFAULT_COMPACT_KEEP_RECENT_TOKENS;
        persistentMemoryEnabled = DEFAULT_PERSISTENT_MEMORY_ENABLED;
        persistentMemoryMaxGlobalEntries = DEFAULT_PERSISTENT_MEMORY_MAX_GLOBAL_ENTRIES;
        persistentMemoryMaxProjectEntries = DEFAULT_PERSISTENT_MEMORY_MAX_PROJECT_ENTRIES;
        compactPrompt = DEFAULT_COMPACT_PROMPT;
        sessionJobTimeoutSeconds = DEFAULT_SESSION_JOB_TIMEOUT_SECONDS;
        maxPatchOps = DEFAULT_MAX_PATCH_OPS;
        maxBlocksPerCommit = DEFAULT_MAX_BLOCKS_PER_COMMIT;
        confirmRequired = DEFAULT_CONFIRM_REQUIRED;
        riskAutoApplyThreshold = DEFAULT_RISK_AUTO_APPLY_THRESHOLD;
        imageGenEnabled = DEFAULT_IMAGE_GEN_ENABLED;
        imageGenAgentToolEnabled = DEFAULT_IMAGE_GEN_AGENT_TOOL_ENABLED;
        imageGenProtocol = DEFAULT_IMAGE_GEN_PROTOCOL;
        imageGenApiUrl = "";
        imageGenApiKey = "";
        imageGenModel = "";
        imageGenSize = DEFAULT_IMAGE_GEN_SIZE;
        imageGenMaxEdge = DEFAULT_IMAGE_GEN_MAX_EDGE;
        imageGenTimeoutSeconds = DEFAULT_IMAGE_GEN_TIMEOUT_SECONDS;
        if (persist) {
            save();
        }
    }

    public static synchronized LlmRequestConfig llmRequestConfig() {
        Map<String, String> headers = new LinkedHashMap<>();
        options("headers").entrySet().forEach(entry -> {
            if (entry.getValue().isJsonPrimitive()) headers.put(entry.getKey(), entry.getValue().getAsString());
        });
        return new LlmRequestConfig(protocol(), LlmRequestConfig.connectionId(apiUrl), apiUrl, apiKey,
                model, httpTimeoutSeconds, useToolCall, useStreaming, thinking(),
                optionalInt(protocolSettings, "thinkingBudget"), temperature, optionalDouble(protocolSettings, "topP"),
                maxTokens, headers, options("extraBody"), options("compat"), options("providerOptions"));
    }

    public static boolean isSelectionItem(Item item) {
        if (item == null) {
            return false;
        }
        String currentId;
        synchronized (P2SClientConfig.class) {
            currentId = selectionItemId;
        }
        return P2SGameCompat.isItemWithId(item, currentId);
    }

    private static void load() {
        String loaded = null;
        String loadedApiUrl = null;
        String loadedApiKey = null;
        String loadedModel = null;
        Integer loadedTimeout = null;
        Boolean loadedUseToolCall = null;
        Boolean loadedUseStreaming = null;
        Double loadedTemperature = null;
        Integer loadedMaxTokens = null;
        Boolean loadedAutoApplyPatch = null;
        String loadedToolset = null;
        String loadedTheme = "";
        Boolean loadedLiquidGlass = null;
        Boolean loadedAutoCompactEnabled = null;
        Integer loadedContextWindowTokens = null;
        Integer loadedCompactKeepRecentTokens = null;
        Boolean loadedPersistentMemoryEnabled = null;
        Integer loadedPersistentMemoryMaxGlobalEntries = null;
        Integer loadedPersistentMemoryMaxProjectEntries = null;
        Integer loadedSessionJobTimeoutSeconds = null;
        Integer loadedMaxPatchOps = null;
        Integer loadedMaxBlocksPerCommit = null;
        Boolean loadedConfirmRequired = null;
        Integer loadedRiskAutoApplyThreshold = null;
        Boolean loadedImageGenEnabled = null;
        Boolean loadedImageGenAgentToolEnabled = null;
        String loadedImageGenProtocol = null;
        String loadedImageGenApiUrl = null;
        String loadedImageGenApiKey = null;
        String loadedImageGenModel = null;
        String loadedImageGenSize = null;
        Integer loadedImageGenMaxEdge = null;
        Integer loadedImageGenTimeoutSeconds = null;
        String loadedSystemPrompt = null;
        boolean hasExtraInstructions = false;
        String loadedCompactPrompt = null;
        Map<String, List<String>> loadedFolders = new LinkedHashMap<>();
        try {
            if (Files.exists(CONFIG_PATH)) {
                JsonObject root = P2SJson.parse(P2SBackport.readString(CONFIG_PATH)).getAsJsonObject();
                if (root.get("theme") instanceof JsonPrimitive) {
                    JsonPrimitive value = (JsonPrimitive) root.get("theme");
                    if (value.isString()) {
                        loadedTheme = value.getAsString();
                    }
                }
                loadedLiquidGlass = root.has("liquidGlass") ? root.get("liquidGlass").getAsBoolean() : null;
                loaded = root.has("selectionItem") ? root.get("selectionItem").getAsString() : null;
                loadedApiUrl = root.has("apiUrl") ? root.get("apiUrl").getAsString() : null;
                loadedApiKey = root.has("apiKey") ? root.get("apiKey").getAsString() : null;
                loadedModel = root.has("model") ? root.get("model").getAsString() : null;
                loadedTimeout = root.has("httpTimeoutSeconds") ? root.get("httpTimeoutSeconds").getAsInt() : null;
                loadedUseToolCall = root.has("useToolCall") ? root.get("useToolCall").getAsBoolean() : null;
                loadedUseStreaming = root.has("useStreaming") ? root.get("useStreaming").getAsBoolean() : null;
                protocolSettings = root.has("llm") && root.get("llm").isJsonObject()
                        ? root.getAsJsonObject("llm").deepCopy() : new JsonObject();
                loadedTemperature = optionalDouble(root, "temperature");
                loadedMaxTokens = optionalInt(root, "maxTokens");
                loadedAutoApplyPatch = root.has("autoApplyPatch") ? root.get("autoApplyPatch").getAsBoolean() : null;
                loadedToolset = root.has("toolset") ? root.get("toolset").getAsString() : null;
                hasExtraInstructions = root.has("extraInstructions");
                loadedSystemPrompt = hasExtraInstructions ? root.get("extraInstructions").getAsString()
                        : root.has("systemPrompt") ? root.get("systemPrompt").getAsString() : null;
                loadedAutoCompactEnabled = root.has("autoCompactEnabled") ? root.get("autoCompactEnabled").getAsBoolean() : null;
                if (root.has("contextWindowTokens")) {
                    loadedContextWindowTokens = root.get("contextWindowTokens").getAsInt();
                } else if (root.has("autoCompactTokenLimit")) {
                    int old = root.get("autoCompactTokenLimit").getAsInt();
                    if (old > 0 && old != 24_000) {
                        loadedContextWindowTokens = (int) Math.min(Integer.MAX_VALUE, old + Math.min(16_384L, old / 3L));
                    }
                }
                loadedCompactKeepRecentTokens = root.has("compactKeepRecentTokens") ? root.get("compactKeepRecentTokens").getAsInt()
                        : root.has("compactRetainUserTokenBudget") ? root.get("compactRetainUserTokenBudget").getAsInt() : null;
                loadedPersistentMemoryEnabled = root.has("persistentMemoryEnabled") ? root.get("persistentMemoryEnabled").getAsBoolean() : null;
                loadedPersistentMemoryMaxGlobalEntries = root.has("persistentMemoryMaxGlobalEntries") ? root.get("persistentMemoryMaxGlobalEntries").getAsInt() : null;
                loadedPersistentMemoryMaxProjectEntries = root.has("persistentMemoryMaxProjectEntries") ? root.get("persistentMemoryMaxProjectEntries").getAsInt() : null;
                loadedSessionJobTimeoutSeconds = root.has("sessionJobTimeoutSeconds") ? root.get("sessionJobTimeoutSeconds").getAsInt() : null;
                loadedMaxPatchOps = root.has("maxPatchOps") ? root.get("maxPatchOps").getAsInt() : null;
                loadedMaxBlocksPerCommit = root.has("maxBlocksPerCommit") ? root.get("maxBlocksPerCommit").getAsInt() : null;
                loadedConfirmRequired = root.has("confirmRequired") ? root.get("confirmRequired").getAsBoolean() : null;
                loadedRiskAutoApplyThreshold = root.has("riskAutoApplyThreshold") ? root.get("riskAutoApplyThreshold").getAsInt() : null;
                loadedImageGenEnabled = root.has("imageGenEnabled") ? root.get("imageGenEnabled").getAsBoolean() : null;
                loadedImageGenAgentToolEnabled = root.has("imageGenAgentToolEnabled") ? root.get("imageGenAgentToolEnabled").getAsBoolean() : null;
                loadedImageGenProtocol = root.has("imageGenProtocol") ? root.get("imageGenProtocol").getAsString() : null;
                loadedImageGenApiUrl = root.has("imageGenApiUrl") ? root.get("imageGenApiUrl").getAsString() : null;
                loadedImageGenApiKey = root.has("imageGenApiKey") ? root.get("imageGenApiKey").getAsString() : null;
                loadedImageGenModel = root.has("imageGenModel") ? root.get("imageGenModel").getAsString() : null;
                loadedImageGenSize = root.has("imageGenSize") ? root.get("imageGenSize").getAsString() : null;
                loadedImageGenMaxEdge = optionalInt(root, "imageGenMaxEdge");
                loadedImageGenTimeoutSeconds = optionalInt(root, "imageGenTimeoutSeconds");
                loadedCompactPrompt = root.has("compactPrompt") ? root.get("compactPrompt").getAsString() : null;
                if (root.has("workspaceFoldersByProject") && root.get("workspaceFoldersByProject").isJsonObject()) {
                    JsonObject foldersRoot = root.getAsJsonObject("workspaceFoldersByProject");
                    for (Map.Entry<String, JsonElement> entry : foldersRoot.entrySet()) {
                        String projectKey = normalizeProjectKey(entry.getKey());
                        if (projectKey == null || entry.getValue() == null || !entry.getValue().isJsonArray()) {
                            continue;
                        }
                        List<String> folderList = new ArrayList<>();
                        JsonArray arr = entry.getValue().getAsJsonArray();
                        for (JsonElement element : arr) {
                            if (element != null && element.isJsonPrimitive()) {
                                String folder = normalizeFolderPath(element.getAsString());
                                if (folder != null) {
                                    folderList.add(folder);
                                }
                            }
                        }
                        List<String> normalizedFolders = normalizeFolderList(folderList);
                        if (!normalizedFolders.isEmpty()) {
                            loadedFolders.put(projectKey, normalizedFolders);
                        }
                    }
                }
            }
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed reading client config {}, using defaults: {}", CONFIG_PATH, e.getMessage());
        }

        String normalized = normalizeItemId(loaded);
        if (normalized == null) {
            normalized = DEFAULT_SELECTION_ITEM_ID;
        }
        selectionItemId = normalized;
        themeId = loadedTheme;
        liquidGlass = loadedLiquidGlass == null ? DEFAULT_LIQUID_GLASS : loadedLiquidGlass;
        apiUrl = normalizeNonBlank(loadedApiUrl);
        if (apiUrl == null) {
            apiUrl = DEFAULT_API_URL;
        }
        apiKey = normalizeNonBlank(loadedApiKey);
        if (apiKey == null) {
            apiKey = loadedApiKey == null ? DEFAULT_API_KEY : "";
        }
        model = normalizeNonBlank(loadedModel);
        if (model == null) {
            model = DEFAULT_MODEL;
        }
        Integer timeout = normalizePositiveInt(loadedTimeout);
        httpTimeoutSeconds = timeout == null ? DEFAULT_TIMEOUT_SECONDS : timeout;
        useToolCall = loadedUseToolCall == null ? DEFAULT_USE_TOOL_CALL : loadedUseToolCall;
        useStreaming = loadedUseStreaming == null ? DEFAULT_USE_STREAMING : loadedUseStreaming;
        temperature = loadedTemperature;
        maxTokens = normalizePositiveInt(loadedMaxTokens);
        autoApplyPatch = loadedAutoApplyPatch == null ? DEFAULT_AUTO_APPLY_PATCH : loadedAutoApplyPatch;
        toolset = "legacy".equalsIgnoreCase(loadedToolset == null ? "" : loadedToolset.trim()) ? "legacy" : "v2";
        String prompt = loadedSystemPrompt == null ? "" : loadedSystemPrompt.trim();
        extraInstructions = hasExtraInstructions ? prompt : AgentPrompt.migrate(prompt);
        if (!hasExtraInstructions && !P2SBackport.isBlank(prompt)) {
            P2SMod.LOGGER.info("Migrated legacy system prompt: {}", P2SBackport.isBlank(extraInstructions)
                    ? "using the current built-in tool instructions" : "preserved player instructions");
        }
        autoCompactEnabled = loadedAutoCompactEnabled == null ? DEFAULT_AUTO_COMPACT_ENABLED : loadedAutoCompactEnabled;
        Integer compactLimit = normalizePositiveInt(loadedContextWindowTokens);
        contextWindowTokens = compactLimit == null ? DEFAULT_CONTEXT_WINDOW_TOKENS : compactLimit;
        Integer retainBudget = normalizePositiveInt(loadedCompactKeepRecentTokens);
        compactKeepRecentTokens = retainBudget == null ? DEFAULT_COMPACT_KEEP_RECENT_TOKENS : retainBudget;
        persistentMemoryEnabled = loadedPersistentMemoryEnabled == null ? DEFAULT_PERSISTENT_MEMORY_ENABLED : loadedPersistentMemoryEnabled;
        Integer maxGlobalMemories = normalizePositiveInt(loadedPersistentMemoryMaxGlobalEntries);
        persistentMemoryMaxGlobalEntries = maxGlobalMemories == null ? DEFAULT_PERSISTENT_MEMORY_MAX_GLOBAL_ENTRIES : maxGlobalMemories;
        Integer maxProjectMemories = normalizePositiveInt(loadedPersistentMemoryMaxProjectEntries);
        persistentMemoryMaxProjectEntries = maxProjectMemories == null ? DEFAULT_PERSISTENT_MEMORY_MAX_PROJECT_ENTRIES : maxProjectMemories;
        Integer sessionTimeout = normalizePositiveInt(loadedSessionJobTimeoutSeconds);
        sessionJobTimeoutSeconds = sessionTimeout == null ? DEFAULT_SESSION_JOB_TIMEOUT_SECONDS : sessionTimeout;
        Integer patchOps = normalizePositiveInt(loadedMaxPatchOps);
        maxPatchOps = patchOps == null ? DEFAULT_MAX_PATCH_OPS : patchOps;
        Integer blocksPerCommit = normalizePositiveInt(loadedMaxBlocksPerCommit);
        maxBlocksPerCommit = blocksPerCommit == null ? DEFAULT_MAX_BLOCKS_PER_COMMIT : blocksPerCommit;
        confirmRequired = loadedConfirmRequired == null ? DEFAULT_CONFIRM_REQUIRED : loadedConfirmRequired;
        Integer riskThreshold = normalizeThreshold(loadedRiskAutoApplyThreshold);
        riskAutoApplyThreshold = riskThreshold == null ? DEFAULT_RISK_AUTO_APPLY_THRESHOLD : riskThreshold;
        imageGenEnabled = loadedImageGenEnabled == null ? DEFAULT_IMAGE_GEN_ENABLED : loadedImageGenEnabled;
        imageGenAgentToolEnabled = loadedImageGenAgentToolEnabled == null ? DEFAULT_IMAGE_GEN_AGENT_TOOL_ENABLED : loadedImageGenAgentToolEnabled;
        imageGenProtocol = ImageGenProtocol.parse(loadedImageGenProtocol).id();
        imageGenApiUrl = loadedImageGenApiUrl == null ? "" : loadedImageGenApiUrl.trim();
        imageGenApiKey = loadedImageGenApiKey == null ? "" : loadedImageGenApiKey.trim();
        imageGenModel = loadedImageGenModel == null ? "" : loadedImageGenModel.trim();
        imageGenSize = loadedImageGenSize == null || P2SBackport.isBlank(loadedImageGenSize)
                ? DEFAULT_IMAGE_GEN_SIZE : loadedImageGenSize.trim();
        imageGenMaxEdge = loadedImageGenMaxEdge == null
                ? DEFAULT_IMAGE_GEN_MAX_EDGE : Math.max(256, Math.min(2048, loadedImageGenMaxEdge));
        imageGenTimeoutSeconds = loadedImageGenTimeoutSeconds == null
                ? DEFAULT_IMAGE_GEN_TIMEOUT_SECONDS : Math.max(10, Math.min(600, loadedImageGenTimeoutSeconds));
        String loadedCompact = loadedCompactPrompt == null ? "" : loadedCompactPrompt.trim();
        compactPrompt = P2SBackport.isBlank(loadedCompact) ? DEFAULT_COMPACT_PROMPT : loadedCompact;
        workspaceFoldersByProject.clear();
        workspaceFoldersByProject.putAll(loadedFolders);
        save();
    }

    private static void save() {
        try {
            Path parent = CONFIG_PATH.getParent();
            if (parent != null && !Files.exists(parent)) {
                Files.createDirectories(parent);
            }
            JsonObject root = new JsonObject();
            root.addProperty("selectionItem", selectionItemId);
            root.addProperty("apiUrl", apiUrl);
            root.addProperty("apiKey", apiKey);
            root.addProperty("model", model);
            root.addProperty("httpTimeoutSeconds", httpTimeoutSeconds);
            root.addProperty("useToolCall", useToolCall);
            root.addProperty("useStreaming", useStreaming);
            if (protocolSettings.size() > 0) root.add("llm", protocolSettings.deepCopy());
            if (temperature != null) {
                root.addProperty("temperature", temperature);
            }
            if (maxTokens != null) {
                root.addProperty("maxTokens", maxTokens);
            }
            root.addProperty("autoApplyPatch", autoApplyPatch);
            root.addProperty("toolset", toolset);
            if (!P2SBackport.isBlank(themeId)) root.addProperty("theme", themeId);
            root.addProperty("liquidGlass", liquidGlass);
            root.addProperty("extraInstructions", extraInstructions);
            root.addProperty("autoCompactEnabled", autoCompactEnabled);
            root.addProperty("contextWindowTokens", contextWindowTokens);
            root.addProperty("compactKeepRecentTokens", compactKeepRecentTokens);
            root.addProperty("persistentMemoryEnabled", persistentMemoryEnabled);
            root.addProperty("persistentMemoryMaxGlobalEntries", persistentMemoryMaxGlobalEntries);
            root.addProperty("persistentMemoryMaxProjectEntries", persistentMemoryMaxProjectEntries);
            root.addProperty("compactPrompt", compactPrompt);
            root.addProperty("sessionJobTimeoutSeconds", sessionJobTimeoutSeconds);
            root.addProperty("maxPatchOps", maxPatchOps);
            root.addProperty("maxBlocksPerCommit", maxBlocksPerCommit);
            root.addProperty("confirmRequired", confirmRequired);
            root.addProperty("riskAutoApplyThreshold", riskAutoApplyThreshold);
            root.addProperty("imageGenEnabled", imageGenEnabled);
            root.addProperty("imageGenAgentToolEnabled", imageGenAgentToolEnabled);
            root.addProperty("imageGenProtocol", imageGenProtocol);
            root.addProperty("imageGenApiUrl", imageGenApiUrl);
            root.addProperty("imageGenApiKey", imageGenApiKey);
            root.addProperty("imageGenModel", imageGenModel);
            root.addProperty("imageGenSize", imageGenSize);
            root.addProperty("imageGenMaxEdge", imageGenMaxEdge);
            root.addProperty("imageGenTimeoutSeconds", imageGenTimeoutSeconds);

            JsonObject foldersRoot = new JsonObject();
            for (Map.Entry<String, List<String>> entry : workspaceFoldersByProject.entrySet()) {
                if (entry.getKey() == null || P2SBackport.isBlank(entry.getKey())) {
                    continue;
                }
                List<String> folders = normalizeFolderList(entry.getValue());
                if (folders.isEmpty()) {
                    continue;
                }
                JsonArray arr = new JsonArray();
                for (String folder : folders) {
                    arr.add(folder);
                }
                foldersRoot.add(entry.getKey(), arr);
            }
            root.add("workspaceFoldersByProject", foldersRoot);
            P2SBackport.writeString(CONFIG_PATH, GSON.toJson(root));
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed writing client config {}: {}", CONFIG_PATH, e.getMessage());
        }
    }

    private static String normalizeItemId(String rawItemId) {
        return P2SGameCompat.normalizeItemId(rawItemId);
    }

    private static Double optionalDouble(JsonObject root, String key) {
        try {
            return root.has(key) && !root.get(key).isJsonNull() ? root.get(key).getAsDouble() : null;
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static Integer optionalInt(JsonObject root, String key) {
        try {
            return root.has(key) && !root.get(key).isJsonNull() ? root.get(key).getAsInt() : null;
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static String normalizeNonBlank(String value) {
        if (value == null || P2SBackport.isBlank(value)) {
            return null;
        }
        return value.trim();
    }

    private static Integer normalizePositiveInt(Integer value) {
        if (value == null || value <= 0) {
            return null;
        }
        return value;
    }

    private static Integer normalizeThreshold(Integer value) {
        if (value == null || value < -1) {
            return null;
        }
        return value;
    }

    private static String normalizeProjectKey(String projectId) {
        if (projectId == null || P2SBackport.isBlank(projectId)) {
            return null;
        }
        String normalized = projectId.trim();
        return P2SBackport.isBlank(normalized) ? null : normalized;
    }

    private static String normalizeFolderPath(String folderPath) {
        if (folderPath == null || P2SBackport.isBlank(folderPath)) {
            return null;
        }
        String normalized = folderPath.trim().replace('\\', '/');
        while (normalized.startsWith("/")) {
            normalized = normalized.substring(1);
        }
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        normalized = normalized.replaceAll("/{2,}", "/");
        return P2SBackport.isBlank(normalized) ? null : normalized;
    }

    private static List<String> normalizeFolderList(Iterable<String> folders) {
        LinkedHashSet<String> normalized = new LinkedHashSet<>();
        if (folders != null) {
            for (String folder : folders) {
                String value = normalizeFolderPath(folder);
                if (value != null) {
                    normalized.add(value);
                }
            }
        }
        return new ArrayList<>(normalized);
    }
}
