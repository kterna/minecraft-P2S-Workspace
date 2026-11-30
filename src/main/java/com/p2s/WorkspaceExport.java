package com.p2s;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.google.gson.JsonObject;

import java.util.concurrent.TimeUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/** Retains one serialization per exporting connection while it reads successive pages. */
final class WorkspaceExport<P> {
    static final class Revision {
        private final String committed;
        private final String staged;
        private final boolean pending;

        public Revision(String committed, String staged, boolean pending) {
            this.committed = committed;
            this.staged = staged;
            this.pending = pending;
        }

        static Revision from(JsonObject reply) {
            return new Revision(reply.get("committed_revision").getAsString(),
                    reply.get("staged_revision").getAsString(), reply.get("has_pending").getAsBoolean());
        }

        void writeTo(JsonObject payload) {
            payload.addProperty("committed_revision", committed);
            payload.addProperty("staged_revision", staged);
            payload.addProperty("has_pending", pending);
        }

        public String committed() {
            return committed;
        }

        public String staged() {
            return staged;
        }

        public boolean pending() {
            return pending;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Revision)) return false;
            Revision other = (Revision) o;
            return java.util.Objects.equals(this.committed, other.committed) && java.util.Objects.equals(this.staged, other.staged) && this.pending == other.pending;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(committed, staged, pending);
        }

        @Override
        public String toString() {
            return "Revision[committed=" + this.committed + ", staged=" + this.staged + ", pending=" + this.pending + "]";
        }
    }

    static Map<String, Revision> revisions(JsonObject files) {
        Map<String, Revision> result = new LinkedHashMap<>();
        files.entrySet().forEach(entry -> result.put(entry.getKey(), Revision.from(entry.getValue().getAsJsonObject())));
        return result;
    }

    static final class Version {
        private final String project;
        private final String path;
        private final boolean committed;
        private final Revision revision;

        public Version(String project, String path, boolean committed, Revision revision) {
            this.project = project;
            this.path = path;
            this.committed = committed;
            this.revision = revision;
        }

        public String project() {
            return project;
        }

        public String path() {
            return path;
        }

        public boolean committed() {
            return committed;
        }

        public Revision revision() {
            return revision;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Version)) return false;
            Version other = (Version) o;
            return java.util.Objects.equals(this.project, other.project) && java.util.Objects.equals(this.path, other.path) && this.committed == other.committed && java.util.Objects.equals(this.revision, other.revision);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(project, path, committed, revision);
        }

        @Override
        public String toString() {
            return "Version[project=" + this.project + ", path=" + this.path + ", committed=" + this.committed + ", revision=" + this.revision + "]";
        }
    }
    static final class Page {
        private final String text;
        private final int length;

        public Page(String text, int length) {
            this.text = text;
            this.length = length;
        }

        public String text() {
            return text;
        }

        public int length() {
            return length;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Page)) return false;
            Page other = (Page) o;
            return java.util.Objects.equals(this.text, other.text) && this.length == other.length;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(text, length);
        }

        @Override
        public String toString() {
            return "Page[text=" + this.text + ", length=" + this.length + "]";
        }
    }
    private static final class Source {
        private final Version version;
        private final String text;

        private Source(Version version, String text) {
            this.version = version;
            this.text = text;
        }

        public Version version() {
            return version;
        }

        public String text() {
            return text;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Source)) return false;
            Source other = (Source) o;
            return java.util.Objects.equals(this.version, other.version) && java.util.Objects.equals(this.text, other.text);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(version, text);
        }

        @Override
        public String toString() {
            return "Source[version=" + this.version + ", text=" + this.text + "]";
        }
    }

    private final Cache<P, Source> sources = CacheBuilder.newBuilder()
            .weakKeys().maximumWeight(8 * 1024 * 1024)
            .weigher((P player, Source source) -> source.text().length())
            .expireAfterAccess(30, TimeUnit.SECONDS).build();

    Page read(P player, Version version, int offset, Supplier<String> serialize) {
        Source source = offset == 0 ? null : sources.getIfPresent(player);
        if (source == null || !source.version().equals(version)) source = new Source(version, serialize.get());
        String text = source.text();
        if (offset < 0 || offset > text.length()) throw new IllegalArgumentException("Invalid workspace text offset");
        int end = offset + Math.min(24_000, text.length() - offset);
        if (end < text.length() && Character.isHighSurrogate(text.charAt(end - 1))) end--;
        if (end < text.length()) sources.put(player, source);
        else release(player);
        return new Page(text.substring(offset, end), text.length());
    }

    void release(P player) {
        sources.invalidate(player);
    }
}
