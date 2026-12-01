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
}
