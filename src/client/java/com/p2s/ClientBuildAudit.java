package com.p2s;

import com.google.gson.JsonObject;
import com.p2s.agent.core.AbortSignal;
import com.p2s.agent.script.AuditScript;
import com.p2s.agent.script.ScriptSandbox;
import com.p2s.store.SkillStore;

import java.util.List;

/** Runs {@code audit_build}: the build-audit skill's scripts over one {@code world.scan()}. */
public final class ClientBuildAudit {
    private ClientBuildAudit() {
    }

    public static JsonObject run(JsonObject args, ScriptSandbox.WorldApi world, AbortSignal signal) {
        List<AuditScript.Source> sources;
        try {
            sources = SkillStore.auditScriptSources();
        } catch (RuntimeException ex) {
            JsonObject payload = new JsonObject();
            payload.addProperty("ok", false);
            payload.addProperty("tool", "audit_build");
            payload.addProperty("error", "Cannot load the build-audit scripts: " + ex.getMessage());
            return payload;
        }
        AuditScript.Composed composed = AuditScript.compose(sources.get(0), sources.subList(1, sources.size()),
                args == null ? new JsonObject() : args);
        return AuditScript.run(composed, world, signal);
    }
}
