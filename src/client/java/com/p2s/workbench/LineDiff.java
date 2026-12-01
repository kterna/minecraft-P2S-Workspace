package com.p2s.workbench;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Line diff for the review page: committed TOML against the staged TOML. Unchanged runs longer
 * than {@code 2 * context} are folded into one {@link Kind#FOLD} row, the way the mockups show
 * “… N 行未改动 …”.
 */
public final class LineDiff {
    public enum Kind { SAME, ADD, REMOVE, FOLD }

    /** {@code oldLine}/{@code newLine} are 1-based, 0 when the side has no line. */
    public static final class Row {
        private final Kind kind;
        private final int oldLine;
        private final int newLine;
        private final String text;
        private final int folded;
        private final List<Row> hiddenRows;

        public Row(Kind kind, int oldLine, int newLine, String text, int folded) {
            this(kind, oldLine, newLine, text, folded, Collections.emptyList());
        }

        public Row(Kind kind, int oldLine, int newLine, String text, int folded, List<Row> hiddenRows) {
            this.kind = kind;
            this.oldLine = oldLine;
            this.newLine = newLine;
            this.text = text;
            this.folded = folded;
            this.hiddenRows = hiddenRows == null ? Collections.emptyList() : Collections.unmodifiableList(new ArrayList<>(hiddenRows));
        }

        public Kind kind() {
            return kind;
        }

        public int oldLine() {
            return oldLine;
        }

        public int newLine() {
            return newLine;
        }

        public String text() {
            return text;
        }

        public int folded() {
            return folded;
        }

        public List<Row> hiddenRows() {
            return hiddenRows;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Row)) return false;
            Row other = (Row) o;
            return java.util.Objects.equals(this.kind, other.kind) && this.oldLine == other.oldLine && this.newLine == other.newLine && java.util.Objects.equals(this.text, other.text) && this.folded == other.folded;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(kind, oldLine, newLine, text, folded);
        }

        @Override
        public String toString() {
            return "Row[kind=" + this.kind + ", oldLine=" + this.oldLine + ", newLine=" + this.newLine + ", text=" + this.text + ", folded=" + this.folded + "]";
        }
    }

    /** Above this many line pairs the LCS table gets too big; fall back to whole-file replace. */
    static final long MAX_CELLS = 4_000_000L;

    private LineDiff() {
    }

    public static List<Row> diff(String before, String after, int context) {
        String[] a = split(before);
        String[] b = split(after);
        // Trim identical prefix and suffix first so localized edits in huge (>2000 line) files
        // still get exact minimal LCS diffs instead of tripping MAX_CELLS into replaceAll.
        int prefix = 0;
        int minLen = Math.min(a.length, b.length);
        while (prefix < minLen && a[prefix].equals(b[prefix])) {
            prefix++;
        }
        int suffix = 0;
        int maxSuffix = minLen - prefix;
        while (suffix < maxSuffix && a[a.length - 1 - suffix].equals(b[b.length - 1 - suffix])) {
            suffix++;
        }
        int midN = a.length - prefix - suffix;
        int midM = b.length - prefix - suffix;
        List<Row> rows = new ArrayList<>(Math.max(a.length, b.length));
        for (int i = 0; i < prefix; i++) {
            rows.add(new Row(Kind.SAME, i + 1, i + 1, a[i], 0));
        }
        if (midN > 0 || midM > 0) {
            if ((long) midN * midM > MAX_CELLS) {
                replaceAllRange(rows, a, prefix, midN, b, prefix, midM);
            } else {
                lcsRange(rows, a, prefix, midN, b, prefix, midM);
            }
        }
        int sufA = a.length - suffix;
        int sufB = b.length - suffix;
        for (int i = 0; i < suffix; i++) {
            rows.add(new Row(Kind.SAME, sufA + i + 1, sufB + i + 1, a[sufA + i], 0));
        }
        return fold(rows, context);
    }

    public static int changedLines(List<Row> rows) {
        int count = 0;
        for (Row row : rows) {
            if (row.kind() == Kind.ADD || row.kind() == Kind.REMOVE) {
                count++;
            }
        }
        return count;
    }

    private static String[] split(String text) {
        if (text == null || text.isEmpty()) {
            return new String[0];
        }
        return text.replace("\r\n", "\n").split("\n", -1);
    }

    private static void lcsRange(List<Row> rows, String[] a, int aOff, int n, String[] b, int bOff, int m) {
        int[][] len = new int[n + 1][m + 1];
        for (int i = n - 1; i >= 0; i--) {
            for (int j = m - 1; j >= 0; j--) {
                len[i][j] = a[aOff + i].equals(b[bOff + j]) ? len[i + 1][j + 1] + 1 : Math.max(len[i + 1][j], len[i][j + 1]);
            }
        }
        int i = 0;
        int j = 0;
        while (i < n || j < m) {
            if (i < n && j < m && a[aOff + i].equals(b[bOff + j])) {
                rows.add(new Row(Kind.SAME, aOff + i + 1, bOff + j + 1, a[aOff + i], 0));
                i++;
                j++;
            } else if (j < m && (i == n || len[i][j + 1] >= len[i + 1][j])) {
                rows.add(new Row(Kind.ADD, 0, bOff + j + 1, b[bOff + j], 0));
                j++;
            } else {
                rows.add(new Row(Kind.REMOVE, aOff + i + 1, 0, a[aOff + i], 0));
                i++;
            }
        }
    }

    private static void replaceAllRange(List<Row> rows, String[] a, int aOff, int n, String[] b, int bOff, int m) {
        for (int i = 0; i < n; i++) {
            rows.add(new Row(Kind.REMOVE, aOff + i + 1, 0, a[aOff + i], 0));
        }
        for (int j = 0; j < m; j++) {
            rows.add(new Row(Kind.ADD, 0, bOff + j + 1, b[bOff + j], 0));
        }
    }

    private static List<Row> fold(List<Row> rows, int context) {
        List<Row> out = new ArrayList<>();
        int i = 0;
        while (i < rows.size()) {
            if (rows.get(i).kind() != Kind.SAME) {
                out.add(rows.get(i++));
                continue;
            }
            int start = i;
            while (i < rows.size() && rows.get(i).kind() == Kind.SAME) {
                i++;
            }
            int end = i; // exclusive
            int keepHead = start == 0 ? 0 : context;
            int keepTail = end == rows.size() ? 0 : context;
            if (end - start <= keepHead + keepTail + 1) {
                out.addAll(rows.subList(start, end));
                continue;
            }
            out.addAll(rows.subList(start, start + keepHead));
            int folded = end - start - keepHead - keepTail;
            out.add(new Row(Kind.FOLD, 0, 0, "", folded, rows.subList(start + keepHead, end - keepTail)));
            out.addAll(rows.subList(end - keepTail, end));
        }
        return out;
    }
}
