package com.p2s;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ProjectPersistenceTest {
    @Test
    void pathTreeConflictRejectedAndAtomicSavePreservesExistingFiles(@TempDir Path tempDir) throws Exception {
        ProjectPersistence.setBaseDirForTesting(tempDir.resolve("p2s_projects_v2"));
        try {
            ProjectPersistence.ProjectRecord project = ProjectPersistence.createProject(
                    "Castle",
                    "Test project",
                    new BlockPos(10, 64, 20),
                    new Vec3i(16, 16, 16),
                    "minecraft:the_nether"
            );
            assertNotNull(project);
            assertEquals("minecraft:the_nether", project.dimension);

            ProjectPersistence.WorkspaceFileRecord mainFile = new ProjectPersistence.WorkspaceFileRecord();
            mainFile.path = "a.toml";
            mainFile.name = "a.toml";
            mainFile.current = new StructureBuilder.VbsScriptV2();
            project.workspaceFiles.put("a.toml", mainFile);
            ProjectPersistence.saveProject(project);

            Path savedToml = tempDir.resolve("p2s_projects_v2/workspaces").resolve(project.id).resolve("a.toml");
            assertTrue(Files.exists(savedToml));

            assertEquals("a.toml", ProjectPersistence.findWorkspacePathConflict(project.workspaceFiles, "a.toml/b.toml", null));
            assertEquals("a.toml", ProjectPersistence.findWorkspacePathConflict(project.workspaceFiles, "a.toml", null));
            assertNull(ProjectPersistence.findWorkspacePathConflict(project.workspaceFiles, "b.toml", null));

            // Inject a conflicting path directly and attempt save: must throw AND preserve a.toml on disk!
            ProjectPersistence.WorkspaceFileRecord conflicting = new ProjectPersistence.WorkspaceFileRecord();
            conflicting.path = "a.toml/b.toml";
            conflicting.name = "b.toml";
            conflicting.current = new StructureBuilder.VbsScriptV2();
            project.workspaceFiles.put("a.toml/b.toml", conflicting);

            assertThrows(IllegalStateException.class, () -> ProjectPersistence.saveProject(project));
            assertTrue(Files.exists(savedToml), "Existing workspace file must remain intact after failed atomic save");

            ProjectPersistence.ProjectRecord reloaded = ProjectPersistence.loadProject(project.id);
            assertNotNull(reloaded);
            assertEquals("minecraft:the_nether", reloaded.dimension);
            assertEquals(1, reloaded.workspaceFiles.size());
            assertTrue(reloaded.workspaceFiles.containsKey("a.toml"));
        } finally {
            ProjectPersistence.setBaseDirForTesting(null);
        }
    }

    private static ProjectPersistence.CommitRecord commit(String summary, int blocks) {
        ProjectPersistence.CommitRecord commit = new ProjectPersistence.CommitRecord();
        commit.revisionBefore = "rev-0";
        commit.revisionAfter = "rev-1";
        commit.summary = summary;
        commit.worldBefore = new java.util.ArrayList<>();
        commit.worldAfter = new java.util.ArrayList<>();
        for (int i = 0; i < blocks; i++) {
            commit.worldBefore.add(new ProjectPersistence.WorldBlockSnapshot(i, 64, -i, "minecraft:air"));
            commit.worldAfter.add(new ProjectPersistence.WorldBlockSnapshot(i, 64, -i,
                    i % 2 == 0 ? "minecraft:oak_stairs[facing=north,half=bottom,shape=straight,waterlogged=false]" : "minecraft:stone"));
        }
        return commit;
    }

    @Test
    void undoHistoryIsSplitIntoCompactGzipFileAndReloads(@TempDir Path tempDir) throws Exception {
        ProjectPersistence.setBaseDirForTesting(tempDir.resolve("p2s_projects_v2"));
        try {
            ProjectPersistence.ProjectRecord project = ProjectPersistence.createProject(
                    "Canal", "", new BlockPos(0, 64, 0), new Vec3i(8, 8, 8), "minecraft:overworld");
            ProjectPersistence.WorkspaceFileRecord ws = new ProjectPersistence.WorkspaceFileRecord();
            ws.path = "houses/a.toml";
            ws.current = new StructureBuilder.VbsScriptV2();
            ws.undoStack.add(commit("build", 300));
            ws.redoStack.add(commit("redo", 2));
            project.workspaceFiles.put(ws.path, ws);
            ProjectPersistence.saveProject(project);

            Path projects = tempDir.resolve("p2s_projects_v2/projects");
            String json = new String(Files.readAllBytes(projects.resolve(project.id + ".json")), java.nio.charset.StandardCharsets.UTF_8);
            assertFalse(json.contains("undoStack"), "Undo stacks moved out of the project JSON");
            assertFalse(json.contains("\n  "), "Project JSON is compact");
            Path history = projects.resolve(project.id + ProjectPersistence.HISTORY_SUFFIX);
            assertTrue(Files.exists(history));

            ProjectPersistence.ProjectRecord reloaded = ProjectPersistence.loadProject(project.id);
            ProjectPersistence.WorkspaceFileRecord back = reloaded.workspaceFiles.get("houses/a.toml");
            assertEquals(1, back.undoStack.size());
            assertEquals(1, back.redoStack.size());
            ProjectPersistence.CommitRecord undo = back.undoStack.get(0);
            assertEquals("build", undo.summary);
            assertEquals(300, undo.worldAfter.size());
            ProjectPersistence.WorldBlockSnapshot s = undo.worldAfter.get(3);
            assertEquals(3, s.x);
            assertEquals(64, s.y);
            assertEquals(-3, s.z);
            assertEquals("minecraft:stone", s.state);
            assertTrue(undo.worldAfter.get(0).state.startsWith("minecraft:oak_stairs["));

            ProjectPersistence.deleteProject(project.id);
            assertFalse(Files.exists(history), "Deleting a project removes its history file");
        } finally {
            ProjectPersistence.setBaseDirForTesting(null);
        }
    }

    @Test
    void legacyInlineUndoStacksStillLoad(@TempDir Path tempDir) throws Exception {
        ProjectPersistence.setBaseDirForTesting(tempDir.resolve("p2s_projects_v2"));
        try {
            ProjectPersistence.ProjectRecord project = ProjectPersistence.createProject(
                    "Old", "", new BlockPos(0, 64, 0), new Vec3i(8, 8, 8), "minecraft:overworld");
            Path projects = tempDir.resolve("p2s_projects_v2/projects");
            String legacy = "{\"id\":\"" + project.id + "\",\"name\":\"Old\",\"createdAt\":1,\"updatedAt\":1,"
                    + "\"workspaceFiles\":{\"a.toml\":{\"path\":\"a.toml\",\"undoStack\":[{\"summary\":\"legacy\","
                    + "\"worldBefore\":[{\"x\":1,\"y\":2,\"z\":3,\"state\":\"minecraft:dirt\"}],\"worldAfter\":[]}],"
                    + "\"redoStack\":[]}}}";
            Files.write(projects.resolve(project.id + ".json"), legacy.getBytes(java.nio.charset.StandardCharsets.UTF_8));

            ProjectPersistence.ProjectRecord loaded = ProjectPersistence.loadProject(project.id);
            ProjectPersistence.CommitRecord commit = loaded.workspaceFiles.get("a.toml").undoStack.get(0);
            assertEquals("legacy", commit.summary);
            assertEquals("minecraft:dirt", commit.worldBefore.get(0).state);
            assertEquals(3, commit.worldBefore.get(0).z);

            // First save in the new format moves the stack out; it reloads unchanged.
            ProjectPersistence.saveProject(loaded);
            ProjectPersistence.ProjectRecord again = ProjectPersistence.loadProject(project.id);
            assertEquals("legacy", again.workspaceFiles.get("a.toml").undoStack.get(0).summary);
            assertEquals(2, again.workspaceFiles.get("a.toml").undoStack.get(0).worldBefore.get(0).y);
        } finally {
            ProjectPersistence.setBaseDirForTesting(null);
        }
    }
}
