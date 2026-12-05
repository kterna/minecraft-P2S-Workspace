package com.p2s;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.p2s.compat.P2SGameCompat;
import com.p2s.network.S2CChatResponsePayload;
import com.p2s.network.S2CPatchPreviewPayload;
import com.p2s.network.S2CSessionSyncPayload;
import com.p2s.network.S2CToolBridgePayload;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

public final class SessionManager {
    private static final Gson GSON = new Gson();
    private static final WorkspaceExport<ServerPlayer> EXPORT_PAGES = new WorkspaceExport<>();
    private static final Map<UUID, com.p2s.preview.PreviewEncoder.Snapshot> PREVIEW_SNAPSHOTS = new ConcurrentHashMap<>();
    private static final Map<UUID, Session> sessions = new ConcurrentHashMap<>();
    private static final Map<UUID, String> currentProjectIds = new ConcurrentHashMap<>();
    private static final Map<String, ProjectPersistence.ProjectRecord> loadedProjects = new ConcurrentHashMap<>();
    private static final AtomicLong CHECKPOINT_COUNTER = new AtomicLong();
    private static final AtomicLong DOWNLOAD_COUNTER = new AtomicLong();
    private static final int MAX_TOOL_JSON_CHARS = 12000;
    private static final int MAX_SUMMARY_CHARS = 4000;
    private static final int MAX_PREVIEW_SUMMARY_CHARS = 512;
    private static final int MAX_PREVIEW_DETAIL_CHARS = 12000;
    private static final int MAX_PREVIEW_OPERATION_LINES = 40;
    private static final int MAX_PREVIEW_WARNING_LINES = 20;
    private static final int MAX_CHECKPOINTS = 24;
    private static final int MAX_WORKSPACE_FILES = 512;
    private static final String DEFAULT_PROJECT_NAME = "Current Project";

    private SessionManager() {
    }

    static boolean hasActiveSession(UUID playerId) {
        return playerId != null && sessions.containsKey(playerId);
    }

    public static Session getSession(UUID playerId) {
        return playerId == null ? null : sessions.get(playerId);
    }

    public static void handleSessionAction(ServerPlayer player, String action, String payload) {
        if (player == null || action == null) {
            return;
        }
        if (!P2SGameCompat.canUseP2S(player)) {
            P2SGameCompat.displayClientMessage(player,
                    P2SGameCompat.literal("Permission denied: Prompt2Structure requires operator permissions."), false);
            return;
        }
        switch (action) {
            case "start":
                startSession(player, payload);
                break;
            case "end":
                endSession(player);
                break;
            case "undo":
                undo(player, parsePath(payload));
                break;
            case "redo":
                redo(player, parsePath(payload));
                break;
            case "save":
                save(player, payload == null || P2SBackport.isBlank(payload) ? null : payload.trim());
                break;
            case "apply":
                applyPendingPatch(player, parsePath(payload));
                break;
            case "discard":
                discardPendingPatch(player, payload);
                break;
            case "workspace_file_create":
                createWorkspaceFileAction(player, payload, false);
                break;
            case "workspace_file_create_from_selection":
                createWorkspaceFileAction(player, payload, true);
                break;
            case "workspace_file_rename":
                renameWorkspaceFileAction(player, payload);
                break;
            case "workspace_file_delete":
                deleteWorkspaceFileAction(player, payload);
                break;
            case "create_checkpoint":
                createCheckpoint(player, payload);
                break;
            case "rename_checkpoint":
                renameCheckpoint(player, payload);
                break;
            case "rollback_checkpoint":
                rollbackCheckpoint(player, payload);
                break;
            case "session_select_workspace":
            case "select_workspace_file":
                selectWorkspacePath(player, payload);
                break;
            default:
                P2SGameCompat.displayClientMessage(player, P2SI18n.tr("message.p2s.session.unknown_action", action), false);
                break;
        }
    }

    public static void handleToolBridgeRequest(ServerPlayer player, String requestId, String toolName, String argumentsJson) {
        if (player == null) {
            return;
        }
        String rid = requestId == null ? "" : requestId;
        String normalizedTool = toolName == null ? "" : toolName.trim();
        if (!P2SGameCompat.canUseP2S(player)) {
            if (!BridgeUploads.CHUNK_TOOL.equals(normalizedTool)) {
                sendToolBridgeResponse(player, rid, false, null, "Permission denied: Prompt2Structure requires operator permissions.");
            }
            return;
        }
        if (P2SBackport.isBlank(normalizedTool)) {
            sendToolBridgeResponse(player, rid, false, null, "Missing tool name");
            return;
        }
        if (BridgeUploads.CHUNK_TOOL.equals(normalizedTool)) {
            // Chunks are fire-and-forget; the request that references the upload gets the response.
            try {
                BridgeUploads.accept(player.getUUID(), argumentsJson);
            } catch (RuntimeException ex) {
                P2SMod.LOGGER.warn("Ignoring malformed bridge upload chunk -> {}", ex.getMessage());
            }
            return;
        }

        JsonElement arguments = null;
        if (argumentsJson != null && !P2SBackport.isBlank(argumentsJson)) {
            try {
                arguments = P2SJson.parse(argumentsJson);
            } catch (Exception e) {
                sendToolBridgeResponse(player, rid, false, null, "Invalid arguments JSON: " + e.getMessage());
                return;
            }
        }
        String uploadId;
        try {
            uploadId = BridgeUploads.reference(arguments);
        } catch (RuntimeException ex) {
            sendToolBridgeResponse(player, rid, false, null, "Invalid upload reference: " + ex.getMessage());
            return;
        }
        if (uploadId != null) {
            String assembled = BridgeUploads.take(player.getUUID(), uploadId);
            if (assembled == null) {
                sendToolBridgeResponse(player, rid, false, null, "Upload incomplete or expired; retry the call");
                return;
            }
            try {
                arguments = P2SJson.parse(assembled);
            } catch (Exception e) {
                sendToolBridgeResponse(player, rid, false, null, "Invalid uploaded arguments: " + e.getMessage());
                return;
            }
        }

        try {
            JsonObject payload;
            switch (normalizedTool) {
                case "list_projects":
                    payload = handleListProjectsTool();
                    break;
                case "create_project":
                    payload = handleCreateProjectTool(player, arguments);
                    break;
                case "open_project":
                    payload = handleOpenProjectTool(player, arguments);
                    break;
                case "rename_project":
                    payload = handleRenameProjectTool(player, arguments);
                    break;
                case "get_project_state":
                    payload = handleGetProjectState(player);
                    break;
                case "read_workspace_file":
                    payload = handleReadWorkspaceFile(player, arguments);
                    break;
                case "create_workspace_file":
                    payload = handleCreateWorkspaceFileTool(player, arguments);
                    break;
                case "save_workspace_file":
                    payload = handleSaveWorkspaceFileTool(player, arguments);
                    break;
                case "rename_workspace_file":
                    payload = handleRenameWorkspaceFileTool(player, arguments);
                    break;
                case "delete_workspace_file":
                    payload = handleDeleteWorkspaceFileTool(player, arguments);
                    break;
                case "propose_patch":
                    payload = handleProposePatchTool(player, arguments);
                    break;
                case "search_block_ids":
                    payload = handleSearchBlockIds(arguments);
                    break;
                case "describe_block_state":
                    payload = BlockStateSupport.handleDescribeBlockState(arguments);
                    break;
                case "session_apply_patch":
                {

                    JsonObject args = normalizeArgsObject(arguments);
                    payload = applyPendingPatchWithReceipt(player,
                            ProjectPersistence.normalizeWorkspacePath(getString(args, "path")),
                            getString(args, "expected_revision"));
                                }
                    break;
                case "session_discard_patch":
                    payload = discardPendingPatchWithReceipt(player,
                        normalizeArgsObject(arguments).toString());
                    break;
                case "export_workspace_manifest":
                    payload = handleExportManifest(player, normalizeArgsObject(arguments));
                    break;
                case "workspace_text":
                    payload = handleWorkspaceText(player, normalizeArgsObject(arguments));
                    break;
                case "preview_blocks":
                    payload = handlePreviewBlocks(player, normalizeArgsObject(arguments));
                    break;
                case "stage_workspace_file":
                    payload = handleStageWorkspaceFile(player, normalizeArgsObject(arguments));
                    break;
                case "inspect_world":
                    payload = WorldInspector.inspect(player, currentProject(player, sessions.get(player.getUUID())),
                        normalizeArgsObject(arguments));
                    break;
                case "audit_build":
                    payload = BuildAuditor.audit(player, currentProject(player, sessions.get(player.getUUID())),
                        normalizeArgsObject(arguments));
                    break;
                case "scan_region":
                    payload = WorldScanner.scan(player, currentProject(player, sessions.get(player.getUUID())),
                        normalizeArgsObject(arguments));
                    break;
                case "extract_prefab":
                    payload = PrefabEngine.handleExtractPrefab(player, currentProject(player, sessions.get(player.getUUID())),
                        normalizeArgsObject(arguments));
                    break;
                case "transform_prefab":
                    payload = PrefabEngine.handleTransformPrefab(normalizeArgsObject(arguments));
                    break;
                case "capture_world":
                    payload = handleCaptureWorld(player, normalizeArgsObject(arguments));
                    break;
                case "verify_capture_equivalence":
                    payload = handleVerifyCaptureEquivalence(player, normalizeArgsObject(arguments));
                    break;
                case "commit_capture_refactor":
                    payload = handleCommitCaptureRefactor(player, normalizeArgsObject(arguments));
                    break;
                default:
                    payload = buildToolErrorKey(normalizedTool, "message.p2s.tool.unknown_tool");
                    break;
            }
            if (!"workspace_text".equals(normalizedTool) && !"inspect_world".equals(normalizedTool)
                    && !"audit_build".equals(normalizedTool) && !"scan_region".equals(normalizedTool)
                    && !"extract_prefab".equals(normalizedTool) && !"transform_prefab".equals(normalizedTool)
                    && !"export_workspace_manifest".equals(normalizedTool) && !"preview_blocks".equals(normalizedTool)
                    && !"search_block_ids".equals(normalizedTool) && !"describe_block_state".equals(normalizedTool)
                    && !"verify_capture_equivalence".equals(normalizedTool)) {
                sendSessionSync(player, sessions.get(player.getUUID()));
                ProjectPersistence.ProjectRecord project = currentProject(player, sessions.get(player.getUUID()));
                Session session = sessions.get(player.getUUID());
                ProjectPersistence.WorkspaceFileRecord selected = selectedWorkspace(project, session);
                sendPatchPreview(player, selected != null && selected.pendingPatch != null ? selected.pendingPatch.preview : null);
            }
            sendToolBridgeResponse(player, rid, true, payload, null);
        } catch (Exception e) {
            P2SMod.LOGGER.error("Tool bridge failed -> player={}, tool={}", P2SGameCompat.playerName(player), normalizedTool, e);
            sendToolBridgeResponse(player, rid, false, null, "Tool bridge failed: " + e.getMessage());
        }
    }

    public static Session startSession(ServerPlayer player, String payload) {
        if (player == null) {
            return null;
        }

        JsonObject obj;
        try {
            obj = normalizeArgsObject(payload == null ? null : P2SJson.parse(P2SBackport.isBlank(payload) ? "{}" : payload));
        } catch (RuntimeException ex) {
            obj = new JsonObject();
        }
        String projectId = getString(obj, "projectId");
        String sessionId = getString(obj, "sessionId");
        String selectedPath = ProjectPersistence.normalizeWorkspacePath(getString(obj, "selectedWorkspacePath"));

        if (P2SBackport.isBlank(projectId)) {
            projectId = currentProjectIds.getOrDefault(player.getUUID(), "");
        }
        if (P2SBackport.isBlank(projectId)) {
            P2SGameCompat.displayClientMessage(player, P2SI18n.tr("message.p2s.session.no_project_open"), false);
            sendSessionSync(player, null);
            return null;
        }

        ProjectPersistence.ProjectRecord project = loadProject(projectId);
        if (project == null) {
            P2SGameCompat.displayClientMessage(player, P2SI18n.tr("message.p2s.project.not_found", projectId), false);
            sendSessionSync(player, null);
            return null;
        }

        currentProjectIds.put(player.getUUID(), project.id);
        Session session = new Session();
        session.id = sessionId == null || P2SBackport.isBlank(sessionId) ? UUID.randomUUID().toString() : sessionId.trim();
        session.projectId = project.id;
        session.selectedWorkspacePath = chooseSelectedWorkspacePath(project, selectedPath);
        session.runtimeState = hasAnyPendingPatch(project) ? RuntimeState.AWAITING_CONFIRM : RuntimeState.IDLE;
        sessions.put(player.getUUID(), session);
        sendSessionSync(player, session);
        sendPatchPreview(player, null);
        P2SGameCompat.displayClientMessage(player, P2SI18n.tr("message.p2s.session.opened", session.id), false);
        return session;
    }

    public static void endSession(ServerPlayer player) {
        if (player == null) {
            return;
        }
        sessions.remove(player.getUUID());
        sendPatchPreview(player, null);
        sendSessionSync(player, null);
        P2SGameCompat.displayClientMessage(player, P2SI18n.tr("message.p2s.session.closed"), false);
    }

    public static void undo(ServerPlayer player) {
        undo(player, "");
    }

    public static void redo(ServerPlayer player) {
        redo(player, "");
    }

    public static void save(ServerPlayer player, String name) {
        if (player == null) {
            return;
        }
        Session session = sessions.get(player.getUUID());
        ProjectPersistence.ProjectRecord project = currentProject(player, session);
        ProjectPersistence.WorkspaceFileRecord workspace = selectedWorkspace(project, session);
        if (workspace == null || workspace.current == null) {
            P2SGameCompat.displayClientMessage(player, P2SI18n.tr("message.p2s.workspace.no_selected_content"), false);
            return;
        }
        String saved = ScriptStorage.saveV2(workspace.path, workspace.current, workspace.summary, name);
        P2SGameCompat.displayClientMessage(player, P2SI18n.tr("message.p2s.workspace.saved_as", saved), false);
    }

    private static JsonObject handleListProjectsTool() {
        JsonObject payload = buildToolSuccess("list_projects");
        JsonArray projects = new JsonArray();
        for (ProjectPersistence.ProjectIndexEntry entry : ProjectPersistence.listProjects()) {
            JsonObject item = new JsonObject();
            item.addProperty("id", entry.id());
            item.addProperty("name", entry.name());
            item.addProperty("description", entry.description());
            item.addProperty("created_at", entry.createdAt());
            item.addProperty("updated_at", entry.updatedAt());
            item.addProperty("workspace_count", entry.workspaceCount());
            JsonObject origin = new JsonObject();
            origin.addProperty("x", entry.originX());
            origin.addProperty("y", entry.originY());
            origin.addProperty("z", entry.originZ());
            item.add("bounds_origin", origin);
            JsonObject size = new JsonObject();
            size.addProperty("x", entry.sizeX());
            size.addProperty("y", entry.sizeY());
            size.addProperty("z", entry.sizeZ());
            item.add("bounds_size", size);
            projects.add(item);
        }
        payload.add("projects", projects);
        if (ProjectPersistence.hasLegacyData()) {
            addToolWarning(payload, "message.p2s.project.legacy_warning");
            payload.addProperty("legacy_data_detected", true);
        }
        return payload;
    }

    private static JsonObject handleCreateProjectTool(ServerPlayer player, JsonElement argsElem) {
        JsonObject args = normalizeArgsObject(argsElem);
        String name = getString(args, "name");
        String description = getString(args, "description");
        boolean importWorld = Boolean.TRUE.equals(getBoolean(args, "import_world"));
        SelectionManager.Selection selection = SelectionManager.get(player.getUUID());
        if (selection == null || !selection.isComplete()) {
            return buildToolErrorKey("create_project", "message.p2s.project.create_requires_selection");
        }
        WorldCaptureEngine.CaptureResult capture = null;
        if (importWorld) {
            try {
                capture = WorldCaptureEngine.captureFromWorld(
                        P2SGameCompat.serverLevel(player),
                        "pending",
                        selection.min(),
                        selection.size()
                );
            } catch (Exception ex) {
                return buildToolError("create_project", "World import failed: " + ex.getMessage());
            }
        }
        ProjectPersistence.ProjectRecord project = ProjectPersistence.createProject(
                P2SBackport.isBlank(name) ? DEFAULT_PROJECT_NAME : name,
                description,
                selection.min(),
                selection.size(),
                P2SGameCompat.dimensionId(player)
        );
        if (project == null) {
            return buildToolErrorKey("create_project", "message.p2s.project.create_failed");
        }
        if (capture != null) {
            capture.baseline.projectId = project.id;
            ProjectPersistence.saveBaseline(capture.baseline);
            applyCapturedWorkspaceFile(project, WorldCaptureEngine.RAW_CAPTURE_PATH, capture);
            saveProject(project);
        }
        loadedProjects.put(project.id, project);
        currentProjectIds.put(player.getUUID(), project.id);
        sessions.remove(player.getUUID());
        JsonObject payload = buildToolSuccess("create_project");
        payload.addProperty("id", project.id);
        payload.addProperty("name", project.name);
        payload.addProperty("description", project.description);
        if (capture != null) {
            payload.addProperty("imported", true);
            JsonObject captureJson = WorldCaptureEngine.toCaptureSummaryJson(WorldCaptureEngine.RAW_CAPTURE_PATH, capture);
            for (java.util.Map.Entry<String, JsonElement> entry : captureJson.entrySet()) {
                payload.add(entry.getKey(), entry.getValue());
            }
        }
        return payload;
    }

    private static JsonObject handleOpenProjectTool(ServerPlayer player, JsonElement argsElem) {
        JsonObject args = normalizeArgsObject(argsElem);
        String projectId = getString(args, "id");
        if (P2SBackport.isBlank(projectId)) {
            return buildToolErrorKey("open_project", "message.p2s.project.open_requires_id");
        }
        ProjectPersistence.ProjectRecord project = loadProject(projectId);
        if (project == null) {
            return buildToolErrorKey("open_project", "message.p2s.project.not_found", projectId);
        }
        currentProjectIds.put(player.getUUID(), project.id);
        sessions.remove(player.getUUID());
        JsonObject payload = buildToolSuccess("open_project");
        payload.addProperty("id", project.id);
        payload.addProperty("name", project.name);
        payload.addProperty("description", project.description);
        payload.addProperty("workspace_count", project.workspaceFiles == null ? 0 : project.workspaceFiles.size());
        return payload;
    }

