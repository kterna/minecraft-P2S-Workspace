package com.p2s.agent.tool;

import com.google.gson.JsonObject;

import java.util.Objects;
import java.util.Set;

/** Tool metadata shared by protocol generation and execution scheduling. */
public final class ToolDefinition {
    private final String name;
    private final boolean clientTool;
    private final Set<Effect> effects;
    private final JsonObject declaration;

    public ToolDefinition(String name, boolean clientTool, Set<Effect> effects, JsonObject declaration) {
        Objects.requireNonNull(name, "name");
        effects = com.p2s.P2SBackport.setCopyOf(effects);
        declaration = declaration.deepCopy();
        if (!name.equals(declaration.getAsJsonObject("function").get("name").getAsString())) {
        throw new IllegalArgumentException("Tool declaration name does not match " + name);
        }
        this.name = name;
        this.clientTool = clientTool;
        this.effects = effects;
        this.declaration = declaration;
    }

    public JsonObject declaration() {
        return declaration.deepCopy();
    }

    public boolean readOnly() {
        return effects.isEmpty();
    }

    public enum Effect {
        SESSION_STATE,
        PROJECT_STATE,
        INTERACTION,
        SUBAGENT_STATE
    }

    public String name() {
        return name;
    }

    public boolean clientTool() {
        return clientTool;
    }

    public Set<Effect> effects() {
        return effects;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ToolDefinition)) return false;
        ToolDefinition other = (ToolDefinition) o;
        return java.util.Objects.equals(this.name, other.name) && this.clientTool == other.clientTool && java.util.Objects.equals(this.effects, other.effects) && java.util.Objects.equals(this.declaration, other.declaration);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(name, clientTool, effects, declaration);
    }

    @Override
    public String toString() {
        return "ToolDefinition[name=" + this.name + ", clientTool=" + this.clientTool + ", effects=" + this.effects + ", declaration=" + this.declaration + "]";
    }
}
