package com.p2s.agent.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Reports arguments a tool's schema does not declare. Tools read only the keys they know, so an
 * unknown key (a misspelling, or a parameter the model assumed exists) used to vanish silently;
 * the result now names it so the model can tell the value had no effect.
 */
public final class ToolArguments {
    public static final String IGNORED_KEY = "ignored_arguments";

    /** Undeclared spellings a tool still honours, so they are not reported as ignored. */
    private static final java.util.Map<String, java.util.Set<String>> ACCEPTED_ALIASES =
            java.util.Collections.singletonMap("find", com.p2s.P2SBackport.setOf("glob", "name"));

    private ToolArguments() {
    }

    /** Keys of {@code arguments} missing from the declared properties of a closed schema; empty when unknown. */
    public static List<String> unknownKeys(AgentTool tool, JsonObject arguments) {
        List<String> unknown = new ArrayList<>();
        if (tool == null || arguments == null || arguments.entrySet().isEmpty()) {
            return unknown;
        }
        JsonObject parameters = parameters(tool.declaration());
        if (parameters == null || !parameters.has("properties") || !parameters.get("properties").isJsonObject()) {
            return unknown;
        }
        JsonElement additional = parameters.get("additionalProperties");
        if (additional == null || !additional.isJsonPrimitive() || additional.getAsBoolean()) {
            return unknown;
        }
        JsonObject properties = parameters.getAsJsonObject("properties");
        java.util.Set<String> aliases = ACCEPTED_ALIASES.getOrDefault(tool.name(), java.util.Collections.emptySet());
        for (java.util.Map.Entry<String, JsonElement> entry : arguments.entrySet()) {
            String key = entry.getKey();
            if (!properties.has(key) && !aliases.contains(key)) {
                unknown.add(key);
            }
        }
        return unknown;
    }

    /** Adds {@link #IGNORED_KEY} to a result payload; returns the payload unchanged when nothing was ignored. */
    public static JsonObject annotate(JsonObject payload, List<String> unknown) {
        if (payload == null || unknown == null || unknown.isEmpty()) {
            return payload;
        }
        JsonArray names = new JsonArray();
        for (String key : unknown) {
            names.add(key);
        }
        payload.add(IGNORED_KEY, names);
        return payload;
    }

    public static AgentToolResult annotate(AgentToolResult result, List<String> unknown) {
        if (result == null || unknown == null || unknown.isEmpty()) {
            return result;
        }
        return new AgentToolResult(annotate(result.content(), unknown), result.isError(), result.control(), result.images());
    }

    private static JsonObject parameters(JsonObject declaration) {
        if (declaration == null) {
            return null;
        }
        JsonObject holder = declaration.has("function") && declaration.get("function").isJsonObject()
                ? declaration.getAsJsonObject("function") : declaration;
        for (String key : new String[]{"parameters", "input_schema", "parametersJsonSchema"}) {
            if (holder.has(key) && holder.get(key).isJsonObject()) {
                return holder.getAsJsonObject(key);
            }
        }
        return null;
    }
}