    private static JsonObject handleRenameProjectTool(ServerPlayer player, JsonElement argsElem) {
        JsonObject args = normalizeArgsObject(argsElem);
        String projectId = getString(args, "id");
        if (P2SBackport.isBlank(projectId)) {
            return buildToolErrorKey("rename_project", "message.p2s.project.rename_requires_id");
        }
        ProjectPersistence.ProjectRecord project = loadProject(projectId);
        if (project == null) {
            return buildToolErrorKey("rename_project", "message.p2s.project.not_found", projectId);
        }
        project.name = getString(args, "name");
        project.description = getString(args, "description");
        saveProject(project);
        JsonObject payload = buildToolSuccess("rename_project");
        payload.addProperty("id", project.id);
        payload.addProperty("name", project.name);
        payload.addProperty("description", project.description);
        payload.addProperty("workspace_count", project.workspaceFiles == null ? 0 : project.workspaceFiles.size());
        return payload;
    }

    private static JsonObject handleGetProjectState(ServerPlayer player) {
        ProjectPersistence.ProjectRecord project = currentProject(player, sessions.get(player.getUUID()));
        if (project == null) {
            return buildToolErrorKey("get_project_state", "message.p2s.project.no_current_project");
        }
        JsonObject payload = buildToolSuccess("get_project_state");
        payload.add("project", buildProjectPayload(project));
        payload.add("workspace_files", buildWorkspaceSummaryArray(project));
        JsonArray pendingPaths = new JsonArray();
        for (ProjectPersistence.WorkspaceFileRecord workspace : project.workspaceFiles.values()) {
            if (workspace != null && workspace.pendingPatch != null) {
                pendingPaths.add(workspace.path);
            }
        }
        payload.add("pending_paths", pendingPaths);
        payload.addProperty("summary", buildProjectSummaryText(project));
        return payload;
    }

    private static JsonObject handleReadWorkspaceFile(ServerPlayer player, JsonElement argsElem) {
        ProjectPersistence.ProjectRecord project = currentProject(player, sessions.get(player.getUUID()));
        if (project == null) {
            return buildToolErrorKey("read_workspace_file", "message.p2s.project.no_current_project");
        }
        ReadWorkspaceArgs args = parseReadWorkspaceArgs(argsElem);
        if (P2SBackport.isBlank(args.path)) {
            return buildToolErrorKey("read_workspace_file", "message.p2s.workspace.read_requires_path");
        }
        ProjectPersistence.WorkspaceFileRecord workspace = findWorkspace(project, args.path);
        if (workspace == null) {
            return buildToolErrorKey("read_workspace_file", "message.p2s.workspace.unknown_path", args.path);
        }
        JsonObject payload = buildToolSuccess("read_workspace_file");
        payload.addProperty("path", workspace.path);
        payload.addProperty("name", workspace.name == null ? "" : workspace.name);
        payload.addProperty("type", workspace.type == null ? "" : workspace.type);
        payload.addProperty("revision", workspace.revision == null ? "" : workspace.revision);
        payload.addProperty("pending_revision",
                workspace.pendingPatch != null && workspace.pendingPatch.revisionAfter != null
                        ? workspace.pendingPatch.revisionAfter : "");
        payload.add("state", buildWorkspaceStatePayload(project, workspace, args.committed));
        return payload;
    }

    private static JsonObject handleCreateWorkspaceFileTool(ServerPlayer player, JsonElement argsElem) {
        ProjectPersistence.ProjectRecord project = currentProject(player, sessions.get(player.getUUID()));
        if (project == null) {
            return buildToolErrorKey("create_workspace_file", "message.p2s.project.no_current_project");
        }
        JsonObject args = normalizeArgsObject(argsElem);
        String path = ProjectPersistence.normalizeWorkspacePath(getString(args, "path"));
        String type = ProjectPersistence.normalizeWorkspaceType(getString(args, "type"));
        String name = getString(args, "name");
        boolean fromSelection = false;
        boolean switchToNew = false;
        try {
            fromSelection = args.has("from_selection") && args.get("from_selection").isJsonPrimitive() && args.get("from_selection").getAsBoolean();
        } catch (Exception ignored) {
            fromSelection = false;
        }
        try {
            switchToNew = args.has("switchToNew") && args.get("switchToNew").isJsonPrimitive() && args.get("switchToNew").getAsBoolean();
        } catch (Exception ignored) {
            switchToNew = false;
        }
        if (P2SBackport.isBlank(path)) {
            return buildToolErrorKey("create_workspace_file", "message.p2s.workspace.create_requires_path");
        }
        if (project.workspaceFiles.size() >= MAX_WORKSPACE_FILES) {
            return buildToolErrorKey("create_workspace_file", "message.p2s.workspace.max_files");
        }
        String conflict = ProjectPersistence.findWorkspacePathConflict(project.workspaceFiles, path, null);
        if (conflict != null) {
            return buildToolErrorKey("create_workspace_file", "message.p2s.workspace.path_exists", path);
        }
        ProjectPersistence.WorkspaceFileRecord workspace = new ProjectPersistence.WorkspaceFileRecord();
        workspace.path = path;
        workspace.name = name == null || P2SBackport.isBlank(name) ? ProjectPersistence.leafName(path) : name.trim();
        workspace.type = type;
        workspace.revision = "rev-0";
        workspace.current = new StructureBuilder.VbsScriptV2();
        workspace.metadata = new JsonObject();
        if (fromSelection) {
            SelectionManager.Selection selection = SelectionManager.get(player.getUUID());
            if (selection == null || !selection.isComplete()) {
                return buildToolErrorKey("create_workspace_file", "message.p2s.workspace.create_from_selection_requires_selection");
            }
            if (!isSelectionWithinProject(selection, project)) {
                return buildToolErrorKey("create_workspace_file", "message.p2s.workspace.selection_out_of_bounds");
            }
            workspace.origin = ProjectPersistence.Vec3Data.of(selection.min());
            workspace.size = ProjectPersistence.Vec3Data.of(selection.size());
        }
        project.workspaceFiles.put(path, workspace);
        try {
            saveProject(project);
        } catch (RuntimeException e) {
            project.workspaceFiles.remove(path);
            return buildToolError("create_workspace_file", "Failed saving workspace file: " + e.getMessage());
        }
        Session session = sessions.get(player.getUUID());
        if (session != null && (switchToNew || session.selectedWorkspacePath == null || P2SBackport.isBlank(session.selectedWorkspacePath))) {
            session.selectedWorkspacePath = path;
        }
        JsonObject payload = buildToolSuccess("create_workspace_file");
        payload.addProperty("path", path);
        payload.addProperty("name", workspace.name);
        payload.addProperty("type", workspace.type);
        return payload;
    }

    private static JsonObject handleSaveWorkspaceFileTool(ServerPlayer player, JsonElement argsElem) {
        ProjectPersistence.ProjectRecord project = currentProject(player, sessions.get(player.getUUID()));
        if (project == null) {
            return buildToolErrorKey("save_workspace_file", "message.p2s.project.no_current_project");
        }
        JsonObject args = normalizeArgsObject(argsElem);
        String path = ProjectPersistence.normalizeWorkspacePath(getString(args, "path"));
        String workspaceToml = getString(args, "workspace_toml");
        if (P2SBackport.isBlank(path)) {
            return buildToolErrorKey("save_workspace_file", "message.p2s.workspace.save_requires_path");
        }
        ProjectPersistence.WorkspaceFileRecord workspace = findWorkspace(project, path);
        if (workspace == null) {
            return buildToolErrorKey("save_workspace_file", "message.p2s.workspace.unknown_path", path);
        }
        if (workspaceToml == null || P2SBackport.isBlank(workspaceToml)) {
            return buildToolErrorKey("save_workspace_file", "message.p2s.workspace.invalid_workspace_toml", "workspace_toml is required");
        }
        ProjectPersistence.WorkspaceFileRecord stagedMeta = new ProjectPersistence.WorkspaceFileRecord();
        stagedMeta.path = workspace.path;
        stagedMeta.name = workspace.name;
        stagedMeta.type = workspace.type;
        stagedMeta.areaTag = workspace.areaTag;
        stagedMeta.origin = workspace.origin;
        stagedMeta.size = workspace.size;
        StructureBuilder.VbsScriptV2 script;
        try {
            WorkspaceTomlCodec.WorkspaceTomlDocument document = WorkspaceTomlCodec.parse(workspaceToml);
            WorkspaceTomlCodec.applyToWorkspace(document, stagedMeta);
            WorkspaceTomlCodec.validateNewFileBounds(stagedMeta, project);
            script = WorkspaceTomlCodec.toScript(document);
        } catch (Exception e) {
            return buildToolErrorKey("save_workspace_file", "message.p2s.workspace.invalid_workspace_toml", e.getMessage());
        }
        if (script == null) {
            script = new StructureBuilder.VbsScriptV2();
        }
        JsonObject preBoundsFailure = validateScriptBoundsOrError("save_workspace_file", script, workspaceSize(project, stagedMeta), false);
        if (preBoundsFailure != null) {
            return preBoundsFailure;
        }
        JsonObject volumeFailure = validateScriptVolumeOrError("save_workspace_file", script, false);
        if (volumeFailure != null) {
            return volumeFailure;
        }
        JsonObject stateFailure = validateScriptStatesOrError("save_workspace_file", script, false);
        if (stateFailure != null) {
            return stateFailure;
        }
        workspace.name = stagedMeta.name;
        workspace.type = stagedMeta.type;
        workspace.areaTag = stagedMeta.areaTag;
        workspace.origin = stagedMeta.origin;
        workspace.size = stagedMeta.size;
        workspace.current = script;
        workspace.summary = partsSummary(script);
        workspace.revision = nextRevision();
        boolean hadPending = workspace.pendingPatch != null;
        workspace.pendingPatch = null;
        workspace.createdByStage = false;
        workspace.undoStack.clear();
        workspace.redoStack.clear();
        Session session = sessions.get(player.getUUID());
        if (hadPending && session != null) {
            session.runtimeState = hasAnyPendingPatch(project) ? RuntimeState.AWAITING_CONFIRM : RuntimeState.IDLE;
        }
        saveProject(project);
        JsonObject payload = buildToolSuccess("save_workspace_file");
        payload.addProperty("path", path);
        payload.addProperty("revision", workspace.revision == null ? "" : workspace.revision);
        payload.addProperty("summary", workspace.summary == null ? "" : workspace.summary);
        return payload;
    }

    private static JsonObject handleRenameWorkspaceFileTool(ServerPlayer player, JsonElement argsElem) {
        ProjectPersistence.ProjectRecord project = currentProject(player, sessions.get(player.getUUID()));
        if (project == null) {
            return buildToolErrorKey("rename_workspace_file", "message.p2s.project.no_current_project");
        }
        JsonObject args = normalizeArgsObject(argsElem);
        String path = ProjectPersistence.normalizeWorkspacePath(getString(args, "path"));
        String newPath = ProjectPersistence.normalizeWorkspacePath(getString(args, "new_path"));
        if (P2SBackport.isBlank(path) || P2SBackport.isBlank(newPath)) {
            return buildToolErrorKey("rename_workspace_file", "message.p2s.workspace.rename_requires_paths");
        }
        ProjectPersistence.WorkspaceFileRecord workspace = findWorkspace(project, path);
        if (workspace == null) {
            return buildToolErrorKey("rename_workspace_file", "message.p2s.workspace.unknown_path", path);
        }
        if (!path.equals(newPath) && ProjectPersistence.findWorkspacePathConflict(project.workspaceFiles, newPath, path) != null) {
            return buildToolErrorKey("rename_workspace_file", "message.p2s.workspace.target_path_exists", newPath);
        }
        String prevName = workspace.name;
        Session session = sessions.get(player.getUUID());
        String prevSelected = session != null ? session.selectedWorkspacePath : null;
        project.workspaceFiles.remove(path);
        workspace.path = newPath;
        workspace.name = ProjectPersistence.leafName(newPath);
        project.workspaceFiles.put(newPath, workspace);
        if (session != null && path.equals(session.selectedWorkspacePath)) {
            session.selectedWorkspacePath = newPath;
        }
        try {
            saveProject(project);
        } catch (RuntimeException e) {
            project.workspaceFiles.remove(newPath);
            workspace.path = path;
            workspace.name = prevName;
            project.workspaceFiles.put(path, workspace);
            if (session != null) {
                session.selectedWorkspacePath = prevSelected;
            }
            return buildToolError("rename_workspace_file", "Failed saving renamed workspace file: " + e.getMessage());
        }
        JsonObject payload = buildToolSuccess("rename_workspace_file");
        payload.addProperty("path", path);
        payload.addProperty("new_path", newPath);
        return payload;
    }

    private static JsonObject handleDeleteWorkspaceFileTool(ServerPlayer player, JsonElement argsElem) {
        ProjectPersistence.ProjectRecord project = currentProject(player, sessions.get(player.getUUID()));
        if (project == null) {
            return buildToolErrorKey("delete_workspace_file", "message.p2s.project.no_current_project");
        }
        JsonObject args = normalizeArgsObject(argsElem);
        String path = ProjectPersistence.normalizeWorkspacePath(getString(args, "path"));
        if (P2SBackport.isBlank(path)) {
            return buildToolErrorKey("delete_workspace_file", "message.p2s.workspace.delete_requires_path");
        }
        if (project.workspaceFiles.size() <= 1) {
            return buildToolErrorKey("delete_workspace_file", "message.p2s.workspace.delete_last_forbidden");
        }
        ProjectPersistence.WorkspaceFileRecord workspace = findWorkspace(project, path);
        if (workspace == null) {
            return buildToolErrorKey("delete_workspace_file", "message.p2s.workspace.unknown_path", path);
        }
        if (workspace.pendingPatch != null) {
            return buildToolErrorKey("delete_workspace_file", "message.p2s.workspace.delete_pending_forbidden");
        }
        project.workspaceFiles.remove(path);
        Session session = sessions.get(player.getUUID());
        if (session != null && path.equals(session.selectedWorkspacePath)) {
            session.selectedWorkspacePath = chooseSelectedWorkspacePath(project, "");
        }
        saveProject(project);
        JsonObject payload = buildToolSuccess("delete_workspace_file");
        payload.addProperty("path", path);
        payload.addProperty("deleted", true);
        return payload;
    }

    private static JsonObject handleProposePatchTool(ServerPlayer player, JsonElement argsElem) {
        ProjectPersistence.ProjectRecord project = currentProject(player, sessions.get(player.getUUID()));
        Session session = sessions.get(player.getUUID());
        if (project == null || session == null) {
            return buildToolErrorKey("propose_patch", "message.p2s.session.no_active_project");
        }
        String dimError = verifyProjectDimension(player, project);
        if (dimError != null) {
            return buildToolError("propose_patch", dimError);
        }
        JsonObject args = normalizeArgsObject(argsElem);
        String path = ProjectPersistence.normalizeWorkspacePath(getString(args, "path"));
        if (P2SBackport.isBlank(path)) {
            return buildToolErrorKey("propose_patch", "message.p2s.patch.propose_requires_path");
        }
        ProjectPersistence.WorkspaceFileRecord workspace = findWorkspace(project, path);
        if (workspace == null) {
            return buildToolErrorKey("propose_patch", "message.p2s.workspace.unknown_path", path);
        }
        PatchModels.StructurePatch patch = parsePatchArguments(argsElem);
        if (patch == null) {
            return buildToolErrorKey("propose_patch", "message.p2s.patch.invalid_arguments");
        }
        normalizePatch(patch);

        String committedRevision = workspace.revision == null ? "" : workspace.revision;
        String patchBase = patch.baseRevision == null ? "" : patch.baseRevision.trim();
        if (!P2SBackport.isBlank(patchBase) && !patchBase.equals(committedRevision)) {
            return buildToolErrorKey("propose_patch", "message.p2s.patch.base_revision_mismatch");
        }

        StructureBuilder.VbsScriptV2 committedBase = copyScript(workspace.current);
        StructurePatchEngine.PatchApplyResult applyResult = StructurePatchEngine.applyPatchToModel(committedBase, patch);
        if (!applyResult.ok && applyResult.error != null) {
            JsonObject payload = new JsonObject();
            payload.addProperty("ok", false);
            payload.addProperty("verification_failed", true);
            payload.addProperty("operation_index", applyResult.error.operationIndex);
            payload.addProperty("op", applyResult.error.op == null ? "" : applyResult.error.op);
            payload.addProperty("part", applyResult.error.part == null ? "" : applyResult.error.part);
            payload.addProperty("error", applyResult.error.error == null ? "" : applyResult.error.error);
            if (applyResult.error.expected != null) {
                payload.add("expected", GSON.toJsonTree(applyResult.error.expected));
            }
            if (applyResult.error.actual != null) {
                payload.add("actual", GSON.toJsonTree(applyResult.error.actual));
            }
            payload.addProperty("hint", applyResult.error.hint == null ? "" : applyResult.error.hint);
            return payload;
        }

        StructureBuilder.VbsScriptV2 next = applyResult.result;
        JsonObject stateFailure = validateScriptStatesOrError("propose_patch", next, true);
        if (stateFailure != null) {
            return stateFailure;
        }
        Vec3i wsSize = workspaceSize(project, workspace);
        JsonObject preBoundsFailure = validateScriptBoundsOrError("propose_patch", next, wsSize, true);
        if (preBoundsFailure != null) {
            return preBoundsFailure;
        }
        JsonObject preVolumeFailure = validateScriptVolumeOrError("propose_patch", next, true);
        if (preVolumeFailure != null) {
            return preVolumeFailure;
        }
        StructurePatchEngine.DiffResult diff;
        try {
            diff = StructurePatchEngine.diffProjectComposite(project, workspace.path, workspaceOrigin(project, workspace), committedBase, next);
        } catch (IllegalArgumentException e) {
            return buildToolError("propose_patch", e.getMessage());
        }
        PatchRuntimeSettings settings = runtimeSettings(args);
        PatchModels.ValidationResult validation = PatchValidator.validate(
                patch,
                committedRevision,
                wsSize,
                next,
                diff,
                settings.maxPatchOps(),
                settings.maxBlocksPerCommit()
        );
        if (!validation.ok) {
            JsonObject payload = buildToolError("propose_patch", String.join("; ", validation.errors));
            JsonArray errors = new JsonArray();
            for (String error : validation.errors) {
                errors.add(error);
            }
            payload.add("errors", errors);
            payload.addProperty("risk", validation.riskLevel);
            payload.addProperty("changed", validation.estimatedChangedBlocks);
            return payload;
        }

        PatchModels.Preview summaryPreview = buildPatchPreview(patch, validation, diff, committedRevision);
        String nextRev = commitWorkspaceDirect(
                player, session, project, workspace, false,
                committedBase, next, patch, summaryPreview.summary, diff
        );

        JsonObject payload = buildToolSuccess("propose_patch");
        payload.addProperty("path", path);
        payload.addProperty("applied", true);
        payload.addProperty("revision", nextRev);
        payload.addProperty("pending_revision", nextRev);
        payload.addProperty("preview", summaryPreview.summary);
        payload.addProperty("changed", summaryPreview.changedBlocks);
        payload.addProperty("block_ops", diff == null || diff.forwardOps == null ? 0 : diff.forwardOps.size());
        payload.addProperty("risk", summaryPreview.riskLevel);
        payload.addProperty("requires_confirm", false);
        if (!validation.warnings.isEmpty()) {
            JsonArray warnings = new JsonArray();
            for (String warning : validation.warnings) {
                warnings.add(warning);
            }
            payload.add("warnings", warnings);
            payload.addProperty("warning_count", validation.warnings.size());
        }
        return payload;
    }

