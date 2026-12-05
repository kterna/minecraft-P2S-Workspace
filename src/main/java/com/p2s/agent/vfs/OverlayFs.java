package com.p2s.agent.vfs;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * Transaction over a {@link VirtualFs}: writes, deletes and moves are kept in memory and
 * reach the base only through {@link #commit()}. {@code sh} and {@code script} run on an
 * overlay so a failed or stopped run leaves no half-edited files.
 */
public final class OverlayFs implements VirtualFs {
    private static final String DELETED = "\u0000deleted";

    private final VirtualFs base;
    private final Map<String, String> changes = new LinkedHashMap<>();
    private final List<String[]> moves = new ArrayList<>();
    /** Base paths explicitly deleted (or replaced via non-move) and eligible for pre-move deletion. */
    private final Set<String> explicitDeletes = new LinkedHashSet<>();
    /** Base paths already scheduled as move sources; must not be pre-deleted before moves run. */
    private final Set<String> pendingMoveSources = new LinkedHashSet<>();
    /** Paths deleted from {@code base} before a subsequent move targeted the same path. */
    private final Set<String> preDeletes = new LinkedHashSet<>();
    /** Targets of pending server-side moves, readable before commit. */
    private final Map<String, String> movedTargets = new LinkedHashMap<>();
    private final long maxBytes;
    private long bytes;

    public OverlayFs(VirtualFs base, long maxBytes) {
        this.base = base;
        this.maxBytes = maxBytes;
    }

    public boolean hasChanges() {
        return !changes.isEmpty() || !moves.isEmpty() || !preDeletes.isEmpty();
    }

    /** Paths written or deleted so far, in first-touch order. */
    public Set<String> changedPaths() {
        return new LinkedHashSet<>(changes.keySet());
    }

    @Override
    public List<Entry> list(String dir) throws VfsException {
        String normalized = VfsPaths.normalize(dir, true);
        Map<String, Entry> entries = new LinkedHashMap<>();
        if (normalized.isEmpty() || base.isDirectory(normalized)) {
            for (Entry entry : base.list(normalized)) {
                entries.put(entry.path(), entry);
            }
        }
        String prefix = normalized.isEmpty() ? "" : normalized + "/";
        Map<String, String> overlay = new LinkedHashMap<>(movedTargets);
        overlay.putAll(changes);
        for (Map.Entry<String, String> change : overlay.entrySet()) {
            String path = change.getKey();
            if (!path.startsWith(prefix)) {
                continue;
            }
            String rest = path.substring(prefix.length());
            int slash = rest.indexOf('/');
            if (DELETED.equals(change.getValue())) {
                if (slash < 0) {
                    entries.remove(path);
                }
                continue;
            }
            if (slash < 0) {
                entries.put(path, new Entry(path, false));
            } else {
                String child = prefix + rest.substring(0, slash);
                entries.putIfAbsent(child, new Entry(child, true));
            }
        }
        if (entries.isEmpty() && !normalized.isEmpty() && !isDirectory(normalized)) {
            throw new VfsException("Not a directory: " + normalized);
        }
        return new ArrayList<>(entries.values());
    }

    @Override
    public String read(String path) throws VfsException {
        String normalized = VfsPaths.normalize(path, false);
        String changed = lookup(normalized);
        if (DELETED.equals(changed)) {
            throw new VfsException("No such file: " + normalized);
        }
        return changed != null ? changed : base.read(normalized);
    }

    @Override
    public String readCommitted(String path) throws VfsException {
        return base.readCommitted(path);
    }

    @Override
    public boolean exists(String path) {
        try {
            String normalized = VfsPaths.normalize(path, false);
            String changed = lookup(normalized);
            if (changed != null) {
                return !DELETED.equals(changed);
            }
            if (base.isDirectory(normalized)) {
                return isDirectory(normalized);
            }
            return base.exists(normalized) || isDirectory(normalized);
        } catch (VfsException ex) {
            return false;
        }
    }

    @Override
    public boolean isDirectory(String path) {
        try {
            String normalized = VfsPaths.normalize(path, true);
            if (normalized.isEmpty() || VfsPaths.ROOTS.contains(normalized)) {
                return true;
            }
            if (base.isDirectory(normalized)) {
                for (Entry entry : base.list(normalized)) {
                    if (entry == null) {
                        continue;
                    }
                    if (entry.directory()) {
                        if (isDirectory(entry.path())) {
                            return true;
                        }
                    } else if (!DELETED.equals(changes.get(entry.path())) || movedTargets.containsKey(entry.path())) {
                        return true;
                    }
                }
            }
            String prefix = normalized + "/";
            for (Map.Entry<String, String> change : changes.entrySet()) {
                if (change.getKey().startsWith(prefix) && !DELETED.equals(change.getValue())) {
                    return true;
                }
            }
            for (String target : movedTargets.keySet()) {
                if (target.startsWith(prefix)) {
                    return true;
                }
            }
            return false;
        } catch (VfsException ex) {
            return false;
        }
    }

    @Override
    public void write(String path, String content) throws VfsException {
        String normalized = VfsPaths.normalize(path, false);
        if (!VfsPaths.isWorkspaceFile(normalized)) {
            throw new VfsException("Read-only path: " + normalized + " (only workspace/ is writable)");
        }
        if (isDirectory(normalized)) {
            throw new VfsException("Is a directory: " + normalized);
        }
        ensureNoAncestorFile(normalized);
        String text = content == null ? "" : content;
        bytes += text.length();
        if (bytes > maxBytes) {
            throw new VfsException("Write limit exceeded (" + maxBytes + " characters per run)");
        }
        changes.put(normalized, text);
        explicitDeletes.remove(normalized);
    }

    @Override
    public void delete(String path) throws VfsException {
        String normalized = VfsPaths.normalize(path, false);
        if (!VfsPaths.isWorkspaceFile(normalized)) {
            throw new VfsException("Read-only path: " + normalized);
        }
        if (!exists(normalized)) {
            throw new VfsException("No such file: " + normalized);
        }
        changes.put(normalized, DELETED);
        if (base.exists(normalized) && !pendingMoveSources.contains(normalized) && !movedTargets.containsKey(normalized)) {
            explicitDeletes.add(normalized);
        }
    }

    @Override
    public void move(String from, String to) throws VfsException {
        String source = VfsPaths.normalize(from, false);
        String target = VfsPaths.normalize(to, false);
        if (!VfsPaths.isWorkspaceFile(source) || !VfsPaths.isWorkspaceFile(target)) {
            throw new VfsException("Only workspace files can be moved");
        }
        if (exists(target)) {
            throw new VfsException("Target exists: " + target);
        }
        if (isDirectory(target)) {
            throw new VfsException("Is a directory: " + target);
        }
        ensureNoAncestorFile(target);
        String content = read(source);
        boolean pristine = !changes.containsKey(source)
                && !movedTargets.containsKey(source)
                && !movedTargets.containsKey(target)
                && base.exists(source);
        if (pristine) {
            // Keep the server record (origin, size, history) by moving it at commit time.
            // Only pre-delete target if it was explicitly deleted (never if it is a pending move source).
            if (explicitDeletes.remove(target)) {
                preDeletes.add(target);
            }
            moves.add(new String[]{source, target});
            pendingMoveSources.add(source);
            changes.put(source, DELETED);
            changes.remove(target);
            movedTargets.put(target, content);
        } else {
            changes.put(target, content);
            explicitDeletes.remove(target);
            changes.put(source, DELETED);
            if (base.exists(source) && !pendingMoveSources.contains(source) && !movedTargets.containsKey(source)) {
                explicitDeletes.add(source);
            }
        }
    }

    private void ensureNoAncestorFile(String normalized) throws VfsException {
        int slash = normalized.indexOf('/');
        while (slash > 0) {
            int next = normalized.indexOf('/', slash + 1);
            if (next < 0) {
                break;
            }
            String ancestor = normalized.substring(0, next);
            if (exists(ancestor) && !isDirectory(ancestor)) {
                throw new VfsException("Parent path is a file: " + ancestor);
            }
            slash = next;
        }
    }

    /** Overlay state of a path: content, {@link #DELETED}, or null when untouched. */
    private String lookup(String normalized) {
        String changed = changes.get(normalized);
        return changed != null ? changed : movedTargets.get(normalized);
    }

    /** Applies pre-move deletes, then moves, then deletes, then final file contents. */
    public List<CommitResult> commit() {
        return commit(null);
    }

    /**
     * Applies pending changes to {@code base}, checking {@code isAborted} before each operation.
     * Operations that fail or are skipped due to abort remain recorded in the overlay.
     */
    public List<CommitResult> commit(BooleanSupplier isAborted) {
        List<CommitResult> results = new ArrayList<>();
        boolean aborted = false;

        Iterator<String> preIt = preDeletes.iterator();
        while (preIt.hasNext()) {
            String path = preIt.next();
            if (isAborted != null && isAborted.getAsBoolean()) {
                results.add(new CommitResult(path, "aborted before commit", false));
                aborted = true;
                break;
            }
            try {
                base.delete(path);
                preIt.remove();
            } catch (VfsException ex) {
                results.add(new CommitResult(path, ex.getMessage(), false));
            }
        }

        Set<String> completedMoveSources = new LinkedHashSet<>();
        Iterator<String[]> moveIt = moves.iterator();
        while (moveIt.hasNext()) {
            String[] move = moveIt.next();
            if (aborted || (isAborted != null && isAborted.getAsBoolean())) {
                results.add(new CommitResult(move[1], "aborted before commit", false));
                aborted = true;
                continue;
            }
            try {
                base.move(move[0], move[1]);
                completedMoveSources.add(move[0]);
                pendingMoveSources.remove(move[0]);
                movedTargets.remove(move[1]);
                if (DELETED.equals(changes.get(move[0]))) {
                    changes.remove(move[0]);
                }
                moveIt.remove();
                results.add(new CommitResult(move[1], "moved from " + move[0], true));
            } catch (VfsException ex) {
                results.add(new CommitResult(move[1], ex.getMessage(), false));
            }
        }

        List<String> deletePaths = new ArrayList<>();
        for (Map.Entry<String, String> change : changes.entrySet()) {
            if (DELETED.equals(change.getValue())
                    && !completedMoveSources.contains(change.getKey())
                    && !pendingMoveSources.contains(change.getKey())) {
                deletePaths.add(change.getKey());
            }
        }
        for (String path : deletePaths) {
            if (aborted || (isAborted != null && isAborted.getAsBoolean())) {
                results.add(new CommitResult(path, "aborted before commit", false));
                aborted = true;
                continue;
            }
            try {
                base.delete(path);
                changes.remove(path);
                explicitDeletes.remove(path);
                results.add(new CommitResult(path, "deleted", true));
            } catch (VfsException ex) {
                results.add(new CommitResult(path, ex.getMessage(), false));
            }
        }

        List<Map.Entry<String, String>> writeEntries = new ArrayList<>();
        for (Map.Entry<String, String> change : changes.entrySet()) {
            if (!DELETED.equals(change.getValue())) {
                writeEntries.add(change);
            }
        }
        for (Map.Entry<String, String> change : writeEntries) {
            if (aborted || (isAborted != null && isAborted.getAsBoolean())) {
                results.add(new CommitResult(change.getKey(), "aborted before commit", false));
                aborted = true;
                continue;
            }
            try {
                base.write(change.getKey(), change.getValue());
                changes.remove(change.getKey());
                explicitDeletes.remove(change.getKey());
                results.add(new CommitResult(change.getKey(), "written", true));
            } catch (VfsException ex) {
                results.add(new CommitResult(change.getKey(), ex.getMessage(), false));
            }
        }
        return results;
    }

    @Override
    public String toString() {
        return "OverlayFs" + changes.keySet();
    }

    public static final class CommitResult {
        private final String path;
        private final String message;
        private final boolean ok;

        public CommitResult(String path, String message, boolean ok) {
            this.path = path;
            this.message = message;
            this.ok = ok;
        }

        public String path() {
            return path;
        }

        public String message() {
            return message;
        }

        public boolean ok() {
            return ok;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof CommitResult)) return false;
            CommitResult other = (CommitResult) o;
            return java.util.Objects.equals(this.path, other.path) && java.util.Objects.equals(this.message, other.message) && this.ok == other.ok;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(path, message, ok);
        }

        @Override
        public String toString() {
            return "CommitResult[path=" + this.path + ", message=" + this.message + ", ok=" + this.ok + "]";
        }
    }
}
