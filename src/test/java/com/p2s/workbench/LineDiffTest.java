package com.p2s.workbench;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LineDiffTest {
    @Test
    void changedLinesAreMarkedWithTheirLineNumbers() {
        List<LineDiff.Row> rows = LineDiff.diff("a\nb\nc", "a\nB\nc\nd", 3);
        assertEquals(com.p2s.P2SBackport.listOf(LineDiff.Kind.SAME, LineDiff.Kind.ADD, LineDiff.Kind.REMOVE, LineDiff.Kind.SAME, LineDiff.Kind.ADD), com.p2s.P2SBackport.toList(rows.stream().map(LineDiff.Row::kind)));
        assertEquals("B", rows.get(1).text());
        assertEquals(2, rows.get(1).newLine());
        assertEquals(2, rows.get(2).oldLine());
        assertEquals(3, LineDiff.changedLines(rows));
    }

    @Test
    void longUnchangedRunsFoldLeavingContextAroundChanges() {
        StringBuilder before = new StringBuilder();
        for (int i = 1; i <= 20; i++) {
            before.append("line").append(i).append('\n');
        }
        String after = before.toString().replace("line10\n", "changed\n");
        List<LineDiff.Row> rows = LineDiff.diff(before.toString(), after, 2);

        assertEquals(LineDiff.Kind.FOLD, rows.get(0).kind());
        assertEquals(7, rows.get(0).folded()); // lines 1-7 folded, 8-9 kept before the change
        assertEquals(7, rows.get(0).hiddenRows().size());
        assertEquals("line1", rows.get(0).hiddenRows().get(0).text());
        assertEquals("line7", rows.get(0).hiddenRows().get(6).text());
        assertEquals("line8", rows.get(1).text());
        assertTrue(rows.stream().anyMatch(row -> row.kind() == LineDiff.Kind.ADD && row.text().equals("changed")));
        assertEquals(LineDiff.Kind.FOLD, rows.get(rows.size() - 1).kind());
    }

    @Test
    void identicalTextIsOneFoldAndNewFileIsAllAdded() {
        List<LineDiff.Row> same = LineDiff.diff("a\nb\nc\nd\ne\nf", "a\nb\nc\nd\ne\nf", 1);
        assertEquals(1, same.size());
        assertEquals(LineDiff.Kind.FOLD, same.get(0).kind());
        assertEquals(0, LineDiff.changedLines(same));

        List<LineDiff.Row> created = LineDiff.diff("", "x\ny", 2);
        assertEquals(2, LineDiff.changedLines(created));
        assertTrue(created.stream().allMatch(row -> row.kind() == LineDiff.Kind.ADD));
    }

    @Test
    void localizedEditInHugeFileTrimsCommonPrefixAndSuffixWithoutReplaceAll() {
        StringBuilder before = new StringBuilder();
        StringBuilder after = new StringBuilder();
        for (int i = 1; i <= 2600; i++) {
            String line = "line-" + i + "\n";
            before.append(line);
            if (i == 10) {
                after.append("inserted-a\n").append("inserted-b\n");
            }
            after.append(line);
        }
        List<LineDiff.Row> rows = LineDiff.diff(before.toString(), after.toString(), 3);
        assertEquals(2, LineDiff.changedLines(rows));
        assertTrue(rows.stream().anyMatch(r -> r.kind() == LineDiff.Kind.ADD && "inserted-a".equals(r.text())));
        assertTrue(rows.stream().anyMatch(r -> r.kind() == LineDiff.Kind.ADD && "inserted-b".equals(r.text())));
        assertTrue(rows.stream().noneMatch(r -> r.kind() == LineDiff.Kind.REMOVE));
    }
}