    static void clearExportPage(ServerPlayer player) {
        if (player == null) {
            return;
        }
        EXPORT_PAGES.release(player);
        PREVIEW_SNAPSHOTS.remove(player.getUUID());
    }

    static void onPlayerDisconnect(ServerPlayer player) {
        if (player == null) {
            return;
        }
        clearExportPage(player);
        UUID playerId = player.getUUID();
        sessions.remove(playerId);
        currentProjectIds.remove(playerId);
        BridgeUploads.clearPlayer(playerId);
        SelectionManager.clearServerSelection(playerId);
    }

    /**
     * Block changes of every pending workspace file, for the client's ghost preview. The first
     * page (no offset) builds a snapshot; later pages must name its version, or they get
     * error_code "changed" and the client starts over.
     */
    private static JsonObject handlePreviewBlocks(ServerPlayer player, JsonObject args) {
        ProjectPersistence.ProjectRecord project = currentProject(player, sessions.get(player.getUUID()));
        if (project == null) {
            PREVIEW_SNAPSHOTS.remove(player.getUUID());
            JsonObject empty = buildToolSuccess("preview_blocks");
            empty.add("page", com.p2s.preview.PreviewEncoder.page(
                    com.p2s.preview.PreviewEncoder.build("", P2SBackport.listOf()), 0));
            return empty;
        }
        int offset = args.has("offset") ? Math.max(0, args.get("offset").getAsInt()) : 0;
        String version = previewVersion(project);
        com.p2s.preview.PreviewEncoder.Snapshot snapshot = PREVIEW_SNAPSHOTS.get(player.getUUID());
        if (offset == 0 || snapshot == null || !snapshot.version().equals(version)) {
            if (offset > 0) {
                JsonObject changed = buildToolError("preview_blocks", "Pending changes moved on; request the preview again");
                changed.addProperty("error_code", "changed");
                return changed;
            }
            snapshot = buildPreviewSnapshot(project, version);
            PREVIEW_SNAPSHOTS.put(player.getUUID(), snapshot);
        }
        JsonObject result = buildToolSuccess("preview_blocks");
        result.add("page", com.p2s.preview.PreviewEncoder.page(snapshot, offset));
        return result;
    }

    private static String previewVersion(ProjectPersistence.ProjectRecord project) {
        StringBuilder version = new StringBuilder(project.id == null ? "" : project.id);
        project.workspaceFiles.entrySet().stream()
                .filter(entry -> entry.getValue().pendingPatch != null)
                .sorted(Map.Entry.comparingByKey())
                .forEach(entry -> version.append('|').append(entry.getKey()).append('@')
                        .append(entry.getValue().pendingPatch.revisionAfter));
        return version.toString();
    }

    private static com.p2s.preview.PreviewEncoder.Snapshot buildPreviewSnapshot(
            ProjectPersistence.ProjectRecord project, String version) {
        List<com.p2s.preview.PreviewEncoder.FileDiff> diffs = new ArrayList<>();
        project.workspaceFiles.entrySet().stream()
                .filter(entry -> entry.getValue().pendingPatch != null)
                .sorted(Map.Entry.comparingByKey())
                .forEach(entry -> {
                    ProjectPersistence.WorkspaceFileRecord workspace = entry.getValue();
                    StructurePatchEngine.DiffResult diff = StructurePatchEngine.diffProjectComposite(
                            project, workspace.path, workspaceOrigin(project, workspace),
                            copyScript(workspace.current), copyScript(workspace.pendingPatch.nextScript));
                    List<com.p2s.preview.PreviewEncoder.Op> ops = new ArrayList<>(diff.forwardOps.size());
                    for (PatchModels.BlockOp op : diff.forwardOps) {
                        ops.add(new com.p2s.preview.PreviewEncoder.Op(op.x(), op.y(), op.z(),
                                P2SGameCompat.serializeBlockState(op.state())));
                    }
                    diffs.add(new com.p2s.preview.PreviewEncoder.FileDiff(entry.getKey(), ops));
                });
        return com.p2s.preview.PreviewEncoder.build(version, diffs);
    }

    private static JsonObject handleExportManifest(ServerPlayer player, JsonObject args) {
        clearExportPage(player);
        ProjectPersistence.ProjectRecord project = currentProject(player, sessions.get(player.getUUID()));
        if (project == null || !project.id.equals(getString(args, "project_id"))) {
            return buildToolErrorKey("export_workspace_manifest", "message.p2s.export.changed");
        }
        JsonObject files = new JsonObject();
        for (java.util.Map.Entry<String, ProjectPersistence.WorkspaceFileRecord> entry : project.workspaceFiles.entrySet()) {
            JsonObject revision = new JsonObject();
            exportRevision(entry.getValue()).writeTo(revision);
            files.add(entry.getKey(), revision);
        }
        JsonObject result = buildToolSuccess("export_workspace_manifest");
        result.add("files", files);
        return result;
    }

    private static WorkspaceExport.Revision exportRevision(ProjectPersistence.WorkspaceFileRecord workspace) {
        return new WorkspaceExport.Revision(workspace.revision == null ? "" : workspace.revision,
                stagedRevision(workspace), workspace.pendingPatch != null);
    }

    /** Full TOML of a workspace file (staged unless committed=true), plus both revisions. */
    private static JsonObject handleWorkspaceText(ServerPlayer player, JsonObject args) {
        ProjectPersistence.ProjectRecord project = currentProject(player, sessions.get(player.getUUID()));
        if (project == null) {
            return buildToolErrorKey("workspace_text", "message.p2s.project.no_current_project");
        }
        String path = ProjectPersistence.normalizeWorkspacePath(getString(args, "path"));
        ProjectPersistence.WorkspaceFileRecord workspace = findWorkspace(project, path);
        if (workspace == null) {
            JsonObject missing = buildToolErrorKey("workspace_text", "message.p2s.workspace.unknown_path", path);
            missing.addProperty("error_code", "not_found");
            return missing;
        }
        boolean committed = args.has("committed") && args.get("committed").isJsonPrimitive() && args.get("committed").getAsBoolean();
        StructureBuilder.VbsScriptV2 effective = committed || workspace.pendingPatch == null || workspace.pendingPatch.nextScript == null
                ? workspace.current : workspace.pendingPatch.nextScript;
        JsonObject payload = buildToolSuccess("workspace_text");
        payload.addProperty("path", workspace.path);
        WorkspaceExport.Revision revision = exportRevision(workspace);
        java.util.function.Supplier<String> serialize = () ->
                WorkspaceTomlCodec.write(WorkspaceTomlCodec.fromWorkspace(workspace, effective));
        if (args.has("offset")) {
            if (!project.id.equals(getString(args, "project_id"))) {
                return buildToolErrorKey("workspace_text", "message.p2s.export.changed");
            }
            WorkspaceExport.Version version = new WorkspaceExport.Version(project.id, path, committed, revision);
            WorkspaceExport.Page page = EXPORT_PAGES.read(player, version, args.get("offset").getAsInt(), serialize);
            payload.addProperty("workspace_toml", page.text());
            payload.addProperty("length", page.length());
        } else {
            payload.addProperty("workspace_toml", serialize.get());
        }
        revision.writeTo(payload);
        return payload;
    }

    private static String stagedRevision(ProjectPersistence.WorkspaceFileRecord workspace) {
        if (workspace.pendingPatch != null && workspace.pendingPatch.revisionAfter != null
                && !P2SBackport.isBlank(workspace.pendingPatch.revisionAfter)) {
            return workspace.pendingPatch.revisionAfter;
        }
        return workspace.revision == null ? "" : workspace.revision;
    }

    /**
     * Writes a whole workspace file directly to the project and applies its composite diff to the
     * world with Undo/Checkpoint recording. {@code base_revision} must match the current revision.
     */
    private static JsonObject handleStageWorkspaceFile(ServerPlayer player, JsonObject args) {
        Session session = sessions.get(player.getUUID());
        ProjectPersistence.ProjectRecord project = currentProject(player, session);
        if (project == null) {
            return buildToolErrorKey("stage_workspace_file", "message.p2s.session.no_active_project");
        }
        String dimError = verifyProjectDimension(player, project);
        if (dimError != null) {
            return buildToolError("stage_workspace_file", dimError);
        }
        String path = ProjectPersistence.normalizeWorkspacePath(getString(args, "path"));
        ProjectPersistence.WorkspaceFileRecord workspace = findWorkspace(project, path);
        boolean creating = Boolean.TRUE.equals(getBoolean(args, "create"));
        if (creating) {
            if (P2SBackport.isBlank(path) || project.workspaceFiles.size() >= MAX_WORKSPACE_FILES) {
                return buildToolError("stage_workspace_file", "Missing workspace path or project file limit reached");
            }
            if (workspace != null) {
                return buildToolError("stage_workspace_file", "File already exists; read the file before replacing it");
            }
            String conflict = ProjectPersistence.findWorkspacePathConflict(project.workspaceFiles, path, null);
            if (conflict != null) {
                return buildToolError("stage_workspace_file", "Workspace path conflicts with existing path: " + conflict);
            }
            workspace = new ProjectPersistence.WorkspaceFileRecord();
            workspace.path = path;
            workspace.current = new StructureBuilder.VbsScriptV2();
            workspace.revision = nextRevision();
            workspace.createdByStage = false;
        } else {
            if (workspace == null) {
                JsonObject missing = buildToolErrorKey("stage_workspace_file", "message.p2s.workspace.unknown_path", path);
                missing.addProperty("error_code", "not_found");
                return missing;
            }
            String base = getString(args, "base_revision");
            if (P2SBackport.isBlank(base) || !base.equals(stagedRevision(workspace))) {
                JsonObject stale = buildToolError("stage_workspace_file",
                        "Missing or stale base_revision; read the file and redo the edit");
                stale.addProperty("error_code", "stale_revision");
                return stale;
            }
        }
        WorkspaceTomlCodec.WorkspaceTomlDocument document;
        try {
            document = WorkspaceTomlCodec.parse(getString(args, "workspace_toml"));
            if (creating) {
                WorkspaceTomlCodec.applyToWorkspace(document, workspace);
                WorkspaceTomlCodec.validateNewFileBounds(workspace, project);
            }
        } catch (Exception e) {
            JsonObject invalid = buildToolErrorKey("stage_workspace_file", "message.p2s.workspace.invalid_workspace_toml", e.getMessage());
            invalid.addProperty("error_code", "invalid_toml");
            return invalid;
        }
        List<String> warnings = new ArrayList<>();
        if (!creating && document.workspace != null) {
            WorkspaceTomlCodec.WorkspaceTomlDocument stored = WorkspaceTomlCodec.fromWorkspace(workspace, workspace.current);
            if (!java.util.Objects.equals(stored.workspace.origin, document.workspace.origin)
                    || !java.util.Objects.equals(stored.workspace.size, document.workspace.size)
                    || !java.util.Objects.equals(stored.workspace.type, document.workspace.type)) {
                warnings.add("[workspace] origin/size/type changes are ignored here; change them in the game UI");
            }
        }
        StructureBuilder.VbsScriptV2 committedBase = copyScript(workspace.current);
        StructureBuilder.VbsScriptV2 next = WorkspaceTomlCodec.toScript(document);
        String committedRevision = workspace.revision == null ? "" : workspace.revision;
        PatchSynthesizer.Synthesis synthesis = PatchSynthesizer.synthesize(committedBase, next, committedRevision,
                getString(args, "intent"));
        warnings.addAll(synthesis.warnings());
        if (!synthesis.changed()) {
            workspace.pendingPatch = null;
            if (creating) {
                workspace.createdByStage = false;
                project.workspaceFiles.put(path, workspace);
                if (session != null) {
                    session.selectedWorkspacePath = workspace.path;
                }
                saveProject(project);
            }
            JsonObject unchanged = buildToolSuccess("stage_workspace_file");
            unchanged.addProperty("path", workspace.path);
            unchanged.addProperty("applied", false);
            unchanged.addProperty("staged", false);
            unchanged.addProperty("message", "Identical to the committed version; no world changes needed");
            unchanged.addProperty("revision", committedRevision);
            unchanged.addProperty("staged_revision", committedRevision);
            unchanged.addProperty("committed_revision", committedRevision);
            addWarnings(unchanged, warnings);
            return unchanged;
        }
        JsonObject stateFailure = validateScriptStatesOrError("stage_workspace_file", next, false);
        if (stateFailure != null) {
            return stateFailure;
        }
        Vec3i wsSize = workspaceSize(project, workspace);
        JsonObject preBoundsFailure = validateScriptBoundsOrError("stage_workspace_file", next, wsSize, false);
        if (preBoundsFailure != null) {
            return preBoundsFailure;
        }
        JsonObject preVolumeFailure = validateScriptVolumeOrError("stage_workspace_file", next, false);
        if (preVolumeFailure != null) {
            return preVolumeFailure;
        }
        StructurePatchEngine.DiffResult diff;
        try {
            diff = StructurePatchEngine.diffProjectComposite(project, workspace.path, workspaceOrigin(project, workspace), committedBase, next);
        } catch (IllegalArgumentException e) {
            JsonObject payload = buildToolError("stage_workspace_file", e.getMessage());
            payload.addProperty("error_code", "validation_failed");
            return payload;
        }
        PatchRuntimeSettings settings = runtimeSettings(args);
        PatchModels.ValidationResult validation;
        if (synthesis.patch().operations.isEmpty()) {
            // Only empty parts or ordering changed: enforce diff bounds and risk consistently.
            validation = new PatchModels.ValidationResult();
            int changed = diff == null ? 0 : diff.changedBlocks;
            validation.estimatedChangedBlocks = changed;
            if (settings.maxBlocksPerCommit() > 0 && changed > settings.maxBlocksPerCommit()) {
                validation.addError("Changed blocks " + changed + " exceeds maxBlocksPerCommit limit of " + settings.maxBlocksPerCommit());
            }
            validation.riskLevel = PatchValidator.computeRisk(changed, validation.warnings, validation.errors);
        } else {
            validation = PatchValidator.validate(synthesis.patch(), committedRevision, wsSize,
                    next, diff, settings.maxPatchOps(), settings.maxBlocksPerCommit());
        }
        if (!validation.ok) {
            JsonObject payload = buildToolError("stage_workspace_file", String.join("; ", validation.errors));
            JsonArray errors = new JsonArray();
            validation.errors.forEach(errors::add);
            payload.add("errors", errors);
            payload.addProperty("error_code", "validation_failed");
            payload.addProperty("changed", validation.estimatedChangedBlocks);
            return payload;
        }
        warnings.addAll(validation.warnings);
        PatchModels.Preview summaryPreview = buildPatchPreview(synthesis.patch(), validation, diff, committedRevision);
        String nextRev;
        try {
            nextRev = commitWorkspaceDirect(
                    player, session, project, workspace, creating,
                    committedBase, next, synthesis.patch(), summaryPreview.summary, diff
            );
        } catch (RuntimeException e) {
            return buildToolError("stage_workspace_file", "Failed saving workspace file: " + e.getMessage());
        }

        JsonObject payload = buildToolSuccess("stage_workspace_file");
        payload.addProperty("path", workspace.path);
        payload.addProperty("applied", true);
        payload.addProperty("staged", false);
        payload.addProperty("revision", nextRev);
        payload.addProperty("staged_revision", nextRev);
        payload.addProperty("committed_revision", nextRev);
        payload.addProperty("changed_blocks", summaryPreview.changedBlocks);
        payload.addProperty("block_ops", diff == null || diff.forwardOps == null ? 0 : diff.forwardOps.size());
        payload.addProperty("risk", summaryPreview.riskLevel);
        payload.addProperty("summary", summaryPreview.summary);
        payload.addProperty("requires_confirm", false);
        addWarnings(payload, warnings);
        return payload;
    }

    private static String commitWorkspaceDirect(
            ServerPlayer player,
            Session session,
            ProjectPersistence.ProjectRecord project,
            ProjectPersistence.WorkspaceFileRecord workspace,
            boolean creating,
            StructureBuilder.VbsScriptV2 committedBase,
            StructureBuilder.VbsScriptV2 next,
            PatchModels.StructurePatch patch,
            String summary,
            StructurePatchEngine.DiffResult diff
    ) {
        net.minecraft.server.level.ServerLevel level = P2SGameCompat.serverLevel(player);
        List<PatchModels.BlockOp> forwardOps = diff == null || diff.forwardOps == null
                ? P2SBackport.listOf() : diff.forwardOps;
        List<ProjectPersistence.WorldBlockSnapshot> worldBefore =
                StructurePatchEngine.captureWorldSnapshots(level, BlockPos.ZERO, forwardOps);
        List<ProjectPersistence.WorldBlockSnapshot> worldAfter =
                StructurePatchEngine.toWorldSnapshots(BlockPos.ZERO, forwardOps);
        StructurePatchEngine.applyBlockOps(level, BlockPos.ZERO, forwardOps);

        String revBefore = workspace.revision == null ? "" : workspace.revision;
        String revAfter = nextRevision();
        ProjectPersistence.CommitRecord commit = new ProjectPersistence.CommitRecord();
        commit.revisionBefore = revBefore;
        commit.revisionAfter = revAfter;
        commit.beforeScript = committedBase;
        commit.afterScript = next;
        commit.worldBefore = worldBefore;
        commit.worldAfter = worldAfter;
        commit.summary = P2SBackport.isBlank(summary) ? "edit" : summary;
        commit.patch = patch;

        if (creating) {
            project.workspaceFiles.put(workspace.path, workspace);
        }
        pushCommit(workspace.undoStack, commit);
        workspace.redoStack.clear();
        workspace.current = next;
        workspace.revision = revAfter;
        workspace.pendingPatch = null;
        workspace.createdByStage = false;
        addCheckpoint(workspace, "apply:" + commit.summary, revAfter);
        if (session != null) {
            session.runtimeState = RuntimeState.IDLE;
            session.selectedWorkspacePath = workspace.path;
        }
        try {
            saveProject(project);
        } catch (RuntimeException e) {
            StructurePatchEngine.applyWorldSnapshots(level, worldBefore);
            if (!workspace.undoStack.isEmpty()) {
                workspace.undoStack.remove(workspace.undoStack.size() - 1);
            }
            workspace.current = committedBase;
            workspace.revision = revBefore;
            if (creating) {
                project.workspaceFiles.remove(workspace.path);
            }
            throw e;
        }
        return revAfter;
    }

