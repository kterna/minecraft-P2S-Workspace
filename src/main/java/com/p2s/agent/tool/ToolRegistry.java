package com.p2s.agent.tool;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

/** Explicit handlers bound to one run; model-supplied names never select arbitrary code. */
public final class ToolRegistry {
    private final Map<String, Handler> handlers;
    private final Set<String> allowedTools;
    private final Function<String, ToolDefinition> catalog;

    private ToolRegistry(Map<String, Handler> handlers, Set<String> allowedTools, Function<String, ToolDefinition> catalog) {
        this.handlers = Collections.unmodifiableMap(new LinkedHashMap<>(handlers));
        this.allowedTools = allowedTools == null ? null : com.p2s.P2SBackport.setCopyOf(allowedTools);
        this.catalog = catalog;
    }

    /** Registry over the legacy catalog. */
    public static Builder builder() {
        return new Builder(ToolCatalog::find);
    }

    /** Registry over another catalog, e.g. {@link ToolCatalogV2#find}. */
    public static Builder builder(Function<String, ToolDefinition> catalog) {
        return new Builder(catalog);
    }

    public ToolDefinition definition(String name) {
        return catalog.apply(name);
    }

    public Set<String> toolNames() {
        return handlers.keySet();
    }

    /** True when the tool has a handler and the profile allow-list (if any) permits it. */
    public boolean isAvailable(String name) {
        return handlers.containsKey(name) && (allowedTools == null || allowedTools.contains(name));
    }

    public boolean isParallelRead(Invocation invocation) {
        ToolDefinition definition = catalog.apply(invocation.name());
        return definition != null && definition.readOnly() && handlers.containsKey(invocation.name())
                && (allowedTools == null || allowedTools.contains(invocation.name()));
    }

    public Result execute(Invocation invocation, BooleanSupplier isActive) {
        try {
            if (!isActive.getAsBoolean()) {
                return Result.failure(invocation, "cancelled", "Agent run is no longer active");
            }
            Handler handler = handlers.get(invocation.name());
            if (handler == null) {
                return Result.failure(invocation, "unknown_tool", "Unknown tool: " + invocation.name());
            }
            if (allowedTools != null && !allowedTools.contains(invocation.name())) {
                return Result.failure(invocation, "tool_not_allowed", "Tool not allowed by profile: " + invocation.name());
            }
            JsonObject payload = handler.execute(invocation);
            return payload == null
                    ? Result.failure(invocation, "empty_result", "Tool returned no result")
                    : new Result(invocation, payload);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return Result.failure(invocation, "interrupted", "Tool execution was interrupted");
        } catch (Exception ex) {
            String message = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
            return Result.failure(invocation, "execution_failed", message);
        }
    }

    @FunctionalInterface
    public interface Handler {
        JsonObject execute(Invocation invocation) throws Exception;
    }

    public static final class Invocation {
        private final String id;
        private final String name;
        private final JsonElement arguments;
        private final com.p2s.agent.core.AbortSignal signal;

        public Invocation(String id, String name, JsonElement arguments, com.p2s.agent.core.AbortSignal signal) {
            id = id == null ? "" : id;
            name = name == null ? "" : name;
            arguments = arguments == null ? JsonNull.INSTANCE : arguments.deepCopy();
            signal = signal == null ? com.p2s.agent.core.AbortSignal.none() : signal;
            this.id = id;
            this.name = name;
            this.arguments = arguments;
            this.signal = signal;
        }

        public Invocation(String id, String name, JsonElement arguments) {
            this(id, name, arguments, null);
        }

        public JsonElement arguments() {
            return arguments.deepCopy();
        }

        public String id() {
            return id;
        }

        public String name() {
            return name;
        }

        public com.p2s.agent.core.AbortSignal signal() {
            return signal;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Invocation)) return false;
            Invocation other = (Invocation) o;
            return java.util.Objects.equals(this.id, other.id) && java.util.Objects.equals(this.name, other.name) && java.util.Objects.equals(this.arguments, other.arguments) && java.util.Objects.equals(this.signal, other.signal);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(id, name, arguments, signal);
        }

        @Override
        public String toString() {
            return "Invocation[id=" + this.id + ", name=" + this.name + ", arguments=" + this.arguments + ", signal=" + this.signal + "]";
        }
    }

    public static final class Result {
        private final Invocation invocation;
        private final JsonObject payload;

        public Result(Invocation invocation, JsonObject payload) {
            payload = payload.deepCopy();
            this.invocation = invocation;
            this.payload = payload;
        }

        public JsonObject payload() {
            return payload.deepCopy();
        }

        public static Result failure(Invocation invocation, String code, String message) {
            JsonObject payload = new JsonObject();
            payload.addProperty("ok", false);
            payload.addProperty("tool", invocation.name());
            payload.addProperty("error", message);
            payload.addProperty("error_code", code);
            return new Result(invocation, payload);
        }

        public Invocation invocation() {
            return invocation;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Result)) return false;
            Result other = (Result) o;
            return java.util.Objects.equals(this.invocation, other.invocation) && java.util.Objects.equals(this.payload, other.payload);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(invocation, payload);
        }

        @Override
        public String toString() {
            return "Result[invocation=" + this.invocation + ", payload=" + this.payload + "]";
        }
    }

    public static final class Builder {
        private final Map<String, Handler> handlers = new LinkedHashMap<>();
        private final Function<String, ToolDefinition> catalog;
        private Set<String> allowedTools;

        private Builder(Function<String, ToolDefinition> catalog) {
            this.catalog = catalog;
        }

        public Builder register(String name, Handler handler) {
            if (catalog.apply(name) == null) {
                throw new IllegalArgumentException("Tool is missing from the catalog: " + name);
            }
            Objects.requireNonNull(handler, "handler");
            if (handlers.putIfAbsent(name, handler) != null) {
                throw new IllegalArgumentException("Duplicate tool handler: " + name);
            }
            return this;
        }

        public Builder allowOnly(Collection<String> names) {
            allowedTools = ToolCatalog.normalizeAllowedNames(names);
            return this;
        }

        public ToolRegistry build() {
            return new ToolRegistry(handlers, allowedTools, catalog);
        }
    }
}
