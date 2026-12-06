package com.p2s.agent.script;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.p2s.agent.core.AbortSignal;
import com.p2s.agent.vfs.VfsException;
import com.p2s.agent.vfs.VirtualFs;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * {@code audit_build} as a script: the {@code build-audit} skill's {@code subdocs/audit.js} defines {@code check()} and
 * {@code runAudit()}, every {@code subdocs/check-*.js} registers checks, and the run ends with
 * {@code return runAudit(ARGS)}. The files are concatenated into one sandbox run with {@code world.scan()} and
 * no file or tool access; error line numbers are mapped back to the file they came from.
 */
public final class AuditScript {
    public static final String SKILL_ID = "build-audit";
    public static final String CORE_PATH = "subdocs/audit.js";
    public static final String CHECK_PREFIX = "subdocs/check-";
    public static final long TIMEOUT_MS = 60_000L;
    public static final int MAX_OUTPUT_CHARS = 100_000;
    private static final Pattern LINE = Pattern.compile("\\(line (\\d+)(, column \\d+)?\\)");

    private AuditScript() {
    }

    /** One script file: a display name such as {@code skills/build-audit/subdocs/check-x.js} and its text. */
    public static final class Source {
        final String name;
        final String text;

        public Source(String name, String text) {
            this.name = name;
            this.text = text == null ? "" : text;
        }
    }

    public static final class Composed {
        final String source;
        final List<String> names;
        final List<Integer> firstLines;

        Composed(String source, List<String> names, List<Integer> firstLines) {
            this.source = source;
            this.names = names;
            this.firstLines = firstLines;
        }

        public String source() {
            return source;
        }

        /** Rewrites {@code (line N)} of the combined script as {@code (file line M)}. */
        public String mapError(String error) {
            if (error == null) {
                return "";
            }
            Matcher m = LINE.matcher(error);
            StringBuffer out = new StringBuffer();
            while (m.find()) {
                int line = Integer.parseInt(m.group(1));
                String replacement = m.group(0);
                for (int i = names.size() - 1; i >= 0; i--) {
                    if (line >= firstLines.get(i)) {
                        replacement = "(" + names.get(i) + " line " + (line - firstLines.get(i) + 1)
                                + (m.group(2) == null ? "" : m.group(2)) + ")";
                        break;
                    }
                }
                m.appendReplacement(out, Matcher.quoteReplacement(replacement));
            }
            m.appendTail(out);
            return out.toString();
        }
    }

    public static Composed compose(Source core, List<Source> checks, JsonObject args) {
        StringBuilder sb = new StringBuilder();
        List<String> names = new ArrayList<>();
        List<Integer> firstLines = new ArrayList<>();
        sb.append("var ARGS = ").append(args == null ? "{}" : args.toString()).append(";\n");
        int line = 2;
        List<Source> all = new ArrayList<>();
        all.add(core);
        all.addAll(checks);
        for (Source source : all) {
            sb.append("// ---- ").append(source.name).append('\n');
            line++;
            names.add(source.name);
            firstLines.add(line);
            String text = source.text.replace("\r\n", "\n");
            if (text.startsWith("\uFEFF")) {
                text = text.substring(1);
            }
            sb.append(text);
            if (!text.endsWith("\n")) {
                sb.append('\n');
            }
            line += countLines(text);
        }
        sb.append("return runAudit(ARGS);\n");
        return new Composed(sb.toString(), names, firstLines);
    }

    private static int countLines(String text) {
        int n = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                n++;
            }
        }
        return text.endsWith("\n") ? n : n + 1;
    }

    /** Runs a composed audit; returns the audit_build payload or {@code {ok:false, error}}. */
    public static JsonObject run(Composed composed, ScriptSandbox.WorldApi world, AbortSignal signal) {
        ScriptSandbox.Result result = ScriptSandbox.run(composed.source, new ArrayList<>(), EMPTY_FS, new HashMap<>(),
                signal == null ? AbortSignal.create() : signal, null,
                new ScriptSandbox.Options(TIMEOUT_MS, MAX_OUTPUT_CHARS), world);
        if (!result.ok()) {
            return error(composed.mapError(result.error()));
        }
        try {
            JsonElement parsed = com.p2s.P2SJson.parse(result.output());
            if (parsed == null || !parsed.isJsonObject()) {
                return error("audit.js must return an object from runAudit(ARGS)");
            }
            return parsed.getAsJsonObject();
        } catch (RuntimeException ex) {
            return error("audit_build output is not JSON: " + ScriptSandbox.truncate(result.output(), 300));
        }
    }

    private static JsonObject error(String message) {
        JsonObject payload = new JsonObject();
        payload.addProperty("ok", false);
        payload.addProperty("tool", "audit_build");
        payload.addProperty("error", message);
        return payload;
    }

    /** Audit scripts read the world through world.scan only. */
    static final VirtualFs EMPTY_FS = new VirtualFs() {
        @Override
        public List<Entry> list(String dir) {
            return new ArrayList<>();
        }

        @Override
        public String read(String path) throws VfsException {
            throw new VfsException("audit scripts have no file access; use world.scan");
        }

        @Override
        public boolean exists(String path) {
            return false;
        }

        @Override
        public boolean isDirectory(String path) {
            return false;
        }

        @Override
        public void write(String path, String content) throws VfsException {
            throw new VfsException("audit scripts are read-only");
        }

        @Override
        public void delete(String path) throws VfsException {
            throw new VfsException("audit scripts are read-only");
        }

        @Override
        public void move(String from, String to) throws VfsException {
            throw new VfsException("audit scripts are read-only");
        }
    };
}