    private static JsonObject validateScriptStatesOrError(String toolName, StructureBuilder.VbsScriptV2 next, boolean includeRisk) {
        PatchModels.ValidationResult stateCheck = new PatchModels.ValidationResult();
        PatchValidator.validateScriptStates(next, stateCheck);
        return validationErrorPayload(toolName, stateCheck, includeRisk);
    }

    private static JsonObject validateScriptBoundsOrError(String toolName, StructureBuilder.VbsScriptV2 next, Vec3i size, boolean includeRisk) {
        PatchModels.ValidationResult check = new PatchModels.ValidationResult();
        PatchValidator.validatePartBasics(next, check);
        if (size != null) {
            PatchValidator.validateBounds(next, size, check);
        }
        return validationErrorPayload(toolName, check, includeRisk);
    }

    private static JsonObject validateScriptVolumeOrError(String toolName, StructureBuilder.VbsScriptV2 next, boolean includeRisk) {
        long estimated = StructurePatchEngine.estimateScriptVolume(next);
        long ceiling = (long) P2SDefaults.MAX_MATERIALIZED_BLOCKS * 4L;
        if (estimated <= ceiling) {
            return null;
        }
        PatchModels.ValidationResult check = new PatchModels.ValidationResult();
        check.addError("Estimated script volume " + estimated + " exceeds server safety limit (" + P2SDefaults.MAX_MATERIALIZED_BLOCKS + " blocks)");
        return validationErrorPayload(toolName, check, includeRisk);
    }

    private static String verifyProjectDimension(ServerPlayer player, ProjectPersistence.ProjectRecord project) {
        if (player == null || project == null) {
            return null;
        }
        String playerDim = P2SGameCompat.dimensionId(player);
        if (playerDim == null || P2SBackport.isBlank(playerDim)) {
            return null;
        }
        if (project.dimension == null || P2SBackport.isBlank(project.dimension)) {
            project.dimension = playerDim;
            return null;
        }
        if (!project.dimension.equals(playerDim)) {
            return "Dimension mismatch: project belongs to '" + project.dimension + "', but you are in '" + playerDim + "'.";
        }
        return null;
    }

    private static JsonObject validationErrorPayload(String toolName, PatchModels.ValidationResult check, boolean includeRisk) {
        if (check == null || check.ok) {
            return null;
        }
        JsonObject payload = buildToolError(toolName, String.join("; ", check.errors));
        JsonArray errors = new JsonArray();
        check.errors.forEach(errors::add);
        payload.add("errors", errors);
        payload.addProperty("error_code", "validation_failed");
        if (includeRisk) {
            payload.addProperty("risk", "high");
        }
        payload.addProperty("changed", 0);
        return payload;
    }

    private static boolean hasAnyPendingPatch(ProjectPersistence.ProjectRecord project) {
        if (project == null || project.workspaceFiles == null) {
            return false;
        }
        for (ProjectPersistence.WorkspaceFileRecord ws : project.workspaceFiles.values()) {
            if (ws != null && ws.pendingPatch != null) {
                return true;
            }
        }
        return false;
    }

    private static void addWarnings(JsonObject payload, List<String> warnings) {
        if (warnings == null || warnings.isEmpty()) {
            return;
        }
        JsonArray array = new JsonArray();
        warnings.forEach(array::add);
        payload.add("warnings", array);
    }

    private static void applyCapturedWorkspaceFile(
            ProjectPersistence.ProjectRecord project,
            String rawPath,
            WorldCaptureEngine.CaptureResult capture
    ) {
        String normalized = ProjectPersistence.normalizeWorkspacePath(
                P2SBackport.isBlank(rawPath) ? WorldCaptureEngine.RAW_CAPTURE_PATH : rawPath);
        ProjectPersistence.WorkspaceFileRecord workspace = project.workspaceFiles.get(normalized);
        if (workspace == null) {
            workspace = new ProjectPersistence.WorkspaceFileRecord();
            workspace.path = normalized;
            workspace.name = ProjectPersistence.leafName(normalized);
            workspace.type = "generated";
            workspace.checkpoints = new ArrayList<>();
            workspace.undoStack = new ArrayList<>();
            workspace.redoStack = new ArrayList<>();
        }
        if (capture.baseline != null) {
            workspace.origin = new ProjectPersistence.Vec3Data();
            workspace.origin.x = capture.baseline.originX;
            workspace.origin.y = capture.baseline.originY;
            workspace.origin.z = capture.baseline.originZ;
            workspace.size = new ProjectPersistence.Vec3Data();
            workspace.size.x = capture.baseline.sizeX;
            workspace.size.y = capture.baseline.sizeY;
            workspace.size.z = capture.baseline.sizeZ;
        }
        workspace.current = copyScript(capture.script);
        workspace.pendingPatch = null;
        workspace.createdByStage = false;
        workspace.revision = nextRevision();
        int nonAir = capture.baseline == null ? 0 : capture.baseline.nonAirCount;
        workspace.summary = "Captured " + nonAir + " non-air blocks (" + capture.actionCount + " actions)";
        addCheckpoint(workspace, "capture:" + nonAir + " blocks", workspace.revision);
        project.workspaceFiles.put(normalized, workspace);
    }

    private static JsonObject handleCaptureWorld(ServerPlayer player, JsonObject args) {
        Session session = sessions.get(player.getUUID());
        ProjectPersistence.ProjectRecord project = currentProject(player, session);
        if (project == null) {
            return buildToolErrorKey("capture_world", "message.p2s.project.no_current_project");
        }
        if (project.boundsOrigin == null || project.boundsSize == null) {
            return buildToolError("capture_world", "Current project has incomplete bounds");
        }
        String dimError = verifyProjectDimension(player, project);
        if (dimError != null) {
            return buildToolError("capture_world", dimError);
        }
        String rawPath = ProjectPersistence.normalizeWorkspacePath(getString(args, "raw_path"));
        if (P2SBackport.isBlank(rawPath)) {
            rawPath = WorldCaptureEngine.RAW_CAPTURE_PATH;
        }
        WorldCaptureEngine.CaptureResult capture;
        try {
            capture = WorldCaptureEngine.captureFromWorld(
                    P2SGameCompat.serverLevel(player),
                    project.id,
                    project.boundsOrigin.toBlockPos(),
                    project.boundsSize.toVec3i()
            );
        } catch (Exception ex) {
            return buildToolError("capture_world", "World capture failed: " + ex.getMessage());
        }
        capture.baseline.rawWorkspacePath = rawPath;
        ProjectPersistence.saveBaseline(capture.baseline);
        applyCapturedWorkspaceFile(project, rawPath, capture);
        if (session != null) {
            session.selectedWorkspacePath = rawPath;
        }
        saveProject(project);

        JsonObject payload = buildToolSuccess("capture_world");
        JsonObject summary = WorldCaptureEngine.toCaptureSummaryJson(rawPath, capture);
        for (java.util.Map.Entry<String, JsonElement> entry : summary.entrySet()) {
            payload.add(entry.getKey(), entry.getValue());
        }
        payload.addProperty("world_ops", 0);
        payload.addProperty("next_step", "Inspect the captured file, then split and write modular semantic files "
                + "(e.g. terrain.toml, walls.toml, roof.toml, interior.toml) across separate tool calls. "
                + "Finish with verify_capture_equivalence and commit_capture_refactor.");
        return payload;
    }

    private static JsonObject handleVerifyCaptureEquivalence(ServerPlayer player, JsonObject args) {
        ProjectPersistence.ProjectRecord project = currentProject(player, sessions.get(player.getUUID()));
        if (project == null) {
            return buildToolErrorKey("verify_capture_equivalence", "message.p2s.project.no_current_project");
        }
        WorldCaptureEngine.CaptureBaselineRecord baseline = ProjectPersistence.loadBaseline(project.id);
        if (baseline == null) {
            return buildToolError("verify_capture_equivalence",
                    "Current project has no captured world baseline. Call capture_world first.");
        }
        List<String> candidatePaths = stringArrayArg(args, "candidate_paths");
        List<String> excludePaths = stringArrayArg(args, "exclude_paths");
        try {
            WorldCaptureEngine.EquivalenceReport report = WorldCaptureEngine.verifyProjectEquivalence(
                    project, baseline, candidatePaths, excludePaths);
            JsonObject payload = buildToolSuccess("verify_capture_equivalence");
            JsonObject reportJson = WorldCaptureEngine.toReportJson(report);
            for (java.util.Map.Entry<String, JsonElement> entry : reportJson.entrySet()) {
                payload.add(entry.getKey(), entry.getValue());
            }
            return payload;
        } catch (Exception ex) {
            return buildToolError("verify_capture_equivalence", "Equivalence verification failed: " + ex.getMessage());
        }
    }

    private static JsonObject handleCommitCaptureRefactor(ServerPlayer player, JsonObject args) {
        Session session = sessions.get(player.getUUID());
        ProjectPersistence.ProjectRecord project = currentProject(player, session);
        if (project == null) {
            return buildToolErrorKey("commit_capture_refactor", "message.p2s.project.no_current_project");
        }
        WorldCaptureEngine.CaptureBaselineRecord baseline = ProjectPersistence.loadBaseline(project.id);
        if (baseline == null) {
            return buildToolError("commit_capture_refactor",
                    "Current project has no captured world baseline. Call capture_world first.");
        }
        List<String> candidatePaths = stringArrayArg(args, "candidate_paths");
        List<String> excludePaths = stringArrayArg(args, "exclude_paths");
        boolean overrideStates = !Boolean.FALSE.equals(getBoolean(args, "override_states"));
        boolean removeRaw = !Boolean.FALSE.equals(getBoolean(args, "remove_raw"));
        String checkpointLabel = getString(args, "checkpoint_label");
        if (P2SBackport.isBlank(checkpointLabel)) {
            checkpointLabel = "Captured & refactored";
        }

        WorldCaptureEngine.EquivalenceReport report;
        try {
            report = WorldCaptureEngine.verifyProjectEquivalence(project, baseline, candidatePaths, excludePaths);
        } catch (Exception ex) {
            return buildToolError("commit_capture_refactor", "Equivalence verification failed: " + ex.getMessage());
        }
        if (report.filesChecked.isEmpty()) {
            return buildToolError("commit_capture_refactor",
                    "No modular candidate workspace files found to commit.");
        }
        if (!report.equivalent) {
            JsonObject failed = buildToolError("commit_capture_refactor",
                    "Capture equivalence check failed: missing=" + report.missing
                            + ", extra=" + report.extra
                            + ", block_mismatch=" + report.blockMismatch
                            + ", out_of_bounds=" + report.outOfBounds);
            failed.addProperty("error_code", "verification_failed");
            JsonObject reportJson = WorldCaptureEngine.toReportJson(report);
            for (java.util.Map.Entry<String, JsonElement> entry : reportJson.entrySet()) {
                failed.add(entry.getKey(), entry.getValue());
            }
            return failed;
        }

        int overriddenStates = 0;
        BlockPos projOrigin = project.boundsOrigin == null ? BlockPos.ZERO : project.boundsOrigin.toBlockPos();
        List<String> overrideOrder = sortedStateOverrideTargets(project, report.filesChecked);
        int overrideMinPriority = computeStateOverrideMinPriority(project, report.filesChecked);
        Map<String, List<WorldCaptureEngine.VoxelEntry>> overridesByPath = new LinkedHashMap<>();
        if (overrideStates && report.stateOverrideCandidates != null && !report.stateOverrideCandidates.isEmpty()) {
            List<WorldCaptureEngine.VoxelEntry> remaining = new ArrayList<>(report.stateOverrideCandidates);
            for (String path : overrideOrder) {
                if (remaining.isEmpty()) {
                    break;
                }
                ProjectPersistence.WorkspaceFileRecord ws = project.workspaceFiles.get(path);
                if (ws == null) {
                    continue;
                }
                BlockPos wsOrigin = workspaceOrigin(project, ws);
                Vec3i wsSize = workspaceSize(project, ws);
                int dx = wsOrigin.getX() - projOrigin.getX();
                int dy = wsOrigin.getY() - projOrigin.getY();
                int dz = wsOrigin.getZ() - projOrigin.getZ();
                List<WorldCaptureEngine.VoxelEntry> matched = new ArrayList<>();
                List<WorldCaptureEngine.VoxelEntry> unmatched = new ArrayList<>();
                for (WorldCaptureEngine.VoxelEntry v : remaining) {
                    if (v == null) {
                        continue;
                    }
                    int rx = v.x - dx;
                    int ry = v.y - dy;
                    int rz = v.z - dz;
                    boolean inside = wsSize == null
                            || (rx >= 0 && ry >= 0 && rz >= 0
                            && rx < wsSize.getX() && ry < wsSize.getY() && rz < wsSize.getZ());
                    if (inside) {
                        matched.add(v);
                    } else {
                        unmatched.add(v);
                    }
                }
                if (!matched.isEmpty()) {
                    overridesByPath.put(path, matched);
                    remaining = unmatched;
                }
            }
        }
        List<String> appliedOverridePaths = new ArrayList<>();
        Map<String, StructureBuilder.VbsScriptV2> finalScripts = new LinkedHashMap<>();
        Map<String, Integer> appliedOverrideCountByPath = new LinkedHashMap<>();

        for (String path : report.filesChecked) {
            ProjectPersistence.WorkspaceFileRecord ws = project.workspaceFiles.get(path);
            if (ws == null) {
                continue;
            }
            StructureBuilder.VbsScriptV2 after = copyScript(
                    ws.pendingPatch != null && ws.pendingPatch.nextScript != null
                            ? ws.pendingPatch.nextScript
                            : ws.current
            );
            int appliedOverrides = 0;
            List<WorldCaptureEngine.VoxelEntry> fileOverrides = overridesByPath.get(path);
            if (overrideStates && fileOverrides != null && !fileOverrides.isEmpty()) {
                appliedOverrides = WorldCaptureEngine.applyStateOverridesToScript(
                        after,
                        projOrigin,
                        workspaceOrigin(project, ws),
                        workspaceSize(project, ws),
                        fileOverrides,
                        overrideMinPriority
                );
                if (appliedOverrides > 0) {
                    overriddenStates += appliedOverrides;
                    appliedOverridePaths.add(path);
                }
            }
            finalScripts.put(path, after);
            appliedOverrideCountByPath.put(path, appliedOverrides);
        }

        // Re-verify post-override candidate scripts before committing to guarantee equivalence.
        if (overriddenStates > 0) {
            WorldCaptureEngine.EquivalenceReport postReport;
            try {
                postReport = WorldCaptureEngine.verifyProjectEquivalence(
                        project, baseline, candidatePaths, excludePaths, finalScripts);
            } catch (Exception ex) {
                return buildToolError("commit_capture_refactor", "Post-override equivalence verification failed: " + ex.getMessage());
            }
            if (!postReport.equivalent) {
                JsonObject failed = buildToolError("commit_capture_refactor",
                        "Post-override capture equivalence check failed: missing=" + postReport.missing
                                + ", extra=" + postReport.extra
                                + ", block_mismatch=" + postReport.blockMismatch
                                + ", out_of_bounds=" + postReport.outOfBounds);
                failed.addProperty("error_code", "verification_failed");
                JsonObject reportJson = WorldCaptureEngine.toReportJson(postReport);
                for (java.util.Map.Entry<String, JsonElement> entry : reportJson.entrySet()) {
                    failed.add(entry.getKey(), entry.getValue());
                }
                return failed;
            }
        }

        JsonArray committedFiles = new JsonArray();
        int totalWorldOps = 0;
        net.minecraft.server.level.ServerLevel level = player != null && verifyProjectDimension(player, project) == null
                ? P2SGameCompat.serverLevel(player) : null;
        for (String path : report.filesChecked) {
            ProjectPersistence.WorkspaceFileRecord ws = project.workspaceFiles.get(path);
            if (ws == null) {
                continue;
            }
            StructureBuilder.VbsScriptV2 before = copyScript(ws.current);
            StructureBuilder.VbsScriptV2 after = finalScripts.get(path);
            int appliedOverrides = appliedOverrideCountByPath.getOrDefault(path, 0);
            if (ws.pendingPatch != null || appliedOverrides > 0) {
                List<ProjectPersistence.WorldBlockSnapshot> worldBefore = null;
                List<ProjectPersistence.WorldBlockSnapshot> worldAfter = null;
                if (appliedOverrides > 0 && level != null) {
                    StructurePatchEngine.DiffResult overrideDiff = StructurePatchEngine.diffProjectComposite(
                            project, ws.path, workspaceOrigin(project, ws), before, after);
                    if (overrideDiff != null && overrideDiff.forwardOps != null && !overrideDiff.forwardOps.isEmpty()) {
                        worldBefore = StructurePatchEngine.captureWorldSnapshots(level, BlockPos.ZERO, overrideDiff.forwardOps);
                        worldAfter = StructurePatchEngine.toWorldSnapshots(BlockPos.ZERO, overrideDiff.forwardOps);
                        StructurePatchEngine.applyBlockOps(level, BlockPos.ZERO, overrideDiff.forwardOps);
                        totalWorldOps += overrideDiff.forwardOps.size();
                    }
                }
                ProjectPersistence.CommitRecord commit = new ProjectPersistence.CommitRecord();
                commit.revisionBefore = ws.revision == null ? "" : ws.revision;
                commit.revisionAfter = nextRevision();
                commit.beforeScript = before;
                commit.afterScript = after;
                commit.worldBefore = worldBefore;
                commit.worldAfter = worldAfter;
                commit.summary = "refactor:" + path;
                commit.patch = ws.pendingPatch == null ? null : ws.pendingPatch.patch;
                pushCommit(ws.undoStack, commit);
                ws.redoStack.clear();
                ws.current = after;
                ws.revision = commit.revisionAfter;
                ws.pendingPatch = null;
                ws.createdByStage = false;
                addCheckpoint(ws, checkpointLabel, ws.revision);
                committedFiles.add(path);
            }
        }

        String rawPath = ProjectPersistence.normalizeWorkspacePath(
                P2SBackport.isBlank(baseline.rawWorkspacePath) ? WorldCaptureEngine.RAW_CAPTURE_PATH : baseline.rawWorkspacePath);
        boolean removedRaw = false;
        if (removeRaw && !report.filesChecked.contains(rawPath) && project.workspaceFiles.size() > 1) {
            removedRaw = project.workspaceFiles.remove(rawPath) != null;
        }
        if (session != null) {
            if (removedRaw && rawPath.equals(session.selectedWorkspacePath)) {
                session.selectedWorkspacePath = chooseSelectedWorkspacePath(project, "");
            }
            session.runtimeState = RuntimeState.IDLE;
        }
        saveProject(project);

        String overrideTargetPath = appliedOverridePaths.isEmpty()
                ? (overrideOrder.isEmpty() ? "" : overrideOrder.get(0))
                : String.join(", ", appliedOverridePaths);
        JsonObject payload = buildToolSuccess("commit_capture_refactor");
        payload.add("committed_files", committedFiles);
        payload.add("verified_files", WorldCaptureEngine.toReportJson(report).get("files_checked"));
        payload.addProperty("overridden_states", overriddenStates);
        payload.addProperty("override_target_path", overrideTargetPath == null ? "" : overrideTargetPath);
        payload.addProperty("removed_raw", removedRaw);
        payload.addProperty("raw_path", rawPath);
        payload.addProperty("world_ops", totalWorldOps);
        return payload;
    }

