package com.p2s.agent.script;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.p2s.agent.core.AbortSignal;
import com.p2s.agent.core.AgentTool;
import com.p2s.agent.core.AgentToolResult;
import com.p2s.agent.vfs.MemoryFs;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

class ScriptSandboxTest {
    private final ExecutorService pool = Executors.newFixedThreadPool(4);
    private final Set<String> threads = ConcurrentHashMap.newKeySet();
    private final MemoryFs fs = new MemoryFs().put("workspace/house.toml", MemoryFs.sampleToml());

    @AfterEach
    void shutdown() {
        pool.shutdownNow();
    }

    private static AgentTool tool(String name, AgentTool.ExecutionMode mode, Function<JsonObject, AgentToolResult> body) {
        return new AgentTool() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public JsonObject declaration() {
                return com.p2s.P2SJson.parse("{\"type\":\"function\",\"function\":{\"name\":\"" + name
                        + "\",\"description\":\"test tool\"}}").getAsJsonObject();
            }

            @Override
            public ExecutionMode executionMode() {
                return mode;
            }

            @Override
            public AgentToolResult execute(String id, JsonObject args, AbortSignal signal) {
                return body.apply(args);
            }
        };
    }

    private List<AgentTool> tools() {
        return com.p2s.P2SBackport.listOf(tool("read", AgentTool.ExecutionMode.PARALLEL, args -> {
                    threads.add(Thread.currentThread().getName());
                    try {
                        Thread.sleep(150);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    JsonObject payload = new JsonObject();
                    payload.addProperty("ok", true);
                    payload.addProperty("text", "T:" + args.get("path").getAsString());
                    return AgentToolResult.of(payload);
                }), tool("fail", AgentTool.ExecutionMode.SEQUENTIAL, args -> {
                    JsonObject payload = new JsonObject();
                    payload.addProperty("ok", false);
                    payload.addProperty("error", "boom");
                    return AgentToolResult.of(payload);
                }));
    }

    private ScriptSandbox.Result run(String source) {
        return run(source, new HashMap<>(), AbortSignal.create());
    }

    private ScriptSandbox.Result run(String source, Map<String, com.google.gson.JsonElement> store, AbortSignal signal) {
        return ScriptSandbox.run(source, tools(), fs, store, signal, pool, ScriptSandbox.Options.defaults());
    }

    @Test
    void returnsTextAndCallsTools() {
        ScriptSandbox.Result result = run("text('a'); return tools.read({path: 'x'}).text");
        assertTrue(result.ok(), result.error());
        assertEquals("a\nT:x", result.output());
        assertEquals(1, result.calls().size());
    }

    @Test
    void syntaxErrorsPointAtTheColumnAndExplainUnsupportedSpread() {
        ScriptSandbox.Result arrowRest = run("const c=[]; const add=(...a)=>a.forEach(q=>c.push(q)); add(1,2); return c.length;");
        assertFalse(arrowRest.ok());
        assertTrue(arrowRest.error().contains("column"), arrowRest.error());
        assertTrue(arrowRest.error().contains("<-- HERE"), arrowRest.error());
        assertFalse(arrowRest.error().contains("(function(){"), "the sandbox wrapper must not leak into the snippet");
        assertTrue(arrowRest.error().contains("function (...args)"), arrowRest.error());

        ScriptSandbox.Result spreadCall = run("const c=[]; c.push(...[1,2]); return c.length;");
        assertFalse(spreadCall.ok());
        assertTrue(spreadCall.error().contains(".apply(null, args)"), spreadCall.error());

        // Rest parameters on function expressions stay supported (array spread needs the modern Rhino tier).
        ScriptSandbox.Result fine = run("const f=function(...a){return a.length}; return 'n' + f(1,2);");
        assertTrue(fine.ok(), fine.error());
        assertEquals("n2", fine.output());
    }

    @Test
    void undeclaredToolArgumentsAreReportedNotSilentlyDropped() {
        AgentTool closed = new AgentTool() {
            @Override
            public String name() {
                return "save";
            }

            @Override
            public JsonObject declaration() {
                return com.p2s.P2SJson.parse("{\"type\":\"function\",\"function\":{\"name\":\"save\",\"parameters\":"
                        + "{\"type\":\"object\",\"properties\":{\"id\":{\"type\":\"string\"}},\"additionalProperties\":false}}}")
                        .getAsJsonObject();
            }

            @Override
            public AgentToolResult execute(String id, JsonObject args, AbortSignal signal) {
                JsonObject payload = new JsonObject();
                payload.addProperty("ok", true);
                return AgentToolResult.of(payload);
            }
        };
        ScriptSandbox.Result result = ScriptSandbox.run(
                "return tools.save({id: 'a', front_facing: 'south'}).ignored_arguments.join(',');",
                com.p2s.P2SBackport.listOf(closed), fs, new HashMap<>(), AbortSignal.create(), pool,
                ScriptSandbox.Options.defaults());
        assertTrue(result.ok(), result.error());
        assertEquals("front_facing", result.output());
        assertTrue(result.console().contains("ignored unknown argument(s): front_facing"), result.console());
        assertTrue(com.p2s.agent.core.ToolArguments.unknownKeys(closed, com.p2s.P2SJson.parse("{\"id\":\"a\"}")
                .getAsJsonObject()).isEmpty());
    }

    @Test
    void aToolThatRunsItsOwnScriptWorksInsideAScript() {
        // audit_build runs the build-audit scripts in a sandbox of its own; calling it from a script used to fail
        // with "Cannot overwrite existing ClassShutter object" because both shared the thread's Rhino Context.
        AgentTool inner = tool("inner", AgentTool.ExecutionMode.SEQUENTIAL, args -> {
            ScriptSandbox.Result nested = ScriptSandbox.run("return 6 * 7;", com.p2s.P2SBackport.<AgentTool>listOf(), fs,
                    new HashMap<>(), AbortSignal.create(), pool, ScriptSandbox.Options.defaults());
            JsonObject payload = new JsonObject();
            payload.addProperty("ok", nested.ok());
            payload.addProperty("value", nested.ok() ? nested.output() : nested.error());
            return AgentToolResult.of(payload);
        });
        ScriptSandbox.Result result = ScriptSandbox.run("var r = tools.inner({}); return r.value + '/' + r.value;",
                com.p2s.P2SBackport.listOf(inner), fs, new HashMap<>(), AbortSignal.create(), pool,
                ScriptSandbox.Options.defaults());
        assertTrue(result.ok(), result.error());
        assertEquals("42/42", result.output());
    }

    @Test
    void toolFailuresAreCatchableErrors() {
        ScriptSandbox.Result caught = run("try { tools.fail({}) } catch (e) { return 'caught: ' + e.message }");
        assertEquals("caught: fail: boom", caught.output());
        ScriptSandbox.Result uncaught = run("tools.fail({})");
        assertFalse(uncaught.ok());
        assertTrue(uncaught.error().contains("boom"));
        assertFalse(uncaught.calls().get(0).ok());
    }

    @Test
    void batchRunsReadOnlyCallsConcurrently() {
        ScriptSandbox.Result result = run("const t = Date.now(); const r = batch([{tool:'read',args:{path:'a'}},{tool:'read',args:{path:'b'}},"
                + "{tool:'read',args:{path:'c'}},{tool:'nope',args:{}}]); return r.map(x => x.ok ? x.result.text : 'E').join(',')"
                + " + ' fast=' + ((Date.now() - t) < 400)");
        assertEquals("T:a,T:b,T:c,E fast=true", result.output());
        assertTrue(threads.size() > 1);
    }

    @Test
    void failedBatchItemsStillExposeAResultObject() {
        ScriptSandbox.Result result = run("const r = batch([{tool:'read',args:{path:'a'}},{tool:'fail',args:{}},{tool:'nope',args:{}}]);"
                + " return r.map(q => q.result.text || ('E:' + q.result.ok + ':' + (q.result.error === q.error))).join(',')");
        assertTrue(result.ok(), result.error());
        assertEquals("T:a,E:false:true,E:false:true", result.output());
    }

    @Test
    void promiseAllStyleScriptsStillWork() {
        assertEquals("T:1T:2", run("const [a, b] = await Promise.all([tools.read({path:'1'}), tools.read({path:'2'})]); return a.text + b.text").output());
    }

    @Test
    void timeoutCannotBeCaughtByTheScript() {
        ScriptSandbox.Result result = run("// @options: {\"timeout_ms\": 1000}\ntry { while (true) {} } catch (e) { return 'caught' }");
        assertFalse(result.ok());
        assertEquals("Script timed out", result.error());
    }

    @Test
    void stopFromAnotherThreadEndsTheScriptAndCommitsNothing() {
        AbortSignal signal = AbortSignal.create();
        pool.execute(() -> {
            try {
                Thread.sleep(200);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            signal.abort("Stopped by user");
        });
        ScriptSandbox.Result result = run("fs.write('workspace/house.toml', fs.read('workspace/house.toml')); while (true) {}", new HashMap<>(), signal);
        assertFalse(result.ok());
        assertEquals("Stopped by user", result.error());
        assertTrue(fs.log.isEmpty());
    }

    @Test
    void fileWritesAreOneTransaction() {
        ScriptSandbox.Result failed = run("const d = ws.load('workspace/house.toml'); d.parts = []; ws.save('workspace/house.toml', d); throw new Error('nope')");
        assertFalse(failed.ok());
        assertTrue(fs.log.isEmpty(), "a failing script must not stage anything");

        ScriptSandbox.Result ok = run("const d = ws.load('workspace/house.toml');"
                + " d.parts.push({name: 'dome', priority: 2, actions: geo.dome({center: [2, 5, 2], radius: 3, block: 'minecraft:glass'})});"
                + " ws.save('workspace/house.toml', d); return d.parts.length");
        assertTrue(ok.ok(), ok.error());
        assertEquals("3", ok.output());
        assertEquals(com.p2s.P2SBackport.listOf("write workspace/house.toml"), fs.log);
        assertTrue(fs.files.get("workspace/house.toml").contains("name = \"dome\""));
    }

    @Test
    void readOnlyRootsAndJavaAreUnreachable() {
        assertTrue(run("fs.write('skills/x/SKILL.md', 'hi')").error().contains("Read-only"));
        assertFalse(run("return java.lang.System.getProperty('user.home')").ok());
        assertEquals("undefined", run("return typeof Packages").output());
    }

    @Test
    void storeIsKeptOnlyForSuccessfulScripts() {
        Map<String, com.google.gson.JsonElement> store = new HashMap<>();
        ScriptSandbox.Result saved = run("store('k', {a: 1}); return load('k').a", store, AbortSignal.create());
        assertEquals("1", saved.output());
        assertEquals(1, saved.storeUpdates().get("k").getAsJsonObject().get("a").getAsInt());
        ScriptSandbox.Result failed = run("store('k2', 1); throw new Error('x')", store, AbortSignal.create());
        assertTrue(failed.storeUpdates().isEmpty());
    }

    @Test
    void loopClosuresAreFixedInsideTheSandbox() {
        assertEquals("0,1,2", run("const fs2 = []; for (let i = 0; i < 3; i++) { fs2.push(() => i) } return fs2.map(f => f()).join()").output());
    }

    @Test
    void exitEndsSuccessfully() {
        ScriptSandbox.Result result = run("text('before'); exit(); text('after')");
        assertTrue(result.ok());
        assertEquals("before", result.output());
    }

    @Test
    void payloadListsNestedCalls() {
        JsonObject payload = run("tools.read({path:'a'}); try { tools.fail({}) } catch (e) {} return 'done'").toPayload(10);
        assertEquals(2, payload.get("nested_call_count").getAsInt());
        assertEquals(1, payload.get("nested_call_failures").getAsInt());
        assertEquals("Script completed", payload.get("status").getAsString());
    }

    @Test
    void gcReclaimsDeadGarbageInsteadOfFalseLowMemoryAbort() {
        Runtime rt = Runtime.getRuntime();
        rt.gc();
        long used = rt.totalMemory() - rt.freeMemory();
        long headroom = Math.max(0L, rt.maxMemory() - used);
        // Retain at most 1/3 of current free headroom (capped at 32 MiB) so Bootstrap-heavy MC versions
        // like 1.18.2 cannot OOM the test worker itself before releasing dead garbage.
        long target = Math.min(32L * 1024 * 1024, headroom / 3);
        List<byte[]> garbage = new java.util.ArrayList<>();
        long allocated = 0;
        while (allocated + 1024 * 1024 <= target) {
            garbage.add(new byte[1024 * 1024]);
            allocated += 1024 * 1024;
        }
        garbage.clear();
        ScriptSandbox.Result result = run("let sum = 0; for (let i = 0; i < 20000; i++) sum += i; return sum");
        assertTrue(result.ok(), result.error());
        assertEquals("199990000", result.output());
    }

    @Test
    void commitPhaseAbortsWhenScriptTimeoutExpiresMidCommit() {
        final MemoryFs delegate = new MemoryFs();
        final java.util.List<String> written = new java.util.ArrayList<>();
        com.p2s.agent.vfs.VirtualFs slowFs = new com.p2s.agent.vfs.VirtualFs() {
            @Override
            public List<Entry> list(String dir) throws com.p2s.agent.vfs.VfsException {
                return delegate.list(dir);
            }

            @Override
            public String read(String path) throws com.p2s.agent.vfs.VfsException {
                return delegate.read(path);
            }

            @Override
            public String readCommitted(String path) throws com.p2s.agent.vfs.VfsException {
                return delegate.readCommitted(path);
            }

            @Override
            public boolean exists(String path) {
                return delegate.exists(path);
            }

            @Override
            public boolean isDirectory(String path) {
                return delegate.isDirectory(path);
            }

            @Override
            public void write(String path, String content) {
                written.add(path);
                try {
                    Thread.sleep(220);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                delegate.write(path, content);
            }

            @Override
            public void delete(String path) throws com.p2s.agent.vfs.VfsException {
                delegate.delete(path);
            }

            @Override
            public void move(String from, String to) throws com.p2s.agent.vfs.VfsException {
                delegate.move(from, to);
            }
        };
        ScriptSandbox.Options opts = new ScriptSandbox.Options(180, 10_000);
        ScriptSandbox.Result res = ScriptSandbox.run(
                "fs.write('workspace/a.toml', 'a'); fs.write('workspace/b.toml', 'b'); fs.write('workspace/c.toml', 'c');",
                com.p2s.P2SBackport.listOf(), slowFs, new HashMap<>(), AbortSignal.create(),
                r -> r.run(), opts);
        assertFalse(res.ok(), "Commit exceeding script timeout must fail");
        assertTrue(res.error().toLowerCase().contains("timed out"), "Unexpected error: " + res.error());
        assertTrue(written.size() < 3, "Remaining writes must be aborted once deadline passes, wrote=" + written);
    }

    @Test
    void parallelBatchWorkersInheritActiveScriptSignal() {
        final java.util.concurrent.atomic.AtomicInteger seenSignal = new java.util.concurrent.atomic.AtomicInteger();
        AgentTool probe = tool("probe", AgentTool.ExecutionMode.PARALLEL, args -> {
            if (ScriptSandbox.currentSignal() != null) {
                seenSignal.incrementAndGet();
            }
            JsonObject ok = new JsonObject();
            ok.addProperty("ok", true);
            return AgentToolResult.of(ok);
        });
        ScriptSandbox.Result res = ScriptSandbox.run(
                "const r = batch([{tool:'probe',args:{}},{tool:'probe',args:{}}]); return r.length;",
                com.p2s.P2SBackport.listOf(probe), new MemoryFs(), new HashMap<>(),
                AbortSignal.create(), pool, ScriptSandbox.Options.defaults());
        assertTrue(res.ok(), res.error());
        assertEquals("2", res.output());
        assertEquals(2, seenSignal.get(), "Parallel batch worker threads must inherit ACTIVE_SIGNAL");
    }
}
