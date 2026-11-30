package com.p2s.agent.core;

/** Incremental provider output (pi: AssistantMessageEvent). Final state arrives as an Assistant message. */
public interface AssistantMessageEvent {
    public final class TextDelta implements AssistantMessageEvent {
        private final String delta;

        public TextDelta(String delta) {
            this.delta = delta;
        }

        public String delta() {
            return delta;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof TextDelta)) return false;
            TextDelta other = (TextDelta) o;
            return java.util.Objects.equals(this.delta, other.delta);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(delta);
        }

        @Override
        public String toString() {
            return "TextDelta[delta=" + this.delta + "]";
        }
    }

    public final class ThinkingDelta implements AssistantMessageEvent {
        private final String delta;

        public ThinkingDelta(String delta) {
            this.delta = delta;
        }

        public String delta() {
            return delta;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ThinkingDelta)) return false;
            ThinkingDelta other = (ThinkingDelta) o;
            return java.util.Objects.equals(this.delta, other.delta);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(delta);
        }

        @Override
        public String toString() {
            return "ThinkingDelta[delta=" + this.delta + "]";
        }
    }

    public final class ToolCallStart implements AssistantMessageEvent {
        private final int index;
        private final String id;
        private final String name;

        public ToolCallStart(int index, String id, String name) {
            this.index = index;
            this.id = id;
            this.name = name;
        }

        public int index() {
            return index;
        }

        public String id() {
            return id;
        }

        public String name() {
            return name;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ToolCallStart)) return false;
            ToolCallStart other = (ToolCallStart) o;
            return this.index == other.index && java.util.Objects.equals(this.id, other.id) && java.util.Objects.equals(this.name, other.name);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(index, id, name);
        }

        @Override
        public String toString() {
            return "ToolCallStart[index=" + this.index + ", id=" + this.id + ", name=" + this.name + "]";
        }
    }

    public final class ToolCallDelta implements AssistantMessageEvent {
        private final int index;
        private final String argumentsDelta;

        public ToolCallDelta(int index, String argumentsDelta) {
            this.index = index;
            this.argumentsDelta = argumentsDelta;
        }

        public int index() {
            return index;
        }

        public String argumentsDelta() {
            return argumentsDelta;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ToolCallDelta)) return false;
            ToolCallDelta other = (ToolCallDelta) o;
            return this.index == other.index && java.util.Objects.equals(this.argumentsDelta, other.argumentsDelta);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(index, argumentsDelta);
        }

        @Override
        public String toString() {
            return "ToolCallDelta[index=" + this.index + ", argumentsDelta=" + this.argumentsDelta + "]";
        }
    }
}