    private static List<String> stringArrayArg(JsonObject args, String key) {
        List<String> out = new ArrayList<>();
        if (args == null || key == null || !args.has(key) || !args.get(key).isJsonArray()) {
            return out;
        }
        for (JsonElement element : args.getAsJsonArray(key)) {
            if (element != null && element.isJsonPrimitive()) {
                String value = element.getAsString();
                if (!P2SBackport.isBlank(value)) {
                    out.add(value.trim());
                }
            }
        }
        return out;
    }

    private static int maxPartPriority(ProjectPersistence.WorkspaceFileRecord ws) {
        if (ws == null) {
            return Integer.MIN_VALUE;
        }
        StructureBuilder.VbsScriptV2 eff = ws.pendingPatch != null && ws.pendingPatch.nextScript != null
                ? ws.pendingPatch.nextScript
                : ws.current;
        int maxP = Integer.MIN_VALUE;
        if (eff != null && eff.structures != null) {
            for (StructureBuilder.StructurePart part : eff.structures) {
                if (part != null && part.priority > maxP) {
                    maxP = part.priority;
                }
            }
        }
        return maxP;
    }

    private static int computeStateOverrideMinPriority(ProjectPersistence.ProjectRecord project, List<String> candidates) {
        if (project == null || candidates == null) {
            return 1000;
        }
        int globalMax = Integer.MIN_VALUE;
        for (String path : candidates) {
            int maxP = maxPartPriority(project.workspaceFiles.get(path));
            if (maxP > globalMax) {
                globalMax = maxP;
            }
        }
        return globalMax == Integer.MIN_VALUE ? 1000 : Math.max(1000, globalMax + 10);
    }

    private static List<String> sortedStateOverrideTargets(ProjectPersistence.ProjectRecord project, List<String> candidates) {
        List<String> out = new ArrayList<>();
        if (project == null || candidates == null || candidates.isEmpty()) {
            return out;
        }
        Map<String, Integer> priorities = new LinkedHashMap<>();
        Map<String, Integer> orderIdx = new LinkedHashMap<>();
        for (int i = 0; i < candidates.size(); i++) {
            String path = candidates.get(i);
            if (path == null || !project.workspaceFiles.containsKey(path)) {
                continue;
            }
            if (!priorities.containsKey(path)) {
                out.add(path);
                priorities.put(path, maxPartPriority(project.workspaceFiles.get(path)));
            }
            orderIdx.put(path, i);
        }
        out.sort((a, b) -> {
            int cmp = Integer.compare(priorities.get(b), priorities.get(a));
            if (cmp != 0) {
                return cmp;
            }
            return Integer.compare(orderIdx.get(b), orderIdx.get(a));
        });
        return out;
    }

    private static JsonObject handleSearchBlockIds(JsonElement argsElem) {
        SearchBlockArgs args = parseSearchBlockArgs(argsElem);
        if (args == null || args.query == null || P2SBackport.isBlank(args.query)) {
            return buildToolErrorKey("search_block_ids", "message.p2s.search.missing_query");
        }
        List<String> matches = StructureBuilder.searchBlockIds(args.query, args.limit);
        String closest = StructureBuilder.closestBlockId(args.query);
        JsonObject payload = buildToolSuccess("search_block_ids");
        payload.addProperty("query", args.query);
        payload.addProperty("limit", args.limit);
        JsonArray matchArray = new JsonArray();
        for (String match : matches) {
            matchArray.add(match);
        }
        payload.add("matches", matchArray);
        if (closest != null && !P2SBackport.isBlank(closest)) {
            payload.addProperty("closest", closest);
        }
        if (matches.isEmpty()) {
            addToolWarning(payload, "message.p2s.search.no_matches");
        }
        return payload;
    }

    private static void createWorkspaceFileAction(ServerPlayer player, String payload, boolean fromSelection) {
        ProjectPersistence.ProjectRecord project = currentProject(player, sessions.get(player.getUUID()));
        Session session = sessions.get(player.getUUID());
        if (project == null || session == null) {
            displayMessage(player, "message.p2s.session.no_active_project");
            return;
        }
        JsonObject args = parsePayloadObject(payload);
        String path = ProjectPersistence.normalizeWorkspacePath(getString(args, "path"));
        String type = ProjectPersistence.normalizeWorkspaceType(getString(args, "type"));
        if (P2SBackport.isBlank(path)) {
            displayMessage(player, "message.p2s.workspace.create_requires_path");
            return;
        }
        if (project.workspaceFiles.size() >= MAX_WORKSPACE_FILES) {
            displayMessage(player, "message.p2s.workspace.max_files");
            return;
        }
        if (project.workspaceFiles.containsKey(path)) {
            displayMessage(player, "message.p2s.workspace.path_exists", path);
            return;
        }
        ProjectPersistence.WorkspaceFileRecord workspace = new ProjectPersistence.WorkspaceFileRecord();
        workspace.path = path;
        workspace.name = ProjectPersistence.leafName(path);
        workspace.type = type;
        workspace.current = new StructureBuilder.VbsScriptV2();
        workspace.metadata = new JsonObject();
        if (fromSelection) {
            SelectionManager.Selection selection = SelectionManager.get(player.getUUID());
            if (selection == null || !selection.isComplete()) {
                displayMessage(player, "message.p2s.workspace.create_from_selection_requires_selection");
                return;
            }
            if (!isSelectionWithinProject(selection, project)) {
                displayMessage(player, "message.p2s.workspace.selection_out_of_bounds");
                return;
            }
            workspace.origin = ProjectPersistence.Vec3Data.of(selection.min());
            workspace.size = ProjectPersistence.Vec3Data.of(selection.size());
        }
        project.workspaceFiles.put(path, workspace);
        session.selectedWorkspacePath = path;
        saveProject(project);
        sendSessionSync(player, session);
        sendPatchPreview(player, null);
        displayMessage(player, "message.p2s.workspace.created", path);
    }

    private static void renameWorkspaceFileAction(ServerPlayer player, String payload) {
        ProjectPersistence.ProjectRecord project = currentProject(player, sessions.get(player.getUUID()));
        Session session = sessions.get(player.getUUID());
        if (project == null || session == null) {
            displayMessage(player, "message.p2s.session.no_active_project");
            return;
        }
        JsonObject args = parsePayloadObject(payload);
        String path = ProjectPersistence.normalizeWorkspacePath(getString(args, "path"));
        String newPath = ProjectPersistence.normalizeWorkspacePath(getString(args, "new_path"));
        if (P2SBackport.isBlank(path) || P2SBackport.isBlank(newPath)) {
            displayMessage(player, "message.p2s.workspace.rename_requires_paths");
            return;
        }
        ProjectPersistence.WorkspaceFileRecord workspace = findWorkspace(project, path);
        if (workspace == null) {
            displayMessage(player, "message.p2s.workspace.unknown_path", path);
            return;
        }
        if (!path.equals(newPath) && project.workspaceFiles.containsKey(newPath)) {
            displayMessage(player, "message.p2s.workspace.target_path_exists", newPath);
            return;
        }
        project.workspaceFiles.remove(path);
        workspace.path = newPath;
        workspace.name = ProjectPersistence.leafName(newPath);
        project.workspaceFiles.put(newPath, workspace);
        if (path.equals(session.selectedWorkspacePath)) {
            session.selectedWorkspacePath = newPath;
        }
        saveProject(project);
        sendSessionSync(player, session);
        displayMessage(player, "message.p2s.workspace.renamed", newPath);
    }

    private static void deleteWorkspaceFileAction(ServerPlayer player, String payload) {
        ProjectPersistence.ProjectRecord project = currentProject(player, sessions.get(player.getUUID()));
        Session session = sessions.get(player.getUUID());
        if (project == null || session == null) {
            displayMessage(player, "message.p2s.session.no_active_project");
            return;
        }
        JsonObject args = parsePayloadObject(payload);
        String path = ProjectPersistence.normalizeWorkspacePath(getString(args, "path"));
        if (P2SBackport.isBlank(path)) {
            displayMessage(player, "message.p2s.workspace.delete_requires_path");
            return;
        }
        if (project.workspaceFiles.size() <= 1) {
            displayMessage(player, "message.p2s.workspace.delete_last_forbidden");
            return;
        }
        ProjectPersistence.WorkspaceFileRecord workspace = findWorkspace(project, path);
        if (workspace == null) {
            displayMessage(player, "message.p2s.workspace.unknown_path", path);
            return;
        }
        if (workspace.pendingPatch != null) {
            displayMessage(player, "message.p2s.workspace.delete_pending_forbidden");
            return;
        }
        project.workspaceFiles.remove(path);
        if (path.equals(session.selectedWorkspacePath)) {
            session.selectedWorkspacePath = chooseSelectedWorkspacePath(project, "");
        }
        saveProject(project);
        sendSessionSync(player, session);
        sendPatchPreview(player, null);
        displayMessage(player, "message.p2s.workspace.deleted", path);
    }

    private static void selectWorkspacePath(ServerPlayer player, String payload) {
        Session session = sessions.get(player.getUUID());
        ProjectPersistence.ProjectRecord project = currentProject(player, session);
        if (session == null || project == null) {
            return;
        }
        String path = parsePath(payload);
        if (P2SBackport.isBlank(path)) {
            return;
        }
        if (!project.workspaceFiles.containsKey(path)) {
            displayMessage(player, "message.p2s.workspace.unknown_path", path);
            return;
        }
        session.selectedWorkspacePath = path;
        sendSessionSync(player, session);
        ProjectPersistence.WorkspaceFileRecord workspace = selectedWorkspace(project, session);
        sendPatchPreview(player, workspace != null && workspace.pendingPatch != null ? workspace.pendingPatch.preview : null);
    }

    private static void applyPendingPatch(ServerPlayer player, String path) {
        applyPendingPatchWithReceipt(player, path, "");
    }

    /**
     * Commits the pending patch and returns a receipt. {@code expectedRevision}, when given,
     * must match the pending patch's target revision so a stale approval cannot commit a
     * patch that was re-proposed in the meantime.
     */
    private static JsonObject applyPendingPatchWithReceipt(ServerPlayer player, String path, String expectedRevision) {
        Session session = sessions.get(player.getUUID());
        ProjectPersistence.ProjectRecord project = currentProject(player, session);
        if (session == null || project == null) {
            displayMessage(player, "message.p2s.session.no_active_project");
            return buildToolErrorKey("session_apply_patch", "message.p2s.session.no_active_project");
        }
        String dimError = verifyProjectDimension(player, project);
        if (dimError != null) {
            P2SGameCompat.displayClientMessage(player, P2SGameCompat.literal(dimError), false);
            return buildToolError("session_apply_patch", dimError);
        }
        ProjectPersistence.WorkspaceFileRecord workspace = resolveWorkspace(project, session, path);
        if (workspace == null || workspace.pendingPatch == null) {
            displayMessage(player, "message.p2s.patch.no_pending_patch");
            return buildToolErrorKey("session_apply_patch", "message.p2s.patch.no_pending_patch");
        }
        String pendingRevision = workspace.pendingPatch.revisionAfter == null ? "" : workspace.pendingPatch.revisionAfter;
        if (expectedRevision != null && !P2SBackport.isBlank(expectedRevision) && !expectedRevision.equals(pendingRevision)) {
            JsonObject stale = buildToolError("session_apply_patch", "Pending patch changed since it was reviewed");
            stale.addProperty("error_code", "stale_approval");
            stale.addProperty("pending_revision", pendingRevision);
            return stale;
        }

        StructureBuilder.VbsScriptV2 before = copyScript(workspace.current);
        StructureBuilder.VbsScriptV2 after = copyScript(workspace.pendingPatch.nextScript);
        StructurePatchEngine.DiffResult diff = StructurePatchEngine.diffProjectComposite(project, workspace.path, before, after);
        net.minecraft.server.level.ServerLevel level = P2SGameCompat.serverLevel(player);
        List<ProjectPersistence.WorldBlockSnapshot> worldBefore =
                StructurePatchEngine.captureWorldSnapshots(level, BlockPos.ZERO, diff.forwardOps);
        List<ProjectPersistence.WorldBlockSnapshot> worldAfter =
                StructurePatchEngine.toWorldSnapshots(BlockPos.ZERO, diff.forwardOps);
        StructurePatchEngine.applyBlockOps(level, BlockPos.ZERO, diff.forwardOps);

        ProjectPersistence.CommitRecord commit = new ProjectPersistence.CommitRecord();
        commit.revisionBefore = workspace.pendingPatch.revisionBefore;
        commit.revisionAfter = workspace.pendingPatch.revisionAfter;
        workspace.createdByStage = false;
        commit.beforeScript = before;
        commit.afterScript = after;
        commit.worldBefore = worldBefore;
        commit.worldAfter = worldAfter;
        JsonObject receipt = buildToolSuccess("session_apply_patch");
        if (workspace.pendingPatch.preview != null) {
            addWarnings(receipt, workspace.pendingPatch.preview.warnings);
        }
        commit.summary = workspace.pendingPatch.preview == null ? "patch" : workspace.pendingPatch.preview.summary;
        commit.patch = workspace.pendingPatch.patch;
        pushCommit(workspace.undoStack, commit);
        workspace.redoStack.clear();
        workspace.current = after;
        workspace.revision = workspace.pendingPatch.revisionAfter;
        workspace.pendingPatch = null;
        addCheckpoint(workspace, "apply:" + commit.summary, workspace.revision);
        session.runtimeState = hasAnyPendingPatch(project) ? RuntimeState.AWAITING_CONFIRM : RuntimeState.IDLE;
        saveProject(project);
        sendChatResponseLocalized(player, "message.p2s.patch.applied", true, "committed", commit.summary);
        sendPatchPreview(player, null);
        sendSessionSync(player, session);
        receipt.addProperty("applied", true);
        receipt.addProperty("path", workspace.path == null ? "" : workspace.path);
        receipt.addProperty("summary", commit.summary == null ? "" : commit.summary);
        receipt.addProperty("revision_before", commit.revisionBefore == null ? "" : commit.revisionBefore);
        receipt.addProperty("revision", workspace.revision == null ? "" : workspace.revision);
        receipt.addProperty("block_ops", diff.forwardOps == null ? 0 : diff.forwardOps.size());
        return receipt;
    }

    private static void discardPendingPatch(ServerPlayer player, String payload) {
        discardPendingPatchWithReceipt(player, payload);
    }

    private static JsonObject discardPendingPatchWithReceipt(ServerPlayer player, String payload) {
        Session session = sessions.get(player.getUUID());
        ProjectPersistence.ProjectRecord project = currentProject(player, session);
        if (session == null || project == null) {
            displayMessage(player, "message.p2s.session.no_active_project");
            return buildToolErrorKey("session_discard_patch", "message.p2s.session.no_active_project");
        }
        JsonObject args = parsePayloadObject(payload);
        String path = ProjectPersistence.normalizeWorkspacePath(getString(args, "path"));
        String expectedRevision = getString(args, "expected_revision");
        String reason = getString(args, "reason");
        if (P2SBackport.isBlank(reason) && (payload != null && !P2SBackport.isBlank(payload)) && !payload.trim().startsWith("{")) {
            reason = payload.trim();
        }
        ProjectPersistence.WorkspaceFileRecord workspace = resolveWorkspace(project, session, path);
        if (workspace == null || workspace.pendingPatch == null) {
            displayMessage(player, "message.p2s.patch.no_pending_patch");
            return buildToolErrorKey("session_discard_patch", "message.p2s.patch.no_pending_patch");
        }
        String pendingRevision = workspace.pendingPatch.revisionAfter == null ? "" : workspace.pendingPatch.revisionAfter;
        if (expectedRevision != null && !P2SBackport.isBlank(expectedRevision) && !expectedRevision.equals(pendingRevision)) {
            JsonObject stale = buildToolError("session_discard_patch", "Pending patch changed since it was reviewed");
            stale.addProperty("error_code", "stale_approval");
            stale.addProperty("pending_revision", pendingRevision);
            return stale;
        }
        JsonObject receipt = buildToolSuccess("session_discard_patch");
        if (workspace.pendingPatch.preview != null) {
            addWarnings(receipt, workspace.pendingPatch.preview.warnings);
        }
        String discardedSummary = workspace.pendingPatch.preview == null ? "" : workspace.pendingPatch.preview.summary;
        workspace.pendingPatch = null;
        // A file the agent created and the player rejected before it was ever applied would
        // otherwise stay behind empty.
        boolean removedNewFile = workspace.createdByStage && workspace.undoStack.isEmpty();
        if (removedNewFile) {
            project.workspaceFiles.remove(workspace.path);
            if (workspace.path != null && workspace.path.equals(session.selectedWorkspacePath)) {
                session.selectedWorkspacePath = chooseSelectedWorkspacePath(project, "");
            }
        }
        session.runtimeState = hasAnyPendingPatch(project) ? RuntimeState.AWAITING_CONFIRM : RuntimeState.IDLE;
        saveProject(project);
        sendPatchPreview(player, null);
        sendSessionSync(player, session);
        if (reason == null || P2SBackport.isBlank(reason)) {
            sendChatResponseLocalized(player, "message.p2s.patch.discarded", false, "cancelled");
        } else {
            sendChatResponseLocalized(player, "message.p2s.patch.discarded_with_reason", false, "cancelled", reason);
        }
        receipt.addProperty("discarded", true);
        receipt.addProperty("removed_new_file", removedNewFile);
        receipt.addProperty("path", workspace.path == null ? "" : workspace.path);
        receipt.addProperty("summary", discardedSummary == null ? "" : discardedSummary);
        receipt.addProperty("revision", workspace.revision == null ? "" : workspace.revision);
        return receipt;
    }

