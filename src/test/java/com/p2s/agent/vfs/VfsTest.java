package com.p2s.agent.vfs;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class VfsTest {
    @Test
    void pathsRejectTraversalAndUnknownRoots() throws Exception {
        assertEquals("workspace/a.toml", VfsPaths.normalize("/workspace//./a.toml", false));
        assertThrows(VfsException.class, () -> VfsPaths.normalize("workspace/../etc/passwd", false));
        assertThrows(VfsException.class, () -> VfsPaths.normalize("config/p2s_client.json", false));
        assertEquals("", VfsPaths.normalize("", true));
        assertTrue(VfsPaths.globMatches("workspace/**/*.toml", "workspace/a/b/c.toml"));
        assertTrue(VfsPaths.globMatches("workspace/**/*.toml", "workspace/c.toml"));
        assertFalse(VfsPaths.globMatches("workspace/**/foo.toml", "workspace/barfoo.toml"));
        assertFalse(VfsPaths.globMatches("workspace/*.toml", "workspace/a/c.toml"));
    }

    @Test
    void overlayDeleteThenPristineMoveAndEmptyDirVisibility() throws Exception {
        MemoryFs base = new MemoryFs()
                .put("workspace/sub/a.toml", "A")
                .put("workspace/sub/b.toml", "B");
        OverlayFs overlay = new OverlayFs(base, 1_000);
        overlay.delete("workspace/sub/b.toml");
        overlay.move("workspace/sub/a.toml", "workspace/sub/b.toml");
        assertTrue(overlay.isDirectory("workspace/sub"));
        assertTrue(overlay.commit().stream().allMatch(OverlayFs.CommitResult::ok));
        assertEquals("A", base.files.get("workspace/sub/b.toml"));
        assertFalse(base.files.containsKey("workspace/sub/a.toml"));

        OverlayFs emptyCheck = new OverlayFs(base, 1_000);
        emptyCheck.delete("workspace/sub/b.toml");
        assertFalse(emptyCheck.isDirectory("workspace/sub"));
        assertFalse(emptyCheck.exists("workspace/sub"));
    }

    @Test
    void overlayKeepsWritesUntilCommitAndSeesThemMeanwhile() throws Exception {
        MemoryFs base = new MemoryFs().put("workspace/a.toml", "A").put("workspace/b.toml", "B");
        OverlayFs overlay = new OverlayFs(base, 1_000);
        overlay.write("workspace/a.toml", "A2");
        overlay.write("workspace/new/c.toml", "C");
        overlay.delete("workspace/b.toml");
        overlay.move("workspace/a.toml", "workspace/z.toml");

        assertEquals("A2", overlay.read("workspace/z.toml"));
        assertFalse(overlay.exists("workspace/b.toml"));
        assertTrue(overlay.isDirectory("workspace/new"));
        assertEquals(com.p2s.P2SBackport.listOf("workspace/new", "workspace/z.toml"),
                com.p2s.P2SBackport.toList(overlay.list("workspace").stream().map(VirtualFs.Entry::path).sorted()));
        assertTrue(base.log.isEmpty(), "nothing reaches the base before commit");

        assertTrue(overlay.commit().stream().allMatch(OverlayFs.CommitResult::ok));
        assertEquals("A2", base.files.get("workspace/z.toml"));
        assertEquals("C", base.files.get("workspace/new/c.toml"));
        assertFalse(base.files.containsKey("workspace/b.toml"));
        assertFalse(base.files.containsKey("workspace/a.toml"));
    }

    @Test
    void pristineMoveIsAServerMoveAndReadableBeforeCommit() throws Exception {
        MemoryFs base = new MemoryFs().put("workspace/a.toml", "A");
        OverlayFs overlay = new OverlayFs(base, 1_000);
        overlay.move("workspace/a.toml", "workspace/b.toml");
        assertEquals("A", overlay.read("workspace/b.toml"));
        overlay.commit();
        assertEquals(com.p2s.P2SBackport.listOf("move workspace/a.toml workspace/b.toml"), base.log);
    }

    @Test
    void overlayEnforcesWritableRootAndSizeLimit() {
        OverlayFs overlay = new OverlayFs(new MemoryFs(), 10);
        assertThrows(VfsException.class, () -> overlay.write("skills/x/SKILL.md", "x"));
        assertThrows(VfsException.class, () -> overlay.write("workspace/a.toml", "01234567890"));
    }

    @Test
    void editsMustMatchExactlyOnce() throws Exception {
        String text = "a = 1\nb = 2\nb = 2\n";
        assertEquals("a = 9\nb = 2\nb = 2\n", TextEdits.apply(text, com.p2s.P2SBackport.listOf(new TextEdits.Edit("a = 1", "a = 9"))));
        VfsException twice = assertThrows(VfsException.class,
                () -> TextEdits.apply(text, com.p2s.P2SBackport.listOf(new TextEdits.Edit("b = 2", "b = 3"))));
        assertTrue(twice.getMessage().contains("2 times"));
        VfsException missing = assertThrows(VfsException.class,
                () -> TextEdits.apply(text, com.p2s.P2SBackport.listOf(new TextEdits.Edit("a = 1", "x"), new TextEdits.Edit("c", "d"))));
        assertTrue(missing.getMessage().startsWith("Edit 2"));
        assertEquals("x = 1\n", TextEdits.apply("x = 0\r\n", com.p2s.P2SBackport.listOf(new TextEdits.Edit("x = 0\n", "x = 1\n"))));
    }

    @Test
    void workspaceDocumentsRoundTripAndSetPart() throws Exception {
        JsonObject document = WorkspaceDocs.parse(MemoryFs.sampleToml());
        assertEquals(com.p2s.P2SBackport.listOf("walls", "roof"), WorkspaceDocs.partNames(document));
        assertFalse(document.toString().contains("\"facing\":\"\""), "empty optional fields are dropped");
        String printed = WorkspaceDocs.print(document);
        assertEquals(WorkspaceDocs.parse(printed), document);

        JsonArray actions = com.p2s.P2SJson.parse("[{\"type\":\"points\",\"block\":\"minecraft:torch\",\"at\":[[1,1,1]]}]").getAsJsonArray();
        JsonObject appended = WorkspaceDocs.parse(WorkspaceDocs.setPart(printed, "walls", actions, true, null));
        assertEquals(2, appended.getAsJsonArray("parts").get(0).getAsJsonObject().getAsJsonArray("actions").size());
        JsonObject created = WorkspaceDocs.parse(WorkspaceDocs.setPart(printed, "lights", actions, false, 5));
        assertEquals(com.p2s.P2SBackport.listOf("walls", "roof", "lights"), WorkspaceDocs.partNames(created));
        assertThrows(VfsException.class, () -> WorkspaceDocs.parse("[[part]\nname = 1"));
    }

    @Test
    void overlayChainedMoveAndSwapPreservesAllFiles() throws Exception {
        MemoryFs base = new MemoryFs();
        base.files.put("workspace/a.toml", "content-A");
        base.files.put("workspace/b.toml", "content-B");
        OverlayFs overlay = new OverlayFs(base, 10_000);

        // Chained move: a -> tmp, then b -> a (must NOT pre-delete a before moving a -> tmp!)
        overlay.move("workspace/a.toml", "workspace/tmp.toml");
        overlay.move("workspace/b.toml", "workspace/a.toml");
        List<OverlayFs.CommitResult> results = overlay.commit();
        assertTrue(results.stream().allMatch(OverlayFs.CommitResult::ok), "Expected all chained moves to succeed: " + results);
        assertEquals("content-A", base.files.get("workspace/tmp.toml"));
        assertEquals("content-B", base.files.get("workspace/a.toml"));
        assertFalse(base.files.containsKey("workspace/b.toml"));

        // Full 3-way swap: tmp -> swap, a -> tmp, swap -> a
        OverlayFs swap = new OverlayFs(base, 10_000);
        swap.move("workspace/tmp.toml", "workspace/swap.toml");
        swap.move("workspace/a.toml", "workspace/tmp.toml");
        swap.move("workspace/swap.toml", "workspace/a.toml");
        List<OverlayFs.CommitResult> swapResults = swap.commit();
        assertTrue(swapResults.stream().allMatch(OverlayFs.CommitResult::ok), "Expected 3-way swap to succeed: " + swapResults);
        assertEquals("content-B", base.files.get("workspace/tmp.toml"));
        assertEquals("content-A", base.files.get("workspace/a.toml"));
        assertFalse(base.files.containsKey("workspace/swap.toml"));

        // Ancestor file path conflict rejected
        OverlayFs conflict = new OverlayFs(base, 10_000);
        assertThrows(VfsException.class, () -> conflict.write("workspace/a.toml/child.toml", "x"));
    }

    @Test
    void overlayCommitStopsWhenAbortedMidCommit() throws Exception {
        MemoryFs base = new MemoryFs();
        OverlayFs overlay = new OverlayFs(base, 10_000);
        overlay.write("workspace/one.toml", "1");
        overlay.write("workspace/two.toml", "2");
        final int[] calls = {0};
        List<OverlayFs.CommitResult> results = overlay.commit(() -> calls[0]++ >= 1);
        assertEquals(2, results.size());
        assertTrue(results.get(0).ok());
        assertFalse(results.get(1).ok());
        assertTrue(base.files.containsKey("workspace/one.toml"));
        assertFalse(base.files.containsKey("workspace/two.toml"));
        assertTrue(overlay.hasChanges());
    }
}
