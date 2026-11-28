package com.p2s.agent.tool;

import com.google.gson.JsonObject;
import com.p2s.agent.core.AbortSignal;
import com.p2s.agent.core.AgentTool;
import com.p2s.agent.core.AgentToolResult;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;

/**
 * Exposes registry handlers as loop tools in catalog order. Read-only catalog tools run in
 * parallel with adjacent read-only calls; every tool with an effect is a barrier.
 */
public final class RegistryTools {
    private RegistryTools() {
    }

    /**
     * @param isActive extra liveness check (run ownership); combined with the abort signal
     * @param control  decides whether a finished call hands control to the user; may be null
     */
    public static List<AgentTool> from(ToolRegistry registry, BooleanSupplier isActive,
                                       BiFunction<String, JsonObject, AgentToolResult.Control> control) {
        return from(registry, ToolCatalog.all(), isActive, control);
    }

    /** Tools of {@code catalog} that the registry implements and allows, in catalog order. */
    public static List<AgentTool> from(ToolRegistry registry, List<ToolDefinition> catalog, BooleanSupplier isActive,
                                       BiFunction<String, JsonObject, AgentToolResult.Control> control) {
        List<AgentTool> tools = new ArrayList<>();
        for (ToolDefinition definition : catalog) {
            if (registry.isAvailable(definition.name())) {
                tools.add(new Adapter(definition, registry, isActive, control));
            }
        }
        return com.p2s.P2SBackport.listCopyOf(tools);
    }

    private static final class Adapter implements AgentTool {
        private final ToolDefinition definition;
        private final ToolRegistry registry;
        private final BooleanSupplier isActive;
        private final BiFunction<String, JsonObject, AgentToolResult.Control> control;

        private Adapter(ToolDefinition definition, ToolRegistry registry, BooleanSupplier isActive, BiFunction<String, JsonObject, AgentToolResult.Control> control) {
            this.definition = definition;
            this.registry = registry;
            this.isActive = isActive;
            this.control = control;
        }

        @Override
        public String name() {
            return definition.name();
        }

        @Override
        public JsonObject declaration() {
            return definition.declaration();
        }

        @Override
        public ExecutionMode executionMode() {
            return definition.readOnly() ? ExecutionMode.PARALLEL : ExecutionMode.SEQUENTIAL;
        }

        @Override
        public AgentToolResult execute(String toolCallId, JsonObject arguments, AbortSignal signal) {
            ToolRegistry.Result result = registry.execute(
                    new ToolRegistry.Invocation(toolCallId, definition.name(), arguments, signal),
                    () -> !signal.isAborted() && (isActive == null || isActive.getAsBoolean()));
            JsonObject payload = result.payload();
            AgentToolResult outcome = AgentToolResult.of(payload);
            if (control != null && !outcome.isError()) {
                AgentToolResult.Control next = control.apply(definition.name(), payload);
                if (next != null && next != AgentToolResult.Control.NONE) {
                    outcome = outcome.withControl(next);
                }
            }
            return outcome;
        }

        public ToolDefinition definition() {
            return definition;
        }

        public ToolRegistry registry() {
            return registry;
        }

        public BooleanSupplier isActive() {
            return isActive;
        }

        public BiFunction<String, JsonObject, AgentToolResult.Control> control() {
            return control;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Adapter)) return false;
            Adapter other = (Adapter) o;
            return java.util.Objects.equals(this.definition, other.definition) && java.util.Objects.equals(this.registry, other.registry) && java.util.Objects.equals(this.isActive, other.isActive) && java.util.Objects.equals(this.control, other.control);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(definition, registry, isActive, control);
        }

        @Override
        public String toString() {
            return "Adapter[definition=" + this.definition + ", registry=" + this.registry + ", isActive=" + this.isActive + ", control=" + this.control + "]";
        }
    }
}