    private static void undo(ServerPlayer player, String path) {
        Session session = sessions.get(player.getUUID());
        ProjectPersistence.ProjectRecord project = currentProject(player, session);
        if (session == null || project == null) {
            displayMessage(player, "message.p2s.session.no_active_project");
            return;
        }
        String dimError = verifyProjectDimension(player, project);
        if (dimError != null) {
            P2SGameCompat.displayClientMessage(player, P2SGameCompat.literal(dimError), false);
            return;
        }
        ProjectPersistence.WorkspaceFileRecord workspace = resolveWorkspace(project, session, path);
        if (workspace == null || workspace.undoStack == null || workspace.undoStack.isEmpty()) {
            displayMessage(player, "message.p2s.history.nothing_to_undo");
            return;
        }
        ProjectPersistence.CommitRecord commit = popCommit(workspace.undoStack);
        if (commit == null) {
            displayMessage(player, "message.p2s.history.nothing_to_undo");
            return;
        }
        net.minecraft.server.level.ServerLevel level = P2SGameCompat.serverLevel(player);
        List<PatchModels.BlockOp> restoreOps = StructurePatchEngine.computeCompositeRestoreOps(
                project, workspace.path, copyScript(workspace.current), copyScript(commit.beforeScript), commit.worldBefore);
        commit.worldAfter = StructurePatchEngine.captureWorldSnapshots(level, BlockPos.ZERO, restoreOps);
        StructurePatchEngine.applyBlockOps(level, BlockPos.ZERO, restoreOps);
        workspace.current = copyScript(commit.beforeScript);
        workspace.revision = commit.revisionBefore;
        pushCommit(workspace.redoStack, commit);
        workspace.pendingPatch = null;
        session.runtimeState = hasAnyPendingPatch(project) ? RuntimeState.AWAITING_CONFIRM : RuntimeState.IDLE;
        addCheckpoint(workspace, "undo:" + safeSummary(commit.summary), workspace.revision);
        saveProject(project);
        sendPatchPreview(player, null);
        sendSessionSync(player, session);
        displayMessage(player, "message.p2s.history.undo_applied", safeSummary(commit.summary));
    }

    private static void redo(ServerPlayer player, String path) {
        Session session = sessions.get(player.getUUID());
        ProjectPersistence.ProjectRecord project = currentProject(player, session);
        if (session == null || project == null) {
            displayMessage(player, "message.p2s.session.no_active_project");
            return;
        }
        String dimError = verifyProjectDimension(player, project);
        if (dimError != null) {
            P2SGameCompat.displayClientMessage(player, P2SGameCompat.literal(dimError), false);
            return;
        }
        ProjectPersistence.WorkspaceFileRecord workspace = resolveWorkspace(project, session, path);
        if (workspace == null || workspace.redoStack == null || workspace.redoStack.isEmpty()) {
            displayMessage(player, "message.p2s.history.nothing_to_redo");
            return;
        }
        ProjectPersistence.CommitRecord commit = popCommit(workspace.redoStack);
        if (commit == null) {
            displayMessage(player, "message.p2s.history.nothing_to_redo");
            return;
        }
        net.minecraft.server.level.ServerLevel level = P2SGameCompat.serverLevel(player);
        List<PatchModels.BlockOp> redoOps = StructurePatchEngine.computeCompositeRestoreOps(
                project, workspace.path, copyScript(workspace.current), copyScript(commit.afterScript), commit.worldAfter);
        commit.worldBefore = StructurePatchEngine.captureWorldSnapshots(level, BlockPos.ZERO, redoOps);
        StructurePatchEngine.applyBlockOps(level, BlockPos.ZERO, redoOps);
        workspace.current = copyScript(commit.afterScript);
        workspace.revision = commit.revisionAfter;
        pushCommit(workspace.undoStack, commit);
        workspace.pendingPatch = null;
        session.runtimeState = hasAnyPendingPatch(project) ? RuntimeState.AWAITING_CONFIRM : RuntimeState.IDLE;
        addCheckpoint(workspace, "redo:" + safeSummary(commit.summary), workspace.revision);
        saveProject(project);
        sendPatchPreview(player, null);
        sendSessionSync(player, session);
        displayMessage(player, "message.p2s.history.redo_applied", safeSummary(commit.summary));
    }

    private static void createCheckpoint(ServerPlayer player, String payload) {
        Session session = sessions.get(player.getUUID());
        ProjectPersistence.ProjectRecord project = currentProject(player, session);
        if (session == null || project == null) {
            displayMessage(player, "message.p2s.session.no_active_project");
            return;
        }
        JsonObject args = parsePayloadObject(payload);
        String path = ProjectPersistence.normalizeWorkspacePath(getString(args, "path"));
        String label = getString(args, "label");
        ProjectPersistence.WorkspaceFileRecord workspace = resolveWorkspace(project, session, path);
        if (workspace == null) {
            displayMessage(player, "message.p2s.workspace.not_found");
            return;
        }
        addCheckpoint(workspace, P2SBackport.isBlank(label) ? "manual" : label, workspace.revision);
        saveProject(project);
        sendSessionSync(player, session);
        displayMessage(player, "message.p2s.checkpoint.created");
    }

    private static void renameCheckpoint(ServerPlayer player, String payload) {
        Session session = sessions.get(player.getUUID());
        ProjectPersistence.ProjectRecord project = currentProject(player, session);
        if (session == null || project == null) {
            displayMessage(player, "message.p2s.session.no_active_project");
            return;
        }
        JsonObject args = parsePayloadObject(payload);
        String path = ProjectPersistence.normalizeWorkspacePath(getString(args, "path"));
        String checkpointId = getString(args, "checkpoint_id");
        String label = getString(args, "label");
        if (P2SBackport.isBlank(label)) {
            displayMessage(player, "message.p2s.checkpoint.rename_requires_label");
            return;
        }
        ProjectPersistence.WorkspaceFileRecord workspace = resolveWorkspace(project, session, path);
        if (workspace == null || workspace.checkpoints == null || workspace.checkpoints.isEmpty()) {
            displayMessage(player, "message.p2s.checkpoint.none_available");
            return;
        }
        ProjectPersistence.CheckpointRecord checkpoint = findCheckpoint(workspace, checkpointId);
        if (checkpoint == null) {
            displayMessage(player, "message.p2s.checkpoint.not_found");
            return;
        }
        checkpoint.label = label.trim();
        saveProject(project);
        sendSessionSync(player, session);
        displayMessage(player, "message.p2s.checkpoint.renamed", checkpoint.label);
    }

    private static void rollbackCheckpoint(ServerPlayer player, String payload) {
        Session session = sessions.get(player.getUUID());
        ProjectPersistence.ProjectRecord project = currentProject(player, session);
        if (session == null || project == null) {
            displayMessage(player, "message.p2s.session.no_active_project");
            return;
        }
        String dimError = verifyProjectDimension(player, project);
        if (dimError != null) {
            P2SGameCompat.displayClientMessage(player, P2SGameCompat.literal(dimError), false);
            return;
        }
        JsonObject args = parsePayloadObject(payload);
        String path = ProjectPersistence.normalizeWorkspacePath(getString(args, "path"));
        String checkpointId = getString(args, "checkpoint_id");
        ProjectPersistence.WorkspaceFileRecord workspace = resolveWorkspace(project, session, path);
        if (workspace == null || workspace.checkpoints == null || workspace.checkpoints.isEmpty()) {
            displayMessage(player, "message.p2s.checkpoint.none_available");
            return;
        }
        ProjectPersistence.CheckpointRecord checkpoint = findCheckpoint(workspace, checkpointId);
        if (checkpoint == null || checkpoint.script == null) {
            displayMessage(player, "message.p2s.checkpoint.not_found");
            return;
        }
        StructureBuilder.VbsScriptV2 before = copyScript(workspace.current);
        StructureBuilder.VbsScriptV2 after = copyScript(checkpoint.script);
        StructurePatchEngine.DiffResult diff = StructurePatchEngine.diffProjectComposite(project, workspace.path, before, after);
        net.minecraft.server.level.ServerLevel level = P2SGameCompat.serverLevel(player);
        List<ProjectPersistence.WorldBlockSnapshot> worldBefore =
                StructurePatchEngine.captureWorldSnapshots(level, BlockPos.ZERO, diff.forwardOps);
        List<ProjectPersistence.WorldBlockSnapshot> worldAfter =
                StructurePatchEngine.toWorldSnapshots(BlockPos.ZERO, diff.forwardOps);
        StructurePatchEngine.applyBlockOps(level, BlockPos.ZERO, diff.forwardOps);
        ProjectPersistence.CommitRecord commit = new ProjectPersistence.CommitRecord();
        commit.revisionBefore = workspace.revision;
        commit.revisionAfter = checkpoint.revision == null || P2SBackport.isBlank(checkpoint.revision) ? nextRevision() : checkpoint.revision;
        commit.beforeScript = before;
        commit.afterScript = after;
        commit.worldBefore = worldBefore;
        commit.worldAfter = worldAfter;
        commit.summary = "rollback:" + (checkpoint.label == null ? checkpoint.id : checkpoint.label);
        pushCommit(workspace.undoStack, commit);
        workspace.redoStack.clear();
        workspace.pendingPatch = null;
        workspace.current = after;
        workspace.revision = commit.revisionAfter;
        session.runtimeState = hasAnyPendingPatch(project) ? RuntimeState.AWAITING_CONFIRM : RuntimeState.IDLE;
        addCheckpoint(workspace, commit.summary, workspace.revision);
        saveProject(project);
        sendPatchPreview(player, null);
        sendSessionSync(player, session);
        displayMessage(player, "message.p2s.checkpoint.rolled_back", checkpoint.id);
    }

    private static ProjectPersistence.CheckpointRecord findCheckpoint(ProjectPersistence.WorkspaceFileRecord workspace, String checkpointId) {
        if (workspace == null || workspace.checkpoints == null || workspace.checkpoints.isEmpty()) {
            return null;
        }
        if (checkpointId == null || P2SBackport.isBlank(checkpointId)) {
            return workspace.checkpoints.get(workspace.checkpoints.size() - 1);
        }
        String target = checkpointId.trim();
        for (ProjectPersistence.CheckpointRecord checkpoint : workspace.checkpoints) {
            if (checkpoint != null && target.equals(checkpoint.id)) {
                return checkpoint;
            }
        }
        return null;
    }

    private static void addCheckpoint(ProjectPersistence.WorkspaceFileRecord workspace, String label, String revision) {
        if (workspace == null) {
            return;
        }
        if (workspace.checkpoints == null) {
            workspace.checkpoints = new ArrayList<>();
        }
        ProjectPersistence.CheckpointRecord checkpoint = new ProjectPersistence.CheckpointRecord();
        checkpoint.id = "cp-" + Long.toString(System.currentTimeMillis(), 36) + "-" + CHECKPOINT_COUNTER.incrementAndGet();
        checkpoint.label = label == null ? "checkpoint" : label.trim();
        checkpoint.revision = revision == null ? "" : revision;
        checkpoint.script = copyScript(workspace.current);
        checkpoint.createdAt = System.currentTimeMillis();
        workspace.checkpoints.add(checkpoint);
        while (workspace.checkpoints.size() > MAX_CHECKPOINTS) {
            workspace.checkpoints.remove(0);
        }
    }

    private static JsonObject buildProjectPayload(ProjectPersistence.ProjectRecord project) {
        JsonObject obj = new JsonObject();
        obj.addProperty("id", project.id == null ? "" : project.id);
        obj.addProperty("name", project.name == null ? "" : project.name);
        obj.addProperty("description", project.description == null ? "" : project.description);
        obj.addProperty("dimension", project.dimension == null ? "" : project.dimension);
        obj.addProperty("created_at", project.createdAt);
        obj.addProperty("updated_at", project.updatedAt);
        JsonObject origin = new JsonObject();
        origin.addProperty("x", project.boundsOrigin == null ? 0 : project.boundsOrigin.x);
        origin.addProperty("y", project.boundsOrigin == null ? 0 : project.boundsOrigin.y);
        origin.addProperty("z", project.boundsOrigin == null ? 0 : project.boundsOrigin.z);
        obj.add("bounds_origin", origin);
        JsonObject size = new JsonObject();
        size.addProperty("x", project.boundsSize == null ? 0 : project.boundsSize.x);
        size.addProperty("y", project.boundsSize == null ? 0 : project.boundsSize.y);
        size.addProperty("z", project.boundsSize == null ? 0 : project.boundsSize.z);
        obj.add("bounds_size", size);
        obj.addProperty("has_capture_baseline", ProjectPersistence.hasBaseline(project.id));
        obj.add("metadata", project.metadata == null ? new JsonObject() : project.metadata.deepCopy());
        return obj;
    }

    private static JsonArray buildWorkspaceSummaryArray(ProjectPersistence.ProjectRecord project) {
        JsonArray arr = new JsonArray();
        if (project == null || project.workspaceFiles == null) {
            return arr;
        }
        for (ProjectPersistence.WorkspaceFileRecord workspace : project.workspaceFiles.values()) {
            if (workspace != null) {
                arr.add(buildWorkspaceSummaryItem(workspace));
            }
        }
        return arr;
    }

    private static JsonObject buildWorkspaceSummaryItem(ProjectPersistence.WorkspaceFileRecord workspace) {
        JsonObject item = new JsonObject();
        item.addProperty("path", workspace.path == null ? "" : workspace.path);
        item.addProperty("name", workspace.name == null ? "" : workspace.name);
        item.addProperty("type", workspace.type == null ? "" : workspace.type);
        item.addProperty("areaTag", workspace.areaTag == null ? "" : workspace.areaTag);
        item.addProperty("summary", workspace.summary == null ? "" : workspace.summary);
        item.addProperty("revision", workspace.revision == null ? "" : workspace.revision);
        boolean hasPending = workspace.pendingPatch != null;
        item.addProperty("hasPendingPatch", hasPending);
        item.addProperty("pendingRevision", hasPending && workspace.pendingPatch.revisionAfter != null
                ? workspace.pendingPatch.revisionAfter : "");
        item.addProperty("pendingChangedBlocks", hasPending && workspace.pendingPatch.preview != null ? workspace.pendingPatch.preview.changedBlocks : 0);
        boolean hasSize = workspace.size != null;
        item.addProperty("hasSize", hasSize);
        item.addProperty("sizeX", hasSize ? workspace.size.x : 0);
        item.addProperty("sizeY", hasSize ? workspace.size.y : 0);
        item.addProperty("sizeZ", hasSize ? workspace.size.z : 0);
        item.addProperty("originX", workspace.origin == null ? 0 : workspace.origin.x);
        item.addProperty("originY", workspace.origin == null ? 0 : workspace.origin.y);
        item.addProperty("originZ", workspace.origin == null ? 0 : workspace.origin.z);
        return item;
    }

    private static JsonObject buildWorkspaceStatePayload(ProjectPersistence.ProjectRecord project, ProjectPersistence.WorkspaceFileRecord workspace, boolean committedOnly) {
        JsonObject payload = new JsonObject();
        payload.addProperty("path", workspace.path == null ? "" : workspace.path);
        payload.addProperty("name", workspace.name == null ? "" : workspace.name);
        payload.addProperty("format", "toml");
        if (workspace.origin != null) {
            JsonObject origin = new JsonObject();
            origin.addProperty("x", workspace.origin.x);
            origin.addProperty("y", workspace.origin.y);
            origin.addProperty("z", workspace.origin.z);
            payload.add("origin", origin);
        }
        if (workspace.size != null) {
            JsonObject size = new JsonObject();
            size.addProperty("x", workspace.size.x);
            size.addProperty("y", workspace.size.y);
            size.addProperty("z", workspace.size.z);
            payload.add("size", size);
        }
        StructureBuilder.VbsScriptV2 effective = committedOnly || workspace.pendingPatch == null || workspace.pendingPatch.nextScript == null
                ? workspace.current
                : workspace.pendingPatch.nextScript;
        String workspaceToml = "";
        try {
            workspaceToml = WorkspaceTomlCodec.write(WorkspaceTomlCodec.fromWorkspace(workspace, effective));
        } catch (Exception ignored) {
        }
        if (workspaceToml.length() <= MAX_TOOL_JSON_CHARS) {
            payload.addProperty("workspace_toml", workspaceToml);
        } else {
            payload.addProperty("truncated", true);
            payload.addProperty("workspace_toml", workspaceToml.substring(0, MAX_TOOL_JSON_CHARS));
        }
        return payload;
    }

    private static String buildProjectSummaryText(ProjectPersistence.ProjectRecord project) {
        if (project == null) {
            return "";
        }
        int workspaceCount = project.workspaceFiles == null ? 0 : project.workspaceFiles.size();
        int pendingCount = 0;
        if (project.workspaceFiles != null) {
            for (ProjectPersistence.WorkspaceFileRecord workspace : project.workspaceFiles.values()) {
                if (workspace != null && workspace.pendingPatch != null) {
                    pendingCount++;
                }
            }
        }
        String summary = "Project " + (project.name == null ? "" : project.name) + " with " + workspaceCount + " workspace files";
        if (pendingCount > 0) {
            summary += ", " + pendingCount + " pending patches";
        }
        return summary;
    }

