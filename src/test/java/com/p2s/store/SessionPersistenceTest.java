package com.p2s.store;

import com.p2s.P2SBackport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SessionPersistenceTest {
    @Test
    void indexEvictsOldestByUpdatedAtRatherThanDroppingNewestSession(@TempDir Path tempDir) {
        SessionPersistence.setBaseDirForTesting(tempDir);
        try {
            for (int i = 0; i < 100; i++) {
                long ts = 1_000L + i * 10L;
                SessionPersistence.saveSession(new SessionPersistence.SavedSession(
                        "sess-" + i,
                        "proj-1",
                        "Session " + i,
                        ts,
                        ts,
                        1,
                        P2SBackport.listOf(),
                        P2SBackport.listOf(),
                        P2SBackport.listOf(),
                        "",
                        "",
                        null,
                        null,
                        0,
                        ""
                ));
            }
            // Save a newer 101st session and verify the oldest (sess-0) is evicted while sess-100 stays.
            SessionPersistence.saveSession(new SessionPersistence.SavedSession(
                    "sess-newest",
                    "proj-1",
                    "Newest",
                    5_000L,
                    5_000L,
                    1,
                    P2SBackport.listOf(),
                    P2SBackport.listOf(),
                    P2SBackport.listOf(),
                    "",
                    "",
                    null,
                    null,
                    0,
                    ""
            ));
            List<SessionPersistence.SessionIndexEntry> listed = SessionPersistence.listSessions("proj-1");
            assertEquals(100, listed.size());
            assertEquals("sess-newest", listed.get(0).id());
            assertFalse(listed.stream().anyMatch(e -> "sess-0".equals(e.id())));

            // Saving a backfill session with an older updatedAt than all 100 retained entries
            // must evict that stale entry rather than evicting sess-newest or sess-99.
            SessionPersistence.saveSession(new SessionPersistence.SavedSession(
                    "sess-older",
                    "proj-1",
                    "Older",
                    500L,
                    500L,
                    1,
                    P2SBackport.listOf(),
                    P2SBackport.listOf(),
                    P2SBackport.listOf(),
                    "",
                    "",
                    null,
                    null,
                    0,
                    ""
            ));
            listed = SessionPersistence.listSessions("proj-1");
            assertEquals(100, listed.size());
            assertEquals("sess-newest", listed.get(0).id());
            assertFalse(listed.stream().anyMatch(e -> "sess-older".equals(e.id())));
        } finally {
            SessionPersistence.setBaseDirForTesting(null);
        }
    }

    @Test
    void unsafeSessionIdsAreRejectedAgainstPathTraversal(@TempDir Path tempDir) throws Exception {
        SessionPersistence.setBaseDirForTesting(tempDir.resolve("p2s_sessions_v2"));
        try {
            Path escapedTarget = tempDir.resolve("p2s_client.json");
            com.p2s.P2SBackport.writeString(escapedTarget, "{\"keep\":true}");
            assertFalse(SessionPersistence.isSafeSessionId("../../p2s_client"));
            assertFalse(SessionPersistence.isSafeSessionId("../escape"));
            assertFalse(SessionPersistence.isSafeSessionId("a/b"));
            assertFalse(SessionPersistence.isSafeSessionId(".."));
            assertTrue(SessionPersistence.isSafeSessionId("550e8400-e29b-41d4-a716-446655440000"));

            SessionPersistence.saveSession(new SessionPersistence.SavedSession(
                    "../../p2s_client",
                    "proj-1",
                    "Evil",
                    1L,
                    1L,
                    0,
                    P2SBackport.listOf(),
                    P2SBackport.listOf(),
                    P2SBackport.listOf(),
                    "",
                    "",
                    null,
                    null,
                    0,
                    ""
            ));
            assertEquals("{\"keep\":true}", com.p2s.P2SBackport.readString(escapedTarget));
            assertNull(SessionPersistence.loadSession("../../p2s_client"));
            assertFalse(SessionPersistence.deleteSession("../../p2s_client"));
            assertTrue(java.nio.file.Files.exists(escapedTarget));
        } finally {
            SessionPersistence.setBaseDirForTesting(null);
        }
    }
}
