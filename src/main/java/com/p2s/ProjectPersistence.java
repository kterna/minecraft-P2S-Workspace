package com.p2s;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

public final class ProjectPersistence {
    /** Project / baseline / history files: compact, they are machine state rather than hand-edited documents. */
    private static final Gson GSON = new GsonBuilder().create();
    /** The small project index stays readable. */
    private static final Gson INDEX_GSON = new GsonBuilder().setPrettyPrinting().create();
    static final String HISTORY_SUFFIX = ".history.json.gz";
    private static Path baseDirOverride = null;

    static synchronized void setBaseDirForTesting(Path baseDir) {
        baseDirOverride = baseDir;
    }

    private static Path baseDir() {
        return baseDirOverride != null
                ? baseDirOverride
                : FabricLoader.getInstance().getConfigDir().resolve("p2s_projects_v2");
    }

    private static Path projectsDir() {
        return baseDir().resolve("projects");
    }

    private static Path workspacesDir() {
        return baseDir().resolve("workspaces");
    }

    private static Path baselinesDir() {
        return baseDir().resolve("baselines");
    }

    private static Path indexPath() {
        return baseDir().resolve("index.json");
    }

    private static Path legacySessionsDir() {
        return FabricLoader.getInstance().getConfigDir().resolve("p2s_sessions");
    }

    private static boolean legacyWarned = false;

    private ProjectPersistence() {
    }

    public static synchronized List<ProjectIndexEntry> listProjects() {
        warnIfLegacyDataExists();
        ensureDirectories();
        Path idx = indexPath();
        if (!Files.exists(idx)) {
            rebuildIndex();
        }
        List<ProjectIndexEntry> entries = new ArrayList<>();
        try {
            if (!Files.exists(idx)) {
                return entries;
            }
            JsonElement root = P2SJson.parse(P2SBackport.readString(idx));
            if (!root.isJsonArray()) {
                return entries;
            }
            for (JsonElement element : root.getAsJsonArray()) {
                if (element == null || !element.isJsonObject()) {
                    continue;
                }
                JsonObject obj = element.getAsJsonObject();
                String id = getString(obj, "id");
                if (P2SBackport.isBlank(id)) {
                    continue;
                }
                entries.add(new ProjectIndexEntry(
                        id,
                        getString(obj, "name"),
                        getString(obj, "description"),
                        getLong(obj, "createdAt"),
                        getLong(obj, "updatedAt"),
                        Math.max(0, getInt(obj, "workspaceCount")),
                        getInt(obj, "originX"),
                        getInt(obj, "originY"),
                        getInt(obj, "originZ"),
                        getInt(obj, "sizeX"),
                        getInt(obj, "sizeY"),
                        getInt(obj, "sizeZ")
                ));
            }
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed to read project index: {}", e.getMessage());
        }
        entries.sort(Comparator.comparingLong(ProjectIndexEntry::updatedAt).reversed());
        return entries;
    }

    public static synchronized ProjectRecord loadProject(String id) {
        warnIfLegacyDataExists();
        ensureDirectories();
        if (id == null || P2SBackport.isBlank(id)) {
            return null;
        }
        try {
            Path file = projectJsonPath(id);
            if (file == null || !Files.exists(file)) {
                return null;
            }
            ProjectRecord project = GSON.fromJson(P2SBackport.readString(file), ProjectRecord.class);
            normalizeProject(project);
            loadHistory(project);
            loadWorkspaceFiles(project);
            return project;
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed loading project {}: {}", id, e.getMessage());
            return null;
        }
    }

    public static synchronized ProjectRecord createProject(String name, String description, BlockPos origin, Vec3i size) {
        return createProject(name, description, origin, size, "");
    }

    public static synchronized ProjectRecord createProject(String name, String description, BlockPos origin, Vec3i size, String dimension) {
        warnIfLegacyDataExists();
        ensureDirectories();
        if (origin == null || size == null) {
            return null;
        }
        ProjectRecord project = new ProjectRecord();
        project.id = uniqueProjectId(name);
        project.name = normalizeProjectName(name);
        project.description = description == null ? "" : description.trim();
        project.dimension = dimension == null ? "" : dimension.trim();
        project.createdAt = System.currentTimeMillis();
        project.updatedAt = project.createdAt;
        project.boundsOrigin = Vec3Data.of(origin);
        project.boundsSize = Vec3Data.of(size);
        project.workspaceFiles = new LinkedHashMap<>();
        project.metadata = new JsonObject();
        saveProject(project);
        return project;
    }

