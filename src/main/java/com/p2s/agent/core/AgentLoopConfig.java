package com.p2s.agent.core;

import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Hooks and collaborators of one loop invocation (pi: AgentLoopConfig). All hooks run on
 * the loop thread and must not throw; a throwing hook fails the run.
 */
public final class AgentLoopConfig {
    private final StreamFunction streamFunction;
    private final Function<List<AgentMessage>, List<AgentMessage>> transformContext;
    private final Function<BeforeToolCall, BeforeToolCallResult> beforeToolCall;
    private final Function<AfterToolCall, AgentToolResult> afterToolCall;
    private final Predicate<TurnContext> shouldStopAfterTurn;
    private final Function<TurnContext, List<AgentMessage>> prepareNextTurn;
    private final Supplier<List<AgentMessage>> steeringMessages;
    private final Supplier<List<AgentMessage>> followUpMessages;
    private final Executor toolExecutor;
    private final long abortGraceMillis;

    public AgentLoopConfig(StreamFunction streamFunction, Function<List<AgentMessage>, List<AgentMessage>> transformContext, Function<BeforeToolCall, BeforeToolCallResult> beforeToolCall, Function<AfterToolCall, AgentToolResult> afterToolCall, Predicate<TurnContext> shouldStopAfterTurn, Function<TurnContext, List<AgentMessage>> prepareNextTurn, Supplier<List<AgentMessage>> steeringMessages, Supplier<List<AgentMessage>> followUpMessages, Executor toolExecutor, long abortGraceMillis) {
        this.streamFunction = streamFunction;
        this.transformContext = transformContext;
        this.beforeToolCall = beforeToolCall;
        this.afterToolCall = afterToolCall;
        this.shouldStopAfterTurn = shouldStopAfterTurn;
        this.prepareNextTurn = prepareNextTurn;
        this.steeringMessages = steeringMessages;
        this.followUpMessages = followUpMessages;
        this.toolExecutor = toolExecutor;
        this.abortGraceMillis = abortGraceMillis;
    }

    public static Builder builder(StreamFunction streamFunction) {
        return new Builder(streamFunction);
    }

    public static final class BeforeToolCall {
        private final AgentMessage.Assistant assistant;
        private final AgentMessage.ToolCall toolCall;
        private final List<AgentMessage> messages;

        public BeforeToolCall(AgentMessage.Assistant assistant, AgentMessage.ToolCall toolCall, List<AgentMessage> messages) {
            this.assistant = assistant;
            this.toolCall = toolCall;
            this.messages = messages;
        }

        public AgentMessage.Assistant assistant() {
            return assistant;
        }

        public AgentMessage.ToolCall toolCall() {
            return toolCall;
        }

