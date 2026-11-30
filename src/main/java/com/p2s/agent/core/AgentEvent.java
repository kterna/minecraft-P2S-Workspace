package com.p2s.agent.core;

import com.google.gson.JsonObject;

import java.util.List;

/**
 * Lifecycle events emitted by the loop (pi: AgentEvent). Listeners run synchronously on the
 * loop thread, in order. {@link AgentEnd} is always the last event of a run.
 */
public interface AgentEvent {
    public final class AgentStart implements AgentEvent {

        public AgentStart() {
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof AgentStart)) return false;
            AgentStart other = (AgentStart) o;
            return true;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash();
        }

        @Override
        public String toString() {
            return "AgentStart[]";
        }
    }

    public final class AgentEnd implements AgentEvent {
        private final List<AgentMessage> newMessages;
        private final EndReason reason;

        public AgentEnd(List<AgentMessage> newMessages, EndReason reason) {
            newMessages = com.p2s.P2SBackport.listCopyOf(newMessages);
            this.newMessages = newMessages;
            this.reason = reason;
        }

        public List<AgentMessage> newMessages() {
            return newMessages;
        }

        public EndReason reason() {
            return reason;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof AgentEnd)) return false;
            AgentEnd other = (AgentEnd) o;
            return java.util.Objects.equals(this.newMessages, other.newMessages) && java.util.Objects.equals(this.reason, other.reason);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(newMessages, reason);
        }

        @Override
        public String toString() {
            return "AgentEnd[newMessages=" + this.newMessages + ", reason=" + this.reason + "]";
        }
    }

    public final class TurnStart implements AgentEvent {

        public TurnStart() {
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof TurnStart)) return false;
            TurnStart other = (TurnStart) o;
            return true;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash();
        }

        @Override
        public String toString() {
            return "TurnStart[]";
        }
    }

    public final class TurnEnd implements AgentEvent {
        private final AgentMessage.Assistant message;
        private final List<AgentMessage.ToolResult> toolResults;

        public TurnEnd(AgentMessage.Assistant message, List<AgentMessage.ToolResult> toolResults) {
            toolResults = com.p2s.P2SBackport.listCopyOf(toolResults);
            this.message = message;
            this.toolResults = toolResults;
        }

        public AgentMessage.Assistant message() {
            return message;
        }

        public List<AgentMessage.ToolResult> toolResults() {
            return toolResults;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof TurnEnd)) return false;
            TurnEnd other = (TurnEnd) o;
            return java.util.Objects.equals(this.message, other.message) && java.util.Objects.equals(this.toolResults, other.toolResults);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(message, toolResults);
        }

        @Override
        public String toString() {
            return "TurnEnd[message=" + this.message + ", toolResults=" + this.toolResults + "]";
        }
    }

    public final class MessageStart implements AgentEvent {
        private final AgentMessage message;

        public MessageStart(AgentMessage message) {
            this.message = message;
        }

        public AgentMessage message() {
            return message;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof MessageStart)) return false;
            MessageStart other = (MessageStart) o;
            return java.util.Objects.equals(this.message, other.message);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(message);
        }

        @Override
        public String toString() {
            return "MessageStart[message=" + this.message + "]";
        }
    }

    public final class MessageUpdate implements AgentEvent {
        private final AssistantMessageEvent event;

        public MessageUpdate(AssistantMessageEvent event) {
            this.event = event;
        }

        public AssistantMessageEvent event() {
            return event;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof MessageUpdate)) return false;
            MessageUpdate other = (MessageUpdate) o;
            return java.util.Objects.equals(this.event, other.event);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(event);
        }

        @Override
        public String toString() {
            return "MessageUpdate[event=" + this.event + "]";
        }
    }

    public final class MessageEnd implements AgentEvent {
        private final AgentMessage message;

        public MessageEnd(AgentMessage message) {
            this.message = message;
        }

        public AgentMessage message() {
            return message;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof MessageEnd)) return false;
            MessageEnd other = (MessageEnd) o;
            return java.util.Objects.equals(this.message, other.message);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(message);
        }

        @Override
        public String toString() {
            return "MessageEnd[message=" + this.message + "]";
        }
    }

    public final class ToolExecutionStart implements AgentEvent {
        private final String toolCallId;
        private final String toolName;
        private final JsonObject arguments;

        public ToolExecutionStart(String toolCallId, String toolName, JsonObject arguments) {
            arguments = arguments == null ? null : arguments.deepCopy();
            this.toolCallId = toolCallId;
            this.toolName = toolName;
            this.arguments = arguments;
        }

        public String toolCallId() {
            return toolCallId;
        }

        public String toolName() {
            return toolName;
        }

        public JsonObject arguments() {
            return arguments;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ToolExecutionStart)) return false;
            ToolExecutionStart other = (ToolExecutionStart) o;
            return java.util.Objects.equals(this.toolCallId, other.toolCallId) && java.util.Objects.equals(this.toolName, other.toolName) && java.util.Objects.equals(this.arguments, other.arguments);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(toolCallId, toolName, arguments);
        }

        @Override
        public String toString() {
            return "ToolExecutionStart[toolCallId=" + this.toolCallId + ", toolName=" + this.toolName + ", arguments=" + this.arguments + "]";
        }
    }

    public final class ToolExecutionEnd implements AgentEvent {
        private final AgentMessage.ToolCall toolCall;
        private final AgentMessage.ToolResult result;

        public ToolExecutionEnd(AgentMessage.ToolCall toolCall, AgentMessage.ToolResult result) {
            this.toolCall = toolCall;
            this.result = result;
        }

        public AgentMessage.ToolCall toolCall() {
            return toolCall;
        }

        public AgentMessage.ToolResult result() {
            return result;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ToolExecutionEnd)) return false;
            ToolExecutionEnd other = (ToolExecutionEnd) o;
            return java.util.Objects.equals(this.toolCall, other.toolCall) && java.util.Objects.equals(this.result, other.result);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(toolCall, result);
        }

        @Override
        public String toString() {
            return "ToolExecutionEnd[toolCall=" + this.toolCall + ", result=" + this.result + "]";
        }
    }

    /** Why a run stopped. PAUSED means a tool is waiting for the user (approval or choice). */
    enum EndReason {
        COMPLETED,
        PAUSED,
        STOPPED_BY_POLICY,
        ERROR,
        ABORTED
    }
}
