package com.p2s.agent.core;

import java.util.List;
import java.util.function.Consumer;

/**
 * Model transport used by the loop (pi: StreamFn).
 *
 * <p>Contract: must not throw for request, network or protocol failures. Failures are
 * encoded in the returned message with {@link AgentMessage.StopReason#ERROR} or
 * {@link AgentMessage.StopReason#ABORTED} and an error message. Incremental output goes to
 * {@code sink} on the calling thread before the method returns.
 */
@FunctionalInterface
public interface StreamFunction {
    AgentMessage.Assistant stream(Context context, AbortSignal signal, Consumer<AssistantMessageEvent> sink);

    public final class Context {
        private final String systemPrompt;
        private final List<AgentMessage> messages;
        private final List<AgentTool> tools;

        public Context(String systemPrompt, List<AgentMessage> messages, List<AgentTool> tools) {
            systemPrompt = systemPrompt == null ? "" : systemPrompt;
            messages = com.p2s.P2SBackport.listCopyOf(messages);
            tools = tools == null ? com.p2s.P2SBackport.listOf() : com.p2s.P2SBackport.listCopyOf(tools);
            this.systemPrompt = systemPrompt;
            this.messages = messages;
            this.tools = tools;
        }

        public String systemPrompt() {
            return systemPrompt;
        }

        public List<AgentMessage> messages() {
            return messages;
        }

        public List<AgentTool> tools() {
            return tools;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Context)) return false;
            Context other = (Context) o;
            return java.util.Objects.equals(this.systemPrompt, other.systemPrompt) && java.util.Objects.equals(this.messages, other.messages) && java.util.Objects.equals(this.tools, other.tools);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(systemPrompt, messages, tools);
        }

        @Override
        public String toString() {
            return "Context[systemPrompt=" + this.systemPrompt + ", messages=" + this.messages + ", tools=" + this.tools + "]";
        }
    }
}