    public static synchronized void saveProject(ProjectRecord project) {
        warnIfLegacyDataExists();
        ensureDirectories();
        if (project == null || project.id == null || P2SBackport.isBlank(project.id)) {
            return;
        }
        normalizeProject(project);
        project.updatedAt = System.currentTimeMillis();
        Path projectFile = projectJsonPath(project.id);
        if (projectFile == null) {
            throw new IllegalArgumentException("Invalid project id: " + project.id);
        }
        Path tempProjectFile = null;
        try {
            saveWorkspaceFiles(project);
            saveHistory(project);
            JsonObject json = GSON.toJsonTree(project).getAsJsonObject();
            stripHistory(json);
            tempProjectFile = projectFile.resolveSibling(projectFile.getFileName().toString() + ".tmp-" + UUID.randomUUID());
            P2SBackport.writeString(tempProjectFile, GSON.toJson(json));
            moveReplacing(tempProjectFile, projectFile);
            tempProjectFile = null;
        } catch (Exception e) {
            if (tempProjectFile != null) {
                try {
                    Files.deleteIfExists(tempProjectFile);
                } catch (Exception ignored) {
                }
            }
            String reason = e.getClass().getSimpleName() + ": " + e.getMessage();
            P2SMod.LOGGER.warn("Failed saving project {}: {}", project.id, reason);
            throw new IllegalStateException("Failed saving project " + project.id + ": " + reason, e);
        }
        updateIndex(project);
    }

    public static synchronized boolean deleteProject(String id) {
        warnIfLegacyDataExists();
        ensureDirectories();
        if (id == null || P2SBackport.isBlank(id)) {
            return false;
        }
        try {
            Path projectFile = projectJsonPath(id);
            Path wsRoot = workspaceRoot(id);
            Path baseline = baselinePath(id);
            if (projectFile == null || wsRoot == null || baseline == null) {
                return false;
            }
            Files.deleteIfExists(projectFile);
            Path history = historyPath(id);
            if (history != null) {
                Files.deleteIfExists(history);
            }
            deleteDirectoryRecursively(wsRoot);
            Files.deleteIfExists(baseline);
            List<ProjectIndexEntry> entries = listProjects();
            entries.removeIf(entry -> id.trim().equals(entry.id()));
            writeIndex(entries);
            return true;
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed deleting project {}: {}", id, e.getMessage());
            return false;
        }
    }

    public static synchronized boolean hasLegacyData() {
        try {
            Path legacyDir = legacySessionsDir();
            if (!Files.exists(legacyDir) || !Files.isDirectory(legacyDir)) {
                return false;
            }
            try (java.util.stream.Stream<java.nio.file.Path> entries = Files.list(legacyDir)) {
                return entries.findAny().isPresent();
            }
        } catch (Exception ignored) {
            return false;
        }
    }

    public static synchronized String legacyWarningMessage() {
        return "Legacy P2S data is not supported by this version. Clear old p2s session/project data before use.";
    }

    private static void warnIfLegacyDataExists() {
        if (legacyWarned || !hasLegacyData()) {
            return;
        }
        legacyWarned = true;
        P2SMod.LOGGER.warn(legacyWarningMessage());
    }

    private static void ensureDirectories() {
        try {
            Files.createDirectories(projectsDir());
            Files.createDirectories(workspacesDir());
            Files.createDirectories(baselinesDir());
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed creating project directories: {}", e.getMessage());
        }
    }

    private static Path resolveProjectChild(Path dir, String rawId, String suffix) {
        if (rawId == null || P2SBackport.isBlank(rawId)) {
            return null;
        }
        String trimmed = rawId.trim();
        if (trimmed.contains("/") || trimmed.contains("\\") || ".".equals(trimmed) || "..".equals(trimmed) || trimmed.contains("..")) {
            return null;
        }
        Path root = dir.normalize();
        Path resolved = root.resolve(suffix == null || suffix.isEmpty() ? trimmed : trimmed + suffix).normalize();
        return resolved.getParent() != null && resolved.getParent().equals(root) ? resolved : null;
    }

    private static Path projectJsonPath(String projectId) {
        return resolveProjectChild(projectsDir(), projectId, ".json");
    }

    private static Path historyPath(String projectId) {
        return resolveProjectChild(projectsDir(), projectId, HISTORY_SUFFIX);
    }

