package com.p2s.store;

import com.p2s.P2SMod;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class SubagentProfileStore {
    public static final String DEFAULT_PROFILE_ID = "general-planner";
    private static final Path PROFILE_ROOT = FabricLoader.getInstance().getConfigDir()
            .resolve("p2s_skills")
            .resolve(".agent");
    private static final String DEFAULT_PROFILE_TEMPLATE_ROOT = "/p2s_default_profiles";
    private static final List<String> DEFAULT_PROFILE_TEMPLATE_FILES = com.p2s.P2SBackport.listOf("general-planner.json", "block-id-searcher.json", "patch-planner.json");
    // SHA-256 of previously shipped, unmodified templates (normalized line endings).
    // Load the current template in memory for these only; never overwrite player-edited files.
    private static final java.util.Map<String, Set<String>> OLD_TEMPLATES = com.p2s.P2SBackport.mapOf("general-planner.json", com.p2s.P2SBackport.setOf("15bd6efae967f3541f028407facd0a7636fa7b5263b7d6630db9bf32f7a49dc3", "88511741d3082715d88a6c58312196a4c55468dca41028fb45c92c7ea66fd42d", "bb72d3a9a51157274b16b7e740beb1ad822225f6ec01b07f1b0f7d130249cf2c", "f2615d428281d2a91c9596e9231934b67b849bee69ab4e1765722a42b6719c11"), "patch-planner.json", com.p2s.P2SBackport.setOf("6cb2c1ac83e77bf55842ee806afe2ead8216c52ff98b4e6082ff1fd609c66908", "2eaaa32ee152ea74ad3b4b7fff1f8894ef04cea6b2cbe8bb10abd8a736ab57cc", "cbccef6885b28c080eb801101c39a4f22d790a61f91c022af4ffafd1c24d2aa4", "21032e9f25e447ccbe9f14919f3c3ceddbb196c0d20823c2c1d5cfd894199cfc", "b2cea22da11ce174181e0ee00affc890df0fb393450d28ac3b3f337ef3d273f2", "9ad64014e2f588f0bd8cb1a9c81e3c52dddfa15b66e60f6eee87c3fb90dc929f"));
    private static final int DEFAULT_MAX_LOOPS = 30;
    private static final int DEFAULT_TIMEOUT_SECONDS = 45;
    private static final Set<String> SUPPORTED_TOOLS = com.p2s.P2SBackport.setOf("list_skills", "read_skill", "read_subdoc", "search_skill", "get_project_state", "read_workspace_file", "create_workspace_file", "rename_workspace_file", "delete_workspace_file", "propose_patch", "search_block_ids", "describe_block_state", "capture_world", "verify_capture_equivalence", "commit_capture_refactor", "ls", "read", "grep", "find", "edit", "write", "set_part", "move", "delete", "project_info", "inspect_world", "audit_build", "list_prefabs", "read_prefab", "extract_prefab", "place_prefab", "list_structures", "import_structure", "update_plan", "task_status", "script", "sh");

    private SubagentProfileStore() {
    }

    public static synchronized List<ProfileSummary> listProfileSummaries() {
        ensureDefaults();
        List<ProfileSummary> result = new ArrayList<>();
        for (SubagentProfile profile : listProfilesInternal()) {
            result.add(new ProfileSummary(
                    profile.id(),
                    profile.name(),
                    profile.description(),
                    profile.enabled(),
                    profile.allowedTools().size()
            ));
        }
        result.sort(Comparator.comparing(ProfileSummary::id));
        return result;
    }

    public static synchronized SubagentProfile resolveProfile(String requestedId) {
        ensureDefaults();
        String normalized = normalizeId(requestedId);
        if (com.p2s.P2SBackport.isBlank(normalized)) {
            normalized = DEFAULT_PROFILE_ID;
        }
        SubagentProfile fallback = null;
        for (SubagentProfile profile : listProfilesInternal()) {
            if (profile.id().equals(DEFAULT_PROFILE_ID)) {
                fallback = profile;
            }
            if (profile.id().equals(normalized)) {
                return profile;
            }
        }
        return fallback;
    }

    public static synchronized SubagentProfile getProfile(String id) {
        String normalized = normalizeId(id);
        if (com.p2s.P2SBackport.isBlank(normalized)) {
            return null;
        }
        ensureDefaults();
        for (SubagentProfile profile : listProfilesInternal()) {
            if (profile.id().equals(normalized)) {
                return profile;
            }
        }
        return null;
    }

    public static Set<String> supportedTools() {
        return SUPPORTED_TOOLS;
    }

    private static List<SubagentProfile> listProfilesInternal() {
        ensureDir(PROFILE_ROOT);
        List<SubagentProfile> profiles = new ArrayList<>();
        try (java.util.stream.Stream<java.nio.file.Path> stream = Files.list(PROFILE_ROOT)) {
            for (Path file : com.p2s.P2SBackport.toList(stream.filter(Files::isRegularFile))) {
                String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
                if (!name.endsWith(".json")) {
                    continue;
                }
                SubagentProfile profile = parseProfile(file);
                if (profile != null) {
                    profiles.add(profile);
                }
            }
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed listing subagent profiles in {}: {}", PROFILE_ROOT, e.getMessage());
        }
        profiles.sort(Comparator.comparing(SubagentProfile::id));
        return profiles;
    }

    private static SubagentProfile parseProfile(Path file) {
        try {
            String text = com.p2s.P2SBackport.readString(file);
            String fileName = file.getFileName().toString();
            Set<String> oldHashes = OLD_TEMPLATES.get(fileName);
            if (oldHashes != null) {
                byte[] bytes = com.p2s.P2SBackport.strip(text.replace("\r\n", "\n")).getBytes(StandardCharsets.UTF_8);
                String hash = com.p2s.P2SHex.sha256(bytes);
                if (oldHashes.contains(hash)) text = loadDefaultProfileTemplate(fileName);
            }
            JsonObject root = com.p2s.P2SJson.parse(text).getAsJsonObject();
            String fromFileName = stripJsonExt(file.getFileName().toString());
            String id = normalizeId(getString(root, "id", fromFileName));
            if (com.p2s.P2SBackport.isBlank(id)) {
                return null;
            }

            String name = getString(root, "name", id);
            String description = getString(root, "description", "");
            String systemPrompt = getString(root, "system_prompt", "");
            boolean enabled = getBoolean(root, "enabled", true);
            int maxLoops = clamp(getInt(root, "max_loops", DEFAULT_MAX_LOOPS), 1, 30);
            int timeoutSeconds = clamp(getInt(root, "timeout_seconds", DEFAULT_TIMEOUT_SECONDS), 5, 300);

            List<String> allowedTools = readStringArray(root.get("allowed_tools"));
            List<String> filteredAllowedTools = new ArrayList<>();
            for (String tool : allowedTools) {
                if (SUPPORTED_TOOLS.contains(tool)) {
                    filteredAllowedTools.add(tool);
                }
            }
            if (filteredAllowedTools.isEmpty()) {
                filteredAllowedTools = defaultAllowedTools(id);
            }
            if (!filteredAllowedTools.contains("read_subdoc")
                    && (filteredAllowedTools.contains("list_skills")
                    || filteredAllowedTools.contains("read_skill")
                    || filteredAllowedTools.contains("search_skill"))) {
                filteredAllowedTools.add("read_subdoc");
            }

            return new SubagentProfile(
                    id,
                    com.p2s.P2SBackport.isBlank(name) ? id : name,
                    description,
                    systemPrompt,
                    com.p2s.P2SBackport.listCopyOf(filteredAllowedTools),
                    maxLoops,
                    timeoutSeconds,
                    enabled
            );
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed parsing subagent profile {}: {}", file, e.getMessage());
            return null;
        }
    }

    private static void ensureDefaults() {
        ensureDir(PROFILE_ROOT);
        for (String fileName : DEFAULT_PROFILE_TEMPLATE_FILES) {
            Path path = PROFILE_ROOT.resolve(fileName);
            if (Files.exists(path)) {
                continue;
            }
            try {
                String content = loadDefaultProfileTemplate(fileName);
                if (!content.endsWith("\n")) {
                    content = content + "\n";
                }
                com.p2s.P2SBackport.writeString(path, content);
            } catch (Exception e) {
                P2SMod.LOGGER.warn("Failed writing default subagent profile {}: {}", path, e.getMessage());
            }
        }
    }

    private static String loadDefaultProfileTemplate(String fileName) {
        String resourcePath = DEFAULT_PROFILE_TEMPLATE_ROOT + "/" + fileName;
        try (InputStream in = SubagentProfileStore.class.getResourceAsStream(resourcePath)) {
            if (in != null) {
                return new String(com.p2s.P2SBackport.readAllBytes(in), StandardCharsets.UTF_8);
            }
            throw new IllegalStateException("Missing default subagent profile template: " + resourcePath);
        } catch (Exception e) {
            throw new IllegalStateException("Failed reading default subagent profile template: " + resourcePath, e);
        }
    }

    private static List<String> defaultAllowedTools(String profileId) {
        String id = normalizeId(profileId);
        if ("block-id-searcher".equals(id)) {
            return new ArrayList<>(com.p2s.P2SBackport.listOf("search_block_ids", "list_skills", "read_skill", "read_subdoc", "search_skill"));
        }
        if ("patch-planner".equals(id)) {
            return new ArrayList<>(com.p2s.P2SBackport.listOf("get_project_state", "read_workspace_file", "search_block_ids", "propose_patch", "list_skills", "read_skill", "read_subdoc", "search_skill"));
        }
        return new ArrayList<>(com.p2s.P2SBackport.listOf("list_skills", "read_skill", "read_subdoc", "search_skill", "get_project_state", "read_workspace_file", "search_block_ids"));
    }

    private static List<String> readStringArray(JsonElement element) {
        LinkedHashSet<String> items = new LinkedHashSet<>();
        if (element != null && element.isJsonArray()) {
            for (JsonElement entry : element.getAsJsonArray()) {
                if (!entry.isJsonPrimitive()) {
                    continue;
                }
                String value = normalizeId(entry.getAsString());
                if (!com.p2s.P2SBackport.isBlank(value)) {
                    items.add(value);
                }
            }
        }
        return new ArrayList<>(items);
    }

    private static String getString(JsonObject root, String key, String fallback) {
        if (root == null || key == null || !root.has(key)) {
            return fallback;
        }
        try {
            String value = root.get(key).getAsString();
            if (value == null || com.p2s.P2SBackport.isBlank(value)) {
                return fallback;
            }
            return value.trim();
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static int getInt(JsonObject root, String key, int fallback) {
        if (root == null || key == null || !root.has(key)) {
            return fallback;
        }
        try {
            return root.get(key).getAsInt();
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static boolean getBoolean(JsonObject root, String key, boolean fallback) {
        if (root == null || key == null || !root.has(key)) {
            return fallback;
        }
        try {
            return root.get(key).getAsBoolean();
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static int clamp(int value, int min, int max) {
        if (value < min) {
            return min;
        }
        if (value > max) {
            return max;
        }
        return value;
    }

    private static String stripJsonExt(String fileName) {
        if (fileName == null) {
            return "";
        }
        String lower = fileName.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".json")) {
            return fileName.substring(0, fileName.length() - 5);
        }
        return fileName;
    }

    private static String normalizeId(String raw) {
        if (raw == null) {
            return "";
        }
        String value = raw.trim().toLowerCase(Locale.ROOT);
        value = value.replaceAll("[^a-z0-9_-]+", "-");
        value = value.replaceAll("-{2,}", "-");
        value = value.replaceAll("^-+", "");
        value = value.replaceAll("-+$", "");
        return value;
    }

    private static void ensureDir(Path dir) {
        try {
            if (dir != null && !Files.exists(dir)) {
                Files.createDirectories(dir);
            }
        } catch (Exception e) {
            throw new IllegalStateException("Failed creating directory " + dir + ": " + e.getMessage(), e);
        }
    }

    public static final class SubagentProfile {
        private final String id;
        private final String name;
        private final String description;
        private final String systemPrompt;
        private final List<String> allowedTools;
        private final int maxLoops;
        private final int timeoutSeconds;
        private final boolean enabled;

        public SubagentProfile(String id, String name, String description, String systemPrompt, List<String> allowedTools, int maxLoops, int timeoutSeconds, boolean enabled) {
            this.id = id;
            this.name = name;
            this.description = description;
            this.systemPrompt = systemPrompt;
            this.allowedTools = allowedTools;
            this.maxLoops = maxLoops;
            this.timeoutSeconds = timeoutSeconds;
            this.enabled = enabled;
        }

        public String id() {
            return id;
        }

        public String name() {
            return name;
        }

        public String description() {
            return description;
        }

        public String systemPrompt() {
            return systemPrompt;
        }

        public List<String> allowedTools() {
            return allowedTools;
        }

        public int maxLoops() {
            return maxLoops;
        }

        public int timeoutSeconds() {
            return timeoutSeconds;
        }

        public boolean enabled() {
            return enabled;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof SubagentProfile)) return false;
            SubagentProfile other = (SubagentProfile) o;
            return java.util.Objects.equals(this.id, other.id) && java.util.Objects.equals(this.name, other.name) && java.util.Objects.equals(this.description, other.description) && java.util.Objects.equals(this.systemPrompt, other.systemPrompt) && java.util.Objects.equals(this.allowedTools, other.allowedTools) && this.maxLoops == other.maxLoops && this.timeoutSeconds == other.timeoutSeconds && this.enabled == other.enabled;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(id, name, description, systemPrompt, allowedTools, maxLoops, timeoutSeconds, enabled);
        }

        @Override
        public String toString() {
            return "SubagentProfile[id=" + this.id + ", name=" + this.name + ", description=" + this.description + ", systemPrompt=" + this.systemPrompt + ", allowedTools=" + this.allowedTools + ", maxLoops=" + this.maxLoops + ", timeoutSeconds=" + this.timeoutSeconds + ", enabled=" + this.enabled + "]";
        }
    }

    public static final class ProfileSummary {
        private final String id;
        private final String name;
        private final String description;
        private final boolean enabled;
        private final int toolCount;

        public ProfileSummary(String id, String name, String description, boolean enabled, int toolCount) {
            this.id = id;
            this.name = name;
            this.description = description;
            this.enabled = enabled;
            this.toolCount = toolCount;
        }

        public String id() {
            return id;
        }

        public String name() {
            return name;
        }

        public String description() {
            return description;
        }

        public boolean enabled() {
            return enabled;
        }

        public int toolCount() {
            return toolCount;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ProfileSummary)) return false;
            ProfileSummary other = (ProfileSummary) o;
            return java.util.Objects.equals(this.id, other.id) && java.util.Objects.equals(this.name, other.name) && java.util.Objects.equals(this.description, other.description) && this.enabled == other.enabled && this.toolCount == other.toolCount;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(id, name, description, enabled, toolCount);
        }

        @Override
        public String toString() {
            return "ProfileSummary[id=" + this.id + ", name=" + this.name + ", description=" + this.description + ", enabled=" + this.enabled + ", toolCount=" + this.toolCount + "]";
        }
    }
}
