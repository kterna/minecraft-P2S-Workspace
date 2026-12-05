package com.p2s.store;

import com.p2s.P2SBackport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class MemoryStoreTest {
    private static MemoryStore.MemoryEntry find(List<MemoryStore.MemoryEntry> entries, String text) {
        for (MemoryStore.MemoryEntry e : entries) {
            if (e.text().equals(text)) {
                return e;
            }
        }
        return null;
    }

    private static void writeGlobal(Path root, String json) throws Exception {
        Files.createDirectories(root);
        Files.write(root.resolve("global.json"), json.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void derivedKeysDoNotCollideWhenOnlyCjkDiffers(@TempDir Path root) {
        MemoryStore.UpsertResult roof = MemoryStore.upsertGlobal(root, "", "屋顶用 oak 楼梯", 8);
        MemoryStore.UpsertResult floor = MemoryStore.upsertGlobal(root, "", "地板全部用 oak", 8);
        assertEquals("applied", roof.status());
        assertEquals("applied", floor.status());
        assertNotEquals(roof.key(), floor.key());
        assertTrue(roof.key().startsWith("oak-"), roof.key());
        assertTrue(floor.key().startsWith("oak-"), floor.key());

        List<MemoryStore.MemoryEntry> entries = MemoryStore.load(root, "").globalEntries();
        assertEquals(2, entries.size());
        assertNotNull(find(entries, "屋顶用 oak 楼梯"));
        assertNotNull(find(entries, "地板全部用 oak"));

        MemoryStore.UpsertResult cjk = MemoryStore.upsertGlobal(root, "", "东侧保留主入口", 8);
        assertTrue(cjk.key().startsWith("mem-"), cjk.key());

        // Same text again without a key is recognised by identical canonical text only.
        MemoryStore.UpsertResult again = MemoryStore.upsertGlobal(root, "", "屋顶用 OAK 楼梯", 8);
        assertEquals(roof.key(), again.key());
        assertEquals(3, MemoryStore.load(root, "").globalEntries().size());
    }

    @Test
    void normalizeTextOnlyStripsGenuineListMarkers() {
        assertEquals("2x2 window frame", MemoryStore.normalizeText("2x2 window frame"));
        assertEquals("1.21 stairs use half=top", MemoryStore.normalizeText("1.21 stairs use half=top"));
        assertEquals("(optional) moss trim", MemoryStore.normalizeText("(optional) moss trim"));
        assertEquals("item", MemoryStore.normalizeText("- item"));
        assertEquals("item", MemoryStore.normalizeText("* item"));
        assertEquals("item", MemoryStore.normalizeText("• item"));
        assertEquals("step one", MemoryStore.normalizeText("1. step one"));
        assertEquals("step two", MemoryStore.normalizeText("2) step two"));
    }

    @Test
    void capEvictsLeastRecentlyUpdatedAndReportsIt(@TempDir Path root) throws Exception {
        writeGlobal(root, "{\"entries\":["
                + "{\"key\":\"a\",\"text\":\"alpha\",\"createdAt\":1,\"updatedAt\":300},"
                + "{\"key\":\"b\",\"text\":\"bravo\",\"createdAt\":2,\"updatedAt\":100},"
                + "{\"key\":\"c\",\"text\":\"charlie\",\"createdAt\":3,\"updatedAt\":200}]}");
        MemoryStore.UpsertResult res = MemoryStore.upsertGlobal(root, "d", "delta", 3);
        assertTrue(res.ok(), res.error());
        assertEquals(1, res.evicted().size());
        assertEquals("b", res.evicted().get(0).key());
        assertEquals("bravo", res.evicted().get(0).text());

        List<String> keys = MemoryStore.load(root, "").globalEntries().stream()
                .map(MemoryStore.MemoryEntry::key).collect(Collectors.toList());
        assertEquals(P2SBackport.listOf("a", "c", "d"), keys);
    }

    @Test
    void configuredCapIsClampedToSaneMaximum() {
        assertEquals(MemoryStore.MAX_ENTRIES_CAP, MemoryStore.clampCap(100_000));
        assertEquals(1, MemoryStore.clampCap(0));
        assertEquals(8, MemoryStore.clampCap(8));
    }

    @Test
    void removeMatchesKeyFirstAndTextOnlyAsFallback(@TempDir Path root) {
        MemoryStore.upsertGlobal(root, "oak", "use spruce for roofs", 8);
        MemoryStore.upsertGlobal(root, "pref-oak", "oak", 8);

        assertTrue(MemoryStore.removeGlobal(root, "oak"));
        List<MemoryStore.MemoryEntry> after = MemoryStore.load(root, "").globalEntries();
        assertEquals(1, after.size());
        assertEquals("pref-oak", after.get(0).key());

        // "oak" is no longer any entry's key -> falls back to exact text match.
        assertTrue(MemoryStore.removeGlobal(root, "oak"));
        assertTrue(MemoryStore.load(root, "").globalEntries().isEmpty());
        assertFalse(MemoryStore.removeGlobal(root, "oak"));
    }

    @Test
    void keyedUpsertOnlyDedupesUnkeyedEntriesWithSameText(@TempDir Path root) {
        MemoryStore.upsertGlobal(root, "first", "shared text", 8);
        MemoryStore.replaceGlobal(root, P2SBackport.listOf("shared text", "other unkeyed"));
        // replaceGlobal kept the key of the matching entry.
        assertEquals("first", MemoryStore.load(root, "").globalEntries().get(0).key());

        MemoryStore.UpsertResult second = MemoryStore.upsertGlobal(root, "second", "shared text", 8);
        assertEquals("applied", second.status());
        List<MemoryStore.MemoryEntry> entries = MemoryStore.load(root, "").globalEntries();
        assertEquals(3, entries.size(), "A differently keyed entry with equal text must not be deleted");

        MemoryStore.upsertGlobal(root, "", "loose note", 8);
        MemoryStore.replaceGlobal(root, P2SBackport.listOf("shared text", "other unkeyed", "loose note"));
        MemoryStore.UpsertResult keyed = MemoryStore.upsertGlobal(root, "loose", "other unkeyed", 8);
        assertEquals("applied", keyed.status());
        long copies = MemoryStore.load(root, "").globalEntries().stream()
                .filter(e -> e.text().equals("other unkeyed")).count();
        assertEquals(1, copies, "An unkeyed entry with the same text is merged into the keyed one");
    }

    @Test
    void corruptBucketIsBackedUpBeforeBeingRewritten(@TempDir Path root) throws Exception {
        String corrupt = "{\"entries\": [ {\"text\": \"precious\" ";
        writeGlobal(root, corrupt);
        long before = MemoryStore.revision();

        MemoryStore.UpsertResult res = MemoryStore.upsertGlobal(root, "k", "fresh", 8);
        assertTrue(res.ok(), res.error());
        assertTrue(MemoryStore.revision() > before);

        List<Path> backups;
        try (Stream<Path> files = Files.list(root)) {
            backups = files.filter(p -> p.getFileName().toString().startsWith("global.corrupt-")
                    && p.getFileName().toString().endsWith(".json")).collect(Collectors.toList());
        }
        assertEquals(1, backups.size());
        assertEquals(corrupt, new String(Files.readAllBytes(backups.get(0)), StandardCharsets.UTF_8));
        assertEquals(1, MemoryStore.load(root, "").globalEntries().size());
    }

    @Test
    void revisionAdvancesOnWritesOnly(@TempDir Path root) {
        long r0 = MemoryStore.revision();
        MemoryStore.upsertGlobal(root, "k", "value", 8);
        long r1 = MemoryStore.revision();
        assertTrue(r1 > r0);
        assertEquals("unchanged", MemoryStore.upsertGlobal(root, "k", "value", 8).status());
        MemoryStore.load(root, "");
        assertEquals(r1, MemoryStore.revision());
        assertTrue(MemoryStore.removeGlobal(root, "k"));
        assertTrue(MemoryStore.revision() > r1);
    }

    @Test
    void sourceIsPersistedAndOldFilesLoadWithUnknownSource(@TempDir Path root) throws Exception {
        writeGlobal(root, "{\"entries\":[{\"key\":\"legacy\",\"text\":\"old entry\",\"createdAt\":1,\"updatedAt\":1}]}");
        MemoryStore.upsertGlobal(root, "pref", "prefers gable roofs", 8, MemoryStore.SOURCE_USER);
        MemoryStore.upsertGlobal(root, "idx", "roof rules -> skills/component-library/subdocs/roof-gable.md", 8,
                MemoryStore.SOURCE_AGENT);
        List<MemoryStore.MemoryEntry> entries = MemoryStore.load(root, "").globalEntries();
        assertEquals("", find(entries, "old entry").source());
        assertEquals(MemoryStore.SOURCE_USER, find(entries, "prefers gable roofs").source());
        assertEquals(MemoryStore.SOURCE_AGENT,
                find(entries, "roof rules -> skills/component-library/subdocs/roof-gable.md").source());
    }

    @Test
    void editEntryUpdatesInPlaceKeepsCreatedAtAndRejectsKeyCollisions(@TempDir Path root) throws Exception {
        writeGlobal(root, "{\"entries\":["
                + "{\"text\":\"unkeyed note\",\"createdAt\":5,\"updatedAt\":5},"
                + "{\"key\":\"taken\",\"text\":\"other\",\"createdAt\":6,\"updatedAt\":6}]}");
        MemoryStore.MemoryEntry original = find(MemoryStore.load(root, "").globalEntries(), "unkeyed note");

        MemoryStore.UpsertResult clash = MemoryStore.editEntry(root, true, "", original, true, "",
                "taken", "unkeyed note v2", 8, MemoryStore.SOURCE_USER);
        assertFalse(clash.ok());

        MemoryStore.UpsertResult ok = MemoryStore.editEntry(root, true, "", original, true, "",
                "note", "unkeyed note v2", 8, MemoryStore.SOURCE_USER);
        assertTrue(ok.ok(), ok.error());
        assertEquals("applied", ok.status());
        List<MemoryStore.MemoryEntry> entries = MemoryStore.load(root, "").globalEntries();
        assertEquals(2, entries.size());
        assertNull(find(entries, "unkeyed note"));
        MemoryStore.MemoryEntry edited = find(entries, "unkeyed note v2");
        assertEquals("note", edited.key());
        assertEquals(5L, edited.createdAt());
        assertEquals(MemoryStore.SOURCE_USER, edited.source());

        // Editing an entry that no longer exists fails instead of silently adding a new one.
        MemoryStore.UpsertResult stale = MemoryStore.editEntry(root, true, "", original, true, "",
                "", "again", 8, MemoryStore.SOURCE_USER);
        assertFalse(stale.ok());
        assertEquals(2, MemoryStore.load(root, "").globalEntries().size());
    }

    @Test
    void editEntryMovesBetweenScopes(@TempDir Path root) {
        MemoryStore.upsertGlobal(root, "entrance", "entrance faces south", 8, MemoryStore.SOURCE_AGENT);
        MemoryStore.MemoryEntry original = MemoryStore.load(root, "p1").globalEntries().get(0);

        MemoryStore.UpsertResult moved = MemoryStore.editEntry(root, true, "p1", original, false, "p1",
                "entrance", "entrance faces south", 8, MemoryStore.SOURCE_USER);
        assertTrue(moved.ok(), moved.error());
        MemoryStore.MemorySnapshot snap = MemoryStore.load(root, "p1");
        assertTrue(snap.globalEntries().isEmpty());
        assertEquals(1, snap.projectEntries().size());
        assertEquals("entrance", snap.projectEntries().get(0).key());

        MemoryStore.UpsertResult noProject = MemoryStore.editEntry(root, false, "p1", snap.projectEntries().get(0),
                false, "", "entrance", "x", 8, MemoryStore.SOURCE_USER);
        assertFalse(noProject.ok());
    }
}