    /**
     * Undo/redo stacks live in {@code projects/<id>.history.json.gz} so the project JSON stays small. The project
     * records the file name in {@link ProjectRecord#historyFile}; a project without it (older format, or rewritten by
     * an older mod version that dropped the field) keeps using the stacks stored inline in its JSON.
     */
    private static void saveHistory(ProjectRecord project) throws IOException {
        Path path = historyPath(project.id);
        if (path == null) {
            throw new IllegalArgumentException("Invalid project id: " + project.id);
        }
        JsonObject root = new JsonObject();
        root.addProperty("version", 1);
        JsonObject workspaces = new JsonObject();
        if (project.workspaceFiles != null) {
            for (WorkspaceFileRecord workspace : project.workspaceFiles.values()) {
                if (workspace == null || P2SBackport.isBlank(workspace.path)) {
                    continue;
                }
                boolean hasUndo = workspace.undoStack != null && !workspace.undoStack.isEmpty();
                boolean hasRedo = workspace.redoStack != null && !workspace.redoStack.isEmpty();
                if (!hasUndo && !hasRedo) {
                    continue;
                }
                JsonObject entry = new JsonObject();
                entry.add("undo", GSON.toJsonTree(hasUndo ? workspace.undoStack : new ArrayList<CommitRecord>()));
                entry.add("redo", GSON.toJsonTree(hasRedo ? workspace.redoStack : new ArrayList<CommitRecord>()));
                workspaces.add(workspace.path, entry);
            }
        }
        root.add("workspaces", workspaces);
        Path temp = path.resolveSibling(path.getFileName().toString() + ".tmp-" + UUID.randomUUID());
        try {
            try (OutputStream out = new GZIPOutputStream(Files.newOutputStream(temp))) {
                out.write(GSON.toJson(root).getBytes(StandardCharsets.UTF_8));
            }
            moveReplacing(temp, path);
            temp = null;
        } finally {
            if (temp != null) {
                Files.deleteIfExists(temp);
            }
        }
        project.historyFile = path.getFileName().toString();
    }

    private static void stripHistory(JsonObject projectJson) {
        JsonElement files = projectJson.get("workspaceFiles");
        if (files == null || !files.isJsonObject()) {
            return;
        }
        for (Map.Entry<String, JsonElement> entry : files.getAsJsonObject().entrySet()) {
            if (entry.getValue() != null && entry.getValue().isJsonObject()) {
                entry.getValue().getAsJsonObject().remove("undoStack");
                entry.getValue().getAsJsonObject().remove("redoStack");
            }
        }
    }

    private static void loadHistory(ProjectRecord project) {
        if (project == null || P2SBackport.isBlank(project.historyFile)) {
            return;
        }
        Path path = historyPath(project.id);
        if (path == null || !Files.exists(path)) {
            P2SMod.LOGGER.warn("Undo history file for project {} is missing; undo/redo starts empty", project.id);
            return;
        }
        try (InputStream in = new GZIPInputStream(Files.newInputStream(path))) {
            JsonElement root = P2SJson.parse(new String(P2SBackport.readAllBytes(in), StandardCharsets.UTF_8));
            JsonElement workspaces = root != null && root.isJsonObject() ? root.getAsJsonObject().get("workspaces") : null;
            if (workspaces == null || !workspaces.isJsonObject() || project.workspaceFiles == null) {
                return;
            }
            java.lang.reflect.Type listType = new com.google.gson.reflect.TypeToken<List<CommitRecord>>() { }.getType();
            for (WorkspaceFileRecord workspace : project.workspaceFiles.values()) {
                JsonElement entry = workspace == null ? null : workspaces.getAsJsonObject().get(workspace.path);
                if (entry == null || !entry.isJsonObject()) {
                    continue;
                }
                List<CommitRecord> undo = GSON.fromJson(entry.getAsJsonObject().get("undo"), listType);
                List<CommitRecord> redo = GSON.fromJson(entry.getAsJsonObject().get("redo"), listType);
                workspace.undoStack = undo == null ? new ArrayList<>() : undo;
                workspace.redoStack = redo == null ? new ArrayList<>() : redo;
            }
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed reading undo history for project {}: {}", project.id, e.getMessage());
        }
    }

    private static Path baselinePath(String projectId) {
        return resolveProjectChild(baselinesDir(), projectId, ".json");
    }

    public static synchronized boolean hasBaseline(String projectId) {
        if (projectId == null || P2SBackport.isBlank(projectId)) {
            return false;
        }
        return Files.exists(baselinePath(projectId));
    }

    public static synchronized WorldCaptureEngine.CaptureBaselineRecord loadBaseline(String projectId) {
        ensureDirectories();
        if (projectId == null || P2SBackport.isBlank(projectId)) {
            return null;
        }
        Path path = baselinePath(projectId);
        if (!Files.exists(path)) {
            return null;
        }
        try {
            return GSON.fromJson(P2SBackport.readString(path), WorldCaptureEngine.CaptureBaselineRecord.class);
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed loading capture baseline for project {}: {}", projectId, e.getMessage());
            return null;
        }
    }

