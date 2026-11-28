package com.p2s;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class WorkspaceExportTest {
    @Test
    void manifestNoticesReplacementOfPendingRevisionWithoutACommittedChange() {
        JsonObject files = new JsonObject();
        JsonObject entry = new JsonObject();
        new WorkspaceExport.Revision("rev-1", "staged-1", true).writeTo(entry);
        files.add("house.toml", entry);
        java.util.Map<String, WorkspaceExport.Revision> before = WorkspaceExport.revisions(files);
        assertEquals(before, WorkspaceExport.revisions(files.deepCopy()));
        new WorkspaceExport.Revision("rev-1", "staged-2", true).writeTo(entry);
        assertNotEquals(before, WorkspaceExport.revisions(files));
    }

    @Test
    void readsWholeUnicodePagesOnceAndReleasesSnapshotAtEof() {
        String text = P2SBackport.repeat("a", 23999) + "🏰" + P2SBackport.repeat("b", 23999);
        WorkspaceExport<Object> pages = new WorkspaceExport<Object>();
        Object player = new Object();
        WorkspaceExport.Version version = new WorkspaceExport.Version("p", "house", true, new WorkspaceExport.Revision("r", "r", false));
        java.util.concurrent.atomic.AtomicInteger calls = new AtomicInteger();
        java.util.function.Supplier<String> serialize = () -> { calls.incrementAndGet(); return text; };
        WorkspaceExport.Page one = pages.read(player, version, 0, serialize);
        assertEquals(23999, one.text().length());
        WorkspaceExport.Page two = pages.read(player, version, one.text().length(), serialize);
        WorkspaceExport.Page three = pages.read(player, version, one.text().length() + two.text().length(), serialize);
        assertEquals(text, one.text() + two.text() + three.text());
        assertEquals(1, calls.get());
        pages.read(player, version, text.length(), serialize);
        assertEquals(2, calls.get());
    }

    @Test
    void cachesAreIsolatedByConnectionAndWorkspaceRevision() {
        WorkspaceExport<Object> pages = new WorkspaceExport<Object>();
        String text = P2SBackport.repeat("a", 25000);
        Object a = new Object();
        WorkspaceExport.Version v1 = new WorkspaceExport.Version("p", "house", false, new WorkspaceExport.Revision("r", "1", true));
        WorkspaceExport.Version v2 = new WorkspaceExport.Version("p", "house", false, new WorkspaceExport.Revision("r", "2", true));
        pages.read(a, v1, 0, () -> text);
        assertEquals("new", pages.read(new Object(), v1, 24000, () -> P2SBackport.repeat("b", 24000) + "new").text());
        assertEquals("updated", pages.read(a, v2, 24000, () -> P2SBackport.repeat("c", 24000) + "updated").text());
    }
}
