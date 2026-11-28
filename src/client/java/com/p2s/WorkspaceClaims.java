package com.p2s;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.p2s.agent.vfs.VfsException;
import com.p2s.agent.vfs.VfsPaths;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/** Local agent reservations. Start/continue and the final network send run on the Minecraft client thread. */
final class WorkspaceClaims {
    private static final class File {
        private final String project;
        private final String path;

        private File(String project, String path) {
            this.project = project;
            this.path = path;
        }

        public String project() {
            return project;
        }

        public String path() {
            return path;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof File)) return false;
            File other = (File) o;
            return java.util.Objects.equals(this.project, other.project) && java.util.Objects.equals(this.path, other.path);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(project, path);
        }

        @Override
        public String toString() {
            return "File[project=" + this.project + ", path=" + this.path + "]";
        }
    }
    private final Map<File, String> owners = new HashMap<>();

    static List<String> parse(JsonElement paths) throws VfsException {
        if (paths == null) return P2SBackport.listOf();
        if (!paths.isJsonArray()) throw new VfsException("owned_paths must be an array of workspace files");
        java.util.LinkedHashSet<String> normalized = new LinkedHashSet<String>();
        for (JsonElement item : paths.getAsJsonArray()) {
            if (!item.isJsonPrimitive() || !item.getAsJsonPrimitive().isString()) {
                throw new VfsException("owned_paths requires workspace file paths");
            }
            String path = VfsPaths.normalize(item.getAsString(), false);
            if (!VfsPaths.isWorkspaceFile(path)) throw new VfsException("Expected workspace file: " + path);
            normalized.add(path);
        }
        return P2SBackport.listCopyOf(normalized);
    }

    synchronized void reserve(String project, String owner, List<String> paths) throws VfsException {
        for (String path : paths) check(project, owner, path);
        for (String path : paths) owners.put(new File(project, path), owner);
    }

    synchronized void release(String project, String owner, List<String> paths) {
        for (String path : paths) owners.remove(new File(project, path), owner);
    }

    private void check(String project, String actor, String path) throws VfsException {
        String owner = owners.get(new File(project, path));
        if (owner != null && !owner.equals(actor)) {
            throw new VfsException(path + " is assigned to subagent " + owner + "; wait for task_status before writing");
        }
    }

    synchronized void checkMutation(String project, String actor, String tool, JsonObject args, String selected) throws VfsException {
        switch (tool == null ? "" : tool.trim()) {
            case "rename_workspace_file":
                check(project, actor, canonical(AgentToolsV2.str(args, "new_path")));
                break;
            case "stage_workspace_file":
            case "save_workspace_file":
            case "create_workspace_file":
            case "delete_workspace_file":
            case "propose_patch":
                { }
                break;
            default:
                { return; }
        }
        String path = AgentToolsV2.str(args, "path");
        check(project, actor, canonical(P2SBackport.isBlank(path) ? selected : path));
    }

    private static String canonical(String path) throws VfsException {
        return VfsPaths.normalize(ClientVirtualFs.toVfs(path), false);
    }
}