    public static synchronized boolean saveBaseline(WorldCaptureEngine.CaptureBaselineRecord baseline) {
        ensureDirectories();
        if (baseline == null || baseline.projectId == null || P2SBackport.isBlank(baseline.projectId)) {
            return false;
        }
        try {
            P2SBackport.writeString(baselinePath(baseline.projectId), GSON.toJson(baseline));
            return true;
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed saving capture baseline for project {}: {}", baseline.projectId, e.getMessage());
            return false;
        }
    }

    public static synchronized boolean deleteBaseline(String projectId) {
        ensureDirectories();
        if (projectId == null || P2SBackport.isBlank(projectId)) {
            return false;
        }
        try {
            return Files.deleteIfExists(baselinePath(projectId));
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed deleting capture baseline for project {}: {}", projectId, e.getMessage());
            return false;
        }
    }

    private static void loadWorkspaceFiles(ProjectRecord project) {
        if (project == null || project.id == null || P2SBackport.isBlank(project.id) || project.workspaceFiles == null) {
            return;
        }
        for (WorkspaceFileRecord workspace : project.workspaceFiles.values()) {
            if (workspace == null) {
                continue;
            }
            workspace.current = new StructureBuilder.VbsScriptV2();
            Path path = workspaceFilePath(project.id, workspace.path);
            if (!Files.exists(path)) {
                continue;
            }
            try {
                WorkspaceTomlCodec.WorkspaceTomlDocument document = WorkspaceTomlCodec.parse(P2SBackport.readString(path));
                workspace.current = WorkspaceTomlCodec.toScript(document);
                WorkspaceTomlCodec.applyToWorkspace(document, workspace);
            } catch (Exception e) {
                P2SMod.LOGGER.warn("Failed loading workspace TOML {} for project {}: {}", workspace.path, project.id, e.getMessage());
                workspace.current = new StructureBuilder.VbsScriptV2();
            }
        }
    }

    public static String findWorkspacePathConflict(Map<String, WorkspaceFileRecord> files, String candidatePath, String ignorePath) {
        String candidate = normalizeWorkspacePath(candidatePath);
        if (P2SBackport.isBlank(candidate) || files == null || files.isEmpty()) {
            return null;
        }
        String ignored = normalizeWorkspacePath(ignorePath);
        for (String rawExisting : files.keySet()) {
            String existing = normalizeWorkspacePath(rawExisting);
            if (P2SBackport.isBlank(existing)) {
                continue;
            }
            if (!P2SBackport.isBlank(ignored) && ignored.equals(existing)) {
                continue;
            }
            if (existing.equals(candidate)
                    || existing.startsWith(candidate + "/")
                    || candidate.startsWith(existing + "/")) {
                return existing;
            }
        }
        return null;
    }

    private static void saveWorkspaceFiles(ProjectRecord project) throws IOException {
        if (project == null || project.id == null || P2SBackport.isBlank(project.id)) {
            return;
        }
        Path root = workspaceRoot(project.id);
        if (root == null) {
            throw new IllegalArgumentException("Invalid project id: " + project.id);
        }
        List<Map.Entry<String, String>> serialized = new ArrayList<>();
        Map<String, WorkspaceFileRecord> checked = new LinkedHashMap<>();
        if (project.workspaceFiles != null) {
            for (WorkspaceFileRecord workspace : project.workspaceFiles.values()) {
                if (workspace == null || workspace.path == null || P2SBackport.isBlank(workspace.path)) {
                    continue;
                }
                String normalizedPath = normalizeWorkspacePath(workspace.path);
                if (P2SBackport.isBlank(normalizedPath)) {
                    throw new IllegalArgumentException("Invalid workspace path: " + workspace.path);
                }
                String conflict = findWorkspacePathConflict(checked, normalizedPath, null);
                if (conflict != null) {
                    throw new IllegalArgumentException("Workspace path conflict: " + normalizedPath + " conflicts with " + conflict);
                }
                // Validate relative segments against root before touching disk.
                workspaceFilePath(project.id, normalizedPath);
                checked.put(normalizedPath, workspace);
                if (workspace.current == null) {
                    workspace.current = new StructureBuilder.VbsScriptV2();
                }
                String content = WorkspaceTomlCodec.write(WorkspaceTomlCodec.fromWorkspace(workspace, workspace.current));
                serialized.add(new java.util.AbstractMap.SimpleEntry<>(normalizedPath, content));
            }
        }
        Path parent = root.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Path staging = root.resolveSibling(root.getFileName().toString() + ".tmp-" + UUID.randomUUID());
        Path backup = null;
        try {
            Files.createDirectories(staging);
            Path stagingNorm = staging.normalize();
            for (Map.Entry<String, String> entry : serialized) {
                Path file = stagingNorm.resolve(entry.getKey()).normalize();
                if (!file.startsWith(stagingNorm) || file.equals(stagingNorm)) {
                    throw new IllegalArgumentException("Invalid workspace path: " + entry.getKey());
                }
                if (file.getParent() != null) {
                    Files.createDirectories(file.getParent());
                }
                P2SBackport.writeString(file, entry.getValue());
            }
            if (Files.exists(root)) {
                backup = root.resolveSibling(root.getFileName().toString() + ".bak-" + UUID.randomUUID());
                moveReplacing(root, backup);
            }
            moveReplacing(staging, root);
            staging = null;
            if (backup != null) {
                try {
                    deleteDirectoryRecursively(backup);
                } catch (Exception ignored) {
                }
                backup = null;
            }
        } catch (IOException | RuntimeException e) {
            if (backup != null && Files.exists(backup) && !Files.exists(root)) {
                try {
                    moveReplacing(backup, root);
                } catch (Exception ignored) {
                }
            }
            throw e;
        } finally {
            if (staging != null && Files.exists(staging)) {
                try {
                    deleteDirectoryRecursively(staging);
                } catch (Exception ignored) {
                }
            }
        }
    }

