package com.p2s;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.p2s.agent.vfs.VfsException;
import com.p2s.agent.core.AbortSignal;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class WorkspaceClaimsTest {
    @Test
    void overlappingClaimsAreAtomicAndRespectProjectAndOwner() throws Exception {
        WorkspaceClaims claims = new WorkspaceClaims();
        List<String> files = WorkspaceClaims.parse(P2SJson.parse("[\"/workspace/a\",\"workspace/./a\"]"));
        assertEquals(P2SBackport.listOf("workspace/a"), files);
        assertThrows(VfsException.class, () -> WorkspaceClaims.parse(P2SJson.parse("[\"skills/a\"]")));
        claims.reserve("p", "worker", files);
        assertThrows(VfsException.class, () -> claims.reserve("p", "other", P2SBackport.listOf("workspace/b", "workspace/a")));
        claims.reserve("p", "third", P2SBackport.listOf("workspace/b"));
        JsonObject path = new JsonObject();
        path.addProperty("path", "a");
        for (String tool : P2SBackport.listOf("create_workspace_file", "save_workspace_file", "stage_workspace_file", "delete_workspace_file", "propose_patch")) {
            assertThrows(VfsException.class, () -> claims.checkMutation("p", "", tool, path, ""));
            claims.checkMutation("p", "worker", tool, path, "");
            claims.checkMutation("different-project", "", tool, path, "");
        }
        path.addProperty("path", "unclaimed");
        path.addProperty("new_path", "/workspace/a");
        assertThrows(VfsException.class, () -> claims.checkMutation("p", "", "rename_workspace_file", path, ""));
        claims.release("p", "other", files);
        assertThrows(VfsException.class, () -> claims.checkMutation("p", "", "rename_workspace_file", path, ""));
        claims.release("p", "worker", files);
        claims.checkMutation("p", "", "rename_workspace_file", path, "");
    }

    @Test
    void newWorkspaceBoundsUseWorldOriginAndCheckAllThreeAxesWithoutOverflow() {
        ProjectPersistence.ProjectRecord project = new ProjectPersistence.ProjectRecord();
        project.boundsOrigin = vec(-10, 5, 60);
        project.boundsSize = vec(10, 2, 40);
        ProjectPersistence.WorkspaceFileRecord file = new ProjectPersistence.WorkspaceFileRecord();
        WorkspaceTomlCodec.validateNewFileBounds(file, project);
        file.size = vec(1, 1, 1);
        WorkspaceTomlCodec.validateNewFileBounds(file, project);
        file.origin = vec(-1, 6, 99);
        WorkspaceTomlCodec.validateNewFileBounds(file, project);
        file.size = vec(Integer.MAX_VALUE, 1, 1);
        assertThrows(IllegalArgumentException.class, () -> WorkspaceTomlCodec.validateNewFileBounds(file, project));
        file.size = vec(1, 0, 1);
        assertThrows(IllegalArgumentException.class, () -> WorkspaceTomlCodec.validateNewFileBounds(file, project));
        file.size = vec(1, 1, 2);
        assertThrows(IllegalArgumentException.class, () -> WorkspaceTomlCodec.validateNewFileBounds(file, project));
        file.origin = vec(-11, 5, 60);
        assertThrows(IllegalArgumentException.class, () -> WorkspaceTomlCodec.validateNewFileBounds(file, project));
    }

    @Test
    void waitingRespectsCompletionTimeoutAndStop() throws Exception {
        Object monitor = new Object();
        assertTrue(SubagentManager.awaitCompletion(monitor, () -> false, 100, AbortSignal.none()));
        assertFalse(SubagentManager.awaitCompletion(monitor, () -> true, 1, AbortSignal.none()));
        com.p2s.agent.core.AbortSignal signal = AbortSignal.create();
        java.util.concurrent.CountDownLatch entered = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.ExecutorService executor = java.util.concurrent.Executors.newSingleThreadExecutor();
        try {
            java.util.concurrent.Future<com.p2s.agent.core.AbortSignal.AbortedException> waiter = executor.submit(() -> assertThrows(AbortSignal.AbortedException.class,
                    () -> SubagentManager.awaitCompletion(monitor, () -> {
                        entered.countDown();
                        return true;
                    }, 30_000, signal)));
            assertTrue(entered.await(2, java.util.concurrent.TimeUnit.SECONDS));
            signal.abort("Stop");
            waiter.get(2, java.util.concurrent.TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }
    }

    private static ProjectPersistence.Vec3Data vec(int x, int y, int z) {
        ProjectPersistence.Vec3Data v = new ProjectPersistence.Vec3Data();
        v.x = x;
        v.y = y;
        v.z = z;
        return v;
    }
}
