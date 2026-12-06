package com.p2s;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.p2s.agent.core.AbortSignal;
import com.p2s.agent.core.AgentMessage;
import com.p2s.agent.core.AgentTool;
import com.p2s.agent.core.AgentToolResult;
import com.p2s.agent.llm.ImageGenClient;
import com.p2s.agent.script.ScriptSandbox;
import com.p2s.agent.sh.Shell;
import com.p2s.agent.tool.RegistryTools;
import com.p2s.agent.tool.ToolCatalogV2;
import com.p2s.agent.tool.ToolDefinition;
import com.p2s.agent.tool.ToolExecutors;
import com.p2s.agent.tool.ToolExtensions;
import com.p2s.agent.tool.ToolRegistry;
import com.p2s.agent.vfs.OverlayFs;
import com.p2s.agent.vfs.TextEdits;
import com.p2s.agent.vfs.VfsException;
import com.p2s.agent.vfs.VfsPaths;
import com.p2s.agent.vfs.VirtualFs;
import com.p2s.agent.vfs.WorkspaceDocs;
import com.p2s.image.ClientImageStore;
import com.p2s.preview.BuildViewCaptureManager;
import com.p2s.store.MemoryStore;
import com.p2s.store.PrefabStore;
import com.p2s.store.SkillStore;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.nio.file.Path;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** Client implementations of the v2 tools (see {@link ToolCatalogV2}), shared by the main agent and subagents. */
final class AgentToolsV2 {
    static final int READ_DEFAULT_LINES = 400;
    static final int READ_MAX_CHARS = 60_000;
    static final int GREP_DEFAULT_LIMIT = 100;
    static final int SHELL_MAX_OUTPUT = 40_000;
    static final int MAX_GENERATED_IMAGES_PER_RUN = 2;
    static final int MAX_BUILD_VIEW_CAPTURES_PER_RUN = 3;

    private AgentToolsV2() {
    }

    /** What the tools need from the agent that uses them. */
    abstract static class Host {
        // One host per agent run; separate file tool calls share observations within that run.
        final Map<String, String> readRevisions = new java.util.concurrent.ConcurrentHashMap<>();
        final AtomicInteger generatedImageCalls = new AtomicInteger(0);
        final AtomicInteger buildViewCaptureCalls = new AtomicInteger(0);

        /** Server bridge call fenced by the current run; failures come back as ok=false payloads. */
        abstract JsonObject server(String tool, JsonObject args);

        /** Runs UI-state work on the client thread and waits for it. */
        abstract JsonObject onClient(Supplier<JsonObject> action);

        abstract String sessionId();

        /** Skills visible to this agent; empty means all. */
        abstract Set<String> skillScope();

        /** Values kept by scripts across calls in this session. */
        abstract Map<String, JsonElement> scriptStore();

        /** Subagents cannot create subagents or ask the player. */
        abstract boolean isSubagent();

        /** Whether generate_reference_image should be exposed to this agent. */
        boolean allowImageGeneration() {
            return true;
        }

        /** Whether capture_build_view should be exposed to this agent. */
        boolean allowBuildViewCapture() {
            return true;
        }

        /** Captures live 3D views of the current structure; overridable in unit tests without OpenGL. */
        BuildViewCaptureManager.CaptureResult captureBuildView(
                BuildViewCaptureManager.CaptureRequest request,
                AbortSignal signal
        ) {
            return BuildViewCaptureManager.captureBlocking(request, signal);
        }

        /** Active project ID for project-scoped persistent memory writes. */
        String projectId() {
            return "";
        }

        /** Optional isolated root for persistent memory store (null uses default config dir). */
        Path memoryRoot() {
            return null;
        }

        /** Whether persistent memory write tools are enabled for this agent. */
        boolean allowPersistentKnowledgeWrites() {
            return true;
        }

        int maxGlobalMemoryEntries() {
            return P2SClientConfig.getPersistentMemoryMaxGlobalEntries();
        }

        int maxProjectMemoryEntries() {
            return P2SClientConfig.getPersistentMemoryMaxProjectEntries();
        }

        /** Called after memory_upsert / memory_remove; the refreshed memory block takes effect from the next run. */
        void onPersistentMemoryChanged() {
        }
    }

    /** Registry plus the late-bound tool list that scripts call into. */
    static final class Bundle {
        private final ToolRegistry registry;
        private final AtomicReference<List<AgentTool>> tools;

        public Bundle(ToolRegistry registry, AtomicReference<List<AgentTool>> tools) {
            this.registry = registry;
            this.tools = tools;
        }

        List<AgentTool> agentTools(BooleanSupplier isActive, BiFunction<String, JsonObject, AgentToolResult.Control> control) {
            List<AgentTool> list = RegistryTools.from(registry, ToolCatalogV2.all(), isActive, control);
            tools.set(list);
            return list;
        }

        public ToolRegistry registry() {
            return registry;
        }