    /**
     * {@code Files.move} with REPLACE_EXISTING, retried briefly: on Windows a rename fails with
     * AccessDeniedException while antivirus or the search indexer still holds a handle on a file that
     * was written a moment ago, which made rapid consecutive saves (e.g. several place_prefab calls in
     * one script) fail at random.
     */
    static void moveReplacing(Path source, Path target) throws IOException {
        long delayMillis = 40;
        for (int attempt = 1; ; attempt++) {
            try {
                Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
                return;
            } catch (java.nio.file.FileSystemException e) {
                if (attempt >= 6 || e instanceof java.nio.file.NoSuchFileException
                        || e instanceof java.nio.file.DirectoryNotEmptyException) {
                    throw e;
                }
                try {
                    Thread.sleep(delayMillis);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw e;
                }
                delayMillis *= 2;
            }
        }
    }

    private static Path workspaceRoot(String projectId) {
        return resolveProjectChild(workspacesDir(), projectId, "");
    }

    private static Path workspaceFilePath(String projectId, String workspacePath) {
        Path wsRoot = workspaceRoot(projectId);
        if (wsRoot == null) {
            throw new IllegalArgumentException("Invalid project id: " + projectId);
        }
        Path root = wsRoot.normalize();
        String normalized = normalizeWorkspacePath(workspacePath);
        if (P2SBackport.isBlank(normalized)) {
            throw new IllegalArgumentException("Invalid workspace path: " + workspacePath);
        }
        for (String seg : normalized.split("/")) {
            if (seg.isEmpty() || ".".equals(seg) || "..".equals(seg)) {
                throw new IllegalArgumentException("Invalid workspace path: " + workspacePath);
            }
        }
        Path resolved = root.resolve(normalized).normalize();
        if (!resolved.startsWith(root) || resolved.equals(root)) {
            throw new IllegalArgumentException("Invalid workspace path: " + workspacePath);
        }
        return resolved;
    }