    private static ProjectPersistence.ProjectRecord currentProject(ServerPlayer player, Session session) {
        String projectId = session != null && session.projectId != null && !P2SBackport.isBlank(session.projectId)
                ? session.projectId
                : currentProjectIds.getOrDefault(player.getUUID(), "");
        return P2SBackport.isBlank(projectId) ? null : loadProject(projectId);
    }

    private static ProjectPersistence.ProjectRecord loadProject(String projectId) {
        if (projectId == null || P2SBackport.isBlank(projectId)) {
            return null;
        }
        ProjectPersistence.ProjectRecord cached = loadedProjects.get(projectId);
        if (cached != null) {
            return cached;
        }
        ProjectPersistence.ProjectRecord loaded = ProjectPersistence.loadProject(projectId);
        if (loaded != null) {
            loadedProjects.put(projectId, loaded);
        }
        return loaded;
    }

    private static void saveProject(ProjectPersistence.ProjectRecord project) {
        if (project == null || project.id == null || P2SBackport.isBlank(project.id)) {
            return;
        }
        loadedProjects.put(project.id, project);
        ProjectPersistence.saveProject(project);
    }

    private static ProjectPersistence.WorkspaceFileRecord findWorkspace(ProjectPersistence.ProjectRecord project, String path) {
        if (project == null || project.workspaceFiles == null) {
            return null;
        }
        return project.workspaceFiles.get(ProjectPersistence.normalizeWorkspacePath(path));
    }

    private static ProjectPersistence.WorkspaceFileRecord selectedWorkspace(ProjectPersistence.ProjectRecord project, Session session) {
        if (project == null || session == null) {
            return null;
        }
        session.selectedWorkspacePath = chooseSelectedWorkspacePath(project, session.selectedWorkspacePath);
        return findWorkspace(project, session.selectedWorkspacePath);
    }

    private static ProjectPersistence.WorkspaceFileRecord resolveWorkspace(ProjectPersistence.ProjectRecord project, Session session, String path) {
        String candidate = ProjectPersistence.normalizeWorkspacePath(path);
        if (P2SBackport.isBlank(candidate) && session != null) {
            candidate = ProjectPersistence.normalizeWorkspacePath(session.selectedWorkspacePath);
        }
        if (P2SBackport.isBlank(candidate)) {
            return null;
        }
        if (session != null) {
            session.selectedWorkspacePath = candidate;
        }
        return findWorkspace(project, candidate);
    }

    private static String chooseSelectedWorkspacePath(ProjectPersistence.ProjectRecord project, String preferred) {
        String normalized = ProjectPersistence.normalizeWorkspacePath(preferred);
        if (project != null && project.workspaceFiles != null && !P2SBackport.isBlank(normalized) && project.workspaceFiles.containsKey(normalized)) {
            return normalized;
        }
        return "";
    }

    private static BlockPos workspaceOrigin(ProjectPersistence.ProjectRecord project, ProjectPersistence.WorkspaceFileRecord workspace) {
        if (workspace != null && workspace.origin != null) {
            return workspace.origin.toBlockPos();
        }
        if (project != null && project.boundsOrigin != null) {
            return project.boundsOrigin.toBlockPos();
        }
        return BlockPos.ZERO;
    }

    private static Vec3i workspaceSize(ProjectPersistence.ProjectRecord project, ProjectPersistence.WorkspaceFileRecord workspace) {
        if (workspace != null && workspace.size != null) {
            return workspace.size.toVec3i();
        }
        if (project != null && project.boundsSize != null) {
            return project.boundsSize.toVec3i();
        }
        return null;
    }

    private static boolean isSelectionWithinProject(SelectionManager.Selection selection, ProjectPersistence.ProjectRecord project) {
        if (selection == null || !selection.isComplete() || project == null || project.boundsOrigin == null || project.boundsSize == null) {
            return false;
        }
        BlockPos selectionMin = selection.min();
        BlockPos selectionMax = selection.max();
        BlockPos projectMin = project.boundsOrigin.toBlockPos();
        BlockPos projectMax = new BlockPos(
                projectMin.getX() + project.boundsSize.x - 1,
                projectMin.getY() + project.boundsSize.y - 1,
                projectMin.getZ() + project.boundsSize.z - 1
        );
        return selectionMin.getX() >= projectMin.getX()
                && selectionMin.getY() >= projectMin.getY()
                && selectionMin.getZ() >= projectMin.getZ()
                && selectionMax.getX() <= projectMax.getX()
                && selectionMax.getY() <= projectMax.getY()
                && selectionMax.getZ() <= projectMax.getZ();
    }

    private static void pushCommit(List<ProjectPersistence.CommitRecord> stack, ProjectPersistence.CommitRecord commit) {
        if (stack == null || commit == null) {
            return;
        }
        stack.add(commit);
    }

    private static ProjectPersistence.CommitRecord popCommit(List<ProjectPersistence.CommitRecord> stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        return stack.remove(stack.size() - 1);
    }

    private static String safeSummary(String summary) {
        return summary == null || P2SBackport.isBlank(summary) ? "patch" : summary;
    }

    private static JsonObject normalizeArgsObject(JsonElement argsElem) {
        if (argsElem == null || argsElem.isJsonNull()) {
            return new JsonObject();
        }
        try {
            JsonElement parsed = argsElem;
            if (argsElem.isJsonPrimitive() && argsElem.getAsJsonPrimitive().isString()) {
                String raw = argsElem.getAsString();
                if (raw == null || P2SBackport.isBlank(raw)) {
                    return new JsonObject();
                }
                parsed = P2SJson.parse(raw);
            }
            return parsed != null && parsed.isJsonObject() ? parsed.getAsJsonObject() : new JsonObject();
        } catch (Exception ignored) {
            return new JsonObject();
        }
    }

    private static JsonObject parsePayloadObject(String payload) {
        if (payload == null || P2SBackport.isBlank(payload)) {
            return new JsonObject();
        }
        try {
            return P2SJson.parse(payload).getAsJsonObject();
        } catch (Exception ignored) {
            return new JsonObject();
        }
    }