        public AtomicReference<List<AgentTool>> tools() {
            return tools;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Bundle)) return false;
            Bundle other = (Bundle) o;
            return java.util.Objects.equals(this.registry, other.registry) && java.util.Objects.equals(this.tools, other.tools);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(registry, tools);
        }

        @Override
        public String toString() {
            return "Bundle[registry=" + this.registry + ", tools=" + this.tools + "]";
        }
    }

    static Bundle create(Host host, Collection<String> allowOnly) {
        AtomicReference<List<AgentTool>> tools = new AtomicReference<>(P2SBackport.listOf());
        ToolRegistry.Builder builder = ToolRegistry.builder(ToolCatalogV2::find);
        if (allowOnly != null) {
            builder.allowOnly(allowOnly);
        }
        builder.register("ls", call -> ls(host, args(call)))
                .register("read", call -> read(host, args(call)))
                .register("grep", call -> grep(host, args(call)))
                .register("find", call -> find(host, args(call)))
                .register("edit", call -> edit(host, args(call)))
                .register("write", call -> write(host, args(call)))
                .register("set_part", call -> setPart(host, args(call)))
                .register("move", call -> fileOp(host, "move", fs -> fs.move(str(args(call), "path"), str(args(call), "new_path"))))
                .register("delete", call -> fileOp(host, "delete", fs -> fs.delete(str(args(call), "path"))))
                .register("project_info", call -> projectInfo(host))
                .register("inspect_world", call -> host.server("inspect_world", args(call)))
                .register("audit_build", call -> auditBuild(host, args(call), call.signal()))
                .register("list_prefabs", call -> listPrefabs(args(call)))
                .register("read_prefab", call -> readPrefab(args(call)))
                .register("extract_prefab", call -> extractPrefab(host, args(call)))
                .register("place_prefab", call -> placePrefab(host, args(call)))
                .register("list_structures", call -> listStructures(args(call)))
                .register("import_structure", call -> importStructure(host, args(call)))
                .register("capture_world", call -> host.server("capture_world", args(call)))
                .register("verify_capture_equivalence", call -> host.server("verify_capture_equivalence", args(call)))
                .register("commit_capture_refactor", call -> host.server("commit_capture_refactor", args(call)))
                .register("search_block_ids", call -> host.server("search_block_ids", args(call)))
                .register("describe_block_state", call -> host.server("describe_block_state", args(call)))
                .register("update_plan", call -> host.onClient(() -> ClientAgentManager.updatePlanPayload(args(call))))
                .register("task_status", call -> taskStatus(host, args(call), call.signal()))
                .register("script", call -> script(host, tools, args(call), call.signal()))
                .register("sh", call -> shell(host, args(call), call.signal()));
        if (!host.isSubagent()) {
            builder.register("ask_user", call -> host.onClient(() -> ClientAgentManager.requestUserChoicePayload(args(call))))
                    .register("confirm_variants", call -> host.onClient(() -> ClientAgentManager.requestVariantTablePayload(args(call))))
                    .register("report_comparison", call -> reportComparison(host, args(call)))
                    .register("task", call -> host.onClient(() -> task(host, args(call))))
                    .register("task_cancel", call -> SubagentManager.deleteSubagent(host.sessionId(), str(args(call), "id")));
            if (host.allowImageGeneration()) {
                builder.register("generate_reference_image", call -> generateReferenceImage(host, args(call), call.signal()));
            }
            if (host.allowBuildViewCapture()) {
                builder.register("capture_build_view", call -> captureBuildView(host, args(call), call.signal()));
            }
            if (host.allowPersistentKnowledgeWrites()) {
                builder.register("memory_upsert", call -> memoryUpsert(host, args(call)))
                        .register("memory_remove", call -> memoryRemove(host, args(call)));
            }
            builder.register("skill_upsert_subdoc", call -> skillUpsertSubdoc(host, args(call)));
        }
        for (ToolDefinition extension : ToolExtensions.definitions()) {
            builder.register(extension.name(), call -> extension(host, extension.name(), args(call), call.signal()));
        }
        return new Bundle(builder.build(), tools);
    }

    // ------------------------------------------------------------------ files

    private static ClientVirtualFs fs(Host host) {
        return new ClientVirtualFs(host::server, host.skillScope(), host.readRevisions);
    }

    private static JsonObject ls(Host host, JsonObject args) throws VfsException {
        ClientVirtualFs fs = fs(host);
        String path = str(args, "path");
        JsonArray entries = new JsonArray();
        for (VirtualFs.Entry entry : fs.list(path)) {
            entries.add(entry.path() + (entry.directory() ? "/" : ""));
        }
        JsonObject payload = ok("ls");
        payload.addProperty("path", VfsPaths.normalize(path, true));
        payload.add("entries", entries);
        return payload;
    }

    private static JsonObject read(Host host, JsonObject args) throws VfsException {
        ClientVirtualFs fs = fs(host);
        String path = VfsPaths.normalize(str(args, "path"), false);
        boolean committed = bool(args, "committed");
        String text = committed ? fs.readCommitted(path) : fs.read(path);
        List<String> lines = text.isEmpty() ? P2SBackport.listOf() : P2SBackport.listOf(TextEdits.normalizeNewlines(text).split("\n", -1));
        if (!lines.isEmpty() && lines.get(lines.size() - 1).isEmpty()) {
            lines = lines.subList(0, lines.size() - 1);
        }
        int offset = Math.max(1, integer(args, "offset", 1));
        int limit = Math.max(1, Math.min(5_000, integer(args, "limit", READ_DEFAULT_LINES)));
        StringBuilder content = new StringBuilder();
        int last = offset - 1;
        for (int i = offset - 1; i < lines.size() && i < offset - 1 + limit; i++) {
            String line = String.format("%6d\t%s\n", i + 1, lines.get(i));
            if (content.length() + line.length() > READ_MAX_CHARS) {
                break;
            }
            content.append(line);
            last = i + 1;
        }
        JsonObject payload = ok("read");
        payload.addProperty("path", path);
        payload.addProperty("total_lines", lines.size());
        payload.addProperty("from_line", Math.min(offset, Math.max(1, lines.size())));
        payload.addProperty("to_line", last);
        if (last < lines.size()) {
            payload.addProperty("truncated", true);
            payload.addProperty("next_offset", last + 1);
        }
        if (!committed && fs.readRevision(path) != null) {
            String rev = fs.readRevision(path);
            payload.addProperty("revision", rev);
            payload.addProperty("staged_revision", rev);
        }
        if (committed) {
            payload.addProperty("version", "committed");
        }
        payload.addProperty("content", content.toString());
        return payload;
    }

    private static JsonObject grep(Host host, JsonObject args) throws VfsException {
        ClientVirtualFs fs = fs(host);
        String raw = str(args, "pattern");
        if (raw.isEmpty()) {
            return error("grep", "pattern is required");
        }
        Pattern pattern;
        try {
            int flags = bool(args, "ignore_case") ? Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE : 0;
            pattern = Pattern.compile(bool(args, "literal") ? Pattern.quote(raw) : raw, flags);
        } catch (PatternSyntaxException ex) {
            return error("grep", "invalid regular expression: " + ex.getDescription());
        }
        String root = args.has("path") ? str(args, "path") : VfsPaths.WORKSPACE;
        List<String> files = fs.isDirectory(root) ? fs.walk(root) : P2SBackport.listOf(VfsPaths.normalize(root, false));
        int limit = Math.max(1, Math.min(1_000, integer(args, "limit", GREP_DEFAULT_LIMIT)));
        JsonArray matches = new JsonArray();
        boolean truncated = false;
        outer:
        for (String file : files) {
            String text = fs.readForSearch(file);
            String[] lines = TextEdits.normalizeNewlines(text).split("\n", -1);
            for (int i = 0; i < lines.length; i++) {
                Matcher matcher = pattern.matcher(lines[i]);
                if (matcher.find()) {
                    if (matches.size() >= limit) {
                        truncated = true;
                        break outer;
                    }
                    String line = lines[i].length() > 300 ? lines[i].substring(0, 300) + "..." : lines[i];
                    matches.add(file + ":" + (i + 1) + ":" + line);
                }
            }
        }
        JsonObject payload = ok("grep");
        payload.addProperty("count", matches.size());
        payload.add("matches", matches);
        if (truncated) {
            payload.addProperty("truncated", true);
        }
        return payload;
    }

    private static JsonObject find(Host host, JsonObject args) throws VfsException {
        ClientVirtualFs fs = fs(host);
        String pattern = str(args, "pattern");
        if (pattern.isEmpty()) {
            // Models often reach for the familiar "glob" / "name" spelling; accept them instead of failing.
            pattern = str(args, "glob").isEmpty() ? str(args, "name") : str(args, "glob");
        }
        if (pattern.isEmpty()) {
            return error("find", "pattern is required (a glob such as skills/*/subdocs/*.md)");
        }
        List<String> files = new ArrayList<>();
        if (args.has("path")) {
            files.addAll(fs.walk(str(args, "path")));
        } else {
            for (String root : P2SBackport.listOf(VfsPaths.WORKSPACE, VfsPaths.SKILLS, VfsPaths.AGENTS)) {
                files.addAll(fs.walk(root));
            }
        }
        boolean leafOnly = !pattern.contains("/");
        JsonArray found = new JsonArray();
        for (String file : files) {
            String target = leafOnly ? file.substring(file.lastIndexOf('/') + 1) : file;
            if (VfsPaths.globMatches(pattern, target) && found.size() < 500) {
                found.add(file);
            }
        }
        JsonObject payload = ok("find");
        payload.addProperty("count", found.size());
        payload.add("files", found);
        return payload;
    }

    private static JsonObject edit(Host host, JsonObject args) throws VfsException {
        ClientVirtualFs fs = fs(host);
        String path = VfsPaths.normalize(str(args, "path"), false);
        List<TextEdits.Edit> edits = new ArrayList<>();
        if (args.has("edits") && args.get("edits").isJsonArray()) {
            for (JsonElement element : args.getAsJsonArray("edits")) {
                JsonObject edit = element.isJsonObject() ? element.getAsJsonObject() : new JsonObject();
                edits.add(new TextEdits.Edit(str(edit, "old_text"), str(edit, "new_text")));
            }
        }
        String updated = TextEdits.apply(fs.read(path), edits);
        fs.write(path, updated);
        return applied("edit", fs, path);
    }

    private static JsonObject write(Host host, JsonObject args) throws VfsException {
        ClientVirtualFs fs = fs(host);
        String path = VfsPaths.normalize(str(args, "path"), false);
        fs.write(path, str(args, "content"), str(args, "base_revision"));
        return applied("write", fs, path);
    }

    private static JsonObject setPart(Host host, JsonObject args) throws VfsException {
        ClientVirtualFs fs = fs(host);
        String path = VfsPaths.normalize(str(args, "path"), false);
        if (!fs.exists(path)) {
            return error("set_part", "No such file: " + path + " (create it with write first)");
        }
        JsonArray actions = args.has("actions") && args.get("actions").isJsonArray() ? args.getAsJsonArray("actions") : new JsonArray();
        Integer priority = args.has("priority") && args.get("priority").isJsonPrimitive() ? args.get("priority").getAsInt() : null;
        boolean append = "append".equals(str(args, "mode"));
        fs.write(path, WorkspaceDocs.setPart(fs.read(path), str(args, "part"), actions, append, priority));
        return applied("set_part", fs, path);
    }

    /** Tool result after a write: directly committed and applied to the world. */
    private static JsonObject applied(String tool, ClientVirtualFs fs, String path) {
        JsonObject payload = ok(tool);
        payload.addProperty("path", path);
        List<JsonObject> results = fs.stageResults();
        if (!results.isEmpty()) {
            JsonObject last = results.get(results.size() - 1);
            for (String key : P2SBackport.listOf("applied", "revision", "staged_revision", "committed_revision", "block_ops", "changed_blocks", "risk", "summary", "message", "warnings")) {
                if (last.has(key)) {
                    payload.add(key, last.get(key));
                }
            }
        }
        if (!payload.has("applied")) {
            payload.addProperty("applied", true);
        }
        payload.addProperty("note", "Applied directly to the world (Undo/Checkpoint recorded).");
        return payload;
    }

    @FunctionalInterface
    private interface FsAction {
        void run(VirtualFs fs) throws VfsException;
    }

    private static JsonObject fileOp(Host host, String tool, FsAction action) throws VfsException {
        action.run(fs(host));
        return ok(tool);
    }

    private static JsonObject projectInfo(Host host) {
        JsonObject state = host.server("get_project_state", new JsonObject());
        if (AgentToolResult.isErrorPayload(state)) {
            return state;
        }
        JsonObject payload = ok("project_info");
        for (String key : P2SBackport.listOf("project", "summary")) {
            if (state.has(key)) {
                payload.add(key, state.get(key));
            }
        }
        JsonArray files = new JsonArray();
        if (state.has("workspace_files") && state.get("workspace_files").isJsonArray()) {
            for (JsonElement element : state.getAsJsonArray("workspace_files")) {
                JsonObject file = element.getAsJsonObject().deepCopy();
                file.addProperty("path", ClientVirtualFs.toVfs(str(file, "path")));
                files.add(file);
            }
        }
        payload.add("workspace_files", files);
        JsonArray pending = new JsonArray();
        for (String serverPath : ClientVirtualFs.pendingPaths(state)) {
            pending.add(ClientVirtualFs.toVfs(serverPath));
        }
        payload.add("staged_files", pending);
        BlockPos p1 = ClientSelectionManager.getPos1();
        BlockPos p2 = ClientSelectionManager.getPos2();
        if (p1 != null && p2 != null) {
            JsonObject selection = new JsonObject();
            selection.add("from", vec(Math.min(p1.getX(), p2.getX()), Math.min(p1.getY(), p2.getY()), Math.min(p1.getZ(), p2.getZ())));
            selection.add("to", vec(Math.max(p1.getX(), p2.getX()), Math.max(p1.getY(), p2.getY()), Math.max(p1.getZ(), p2.getZ())));
            payload.add("selection", selection);
        }
        return payload;
    }

    // ------------------------------------------------------------------ subagents

    private static JsonObject task(Host host, JsonObject args) {
        if (args.has("id") && !P2SBackport.isBlank(str(args, "id"))) {
            JsonObject continued = new JsonObject();
            continued.addProperty("id", str(args, "id"));
            continued.addProperty("instruction", str(args, "instruction"));
            return SubagentManager.continueSubagent(host.sessionId(), continued);
        }
        return SubagentManager.createSubagent(host.sessionId(), args);
    }

    private static JsonObject taskStatus(Host host, JsonObject args, AbortSignal signal) {
        String id = str(args, "id");
        if (bool(args, "wait")) {
            if (P2SBackport.isBlank(id) || host.isSubagent()) return error("task_status", "Waiting requires a task id and the parent agent");
            return SubagentManager.waitForSubagent(host.sessionId(), id, integer(args, "timeout_ms", 15_000), signal);
        }
        return P2SBackport.isBlank(id)
                ? SubagentManager.listSubagents(host.sessionId(), bool(args, "include_deleted"))
                : SubagentManager.getSubagent(host.sessionId(), id);
    }

    // ------------------------------------------------------------------ script and sh

    private static JsonObject script(Host host, AtomicReference<List<AgentTool>> tools, JsonObject args, AbortSignal signal) {
        List<AgentTool> callable = new ArrayList<>();
        for (AgentTool tool : tools.get()) {
            if (!ToolCatalogV2.NOT_CALLABLE_FROM_SCRIPTS.contains(tool.name())) {
                callable.add(tool);
            }
        }
        ScriptSandbox.Result result = ScriptSandbox.run(str(args, "source"), callable, fs(host), host.scriptStore(), signal,
                ToolExecutors.shared(), ScriptSandbox.Options.defaults(), worldApi(host), SkillStore.componentLibrarySources());
        if (result.ok()) {
            result.storeUpdates().forEach((key, value) -> {
                if (value == null || value.isJsonNull()) {
                    host.scriptStore().remove(key);
                } else {
                    host.scriptStore().put(key, value);
                }
            });
        }
        return result.toPayload(64);
    }

    /** world.scan() for scripts: one read-only scan_region round trip to the server. */
    static ScriptSandbox.WorldApi worldApi(Host host) {
        return (scanArgs, scanSignal) -> host.server("scan_region", scanArgs);
    }

    /** audit_build: runs the build-audit skill's scripts (see {@link com.p2s.agent.script.AuditScript}). */
    static JsonObject auditBuild(Host host, JsonObject args, AbortSignal signal) {
        return ClientBuildAudit.run(args, worldApi(host), signal);
    }

    private static JsonObject shell(Host host, JsonObject args, AbortSignal signal) {
        Shell.Result result = Shell.run(str(args, "command"), fs(host), signal);
        JsonObject payload = new JsonObject();
        payload.addProperty("ok", !result.failed());
        payload.addProperty("tool", "sh");
        payload.addProperty("exit_code", result.exitCode());
        payload.addProperty("stdout", clip(result.stdout(), SHELL_MAX_OUTPUT));
        if (!result.stderr().isEmpty()) {
            payload.addProperty("stderr", clip(result.stderr(), 8_000));
        }
        if (result.failed()) {
            payload.addProperty("error", P2SBackport.isBlank(result.stderr()) ? "command failed" : P2SBackport.strip(result.stderr()));
        }
        if (!result.commits().isEmpty()) {
            JsonArray files = new JsonArray();
            for (OverlayFs.CommitResult commit : result.commits()) {
                files.add(commit.path() + ": " + commit.message());
            }
            payload.add("files", files);
        }
        return payload;
    }

    // ------------------------------------------------------------------ reference image generation

    private static JsonObject generateReferenceImage(Host host, JsonObject args, AbortSignal signal) {
        if (!P2SClientConfig.isAgentImageGenAvailable()) {
            return error("generate_reference_image", "Image generation is disabled or no image model is configured");
        }
        if (host.generatedImageCalls.get() >= MAX_GENERATED_IMAGES_PER_RUN) {
            return error("generate_reference_image", "Limit reached: at most " + MAX_GENERATED_IMAGES_PER_RUN + " reference images per run");
        }
        String prompt = str(args, "prompt").trim();
        if (P2SBackport.isBlank(prompt)) {
            return error("generate_reference_image", "prompt is required");
        }
        String rawMode = str(args, "mode").trim().toLowerCase(Locale.ROOT);
        String mode = "i2i".equals(rawMode) ? "i2i" : "t2i";
        String aspectRatio = ImageGenClient.normalizeAspectRatio(str(args, "aspect_ratio"));
        String stylePreset = str(args, "style_preset").trim();
        if ("none".equalsIgnoreCase(stylePreset)) {
            stylePreset = "";
        } else if (P2SBackport.isBlank(stylePreset) && "t2i".equals(mode)) {
            stylePreset = "voxel";
        }
        double strength = 0.55;
        if (args.has("strength") && args.get("strength").isJsonPrimitive()) {
            try {
                strength = args.get("strength").getAsDouble();
            } catch (RuntimeException ignored) {
            }
        }
        List<String> refIds = new ArrayList<>();
        List<ImageGenClient.ReferenceImage> refs = new ArrayList<>();
        if (args.has("reference_image_ids") && args.get("reference_image_ids").isJsonArray()) {
            for (JsonElement el : args.getAsJsonArray("reference_image_ids")) {
                if (refs.size() >= 4) break;
                if (el == null || !el.isJsonPrimitive()) continue;
                String id = el.getAsString().trim();
                if (P2SBackport.isBlank(id)) continue;
                byte[] bytes = ClientImageStore.readBytes(id);
                if (bytes == null || bytes.length == 0) {
                    return error("generate_reference_image", "Reference image not found: " + id);
                }
                ClientImageStore.Entry entry = ClientImageStore.get(id);
                String mime = entry != null && !P2SBackport.isBlank(entry.mimeType()) ? entry.mimeType() : "image/png";
                String ext = mime.contains("jpeg") ? ".jpg" : ".png";
                refs.add(new ImageGenClient.ReferenceImage(bytes, mime, id + ext));
                refIds.add(id);
            }
        }
        if ("i2i".equals(mode) && refs.isEmpty()) {
            return error("generate_reference_image", "mode=i2i requires at least one valid reference_image_ids entry");
        }

        ImageGenClient.GenRequest request = new ImageGenClient.GenRequest(
                mode, prompt, aspectRatio, stylePreset, strength, refs);
        ImageGenClient.Result genResult = ImageGenClient.generate(P2SClientConfig.imageGenClientConfig(), request, signal);
        if (!genResult.ok()) {
            return error("generate_reference_image", genResult.error());
        }

        try {
            ClientImageStore.Entry saved = ClientImageStore.saveImageBytes(
                    genResult.imageBytes(),
                    genResult.mimeType(),
                    "agent",
                    prompt,
                    aspectRatio,
                    stylePreset,
                    refIds,
                    "i2i".equals(mode) ? strength : 0.0,
                    P2SClientConfig.getImageGenModel(),
                    P2SClientConfig.getImageGenMaxEdge(),
                    true
            );
            host.generatedImageCalls.incrementAndGet();
            AgentMessage.ImageRef ref = saved.toImageRef();

            JsonObject payload = ok("generate_reference_image");
            payload.addProperty("image_id", saved.id());
            payload.addProperty("mode", mode);
            payload.addProperty("width", saved.width());
            payload.addProperty("height", saved.height());
            payload.addProperty("size_bytes", saved.sizeBytes());
            payload.addProperty("aspect_ratio", saved.aspectRatio());
            payload.addProperty("mime_type", saved.mimeType());
            payload.addProperty("prompt", prompt);
            if (!P2SBackport.isBlank(genResult.revisedPrompt())) {
                payload.addProperty("revised_prompt", genResult.revisedPrompt());
            }
            if (!refIds.isEmpty()) {
                JsonArray arr = new JsonArray();
                for (String id : refIds) arr.add(id);
                payload.add("reference_image_ids", arr);
            }
            payload.addProperty("note", "Reference image saved to gallery and attached visually to this tool result.");

            JsonArray internalRefs = new JsonArray();
            JsonObject refObj = new JsonObject();
            refObj.addProperty("id", ref.id());
            refObj.addProperty("mimeType", ref.mimeType());
            refObj.addProperty("width", ref.width());
            refObj.addProperty("height", ref.height());
            refObj.addProperty("sizeBytes", ref.sizeBytes());
            refObj.addProperty("source", ref.source());
            refObj.addProperty("label", ref.label());
            internalRefs.add(refObj);
            payload.add(RegistryTools.INTERNAL_IMAGE_REFS_KEY, internalRefs);
            return payload;
        } catch (Exception ex) {
            return error("generate_reference_image", "Failed saving generated image: " + ex.getMessage());
        }
    }

    // ------------------------------------------------------------------ live 3D build view capture

    static final int MAX_COMPARISON_DIFFERENCES = 3;

    /**
     * report_comparison: after capture_build_view, the agent names the differences between the reference image and
     * the capture that matter most; chat shows both images side by side with the numbered list.
     */
    static JsonObject reportComparison(Host host, JsonObject args) {
        String referenceId = str(args, "reference_image_id");
        String captureId = str(args, "capture_image_id");
        if (referenceId.isEmpty() || captureId.isEmpty()) {
            return error("report_comparison", "reference_image_id and capture_image_id are required");
        }
        if (referenceId.equals(captureId)) {
            return error("report_comparison", "reference_image_id and capture_image_id must be different images");
        }
        if (!args.has("differences") || !args.get("differences").isJsonArray()) {
            return error("report_comparison", "differences must be an array of {title, detail}");
        }
        JsonArray differences = new JsonArray();
        for (JsonElement element : args.getAsJsonArray("differences")) {
            if (element == null || !element.isJsonObject()) {
                return error("report_comparison", "each difference must be an object {title, detail}");
            }
            String title = str(element.getAsJsonObject(), "title");
            if (title.isEmpty()) {
                return error("report_comparison", "each difference needs a title");
            }
            JsonObject difference = new JsonObject();
            difference.addProperty("title", clipText(title, 120));
            difference.addProperty("detail", clipText(str(element.getAsJsonObject(), "detail"), 400));
            differences.add(difference);
        }
        if (differences.size() == 0 || differences.size() > MAX_COMPARISON_DIFFERENCES) {
            return error("report_comparison", "differences needs 1-" + MAX_COMPARISON_DIFFERENCES
                    + " entries (the ones that matter most), got " + differences.size());
        }
        JsonObject detail = new JsonObject();
        detail.add("differences", differences);
        detail.addProperty("verdict", clipText(str(args, "verdict"), 200));
        return host.onClient(() -> {
            if (ClientImageStore.get(referenceId) == null) {
                return error("report_comparison", "Reference image not found: " + referenceId);
            }
            if (ClientImageStore.get(captureId) == null) {
                return error("report_comparison", "Capture image not found: " + captureId);
            }
            StringBuilder text = new StringBuilder(P2SI18n.tr("screen.p2s.wb.chat.comparison_title").getString());
            for (int i = 0; i < differences.size(); i++) {
                JsonObject difference = differences.get(i).getAsJsonObject();
                text.append('\n').append(i + 1).append(". ").append(difference.get("title").getAsString());
                String more = difference.get("detail").getAsString();
                if (!more.isEmpty()) text.append(" - ").append(more);
            }
            ClientSessionState.addComparisonMessage(text.toString(), detail.toString(), referenceId, captureId);
            JsonObject payload = ok("report_comparison");
            payload.addProperty("shown", differences.size());
            payload.addProperty("message", "Shown to the player. Now fix these differences (or explain why not).");
            return payload;
        });
    }

    private static String clipText(String text, int max) {
        String flat = text == null ? "" : text.trim();
        return flat.length() <= max ? flat : flat.substring(0, max);
    }

    private static JsonObject captureBuildView(Host host, JsonObject args, AbortSignal signal) {
        if (host.buildViewCaptureCalls.get() >= MAX_BUILD_VIEW_CAPTURES_PER_RUN) {
            return error("capture_build_view", "Limit reached: at most " + MAX_BUILD_VIEW_CAPTURES_PER_RUN + " build view captures per run");
        }
        List<String> rawViews = new ArrayList<>();
        if (args.has("views") && args.get("views").isJsonArray()) {
            for (JsonElement el : args.getAsJsonArray("views")) {
                if (el != null && el.isJsonPrimitive()) {
                    rawViews.add(el.getAsString());
                }
            }
        }
        String label = str(args, "label").trim();
        BuildViewCaptureManager.CaptureRequest request;
        try {
            Vec3 from = captureCoordinate(args, "from");
            Vec3 to = captureCoordinate(args, "to");
            if ((from == null) != (to == null)) {
                throw new IllegalArgumentException("Supply both from and to to frame a region");
            }
            AABB target = from == null ? null : new AABB(
                    Math.min(from.x, to.x), Math.min(from.y, to.y), Math.min(from.z, to.z),
                    Math.max(from.x, to.x) + 1, Math.max(from.y, to.y) + 1, Math.max(from.z, to.z) + 1);
            List<BuildViewCaptureManager.ViewSpec> specs = new ArrayList<>();
            JsonElement shots = args.get("shots");
            if (shots != null && !shots.isJsonNull()) {
                if (!shots.isJsonArray() || shots.getAsJsonArray().size() < 1 || shots.getAsJsonArray().size() > 4) {
                    throw new IllegalArgumentException("shots must contain 1 to 4 camera objects");
                }
                for (JsonElement shot : shots.getAsJsonArray()) {
                    if (!shot.isJsonObject()) {
                        throw new IllegalArgumentException("Each shot must be a camera object");
                    }
                    specs.add(captureShot(shot.getAsJsonObject(), specs.size() + 1));
                }
            } else {
                Double yaw = captureNumber(args, "yaw", -360, 360);
                Double pitch = captureNumber(args, "pitch", -90, 90);
                specs = BuildViewCaptureManager.resolveViewSpecs(rawViews,
                        yaw == null ? null : yaw.floatValue(), pitch == null ? null : pitch.floatValue());
            }
            Double zoom = captureNumber(args, "zoom", 0.1, 10);
            Double maxEdge = captureNumber(args, "max_edge", 384, 1536);
            if (maxEdge != null && maxEdge != Math.rint(maxEdge)) {
                throw new IllegalArgumentException("max_edge must be an integer");
            }
            request = new BuildViewCaptureManager.CaptureRequest(specs, zoom == null ? 1.0 : zoom,
                    bool(args, "show_bounds"), target, maxEdge == null ? 1024 : maxEdge.intValue());
        } catch (IllegalArgumentException ex) {
            return error("capture_build_view", ex.getMessage());
        }
        BuildViewCaptureManager.CaptureResult res = host.captureBuildView(request, signal);
        if (res == null || !res.ok() || res.pngBytes() == null || res.pngBytes().length == 0) {
            return error("capture_build_view", res == null ? "Build capture failed" : res.error());
        }

        try {
            String title = P2SBackport.isBlank(label)
                    ? ("Build View (" + String.join(", ", res.capturedViews()) + ")")
                    : label;
            String aspectTag = res.capturedViews().size() > 1 ? "4:3" : "16:9";
            ClientImageStore.Entry saved = ClientImageStore.saveImageBytes(
                    res.pngBytes(),
                    "image/png",
                    "agent",
                    title,
                    aspectTag,
                    "capture",
                    P2SBackport.listOf(),
                    0.0,
                    "capture_build_view",
                    request.maxEdge(),
                    true
            );
            host.buildViewCaptureCalls.incrementAndGet();
            AgentMessage.ImageRef ref = saved.toImageRef();

            JsonObject payload = ok("capture_build_view");
            payload.addProperty("image_id", saved.id());
            payload.addProperty("width", saved.width());
            payload.addProperty("height", saved.height());
            payload.addProperty("size_bytes", saved.sizeBytes());
            payload.addProperty("mime_type", saved.mimeType());
            JsonArray viewArr = new JsonArray();
            for (String v : res.capturedViews()) {
                viewArr.add(v);
            }
            payload.add("views", viewArr);
            if (res.targetBox() != null) {
                JsonObject bounds = new JsonObject();
                bounds.addProperty("min_x", Math.floor(res.targetBox().minX));
                bounds.addProperty("min_y", Math.floor(res.targetBox().minY));
                bounds.addProperty("min_z", Math.floor(res.targetBox().minZ));
                bounds.addProperty("max_x", Math.ceil(res.targetBox().maxX));
                bounds.addProperty("max_y", Math.ceil(res.targetBox().maxY));
                bounds.addProperty("max_z", Math.ceil(res.targetBox().maxZ));
                payload.add("target_bounds", bounds);
            }
            payload.addProperty("note", "Live 3D build screenshot captured and attached visually. Compare carefully against the player's goal and any reference image; fix visual defects before finishing.");
            double luma = BuildViewCaptureManager.meanLuma(res.pngBytes());
            if (luma >= 0) {
                payload.addProperty("mean_brightness", Math.round(luma));
                if (luma < BuildViewCaptureManager.DARK_LUMA) {
                    payload.addProperty("lighting", "dark");
                    payload.addProperty("lighting_note", "This photo is very dark (mean brightness " + Math.round(luma)
                            + "/255): it is probably night or the area is unlit, so details may not be visible. "
                            + "Do not claim visual checks you could not make; tell the player, or verify with inspect_world / audit_build.");
                }
            }

            JsonArray internalRefs = new JsonArray();
            JsonObject refObj = new JsonObject();
            refObj.addProperty("id", ref.id());
            refObj.addProperty("mimeType", ref.mimeType());
            refObj.addProperty("width", ref.width());
            refObj.addProperty("height", ref.height());
            refObj.addProperty("sizeBytes", ref.sizeBytes());
            refObj.addProperty("source", ref.source());
            refObj.addProperty("label", ref.label());
            internalRefs.add(refObj);
            payload.add(RegistryTools.INTERNAL_IMAGE_REFS_KEY, internalRefs);
            return payload;
        } catch (Exception ex) {
            return error("capture_build_view", "Failed saving captured build view: " + ex.getMessage());
        }
    }

    private static BuildViewCaptureManager.ViewSpec captureShot(JsonObject shot, int index) {
        Vec3 position = captureCoordinate(shot, "position");
        Vec3 lookAt = captureCoordinate(shot, "look_at");
        Double yaw = captureNumber(shot, "yaw", -360, 360);
        Double pitch = captureNumber(shot, "pitch", -90, 90);
        Double zoom = captureNumber(shot, "zoom", 0.1, 10);
        Double fov = captureNumber(shot, "fov", 5, 130);
        if (lookAt != null) {
            if (position == null || yaw != null || pitch != null) {
                throw new IllegalArgumentException("look_at needs position and supplies both angles");
            }
            Vec3 direction = lookAt.subtract(position);
            double horizontal = Math.hypot(direction.x, direction.z);
            if (horizontal == 0 && direction.y == 0) {
                throw new IllegalArgumentException("look_at must differ from position");
            }
            yaw = Math.toDegrees(Math.atan2(-direction.x, direction.z));
            pitch = -Math.toDegrees(Math.atan2(direction.y, horizontal));
        }
        String label = str(shot, "label").trim();
        return new BuildViewCaptureManager.ViewSpec("shot_" + index, label.isEmpty() ? "Shot " + index : label,
                yaw == null ? 135f : yaw.floatValue(), pitch == null ? 32f : pitch.floatValue(), position,
                zoom == null ? 1.0 : zoom, fov == null ? 46.0 : fov);
    }

    private static Vec3 captureCoordinate(JsonObject args, String key) {
        JsonElement value = args.get(key);
        if (value == null || value.isJsonNull()) return null;
        if (!value.isJsonArray() || value.getAsJsonArray().size() != 3) {
            throw new IllegalArgumentException(key + " must contain three world coordinates");
        }
        JsonArray coords = value.getAsJsonArray();
        return new Vec3(captureNumber(coords.get(0), key, -30_000_000, 30_000_000),
                captureNumber(coords.get(1), key, -30_000_000, 30_000_000),
                captureNumber(coords.get(2), key, -30_000_000, 30_000_000));
    }

    private static Double captureNumber(JsonObject args, String key, double min, double max) {
        JsonElement value = args.get(key);
        return value == null || value.isJsonNull() ? null : captureNumber(value, key, min, max);
    }

    private static double captureNumber(JsonElement value, String key, double min, double max) {
        if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()) {
            double number = value.getAsDouble();
            if (Double.isFinite(number) && number >= min && number <= max) return number;
        }
        throw new IllegalArgumentException(key + " must be a number between " + min + " and " + max);
    }

    // ------------------------------------------------------------------ extensions

    private static JsonObject extension(Host host, String name, JsonObject args, AbortSignal signal) throws Exception {
        ToolExtensions.Handler handler = ToolExtensions.handler(name);
        if (handler == null) {
            return error(name, "Extension tool is no longer registered");
        }
        ClientVirtualFs fs = fs(host);
        JsonObject result = handler.execute(new ToolExtensions.Context() {
            @Override
            public VirtualFs fs() {
                return fs;
            }

            @Override
            public JsonObject callServer(String tool, JsonObject arguments) {
                return host.server(tool, arguments);
            }

            @Override
            public String sessionId() {
                return host.sessionId();
            }

            @Override
            public AbortSignal signal() {
                return signal;
            }
        }, args);
        return result == null ? error(name, "Extension returned no result") : result;
    }

    // ------------------------------------------------------------------ helpers

    private static JsonObject args(ToolRegistry.Invocation call) {
        JsonElement arguments = call.arguments();
        return arguments != null && arguments.isJsonObject() ? arguments.getAsJsonObject() : new JsonObject();
    }

    static String str(JsonObject object, String key) {
        try {
            return object != null && object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsString() : "";
        } catch (RuntimeException ex) {
            return "";
        }
    }

    private static boolean bool(JsonObject object, String key) {
        try {
            return object.has(key) && object.get(key).getAsBoolean();
        } catch (RuntimeException ex) {
            return false;
        }
    }

    private static int integer(JsonObject object, String key, int fallback) {
        try {
            return object.has(key) ? object.get(key).getAsInt() : fallback;
        } catch (RuntimeException ex) {
            return fallback;
        }
    }

    private static JsonArray vec(int x, int y, int z) {
        JsonArray array = new JsonArray();
        array.add(x);
        array.add(y);
        array.add(z);
        return array;
    }

    private static String clip(String text, int limit) {
        if (text.length() <= limit) {
            return text;
        }
        return text.substring(0, limit * 2 / 3) + "\n...[" + (text.length() - limit) + " characters omitted]...\n"
                + text.substring(text.length() - limit / 3);
    }

    // --------------------------------------------------- persistent memory & skill knowledge

    private static JsonObject memoryUpsert(Host host, JsonObject args) {
        String scope = str(args, "scope").trim().toLowerCase(Locale.ROOT);
        if (scope.isEmpty()) {
            scope = P2SBackport.isBlank(host.projectId()) ? "global" : "project";
        }
        String key = str(args, "key");
        String value = str(args, "value");
        if (P2SBackport.isBlank(key) || P2SBackport.isBlank(value)) {
            return error("memory_upsert", "Both key and value are required");
        }
        MemoryStore.UpsertResult res;
        if ("project".equals(scope)) {
            res = MemoryStore.upsertProject(host.memoryRoot(), host.projectId(), key, value, host.maxProjectMemoryEntries(), MemoryStore.SOURCE_AGENT);
        } else if ("global".equals(scope)) {
            res = MemoryStore.upsertGlobal(host.memoryRoot(), key, value, host.maxGlobalMemoryEntries(), MemoryStore.SOURCE_AGENT);
        } else {
            return error("memory_upsert", "scope must be 'global' or 'project'");
        }
        if (!res.ok()) {
            return error("memory_upsert", res.error());
        }
        if ("applied".equals(res.status())) {
            host.onPersistentMemoryChanged();
        }
        JsonObject payload = ok("memory_upsert");
        payload.addProperty("status", res.status());
        payload.addProperty("scope", res.scope());
        payload.addProperty("key", res.key());
        payload.addProperty("value", res.text());
        payload.addProperty("total_entries", res.totalEntries());
        if (res.evicted() != null && !res.evicted().isEmpty()) {
            JsonArray evicted = new JsonArray();
            for (MemoryStore.MemoryEntry e : res.evicted()) {
                JsonObject o = new JsonObject();
                o.addProperty("key", e.key());
                o.addProperty("value", e.text());
                evicted.add(o);
            }
            payload.add("evicted", evicted);
            payload.addProperty("note", "Capacity reached: the least recently updated entries above were evicted. Re-add any that are still important or consolidate entries.");
        }
        return payload;
    }

    private static JsonObject memoryRemove(Host host, JsonObject args) {
        String scope = str(args, "scope").trim().toLowerCase(Locale.ROOT);
        if (scope.isEmpty()) {
            scope = "global";
        }
        String key = str(args, "key");
        if (P2SBackport.isBlank(key)) {
            return error("memory_remove", "key is required");
        }
        boolean removed;
        if ("project".equals(scope)) {
            removed = MemoryStore.removeProject(host.memoryRoot(), host.projectId(), key);
        } else if ("global".equals(scope)) {
            removed = MemoryStore.removeGlobal(host.memoryRoot(), key);
        } else {
            return error("memory_remove", "scope must be 'global' or 'project'");
        }
        if (removed) {
            host.onPersistentMemoryChanged();
        }
        JsonObject payload = ok("memory_remove");
        payload.addProperty("status", removed ? "removed" : "not_found");
        payload.addProperty("scope", scope);
        payload.addProperty("key", key.trim());
        return payload;
    }

    private static JsonObject skillUpsertSubdoc(Host host, JsonObject args) {
        String skillId = str(args, "skill_id");
        String path = str(args, "path");
        String name = str(args, "name");
        String description = str(args, "description");
        String content = str(args, "content");
        String mode = str(args, "mode").trim().toLowerCase(Locale.ROOT);
        boolean append = !"replace".equals(mode);
        String skillName = str(args, "skill_name");
        String skillDesc = str(args, "skill_description");
        String indexLine = str(args, "index_line").trim();

        String rel = path.trim().replace('\\', '/');
        while (rel.startsWith("./")) {
            rel = rel.substring(2);
        }
        String candidate = "skills/" + skillId.trim() + "/" + (rel.startsWith("subdocs/") ? rel : "subdocs/" + rel);
        boolean script = SkillStore.isScriptSubdoc(candidate);
        if (script) {
            // Script subdocs (build-audit checks) are run, not read on demand: they get no index line.
            indexLine = "";
        } else if (indexLine.isEmpty() && !SkillStore.indexMentions(candidate)) {
            return error("skill_upsert_subdoc", "index_line is required: " + candidate
                    + " is not in skills/INDEX.md yet. Say when to read it, e.g. \"window sills with flower pots, glass pane connections\".");
        }

        SkillStore.AgentSubdocWriteResult res = SkillStore.upsertSubdocFromAgent(
                skillId, path, name, description, content, append, skillName, skillDesc);
        if (!res.ok()) {
            return error("skill_upsert_subdoc", res.error());
        }
        String docPath = "skills/" + res.skillId() + "/" + res.relativePath();
        String indexStatus = "unchanged";
        String indexError = null;
        if (!indexLine.isEmpty()) {
            SkillStore.IndexUpdate update = SkillStore.upsertIndexLine(docPath, indexLine);
            if (update.ok()) {
                indexStatus = update.status();
            } else {
                indexStatus = "failed";
                indexError = update.error();
            }
        }
        JsonObject payload = ok("skill_upsert_subdoc");
        payload.addProperty("status", res.status());
        payload.addProperty("skill_id", res.skillId());
        payload.addProperty("path", docPath);
        payload.addProperty("mode", append ? "append" : "replace");
        payload.addProperty("index", indexStatus);
        if (indexError != null) {
            payload.addProperty("index_error", indexError);
        }
        payload.addProperty("created_skill", res.createdSkill());
        payload.addProperty("size_chars", res.sizeChars());
        return payload;
    }

    private static JsonObject listPrefabs(JsonObject args) {
        String category = str(args, "category");
        String query = str(args, "query");
        List<PrefabStore.PrefabSummary> items = PrefabStore.listPrefabs(category, query);
        JsonObject payload = ok("list_prefabs");
        payload.addProperty("count", items.size());
        JsonArray arr = new JsonArray();
        for (PrefabStore.PrefabSummary s : items) {
            JsonObject o = new JsonObject();
            o.addProperty("id", s.id());
            o.addProperty("name", s.name());
            o.addProperty("category", s.category());
            o.addProperty("size", s.sizeLabel());
            if (!P2SBackport.isBlank(s.description())) {
                o.addProperty("description", s.description());
            }
            JsonArray tags = new JsonArray();
            for (String t : s.tags()) tags.add(t);
            o.add("tags", tags);
            JsonArray pal = new JsonArray();
            for (String k : s.paletteKeys()) pal.add(k);
            o.add("palette", pal);
            arr.add(o);
        }
        payload.add("prefabs", arr);
        return payload;
    }

    private static JsonObject readPrefab(JsonObject args) {
        String id = str(args, "id");
        PrefabStore.PrefabEntry entry = PrefabStore.readPrefab(id);
        if (entry == null) {
            return error("read_prefab", "Prefab not found: " + id);
        }
        JsonObject payload = ok("read_prefab");
        payload.addProperty("id", entry.summary().id());
        payload.addProperty("name", entry.summary().name());
        payload.addProperty("category", entry.summary().category());
        payload.addProperty("size", entry.summary().sizeLabel());
        payload.addProperty("toml", entry.rawToml());
        return payload;
    }

    private static JsonObject extractPrefab(Host host, JsonObject args) {
        boolean overwrite = bool(args, "overwrite");
        // Fail fast (before scanning the world) on protected or existing ids when they are already determinable.
        String requestedId = str(args, "id");
        if (!P2SBackport.isBlank(requestedId)) {
            try {
                String preview = PrefabEngine.resolveExtractId(requestedId, str(args, "category")).id;
                String early = checkPrefabSaveTarget(preview, overwrite);
                if (early != null) {
                    return error("extract_prefab", early);
                }
            } catch (IllegalArgumentException ex) {
                return error("extract_prefab", ex.getMessage());
            }
        }
        JsonObject serverArgs = args.deepCopy();
        serverArgs.remove("overwrite");
        JsonObject serverRes = host.server("extract_prefab", serverArgs);
        if (AgentToolResult.isErrorPayload(serverRes)) {
            return serverRes;
        }
        String id = serverRes.has("id") ? serverRes.get("id").getAsString() : str(args, "id");
        String toml = serverRes.has("toml") ? serverRes.get("toml").getAsString() : "";
        if (P2SBackport.isBlank(toml)) {
            return error("extract_prefab", "Server returned empty prefab TOML");
        }
        String targetError = checkPrefabSaveTarget(id, overwrite);
        if (targetError != null) {
            return error("extract_prefab", targetError);
        }
        try {
            boolean existed = PrefabStore.exists(id);
            PrefabStore.PrefabEntry saved = PrefabStore.savePrefab(id, toml, overwrite, false);
            JsonObject payload = ok("extract_prefab");
            payload.addProperty("id", saved.summary().id());
            payload.addProperty("name", saved.summary().name());
            payload.addProperty("category", saved.summary().category());
            payload.addProperty("size", saved.summary().sizeLabel());
            payload.addProperty("overwritten", existed);
            if (serverRes.has("non_air")) payload.add("non_air", serverRes.get("non_air"));
            if (serverRes.has("action_count")) payload.add("action_count", serverRes.get("action_count"));
            if (serverRes.has("palette")) payload.add("palette", serverRes.get("palette"));
            if (serverRes.has("id_note")) payload.add("id_note", serverRes.get("id_note"));
            if (serverRes.has("anchor")) payload.add("anchor", serverRes.get("anchor"));
            if (serverRes.has("front_facing")) payload.add("front_facing", serverRes.get("front_facing"));
            payload.addProperty("note", serverRes.has("front_facing")
                    ? "Saved to Prefab Library; reuse anytime with place_prefab."
                    : "Saved to Prefab Library; reuse anytime with place_prefab. No front_facing was given; pass it when "
                    + "the module has a front side.");
            return payload;
        } catch (RuntimeException ex) {
            return error("extract_prefab", ex.getMessage());
        }
    }

    /** Agent-side save guard: built-ins are never overwritable; existing ids need overwrite=true. */
    private static String checkPrefabSaveTarget(String id, boolean overwrite) {
        if (PrefabStore.isBuiltin(id)) {
            return "Prefab '" + id + "' is a built-in prefab and cannot be overwritten; use a custom id such as custom/"
                    + id.substring(id.indexOf('/') + 1);
        }
        if (!overwrite && PrefabStore.exists(id)) {
            return "Prefab '" + id + "' already exists; pass overwrite=true to replace it or choose another id";
        }
        return null;
    }

    private static JsonObject placePrefab(Host host, JsonObject args) throws VfsException {
        String id = str(args, "id");
        PrefabStore.PrefabEntry entry = PrefabStore.readPrefab(id);
        if (entry == null) {
            return error("place_prefab", "Prefab not found: " + id + " (call list_prefabs to see available ids)");
        }
        String rawTarget = str(args, "target_path");
        if (P2SBackport.isBlank(rawTarget)) {
            return error("place_prefab", "target_path is required");
        }
        String wsPath = rawTarget.trim().replace('\\', '/');
        while (wsPath.startsWith("/")) wsPath = wsPath.substring(1);
        if (!wsPath.startsWith(VfsPaths.WORKSPACE + "/")) {
            wsPath = VfsPaths.WORKSPACE + "/" + wsPath;
        }
        if (!wsPath.endsWith(".toml")) {
            wsPath = wsPath + ".toml";
        }
        wsPath = VfsPaths.normalize(wsPath, false);

        // Load the target document first so the part name can be resolved against existing parts.
        ClientVirtualFs fs = fs(host);
        WorkspaceTomlCodec.WorkspaceTomlDocument targetDoc;
        if (fs.exists(wsPath)) {
            try {
                targetDoc = WorkspaceTomlCodec.parse(fs.read(wsPath));
            } catch (RuntimeException ex) {
                return error("place_prefab", "Target file " + wsPath + " is not valid workspace TOML: " + ex.getMessage());
            }
            if (targetDoc == null) {
                targetDoc = new WorkspaceTomlCodec.WorkspaceTomlDocument();
            }
        } else {
            targetDoc = new WorkspaceTomlCodec.WorkspaceTomlDocument();
            targetDoc.formatVersion = WorkspaceTomlCodec.FORMAT_VERSION;
            targetDoc.workspace = new WorkspaceTomlCodec.WorkspaceHeader();
            String leaf = wsPath.substring(wsPath.lastIndexOf('/') + 1);
            targetDoc.workspace.name = leaf.endsWith(".toml") ? leaf.substring(0, leaf.length() - 5) : leaf;
            targetDoc.workspace.type = "manual";
        }
        if (targetDoc.parts == null) {
            targetDoc.parts = new ArrayList<>();
        }
        List<String> existingNames = new ArrayList<>();
        for (WorkspaceTomlCodec.WorkspacePart p : targetDoc.parts) {
            if (p != null && p.name != null) existingNames.add(p.name);
        }
        PrefabEngine.PartNameDecision decision = PrefabEngine.decidePlacePartName(
                entry.summary().id(), str(args, "part_name"), existingNames, bool(args, "replace_existing"));
        if (decision.error != null) {
            return error("place_prefab", decision.error);
        }

        JsonObject transformReq = new JsonObject();
        transformReq.addProperty("toml", entry.rawToml());
        if (args.has("at")) transformReq.add("at", args.get("at"));
        if (args.has("rotate")) transformReq.add("rotate", args.get("rotate"));
        if (args.has("mirror")) transformReq.add("mirror", args.get("mirror"));
        if (args.has("palette_override")) transformReq.add("palette_override", args.get("palette_override"));
        transformReq.addProperty("part_name", decision.name);
        if (args.has("priority")) transformReq.add("priority", args.get("priority"));

        JsonObject transformed = host.server("transform_prefab", transformReq);
        if (AgentToolResult.isErrorPayload(transformed)) {
            return transformed;
        }
        String partToml = transformed.has("part_toml") ? transformed.get("part_toml").getAsString() : "";
        String partName = decision.name;
        if (P2SBackport.isBlank(partToml)) {
            return error("place_prefab", "Server returned empty transformed part");
        }

        WorkspaceTomlCodec.WorkspaceTomlDocument snippet = WorkspaceTomlCodec.parse(
                "format_version = 1\n[workspace]\nname = \"tmp\"\n[palette]\n\n" + partToml);
        if (snippet == null || snippet.parts == null || snippet.parts.isEmpty()) {
            return error("place_prefab", "Failed parsing transformed part TOML");
        }
        WorkspaceTomlCodec.WorkspacePart stampedPart = snippet.parts.get(0);
        stampedPart.name = partName;

        boolean replaced = false;
        if (decision.replace) {
            for (int i = 0; i < targetDoc.parts.size(); i++) {
                WorkspaceTomlCodec.WorkspacePart existing = targetDoc.parts.get(i);
                if (existing != null && partName.equals(existing.name)) {
                    targetDoc.parts.set(i, stampedPart);
                    replaced = true;
                    break;
                }
            }
        }
        if (!replaced) {
            targetDoc.parts.add(stampedPart);
        }

        fs.write(wsPath, WorkspaceTomlCodec.write(targetDoc));
        JsonObject payload = applied("place_prefab", fs, wsPath);
        payload.addProperty("prefab_id", entry.summary().id());
        payload.addProperty("part_name", partName);
        payload.addProperty("replaced", replaced);
        if (transformed.has("action_count")) payload.add("action_count", transformed.get("action_count"));
        if (transformed.has("bounds_min")) payload.add("bounds_min", transformed.get("bounds_min"));
        if (transformed.has("bounds_max")) payload.add("bounds_max", transformed.get("bounds_max"));
        if (transformed.has("warnings")) payload.add("warnings", transformed.get("warnings"));
        return payload;
    }

    private static JsonObject listStructures(JsonObject args) {
        String source = str(args, "source");
        if (P2SBackport.isBlank(source)) source = "all";
        String query = str(args, "query").toLowerCase(java.util.Locale.ROOT);
        int limit = Math.max(1, Math.min(2000, integer(args, "limit", 200)));
        List<String> ids = new ArrayList<>();
        JsonObject payload = ok("list_structures");
        if (!"vanilla".equals(source)) {
            try {
                ids.addAll(StructureSources.listFiles());
            } catch (java.io.IOException ex) {
                payload.addProperty("files_error", ex.getMessage());
            }
        }
        if (!"files".equals(source)) {
            ids.addAll(StructureSources.listVanilla());
        }
        JsonArray out = new JsonArray();
        int matched = 0;
        for (String id : ids) {
            if (!query.isEmpty() && !id.toLowerCase(java.util.Locale.ROOT).contains(query)) continue;
            matched++;
            if (out.size() < limit) out.add(id);
        }
        payload.add("structures", out);
        payload.addProperty("matched", matched);
        payload.addProperty("files_dir", StructureSources.filesRoot().toString());
        if (matched > out.size()) {
            payload.addProperty("note", (matched - out.size()) + " more match; narrow query or raise limit.");
        }
        return payload;
    }

    private static int[] triple(JsonObject args, String key) {
        if (!args.has(key) || !args.get(key).isJsonArray() || args.getAsJsonArray(key).size() != 3) {
            return null;
        }
        JsonArray a = args.getAsJsonArray(key);
        return new int[]{a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()};
    }

    private static JsonObject importStructure(Host host, JsonObject args) throws VfsException {
        com.p2s.structure.StructureFile file;
        try {
            file = StructureSources.load(str(args, "id"));
        } catch (java.io.IOException | RuntimeException ex) {
            return error("import_structure", ex.getMessage());
        }
        int[] from = triple(args, "from");
        int[] to = triple(args, "to");
        int[] at = triple(args, "at");
        java.util.Map<String, String> cache = new java.util.HashMap<>();
        com.p2s.structure.StructureImport.Result converted = com.p2s.structure.StructureImport.convert(
                file, from, to, at, "layer",
                state -> {
                    String resolved = cache.computeIfAbsent(state, s -> {
                        String r = StructureSources.resolveState(s);
                        return r == null ? "" : r;
                    });
                    return resolved.isEmpty() ? null : resolved;
                });

        JsonObject payload = ok("import_structure");
        payload.addProperty("id", str(args, "id"));
        payload.addProperty("format", file.format);
        payload.add("source_size", vec(file.sizeX, file.sizeY, file.sizeZ));
        payload.add("imported_size", vec(converted.size[0], converted.size[1], converted.size[2]));
        payload.addProperty("imported_blocks", converted.importedBlocks);
        payload.addProperty("action_count", converted.actionCount);
        if (!P2SBackport.isBlank(file.name)) payload.addProperty("name", file.name);
        if (!P2SBackport.isBlank(file.author)) payload.addProperty("author", file.author);
        if (file.entityCount > 0) {
            payload.addProperty("entities_not_imported", file.entityCount);
        }
        if (file.blockEntityCount > 0) {
            payload.addProperty("block_entity_contents_not_imported", file.blockEntityCount);
        }
        if (!converted.skipped.isEmpty()) {
            JsonObject skipped = new JsonObject();
            for (java.util.Map.Entry<String, Integer> e : converted.skipped.entrySet()) {
                skipped.addProperty(e.getKey(), e.getValue());
            }
            payload.add("unknown_blocks_skipped", skipped);
        }
        if (!converted.adjusted.isEmpty()) {
            payload.addProperty("states_adjusted", converted.adjusted.size());
        }
        JsonArray notes = new JsonArray();
        for (String note : file.notes) notes.add(note);
        if (notes.size() > 0) payload.add("notes", notes);

        // Most used blocks, for a quick read of the material palette.
        java.util.Map<String, Integer> byBlock = new java.util.HashMap<>();
        for (int y = 0; y < file.sizeY; y++) {
            for (int z = 0; z < file.sizeZ; z++) {
                for (int x = 0; x < file.sizeX; x++) {
                    int idx = file.cells[file.index(x, y, z)];
                    if (idx == 0) continue;
                    String state = file.palette.get(idx);
                    int bracket = state.indexOf('[');
                    String base = bracket < 0 ? state : state.substring(0, bracket);
                    byBlock.merge(base, 1, Integer::sum);
                }
            }
        }
        List<java.util.Map.Entry<String, Integer>> top = new ArrayList<>(byBlock.entrySet());
        top.sort((a, b) -> b.getValue() - a.getValue());
        JsonObject blocks = new JsonObject();
        for (int i = 0; i < Math.min(30, top.size()); i++) {
            blocks.addProperty(top.get(i).getKey(), top.get(i).getValue());
        }
        payload.add("top_blocks", blocks);
        payload.addProperty("distinct_blocks", byBlock.size());

        if (bool(args, "info_only")) {
            payload.addProperty("note", "Nothing written. Call again with target_path (and optionally at/from/to) to import.");
            return payload;
        }
        if (converted.document == null) {
            return error("import_structure", "Nothing to import: the selected box holds no blocks this version knows");
        }
        if (converted.actionCount > com.p2s.structure.StructureImport.MAX_ACTIONS) {
            return error("import_structure", "The import needs " + converted.actionCount + " actions (max "
                    + com.p2s.structure.StructureImport.MAX_ACTIONS + " per file); crop it with from/to");
        }
        String rawTarget = str(args, "target_path");
        if (P2SBackport.isBlank(rawTarget)) {
            return error("import_structure", "target_path is required unless info_only=true");
        }
        String wsPath = rawTarget.trim().replace('\\', '/');
        while (wsPath.startsWith("/")) wsPath = wsPath.substring(1);
        if (!wsPath.startsWith(VfsPaths.WORKSPACE + "/")) {
            wsPath = VfsPaths.WORKSPACE + "/" + wsPath;
        }
        if (!wsPath.endsWith(".toml")) {
            wsPath = wsPath + ".toml";
        }
        wsPath = VfsPaths.normalize(wsPath, false);
        ClientVirtualFs fs = fs(host);
        if (fs.exists(wsPath) && !bool(args, "replace")) {
            return error("import_structure", wsPath + " already exists; pass replace=true or choose another target_path");
        }
        String leaf = wsPath.substring(wsPath.lastIndexOf('/') + 1);
        converted.document.workspace.name = leaf.endsWith(".toml") ? leaf.substring(0, leaf.length() - 5) : leaf;
        converted.document.workspace.type = "generated";
        fs.write(wsPath, WorkspaceTomlCodec.write(converted.document));
        JsonObject result = applied("import_structure", fs, wsPath);
        for (java.util.Map.Entry<String, com.google.gson.JsonElement> e : payload.entrySet()) {
            if (!result.has(e.getKey())) result.add(e.getKey(), e.getValue());
        }
        return result;
    }

    static JsonObject ok(String tool) {
        JsonObject payload = new JsonObject();
        payload.addProperty("ok", true);
        payload.addProperty("tool", tool);
        return payload;
    }

    static JsonObject error(String tool, String message) {
        JsonObject payload = new JsonObject();
        payload.addProperty("ok", false);
        payload.addProperty("tool", tool);
        payload.addProperty("error", message);
        return payload;
    }
}