    private static void deleteDirectoryRecursively(Path root) throws IOException {
        if (root == null || !Files.exists(root)) {
            return;
        }
        try (java.util.stream.Stream<java.nio.file.Path> stream = Files.walk(root)) {
            stream.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            });
        } catch (RuntimeException e) {
            if (e.getCause() instanceof IOException) {
                throw (IOException) e.getCause();
            }
            throw e;
        }
    }

    private static void rebuildIndex() {
        ensureDirectories();
        List<ProjectIndexEntry> entries = new ArrayList<>();
        try {
            Path pDir = projectsDir();
            if (!Files.exists(pDir)) {
                writeIndex(entries);
                return;
            }
            Files.list(pDir)
                    .filter(path -> path.toString().endsWith(".json"))
                    .map(path -> {
                        try {
                            ProjectRecord project = GSON.fromJson(P2SBackport.readString(path), ProjectRecord.class);
                            normalizeProject(project);
                            return project == null ? null : new ProjectIndexEntry(
                                    project.id,
                                    project.name,
                                    project.description,
                                    project.createdAt,
                                    project.updatedAt,
                                    project.workspaceFiles == null ? 0 : project.workspaceFiles.size(),
                                    project.boundsOrigin == null ? 0 : project.boundsOrigin.x,
                                    project.boundsOrigin == null ? 0 : project.boundsOrigin.y,
                                    project.boundsOrigin == null ? 0 : project.boundsOrigin.z,
                                    project.boundsSize == null ? 0 : project.boundsSize.x,
                                    project.boundsSize == null ? 0 : project.boundsSize.y,
                                    project.boundsSize == null ? 0 : project.boundsSize.z
                            );
                        } catch (Exception ignored) {
                            return null;
                        }
                    })
                    .filter(Objects::nonNull)
                    .forEach(entries::add);
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed rebuilding project index: {}", e.getMessage());
        }
        writeIndex(entries);
    }

    private static void updateIndex(ProjectRecord project) {
        List<ProjectIndexEntry> entries = listProjects();
        entries.removeIf(entry -> project.id.equals(entry.id()));
        entries.add(new ProjectIndexEntry(
                project.id,
                project.name,
                project.description,
                project.createdAt,
                project.updatedAt,
                project.workspaceFiles == null ? 0 : project.workspaceFiles.size(),
                project.boundsOrigin == null ? 0 : project.boundsOrigin.x,
                project.boundsOrigin == null ? 0 : project.boundsOrigin.y,
                project.boundsOrigin == null ? 0 : project.boundsOrigin.z,
                project.boundsSize == null ? 0 : project.boundsSize.x,
                project.boundsSize == null ? 0 : project.boundsSize.y,
                project.boundsSize == null ? 0 : project.boundsSize.z
        ));
        writeIndex(entries);
    }

    private static void writeIndex(List<ProjectIndexEntry> entries) {
        ensureDirectories();
        JsonArray arr = new JsonArray();
        entries.stream()
                .sorted(Comparator.comparingLong(ProjectIndexEntry::updatedAt).reversed())
                .forEach(entry -> {
                    JsonObject obj = new JsonObject();
                    obj.addProperty("id", entry.id());
                    obj.addProperty("name", entry.name());
                    obj.addProperty("description", entry.description());
                    obj.addProperty("createdAt", entry.createdAt());
                    obj.addProperty("updatedAt", entry.updatedAt());
                    obj.addProperty("workspaceCount", entry.workspaceCount());
                    obj.addProperty("originX", entry.originX());
                    obj.addProperty("originY", entry.originY());
                    obj.addProperty("originZ", entry.originZ());
                    obj.addProperty("sizeX", entry.sizeX());
                    obj.addProperty("sizeY", entry.sizeY());
                    obj.addProperty("sizeZ", entry.sizeZ());
                    arr.add(obj);
                });
        try {
            P2SBackport.writeString(indexPath(), INDEX_GSON.toJson(arr));
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed writing project index: {}", e.getMessage());
        }
    }

    private static void normalizeProject(ProjectRecord project) {
        if (project == null) {
            return;
        }
        project.id = project.id == null ? "" : project.id.trim();
        project.name = normalizeProjectName(project.name);
        project.description = project.description == null ? "" : project.description.trim();
        if (project.createdAt <= 0) {
            project.createdAt = System.currentTimeMillis();
        }
        if (project.updatedAt <= 0) {
            project.updatedAt = project.createdAt;
        }
        if (project.workspaceFiles == null) {
            project.workspaceFiles = new LinkedHashMap<>();
        }
        if (project.metadata == null) {
            project.metadata = new JsonObject();
        }
        Map<String, WorkspaceFileRecord> normalized = new LinkedHashMap<>();
        for (Map.Entry<String, WorkspaceFileRecord> entry : project.workspaceFiles.entrySet()) {
            WorkspaceFileRecord workspace = entry.getValue();
            if (workspace == null) {
                continue;
            }
            normalizeWorkspace(workspace);
            if (workspace.path == null || P2SBackport.isBlank(workspace.path)) {
                continue;
            }
            normalized.put(workspace.path, workspace);
        }
        project.workspaceFiles = normalized;
    }

    private static void normalizeWorkspace(WorkspaceFileRecord workspace) {
        workspace.path = normalizeWorkspacePath(workspace.path);
        workspace.name = workspace.name == null || P2SBackport.isBlank(workspace.name) ? leafName(workspace.path) : workspace.name.trim();
        workspace.type = normalizeWorkspaceType(workspace.type);
        workspace.areaTag = workspace.areaTag == null ? "" : workspace.areaTag.trim();
        workspace.revision = workspace.revision == null || P2SBackport.isBlank(workspace.revision) ? "rev-0" : workspace.revision.trim();
        if (workspace.undoStack == null) {
            workspace.undoStack = new ArrayList<>();
        }
        if (workspace.redoStack == null) {
            workspace.redoStack = new ArrayList<>();
        }
        if (workspace.checkpoints == null) {
            workspace.checkpoints = new ArrayList<>();
        }
        if (workspace.summary == null) {
            workspace.summary = "";
        }
        if (workspace.dependsOn == null) {
            workspace.dependsOn = new ArrayList<>();
        }
        if (workspace.generatedFrom == null) {
            workspace.generatedFrom = "";
        }
        if (workspace.metadata == null) {
            workspace.metadata = new JsonObject();
        }
        if (workspace.current == null) {
            workspace.current = new StructureBuilder.VbsScriptV2();
        }
        if (workspace.pendingPatch != null) {
            if (workspace.pendingPatch.revisionBefore == null) {
                workspace.pendingPatch.revisionBefore = workspace.revision;
            }
            if (workspace.pendingPatch.revisionAfter == null || P2SBackport.isBlank(workspace.pendingPatch.revisionAfter)) {
                workspace.pendingPatch.revisionAfter = workspace.revision;
            }
        }
    }

    public static String normalizeWorkspacePath(String path) {
        String value = path == null ? "" : path.trim().replace('\\', '/');
        while (value.startsWith("/")) {
            value = value.substring(1);
        }
        value = value.replaceAll("/{2,}", "/");
        return value;
    }

    public static String normalizeWorkspaceType(String type) {
        return WorkspaceTomlCodec.normalizeType(type);
    }

    public static String leafName(String path) {
        String normalized = normalizeWorkspacePath(path);
        int slash = normalized.lastIndexOf('/');
        return slash >= 0 ? normalized.substring(slash + 1) : normalized;
    }

    private static String normalizeProjectName(String name) {
        String value = name == null ? "" : name.trim();
        return P2SBackport.isBlank(value) ? "Current Project" : value;
    }

    private static String uniqueProjectId(String name) {
        String base = slugify(name);
        if (P2SBackport.isBlank(base)) {
            base = "project";
        }
        String id = base;
        int index = 2;
        while (Files.exists(projectsDir().resolve(id + ".json"))) {
            id = base + "-" + index;
            index++;
        }
        return id + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    private static String slugify(String value) {
        String normalized = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        normalized = normalized.replaceAll("[^a-z0-9]+", "-");
        normalized = normalized.replaceAll("-{2,}", "-");
        normalized = normalized.replaceAll("^-+", "");
        normalized = normalized.replaceAll("-+$", "");
        return normalized;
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

    private static int getInt(JsonObject obj, String key) {
        if (obj == null || key == null || !obj.has(key) || !obj.get(key).isJsonPrimitive()) {
            return 0;
        }
        try {
            return obj.get(key).getAsInt();
        } catch (Exception ignored) {
            return 0;
        }
    }

    private static long getLong(JsonObject obj, String key) {
        if (obj == null || key == null || !obj.has(key) || !obj.get(key).isJsonPrimitive()) {
            return 0L;
        }
        try {
            return obj.get(key).getAsLong();
        } catch (Exception ignored) {
            return 0L;
        }
    }

    public static final class ProjectIndexEntry {
        private final String id;
        private final String name;
        private final String description;
        private final long createdAt;
        private final long updatedAt;
        private final int workspaceCount;
        private final int originX;
        private final int originY;
        private final int originZ;
        private final int sizeX;
        private final int sizeY;
        private final int sizeZ;

        public ProjectIndexEntry(String id, String name, String description, long createdAt, long updatedAt, int workspaceCount, int originX, int originY, int originZ, int sizeX, int sizeY, int sizeZ) {
            this.id = id;
            this.name = name;
            this.description = description;
            this.createdAt = createdAt;
            this.updatedAt = updatedAt;
            this.workspaceCount = workspaceCount;
            this.originX = originX;
            this.originY = originY;
            this.originZ = originZ;
            this.sizeX = sizeX;
            this.sizeY = sizeY;
            this.sizeZ = sizeZ;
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

        public long createdAt() {
            return createdAt;
        }

        public long updatedAt() {
            return updatedAt;
        }

        public int workspaceCount() {
            return workspaceCount;
        }

        public int originX() {
            return originX;
        }

        public int originY() {
            return originY;
        }

        public int originZ() {
            return originZ;
        }

        public int sizeX() {
            return sizeX;
        }

        public int sizeY() {
            return sizeY;
        }

        public int sizeZ() {
            return sizeZ;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ProjectIndexEntry)) return false;
            ProjectIndexEntry other = (ProjectIndexEntry) o;
            return java.util.Objects.equals(this.id, other.id) && java.util.Objects.equals(this.name, other.name) && java.util.Objects.equals(this.description, other.description) && this.createdAt == other.createdAt && this.updatedAt == other.updatedAt && this.workspaceCount == other.workspaceCount && this.originX == other.originX && this.originY == other.originY && this.originZ == other.originZ && this.sizeX == other.sizeX && this.sizeY == other.sizeY && this.sizeZ == other.sizeZ;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(id, name, description, createdAt, updatedAt, workspaceCount, originX, originY, originZ, sizeX, sizeY, sizeZ);
        }

        @Override
        public String toString() {
            return "ProjectIndexEntry[id=" + this.id + ", name=" + this.name + ", description=" + this.description + ", createdAt=" + this.createdAt + ", updatedAt=" + this.updatedAt + ", workspaceCount=" + this.workspaceCount + ", originX=" + this.originX + ", originY=" + this.originY + ", originZ=" + this.originZ + ", sizeX=" + this.sizeX + ", sizeY=" + this.sizeY + ", sizeZ=" + this.sizeZ + "]";
        }
    }

    public static final class ProjectRecord {
        public String id;
        public String name;
        public String description;
        public String dimension = "";
        public long createdAt;
        public long updatedAt;
        public Vec3Data boundsOrigin;
        public Vec3Data boundsSize;
        public Map<String, WorkspaceFileRecord> workspaceFiles = new LinkedHashMap<>();
        public JsonObject metadata = new JsonObject();
        /** Undo/redo stacks file next to the project JSON; blank = stacks are inline (older format). */
        public String historyFile;
    }

    public static final class WorkspaceFileRecord {
        public String path;
        public String name;
        public String type = "manual";
        public String areaTag = "";
        public Vec3Data origin;
        public Vec3Data size;
        public transient StructureBuilder.VbsScriptV2 current;
        public String revision = "rev-0";
        public PendingPatchRecord pendingPatch;
        public List<CommitRecord> undoStack = new ArrayList<>();
        public List<CommitRecord> redoStack = new ArrayList<>();
        public List<CheckpointRecord> checkpoints = new ArrayList<>();
        public String summary = "";
        public List<String> dependsOn = new ArrayList<>();
        public String generatedFrom = "";
        public JsonObject metadata = new JsonObject();
        /** Created by staging and never applied: discarding the pending patch removes the file. */
        public boolean createdByStage;
    }

    public static final class PendingPatchRecord {
        public PatchModels.StructurePatch patch;
        public StructureBuilder.VbsScriptV2 baseScript;
        public StructureBuilder.VbsScriptV2 nextScript;
        public PatchModels.Preview preview;
        public String revisionBefore;
        public String revisionAfter;
    }

    public static final class CommitRecord {
        public String revisionBefore;
        public String revisionAfter;
        public StructureBuilder.VbsScriptV2 beforeScript;
        public StructureBuilder.VbsScriptV2 afterScript;
        @com.google.gson.annotations.JsonAdapter(WorldSnapshotListAdapter.class)
        public List<WorldBlockSnapshot> worldBefore;
        @com.google.gson.annotations.JsonAdapter(WorldSnapshotListAdapter.class)
        public List<WorldBlockSnapshot> worldAfter;
        public String summary;
        public PatchModels.StructurePatch patch;
    }

    public static final class WorldBlockSnapshot {
        public int x;
        public int y;
        public int z;
        public String state;

        public WorldBlockSnapshot() {
        }

        public WorldBlockSnapshot(int x, int y, int z, String state) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.state = state;
        }
    }

    public static final class CheckpointRecord {
        public String id;
        public String label;
        public String revision;
        public StructureBuilder.VbsScriptV2 script;
        public long createdAt;
    }

    public static final class Vec3Data {
        public int x;
        public int y;
        public int z;

        public static Vec3Data of(BlockPos pos) {
            if (pos == null) {
                return null;
            }
            Vec3Data value = new Vec3Data();
            value.x = pos.getX();
            value.y = pos.getY();
            value.z = pos.getZ();
            return value;
        }

        public static Vec3Data of(Vec3i size) {
            if (size == null) {
                return null;
            }
            Vec3Data value = new Vec3Data();
            value.x = size.getX();
            value.y = size.getY();
            value.z = size.getZ();
            return value;
        }

        public BlockPos toBlockPos() {
            return new BlockPos(x, y, z);
        }

        public Vec3i toVec3i() {
            return new Vec3i(x, y, z);
        }
    }
}