    private static String parsePath(String payload) {
        if (payload == null || P2SBackport.isBlank(payload)) {
            return "";
        }
        try {
            JsonObject obj = P2SJson.parse(payload).getAsJsonObject();
            return ProjectPersistence.normalizeWorkspacePath(getString(obj, "path"));
        } catch (Exception ignored) {
            return ProjectPersistence.normalizeWorkspacePath(payload.trim());
        }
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


    private static Integer getInt(JsonObject obj, String key) {
        if (obj == null || key == null || !obj.has(key) || !obj.get(key).isJsonPrimitive()) {
            return null;
        }
        try {
            return obj.get(key).getAsInt();
        } catch (Exception ignored) {
            return null;
        }
    }

    private static Boolean getBoolean(JsonObject obj, String key) {
        if (obj == null || key == null || !obj.has(key) || !obj.get(key).isJsonPrimitive()) {
            return null;
        }
        try {
            return obj.get(key).getAsBoolean();
        } catch (Exception ignored) {
            return null;
        }
    }

    private static PatchRuntimeSettings runtimeSettings(JsonObject args) {
        JsonObject settings = args != null && args.has("runtime_settings") && args.get("runtime_settings").isJsonObject()
                ? args.getAsJsonObject("runtime_settings")
                : null;
        Integer maxPatchOps = getInt(settings, "maxPatchOps");
        Integer maxBlocksPerCommit = getInt(settings, "maxBlocksPerCommit");
        Boolean confirmRequired = getBoolean(settings, "confirmRequired");
        Integer riskAutoApplyThreshold = getInt(settings, "riskAutoApplyThreshold");
        int effectiveMaxPatchOps = maxPatchOps == null || maxPatchOps <= 0
                ? P2SDefaults.DEFAULT_MAX_PATCH_OPS
                : Math.min(maxPatchOps, P2SDefaults.MAX_SERVER_PATCH_OPS);
        int effectiveMaxBlocks = maxBlocksPerCommit == null || maxBlocksPerCommit <= 0
                ? P2SDefaults.DEFAULT_MAX_BLOCKS_PER_COMMIT
                : Math.min(maxBlocksPerCommit, P2SDefaults.MAX_SERVER_BLOCKS_PER_COMMIT);
        return new PatchRuntimeSettings(
                effectiveMaxPatchOps,
                effectiveMaxBlocks,
                confirmRequired == null ? P2SDefaults.DEFAULT_CONFIRM_REQUIRED : confirmRequired,
                riskAutoApplyThreshold == null || riskAutoApplyThreshold < -1 ? P2SDefaults.DEFAULT_RISK_AUTO_APPLY_THRESHOLD : riskAutoApplyThreshold
        );
    }

    private static PatchModels.StructurePatch parsePatchArguments(JsonElement argsElem) {
        if (argsElem == null || argsElem.isJsonNull()) {
            return null;
        }
        try {
            JsonObject obj = normalizeArgsObject(argsElem);
            String patchToml = getString(obj, "patch_toml");
            if (P2SBackport.isBlank(patchToml)) {
                return null;
            }
            PatchModels.StructurePatch patch = PatchTomlCodec.parse(patchToml);
            normalizePatch(patch);
            return patch;
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed to parse patch arguments: {}", e.getMessage());
            return null;
        }
    }

    private static SearchBlockArgs parseSearchBlockArgs(JsonElement argsElem) {
        if (argsElem == null || argsElem.isJsonNull()) {
            return null;
        }
        try {
            JsonElement parsed = argsElem;
            if (argsElem.isJsonPrimitive() && argsElem.getAsJsonPrimitive().isString()) {
                String raw = argsElem.getAsString();
                if (raw == null || P2SBackport.isBlank(raw)) {
                    return null;
                }
                parsed = P2SJson.parse(raw);
            }
            if (!parsed.isJsonObject()) {
                return null;
            }
            JsonObject obj = parsed.getAsJsonObject();
            String query = obj.has("query") && obj.get("query").isJsonPrimitive() ? obj.get("query").getAsString() : "";
            int limit = obj.has("limit") && obj.get("limit").isJsonPrimitive() ? obj.get("limit").getAsInt() : 10;
            if (limit <= 0) {
                limit = 10;
            }
            if (limit > 50) {
                limit = 50;
            }
            return new SearchBlockArgs(query, limit);
        } catch (Exception e) {
            P2SMod.LOGGER.warn("Failed to parse search_block_ids arguments: {}", e.getMessage());
            return null;
        }
    }

    private static ReadWorkspaceArgs parseReadWorkspaceArgs(JsonElement argsElem) {
        JsonObject obj = normalizeArgsObject(argsElem);
        boolean committed = !obj.has("committed") || !obj.get("committed").isJsonPrimitive() || obj.get("committed").getAsBoolean();
        String path = ProjectPersistence.normalizeWorkspacePath(getString(obj, "path"));
        return new ReadWorkspaceArgs(committed, path);
    }

    private static void normalizePatch(PatchModels.StructurePatch patch) {
        if (patch == null) {
            return;
        }
        if (patch.baseRevision == null) {
            patch.baseRevision = "";
        }
        if (patch.intent == null) {
            patch.intent = "";
        }
        if (patch.messageToUser == null) {
            patch.messageToUser = "";
        }
        if (patch.operations == null) {
            patch.operations = new ArrayList<>();
        }
    }

    private static PatchModels.StructurePatch mergePatches(PatchModels.StructurePatch existing, PatchModels.StructurePatch incoming, String baseRevision) {
        PatchModels.StructurePatch merged = new PatchModels.StructurePatch();
        merged.baseRevision = baseRevision == null ? "" : baseRevision;
        merged.intent = incoming == null || incoming.intent == null ? "" : incoming.intent;
        merged.messageToUser = incoming == null || incoming.messageToUser == null ? "" : incoming.messageToUser;
        merged.operations = new ArrayList<>();
        if (existing != null && existing.operations != null) {
            merged.operations.addAll(existing.operations);
        }
        if (incoming != null && incoming.operations != null) {
            merged.operations.addAll(incoming.operations);
        }
        return merged;
    }

    private static boolean requiresConfirm(int changedBlocks, PatchRuntimeSettings settings) {
        if (settings == null || !settings.confirmRequired()) {
            return false;
        }
        int threshold = Math.max(0, settings.riskAutoApplyThreshold());
        return changedBlocks > threshold;
    }

    private static PatchModels.Preview buildPatchPreview(
            PatchModels.StructurePatch patch,
            PatchModels.ValidationResult validation,
            StructurePatchEngine.DiffResult diff,
            String revisionBefore
    ) {
        PatchModels.Preview preview = new PatchModels.Preview();
        preview.changedBlocks = validation == null ? 0 : validation.estimatedChangedBlocks;
        preview.riskLevel = validation == null || validation.riskLevel == null ? "low" : validation.riskLevel;
        if (validation != null && validation.warnings != null) {
            preview.warnings.addAll(validation.warnings);
        }

        String summary = validation == null ? "Patch prepared" : validation.summary;
        if (summary == null || P2SBackport.isBlank(summary)) {
            int opCount = patch == null || patch.operations == null ? 0 : patch.operations.size();
            summary = "Patch prepared with " + opCount + " operation" + (opCount == 1 ? "" : "s");
        }
        if (revisionBefore != null && !P2SBackport.isBlank(revisionBefore)) {
            summary = summary + " @ " + revisionBefore;
        }
        preview.summary = truncateText(summary, MAX_PREVIEW_SUMMARY_CHARS);

        StringBuilder detail = new StringBuilder();
        if (patch != null && patch.intent != null && !P2SBackport.isBlank(patch.intent)) {
            detail.append("Intent: ").append(patch.intent.trim()).append('\n');
        }
        if (patch != null && patch.messageToUser != null && !P2SBackport.isBlank(patch.messageToUser)) {
            detail.append("Message: ").append(patch.messageToUser.trim()).append('\n');
        }
        detail.append("Changed blocks: ").append(preview.changedBlocks).append('\n');
        detail.append("Risk: ").append(preview.riskLevel).append('\n');
        if (!preview.warnings.isEmpty()) {
            detail.append("Warnings:").append('\n');
            int warningLines = 0;
            for (String warning : preview.warnings) {
                if (warning == null || P2SBackport.isBlank(warning)) {
                    continue;
                }
                detail.append("- ").append(warning.trim()).append('\n');
                warningLines++;
                if (warningLines >= MAX_PREVIEW_WARNING_LINES) {
                    break;
                }
            }
        }
        if (patch != null && patch.operations != null && !patch.operations.isEmpty()) {
            detail.append("Operations:").append('\n');
            int lines = 0;
            for (PatchModels.PatchOperation op : patch.operations) {
                if (lines >= MAX_PREVIEW_OPERATION_LINES) {
                    detail.append("- ...").append('\n');
                    break;
                }
                detail.append("- ").append(formatPatchOperation(op)).append('\n');
                lines++;
            }
        }
        preview.detail = truncateText(detail.toString().trim(), MAX_PREVIEW_DETAIL_CHARS);
        return preview;
    }

    private static String formatPatchOperation(PatchModels.PatchOperation op) {
        if (op == null) {
            return "unknown";
        }
        String action = op.op == null ? "unknown" : op.op;
        String part = op.part == null || P2SBackport.isBlank(op.part) ? "" : (" part=" + op.part.trim());
        int count = 0;
        if (op.actionsAdd != null) count += op.actionsAdd.size();
        if (op.oldActions != null) count += op.oldActions.size();
        if (op.newActions != null) count += op.newActions.size();
        if (op.entries != null) count += op.entries.size();
        String suffix = count > 0 ? (" items=" + count) : "";
        return action + part + suffix;
    }

    private static String truncateText(String text, int maxChars) {
        if (text == null) {
            return "";
        }
        if (maxChars <= 0 || text.length() <= maxChars) {
            return text;
        }
        if (maxChars <= 3) {
            return text.substring(0, maxChars);
        }
        return text.substring(0, maxChars - 3) + "...";
    }

    private static int countParts(StructureBuilder.VbsScriptV2 script) {
        return script == null || script.structures == null ? 0 : script.structures.size();
    }

    public static String buildAreaConstraint(Vec3i size) {
        if (size == null) {
            return "Use relative coordinates from (0,0,0) for all structure actions.";
        }
        int maxX = Math.max(0, size.getX() - 1);
        int maxY = Math.max(0, size.getY() - 1);
        int maxZ = Math.max(0, size.getZ() - 1);
        return "Build strictly within the selected area using relative coordinates from (0,0,0). "
                + "Valid ranges are x=0.." + maxX
                + ", y=0.." + maxY
                + ", z=0.." + maxZ
                + ". Do not generate or reference blocks outside these bounds.";
    }

    private static String buildStructureSummary(StructureBuilder.VbsScriptV2 script) {
        if (script == null || script.structures == null || script.structures.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        List<StructureBuilder.StructurePart> parts = new ArrayList<>(script.structures);
        parts.sort(Comparator.comparingInt(part -> part == null ? Integer.MAX_VALUE : part.priority));
        int emitted = 0;
        for (StructureBuilder.StructurePart part : parts) {
            if (part == null || part.name == null || P2SBackport.isBlank(part.name)) {
                continue;
            }
            if (emitted > 0) {
                sb.append('\n');
            }
            sb.append(part.name.trim());
            sb.append(" (p=").append(part.priority).append(')');
            int actions = part.actions == null ? 0 : part.actions.size();
            sb.append(": ").append(actions).append(" action").append(actions == 1 ? "" : "s");
            if (part.actions != null && !part.actions.isEmpty()) {
                Map<String, String> palette = script.palette == null ? P2SBackport.mapOf() : script.palette;
                int previewActions = 0;
                for (StructureBuilder.VbsAction action : part.actions) {
                    String actionSummary = formatActionSummary(action, palette);
                    if (actionSummary == null || P2SBackport.isBlank(actionSummary)) {
                        continue;
                    }
                    if (sb.length() < MAX_SUMMARY_CHARS) {
                        sb.append("\n  - ").append(actionSummary);
                    }
                    previewActions++;
                    if (previewActions >= 4) {
                        break;
                    }
                }
                if (part.actions.size() > 4) {
                    sb.append("\n  - ...");
                }
            }
            emitted++;
            if (emitted >= 20 || sb.length() >= MAX_SUMMARY_CHARS) {
                break;
            }
        }
        return truncateText(sb.toString(), MAX_SUMMARY_CHARS);
    }

    private static String formatActionSummary(StructureBuilder.VbsAction action, Map<String, String> palette) {
        if (action == null) {
            return "";
        }
        String type = action.type == null ? "action" : action.type.trim().toLowerCase();
        String block = formatBlock(action.block, palette);
        switch (type) {
            case "box":
            {

                String mode = action.mode == null || P2SBackport.isBlank(action.mode) ? "solid" : action.mode.trim();
                return "box[" + mode + "] " + block + " " + formatRange(action.from, action.to);
                        }
            case "plane":
            {

                String axis = action.axis == null || P2SBackport.isBlank(action.axis) ? "?" : action.axis.trim();
                String mode = action.mode == null || P2SBackport.isBlank(action.mode) ? "solid" : action.mode.trim();
                return "plane[" + axis + ":" + mode + "] " + block + " " + formatRange(action.from, action.to);
                        }
            case "line":
                return "line " + block + " " + formatRange(action.from, action.to);
            case "points":
                return "points " + block + " " + formatAt(action.at);
            default:
                return type + " " + block;
        }
    }

    private static String formatBlock(String block, Map<String, String> palette) {
        if (block == null || P2SBackport.isBlank(block)) {
            return "?";
        }
        String value = block.trim();
        if (palette != null && palette.containsKey(value)) {
            return value + "=" + palette.get(value);
        }
        return value;
    }

    private static String formatRange(List<Integer> from, List<Integer> to) {
        return formatVec(from) + " -> " + formatVec(to);
    }

    private static String formatAt(List<List<Integer>> at) {
        if (at == null || at.isEmpty()) {
            return "[]";
        }
        if (at.size() == 1) {
            return formatVec(at.get(0));
        }
        return at.size() + " points";
    }

    private static String formatVec(List<Integer> vec) {
        if (vec == null || vec.size() < 3) {
            return "(?, ?, ?)";
        }
        return "(" + vec.get(0) + ", " + vec.get(1) + ", " + vec.get(2) + ")";
    }

    private static int countBlocks(StructureBuilder.VbsScriptV2 script) {
        if (script == null || script.structures == null) {
            return 0;
        }
        int total = 0;
        for (StructureBuilder.StructurePart part : script.structures) {
            if (part == null || part.actions == null) {
                continue;
            }
            for (StructureBuilder.VbsAction action : part.actions) {
                if (action == null || action.type == null) {
                    continue;
                }
                String type = action.type.trim().toLowerCase();
                switch (type) {
                    case "box":
                        total += countBox(action);
                        break;
                    case "plane":
                        total += countPlane(action);
                        break;
                    case "line":
                        total += countLine(action);
                        break;
                    case "points":
                        total += countPoints(action);
                        break;
                    default:
                        total += 0;
                        break;
                }
            }
        }
        return total;
    }

    private static int countBox(StructureBuilder.VbsAction action) {
        if (action == null || action.from == null || action.to == null || action.from.size() < 3 || action.to.size() < 3) {
            return 0;
        }
        int dx = Math.abs(action.to.get(0) - action.from.get(0)) + 1;
        int dy = Math.abs(action.to.get(1) - action.from.get(1)) + 1;
        int dz = Math.abs(action.to.get(2) - action.from.get(2)) + 1;
        int volume = dx * dy * dz;
        String mode = action.mode == null ? "solid" : action.mode.trim().toLowerCase();
        switch (mode) {
            case "shell":
            {

                if (dx <= 2 || dy <= 2 || dz <= 2) {
                    return volume;
                }
                return volume - Math.max(0, dx - 2) * Math.max(0, dy - 2) * Math.max(0, dz - 2);
                        }
            case "walls":
            {

                if (dx <= 2 || dz <= 2) {
                    return volume;
                }
                return (2 * dx + 2 * dz - 4) * dy;
                        }
            case "solid":
                return volume;
            default:
                return volume;
        }
    }

    private static int countPlane(StructureBuilder.VbsAction action) {
        if (action == null || action.from == null || action.to == null || action.from.size() < 3 || action.to.size() < 3) {
            return 0;
        }
        int dx = Math.abs(action.to.get(0) - action.from.get(0)) + 1;
        int dy = Math.abs(action.to.get(1) - action.from.get(1)) + 1;
        int dz = Math.abs(action.to.get(2) - action.from.get(2)) + 1;
        String mode = action.mode == null ? "solid" : action.mode.trim().toLowerCase();
        String axis = action.axis == null ? "" : action.axis.trim().toLowerCase();
        int area;
        switch (axis) {
            case "x":
                area = dy * dz;
                break;
            case "y":
                area = dx * dz;
                break;
            case "z":
                area = dx * dy;
                break;
            default:
                area = dx * dy * dz;
                break;
        }
        if (!"outline".equals(mode)) {
            return area;
        }
        switch (axis) {
            case "x":
                return dy <= 2 || dz <= 2 ? area : 2 * dy + 2 * dz - 4;
            case "y":
                return dx <= 2 || dz <= 2 ? area : 2 * dx + 2 * dz - 4;
            case "z":
                return dx <= 2 || dy <= 2 ? area : 2 * dx + 2 * dy - 4;
            default:
                return area;
        }
    }

    private static int countLine(StructureBuilder.VbsAction action) {
        if (action == null || action.from == null || action.to == null || action.from.size() < 3 || action.to.size() < 3) {
            return 0;
        }
        int dx = Math.abs(action.to.get(0) - action.from.get(0));
        int dy = Math.abs(action.to.get(1) - action.from.get(1));
        int dz = Math.abs(action.to.get(2) - action.from.get(2));
        return Math.max(dx, Math.max(dy, dz)) + 1;
    }

    private static int countPoints(StructureBuilder.VbsAction action) {
        if (action == null || action.at == null) {
            return 0;
        }
        return action.at.size();
    }

    private static String partsSummary(StructureBuilder.VbsScriptV2 script) {
        if (script == null || script.structures == null || script.structures.isEmpty()) {
            return "";
        }
        final int maxLength = 768;
        final int maxPartNameLength = 96;
        List<String> names = new ArrayList<>();
        for (StructureBuilder.StructurePart part : script.structures) {
            if (part == null || part.name == null) {
                continue;
            }
            String name = part.name.trim();
            if (P2SBackport.isBlank(name)) {
                continue;
            }
            names.add(trimForSummary(name, maxPartNameLength));
        }
        if (names.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int index = 0; index < names.size(); index++) {
            String name = names.get(index);
            String separator = sb.length() == 0 ? "" : ", ";
            int remaining = names.size() - index - 1;
            String suffix = remaining > 0 ? ", ... (+" + remaining + ")" : "";
            if (sb.length() + separator.length() + name.length() + suffix.length() > maxLength) {
                if (sb.length() == 0) {
                    sb.append(trimForSummary(name, Math.max(8, maxLength - suffix.length())));
                }
                if (remaining >= 0) {
                    if (sb.length() + suffix.length() > maxLength) {
                        sb.append("...");
                    } else {
                        sb.append(suffix);
                    }
                }
                break;
            }
            sb.append(separator).append(name);
        }
        return sb.toString();
    }

    private static String trimForSummary(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        String normalized = value.trim();
        if (normalized.length() <= maxLength) {
            return normalized;
        }
        if (maxLength <= 3) {
            return normalized.substring(0, Math.max(0, maxLength));
        }
        return normalized.substring(0, maxLength - 3) + "...";
    }

    private static StructureBuilder.VbsScriptV2 copyScript(StructureBuilder.VbsScriptV2 script) {
        return script == null ? null : GSON.fromJson(GSON.toJsonTree(script), StructureBuilder.VbsScriptV2.class);
    }

    private static JsonObject buildToolSuccess(String tool) {
        JsonObject payload = new JsonObject();
        payload.addProperty("ok", true);
        payload.addProperty("tool", tool == null ? "" : tool);
        return payload;
    }

    private static JsonObject buildToolError(String tool, String error) {
        JsonObject payload = new JsonObject();
        payload.addProperty("ok", false);
        payload.addProperty("tool", tool == null ? "" : tool);
        payload.addProperty("error", error == null ? "" : error);
        return payload;
    }

    private static JsonObject buildToolErrorKey(String tool, String errorKey, Object... args) {
        JsonObject payload = buildToolError(tool, P2SI18n.tr(errorKey, args).getString());
        payload.addProperty("error_key", errorKey == null ? "" : errorKey);
        payload.add("error_args", GSON.toJsonTree(args == null ? new Object[0] : args));
        return payload;
    }

    private static void addToolWarning(JsonObject payload, String warningKey, Object... args) {
        if (payload == null) {
            return;
        }
        payload.addProperty("warning", P2SI18n.tr(warningKey, args).getString());
        payload.addProperty("warning_key", warningKey == null ? "" : warningKey);
        payload.add("warning_args", GSON.toJsonTree(args == null ? new Object[0] : args));
    }

    private static void displayMessage(ServerPlayer player, String key, Object... args) {
        if (player == null) {
            return;
        }
        P2SGameCompat.displayClientMessage(player, P2SI18n.tr(key, args), false);
    }

    private static void sendToolBridgeResponse(ServerPlayer player, String requestId, boolean ok, JsonObject payload, String error) {
        JsonObject safePayload = payload == null ? new JsonObject() : payload;
        String safeRid = com.p2s.network.PacketTextSafety.clampUtf(requestId == null ? "" : requestId, 120);
        String json = GSON.toJson(safePayload);
        if (json.length() > BridgeDownloads.MAX_TOTAL_CHARS) {
            ok = false;
            error = "Tool response too large (" + json.length() + " characters); request less data";
            json = "{}";
        }
        String safeError = com.p2s.network.PacketTextSafety.clampUtf(error, 4000);
        if (json.length() <= S2CToolBridgePayload.SAFE_PACKET_JSON_CHARS
                && com.p2s.network.PacketTextSafety.utf8Length(json) <= S2CToolBridgePayload.SAFE_PACKET_JSON_BYTES) {
            ServerNetworkHandler.sendToClient(player, new S2CToolBridgePayload(safeRid, ok, json, safeError));
            return;
        }
        java.util.List<String> chunks = com.p2s.network.PacketTextSafety.splitUtfChunks(
                json, BridgeDownloads.CHUNK_RAW_CHARS, BridgeDownloads.CHUNK_RAW_BYTES);
        if (chunks.size() > BridgeDownloads.MAX_CHUNKS) {
            String tooMany = "Tool response too large (" + json.length() + " characters, " + chunks.size() + " chunks); request less data";
            ServerNetworkHandler.sendToClient(player, new S2CToolBridgePayload(
                    safeRid, false, "{}", com.p2s.network.PacketTextSafety.clampUtf(tooMany, 4000)));
            return;
        }
        String downloadId = "dl-" + DOWNLOAD_COUNTER.incrementAndGet() + "-" + Long.toString(System.nanoTime(), 36);
        String chunkRid = safeRid.isEmpty() ? "dl-chunk" : safeRid + "-chunk";
        for (int i = 0; i < chunks.size(); i++) {
            String chunkJson = GSON.toJson(BridgeDownloads.buildChunkEnvelope(downloadId, i, chunks.size(), chunks.get(i)));
            ServerNetworkHandler.sendToClient(player, new S2CToolBridgePayload(chunkRid, true, chunkJson, ""));
        }
        String refJson = GSON.toJson(BridgeDownloads.buildReference(downloadId));
        ServerNetworkHandler.sendToClient(player, new S2CToolBridgePayload(safeRid, ok, refJson, safeError));
    }

    private static void sendPatchPreview(ServerPlayer player, PatchModels.Preview preview) {
        if (player == null) {
            return;
        }
        if (preview == null) {
            ServerNetworkHandler.sendToClient(player, new S2CPatchPreviewPayload(false, "", "", 0, ""));
            return;
        }
        ServerNetworkHandler.sendToClient(player, new S2CPatchPreviewPayload(
                true,
                preview.summary == null ? "" : preview.summary,
                preview.detail == null ? "" : preview.detail,
                preview.changedBlocks,
                preview.riskLevel == null ? "" : preview.riskLevel
        ));
    }

    private static void sendChatResponse(ServerPlayer player, String text, boolean hasStructure, String status) {
        ServerNetworkHandler.sendToClient(player, new S2CChatResponsePayload(
                text == null ? "" : text,
                hasStructure,
                status == null ? "" : status
        ));
    }

    private static void sendChatResponseLocalized(ServerPlayer player, String messageKey, boolean hasStructure, String status, Object... args) {
        ServerNetworkHandler.sendToClient(player, new S2CChatResponsePayload(
                P2SI18n.tr(messageKey, args).getString(),
                hasStructure,
                status == null ? "" : status,
                messageKey == null ? "" : messageKey,
                GSON.toJson(args == null ? new Object[0] : args)
        ));
    }

    private static void sendSessionSync(ServerPlayer player, Session session) {
        if (player == null) {
            return;
        }
        Session currentSession = session != null ? session : sessions.get(player.getUUID());
        ProjectPersistence.ProjectRecord project = currentProject(player, currentSession);
        boolean hasProject = project != null;
        boolean sessionActive = currentSession != null;
        ProjectPersistence.WorkspaceFileRecord selected = selectedWorkspace(project, currentSession);
        String currentWorkspaceToml = "";
        if (selected != null) {
            try {
                currentWorkspaceToml = WorkspaceTomlCodec.write(WorkspaceTomlCodec.fromWorkspace(selected, selected.current));
            } catch (Exception ignored) {
            }
        }
        ServerNetworkHandler.sendToClient(player, new S2CSessionSyncPayload(
                hasProject,
                sessionActive,
                sessionActive ? currentSession.id : "",
                hasProject ? project.id : "",
                hasProject ? project.name : "",
                hasProject ? project.description : "",
                hasProject && project.boundsOrigin != null ? project.boundsOrigin.x : 0,
                hasProject && project.boundsOrigin != null ? project.boundsOrigin.y : 0,
                hasProject && project.boundsOrigin != null ? project.boundsOrigin.z : 0,
                hasProject && project.boundsSize != null,
                hasProject && project.boundsSize != null ? project.boundsSize.x : 0,
                hasProject && project.boundsSize != null ? project.boundsSize.y : 0,
                hasProject && project.boundsSize != null ? project.boundsSize.z : 0,
                currentSession == null ? "" : currentSession.selectedWorkspacePath,
                selected == null ? 0 : countParts(selected.current),
                selected == null ? 0 : countBlocks(selected.current),
                selected == null ? "" : partsSummary(selected.current),
                selected == null ? "" : buildStructureSummary(selected.current),
                currentSession == null ? "" : toRuntimeStateName(currentSession.runtimeState),
                selected == null || selected.revision == null ? "" : selected.revision,
                selected != null && selected.pendingPatch != null,
                selected != null && selected.pendingPatch != null ? selected.path : "",
                selected != null && selected.pendingPatch != null && selected.pendingPatch.preview != null ? selected.pendingPatch.preview.summary : "",
                selected != null && selected.pendingPatch != null && selected.pendingPatch.preview != null ? selected.pendingPatch.preview.riskLevel : "",
                selected != null && selected.pendingPatch != null && selected.pendingPatch.preview != null ? selected.pendingPatch.preview.changedBlocks : 0,
                checkpointsJson(selected),
                currentWorkspaceToml,
                hasProject ? GSON.toJson(buildWorkspaceSummaryArray(project)) : "[]"
        ));
    }

    private static String checkpointsJson(ProjectPersistence.WorkspaceFileRecord workspace) {
        JsonArray arr = new JsonArray();
        if (workspace == null || workspace.checkpoints == null) {
            return "[]";
        }
        int start = Math.max(0, workspace.checkpoints.size() - 12);
        for (int i = start; i < workspace.checkpoints.size(); i++) {
            ProjectPersistence.CheckpointRecord checkpoint = workspace.checkpoints.get(i);
            if (checkpoint == null) {
                continue;
            }
            JsonObject item = new JsonObject();
            item.addProperty("id", checkpoint.id == null ? "" : checkpoint.id);
            item.addProperty("label", checkpoint.label == null ? "" : checkpoint.label);
            item.addProperty("revision", checkpoint.revision == null ? "" : checkpoint.revision);
            arr.add(item);
        }
        return GSON.toJson(arr);
    }

    private static String toRuntimeStateName(RuntimeState state) {
        return state == null ? "" : state.name().toLowerCase();
    }

    private static String nextRevision() {
        return "rev-" + UUID.randomUUID();
    }

    private enum RuntimeState {
        IDLE,
        AWAITING_CONFIRM
    }

    private static final class SearchBlockArgs {
        private final String query;
        private final int limit;

        private SearchBlockArgs(String query, int limit) {
            this.query = query;
            this.limit = limit;
        }
    }

    private static final class ReadWorkspaceArgs {
        private final boolean committed;
        private final String path;

        private ReadWorkspaceArgs(boolean committed, String path) {
            this.committed = committed;
            this.path = path == null ? "" : path.trim();
        }
    }

    private static final class PatchRuntimeSettings {
        private final int maxPatchOps;
        private final int maxBlocksPerCommit;
        private final boolean confirmRequired;
        private final int riskAutoApplyThreshold;

        private PatchRuntimeSettings(int maxPatchOps, int maxBlocksPerCommit, boolean confirmRequired, int riskAutoApplyThreshold) {
            this.maxPatchOps = maxPatchOps;
            this.maxBlocksPerCommit = maxBlocksPerCommit;
            this.confirmRequired = confirmRequired;
            this.riskAutoApplyThreshold = riskAutoApplyThreshold;
        }

        public int maxPatchOps() {
            return maxPatchOps;
        }

        public int maxBlocksPerCommit() {
            return maxBlocksPerCommit;
        }

        public boolean confirmRequired() {
            return confirmRequired;
        }

        public int riskAutoApplyThreshold() {
            return riskAutoApplyThreshold;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof PatchRuntimeSettings)) return false;
            PatchRuntimeSettings other = (PatchRuntimeSettings) o;
            return this.maxPatchOps == other.maxPatchOps && this.maxBlocksPerCommit == other.maxBlocksPerCommit && this.confirmRequired == other.confirmRequired && this.riskAutoApplyThreshold == other.riskAutoApplyThreshold;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(maxPatchOps, maxBlocksPerCommit, confirmRequired, riskAutoApplyThreshold);
        }

        @Override
        public String toString() {
            return "PatchRuntimeSettings[maxPatchOps=" + this.maxPatchOps + ", maxBlocksPerCommit=" + this.maxBlocksPerCommit + ", confirmRequired=" + this.confirmRequired + ", riskAutoApplyThreshold=" + this.riskAutoApplyThreshold + "]";
        }
    }

    public static class Session {
        String id;
        String projectId;
        String selectedWorkspacePath = "";
        RuntimeState runtimeState = RuntimeState.IDLE;
    }
}