        public List<AgentMessage> messages() {
            return messages;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof BeforeToolCall)) return false;
            BeforeToolCall other = (BeforeToolCall) o;
            return java.util.Objects.equals(this.assistant, other.assistant) && java.util.Objects.equals(this.toolCall, other.toolCall) && java.util.Objects.equals(this.messages, other.messages);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(assistant, toolCall, messages);
        }

        @Override
        public String toString() {
            return "BeforeToolCall[assistant=" + this.assistant + ", toolCall=" + this.toolCall + ", messages=" + this.messages + "]";
        }
    }

    public static final class BeforeToolCallResult {
        private final boolean block;
        private final String reason;

        public BeforeToolCallResult(boolean block, String reason) {
            this.block = block;
            this.reason = reason;
        }

        public static BeforeToolCallResult blocked(String reason) {
            return new BeforeToolCallResult(true, reason);
        }

        public boolean block() {
            return block;
        }

        public String reason() {
            return reason;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof BeforeToolCallResult)) return false;
            BeforeToolCallResult other = (BeforeToolCallResult) o;
            return this.block == other.block && java.util.Objects.equals(this.reason, other.reason);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(block, reason);
        }

        @Override
        public String toString() {
            return "BeforeToolCallResult[block=" + this.block + ", reason=" + this.reason + "]";
        }
    }

    public static final class AfterToolCall {
        private final AgentMessage.Assistant assistant;
        private final AgentMessage.ToolCall toolCall;
        private final AgentToolResult result;
        private final List<AgentMessage> messages;

        public AfterToolCall(AgentMessage.Assistant assistant, AgentMessage.ToolCall toolCall, AgentToolResult result, List<AgentMessage> messages) {
            this.assistant = assistant;
            this.toolCall = toolCall;
            this.result = result;
            this.messages = messages;
        }

        public AgentMessage.Assistant assistant() {
            return assistant;
        }

        public AgentMessage.ToolCall toolCall() {
            return toolCall;
        }

        public AgentToolResult result() {
            return result;
        }

        public List<AgentMessage> messages() {
            return messages;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof AfterToolCall)) return false;
            AfterToolCall other = (AfterToolCall) o;
            return java.util.Objects.equals(this.assistant, other.assistant) && java.util.Objects.equals(this.toolCall, other.toolCall) && java.util.Objects.equals(this.result, other.result) && java.util.Objects.equals(this.messages, other.messages);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(assistant, toolCall, result, messages);
        }

        @Override
        public String toString() {
            return "AfterToolCall[assistant=" + this.assistant + ", toolCall=" + this.toolCall + ", result=" + this.result + ", messages=" + this.messages + "]";
        }
    }

    public static final class TurnContext {
        private final AgentMessage.Assistant message;
        private final List<AgentMessage.ToolResult> toolResults;
        private final List<AgentMessage> messages;
        private final List<AgentMessage> newMessages;
        private final int turnIndex;

        public TurnContext(AgentMessage.Assistant message, List<AgentMessage.ToolResult> toolResults, List<AgentMessage> messages, List<AgentMessage> newMessages, int turnIndex) {
            this.message = message;
            this.toolResults = toolResults;
            this.messages = messages;
            this.newMessages = newMessages;
            this.turnIndex = turnIndex;
        }

        public AgentMessage.Assistant message() {
            return message;
        }

        public List<AgentMessage.ToolResult> toolResults() {
            return toolResults;
        }

        public List<AgentMessage> messages() {
            return messages;
        }

        public List<AgentMessage> newMessages() {
            return newMessages;
        }

        public int turnIndex() {
            return turnIndex;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof TurnContext)) return false;
            TurnContext other = (TurnContext) o;
            return java.util.Objects.equals(this.message, other.message) && java.util.Objects.equals(this.toolResults, other.toolResults) && java.util.Objects.equals(this.messages, other.messages) && java.util.Objects.equals(this.newMessages, other.newMessages) && this.turnIndex == other.turnIndex;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(message, toolResults, messages, newMessages, turnIndex);
        }

        @Override
        public String toString() {
            return "TurnContext[message=" + this.message + ", toolResults=" + this.toolResults + ", messages=" + this.messages + ", newMessages=" + this.newMessages + ", turnIndex=" + this.turnIndex + "]";
        }
    }

    public static final class Builder {
        private final StreamFunction streamFunction;
        private Function<List<AgentMessage>, List<AgentMessage>> transformContext;
        private Function<BeforeToolCall, BeforeToolCallResult> beforeToolCall;
        private Function<AfterToolCall, AgentToolResult> afterToolCall;
        private Predicate<TurnContext> shouldStopAfterTurn;
        private Function<TurnContext, List<AgentMessage>> prepareNextTurn;
        private Supplier<List<AgentMessage>> steeringMessages;
        private Supplier<List<AgentMessage>> followUpMessages;
        private Executor toolExecutor;
        private long abortGraceMillis = 1500L;

        private Builder(StreamFunction streamFunction) {
            this.streamFunction = streamFunction;
        }

        public Builder transformContext(Function<List<AgentMessage>, List<AgentMessage>> value) {
            transformContext = value;
            return this;
        }

        public Builder beforeToolCall(Function<BeforeToolCall, BeforeToolCallResult> value) {
            beforeToolCall = value;
            return this;
        }

        public Builder afterToolCall(Function<AfterToolCall, AgentToolResult> value) {
            afterToolCall = value;
            return this;
        }

        public Builder shouldStopAfterTurn(Predicate<TurnContext> value) {
            shouldStopAfterTurn = value;
            return this;
        }

        public Builder prepareNextTurn(Function<TurnContext, List<AgentMessage>> value) {
            prepareNextTurn = value;
            return this;
        }

        public Builder steeringMessages(Supplier<List<AgentMessage>> value) {
            steeringMessages = value;
            return this;
        }

        public Builder followUpMessages(Supplier<List<AgentMessage>> value) {
            followUpMessages = value;
            return this;
        }

        public Builder toolExecutor(Executor value) {
            toolExecutor = value;
            return this;
        }

        public Builder abortGraceMillis(long value) {
            abortGraceMillis = Math.max(0L, value);
            return this;
        }

        public AgentLoopConfig build() {
            if (streamFunction == null) {
                throw new IllegalArgumentException("streamFunction is required");
            }
            return new AgentLoopConfig(streamFunction, transformContext, beforeToolCall, afterToolCall,
                    shouldStopAfterTurn, prepareNextTurn, steeringMessages, followUpMessages, toolExecutor,
                    abortGraceMillis);
        }
    }

    public StreamFunction streamFunction() {
        return streamFunction;
    }

    public Function<List<AgentMessage>, List<AgentMessage>> transformContext() {
        return transformContext;
    }

    public Function<BeforeToolCall, BeforeToolCallResult> beforeToolCall() {
        return beforeToolCall;
    }

    public Function<AfterToolCall, AgentToolResult> afterToolCall() {
        return afterToolCall;
    }

    public Predicate<TurnContext> shouldStopAfterTurn() {
        return shouldStopAfterTurn;
    }

    public Function<TurnContext, List<AgentMessage>> prepareNextTurn() {
        return prepareNextTurn;
    }

    public Supplier<List<AgentMessage>> steeringMessages() {
        return steeringMessages;
    }

    public Supplier<List<AgentMessage>> followUpMessages() {
        return followUpMessages;
    }

    public Executor toolExecutor() {
        return toolExecutor;
    }

    public long abortGraceMillis() {
        return abortGraceMillis;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof AgentLoopConfig)) return false;
        AgentLoopConfig other = (AgentLoopConfig) o;
        return java.util.Objects.equals(this.streamFunction, other.streamFunction) && java.util.Objects.equals(this.transformContext, other.transformContext) && java.util.Objects.equals(this.beforeToolCall, other.beforeToolCall) && java.util.Objects.equals(this.afterToolCall, other.afterToolCall) && java.util.Objects.equals(this.shouldStopAfterTurn, other.shouldStopAfterTurn) && java.util.Objects.equals(this.prepareNextTurn, other.prepareNextTurn) && java.util.Objects.equals(this.steeringMessages, other.steeringMessages) && java.util.Objects.equals(this.followUpMessages, other.followUpMessages) && java.util.Objects.equals(this.toolExecutor, other.toolExecutor) && this.abortGraceMillis == other.abortGraceMillis;
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(streamFunction, transformContext, beforeToolCall, afterToolCall, shouldStopAfterTurn, prepareNextTurn, steeringMessages, followUpMessages, toolExecutor, abortGraceMillis);
    }

    @Override
    public String toString() {
        return "AgentLoopConfig[streamFunction=" + this.streamFunction + ", transformContext=" + this.transformContext + ", beforeToolCall=" + this.beforeToolCall + ", afterToolCall=" + this.afterToolCall + ", shouldStopAfterTurn=" + this.shouldStopAfterTurn + ", prepareNextTurn=" + this.prepareNextTurn + ", steeringMessages=" + this.steeringMessages + ", followUpMessages=" + this.followUpMessages + ", toolExecutor=" + this.toolExecutor + ", abortGraceMillis=" + this.abortGraceMillis + "]";
    }
}
