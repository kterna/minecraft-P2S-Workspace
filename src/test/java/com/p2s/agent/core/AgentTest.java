package com.p2s.agent.core;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static com.p2s.agent.core.AgentTool.ExecutionMode.SEQUENTIAL;
import static com.p2s.agent.core.ScriptedStream.*;
import static org.junit.jupiter.api.Assertions.*;

class AgentTest {
    private static Agent agent(ScriptedStream stream, List<AgentTool> tools) {
        return new Agent(AgentLoopConfig.builder(stream).build(), "system", tools, com.p2s.P2SBackport.listOf());
    }

    @Test
    void promptAppendsTheWholeTurnToTheTranscript() {
        ScriptedStream stream = new ScriptedStream().then(calls(call("a", "read"))).then(text("finished"));
        Agent agent = agent(stream, com.p2s.P2SBackport.listOf(tool("read", SEQUENTIAL, (id, s) -> AgentToolResult.of(ok()))));
        AgentLoop.Outcome outcome = agent.prompt(com.p2s.P2SBackport.listOf(AgentMessage.User.of("build a tower")));

        assertEquals(AgentEvent.EndReason.COMPLETED, outcome.reason());
        List<AgentMessage> transcript = agent.messages();
        assertEquals(4, transcript.size());
        assertInstanceOf(AgentMessage.User.class, transcript.get(0));
        assertInstanceOf(AgentMessage.Assistant.class, transcript.get(1));
        assertInstanceOf(AgentMessage.ToolResult.class, transcript.get(2));
        assertEquals("finished", ((AgentMessage.Assistant) transcript.get(3)).text());
        assertFalse(agent.isRunning());
    }

    @Test
    void secondPromptWhileRunningIsRejectedAndAbortEndsTheRun() throws Exception {
        CountDownLatch inRequest = new CountDownLatch(1);
        ScriptedStream stream = new ScriptedStream().then(call -> {
            inRequest.countDown();
            CountDownLatch aborted = new CountDownLatch(1);
            call.signal().onAbort(aborted::countDown);
            try {
                aborted.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return AgentMessage.Assistant.failure(AgentMessage.StopReason.ABORTED, "Operation aborted");
        });
        Agent agent = agent(stream, com.p2s.P2SBackport.listOf());
        java.util.concurrent.CompletableFuture<AgentLoop.Outcome> running = CompletableFuture.supplyAsync(() -> agent.prompt(com.p2s.P2SBackport.listOf(AgentMessage.User.of("go"))));
        assertTrue(inRequest.await(5, TimeUnit.SECONDS));

        assertTrue(agent.isRunning());
        assertThrows(IllegalStateException.class, () -> agent.prompt(com.p2s.P2SBackport.listOf(AgentMessage.User.of("again"))));
        assertTrue(agent.abort("Stopped by user"));
        AgentLoop.Outcome outcome = running.get(5, TimeUnit.SECONDS);

        assertEquals(AgentEvent.EndReason.ABORTED, outcome.reason());
        assertFalse(agent.isRunning());
        assertFalse(agent.abort("again"), "No active run to abort");
        AgentMessage.Assistant last = (AgentMessage.Assistant) agent.messages().get(agent.messages().size() - 1);
        assertEquals(AgentMessage.StopReason.ABORTED, last.stopReason());
    }

    @Test
    void messagesSteeredDuringARunReachTheNextRequest() {
        List<Agent> holder = new ArrayList<>();
        ScriptedStream stream = new ScriptedStream()
                .then(call -> {
                    holder.get(0).steer(AgentMessage.User.of("make it taller"));
                    return calls(ScriptedStream.call("a", "read"));
                })
                .then(text("ok"));
        Agent agent = agent(stream, com.p2s.P2SBackport.listOf(tool("read", SEQUENTIAL, (id, s) -> AgentToolResult.of(ok()))));
        holder.add(agent);
        agent.prompt(com.p2s.P2SBackport.listOf(AgentMessage.User.of("build")));

        List<AgentMessage> second = stream.requests.get(1).messages();
        assertEquals("make it taller", ((AgentMessage.User) second.get(second.size() - 1)).content());
        assertFalse(agent.hasQueuedMessages());
    }

    @Test
    void continueFromAnAssistantMessageUsesQueuedFollowUps() {
        ScriptedStream stream = new ScriptedStream().then(text("first")).then(text("second"));
        Agent agent = agent(stream, com.p2s.P2SBackport.listOf());
        agent.prompt(com.p2s.P2SBackport.listOf(AgentMessage.User.of("one")));
        assertThrows(IllegalStateException.class, agent::continueRun);

        agent.followUp(AgentMessage.User.of("two"));
        agent.continueRun();
        List<AgentMessage> secondRequest = stream.requests.get(1).messages();
        assertEquals("two", ((AgentMessage.User) secondRequest.get(secondRequest.size() - 1)).content());
        assertEquals("second", ((AgentMessage.Assistant) agent.messages().get(agent.messages().size() - 1)).text());
    }

    @Test
    void throwingListenerFailsTheRunButStillDeliversAgentEnd() {
        ScriptedStream stream = new ScriptedStream().then(text("hello"));
        Agent agent = agent(stream, com.p2s.P2SBackport.listOf());
        List<AgentEvent> seen = new ArrayList<>();
        agent.subscribe(seen::add);
        agent.subscribe(event -> {
            if (event instanceof AgentEvent.MessageEnd && ((AgentEvent.MessageEnd) event).message() instanceof AgentMessage.Assistant) {
                throw new IllegalStateException("UI bug");
            }
        });
        AgentLoop.Outcome outcome = agent.prompt(com.p2s.P2SBackport.listOf(AgentMessage.User.of("go")));

        assertEquals(AgentEvent.EndReason.ERROR, outcome.reason());
        assertInstanceOf(AgentEvent.AgentEnd.class, seen.get(seen.size() - 1));
        assertFalse(agent.isRunning());
        assertEquals("UI bug", agent.errorMessage());
    }

    @Test
    void prepareNextTurnReplacementBecomesTheTranscript() {
        ScriptedStream stream = new ScriptedStream().then(calls(call("a", "read"))).then(text("after compaction"));
        AgentLoopConfig config = AgentLoopConfig.builder(stream)
                .prepareNextTurn(turn -> turn.turnIndex() == 0 ? com.p2s.P2SBackport.listOf(AgentMessage.User.of("[summary]")) : null)
                .build();
        Agent agent = new Agent(config, "system",
                com.p2s.P2SBackport.listOf(tool("read", SEQUENTIAL, (id, s) -> AgentToolResult.of(ok()))), com.p2s.P2SBackport.listOf());
        agent.prompt(com.p2s.P2SBackport.listOf(AgentMessage.User.of("go")));

        assertEquals(com.p2s.P2SBackport.listOf("[summary]"), com.p2s.P2SBackport.toList(stream.requests.get(1).messages().stream()
                .map(m -> ((AgentMessage.User) m).content())));
        List<AgentMessage> transcript = agent.messages();
        assertEquals(2, transcript.size());
        assertEquals("[summary]", ((AgentMessage.User) transcript.get(0)).content());
        assertEquals("after compaction", ((AgentMessage.Assistant) transcript.get(1)).text());
    }

    @Test
    void steeringQueueSupportsPeekAndIdentityRemoval() {
        ScriptedStream stream = new ScriptedStream().then(text("ok"));
        Agent agent = agent(stream, java.util.Collections.emptyList());
        AgentMessage first = AgentMessage.User.of("first");
        AgentMessage duplicateText = AgentMessage.User.of("first");
        AgentMessage third = AgentMessage.User.of("third");

        agent.steer(first);
        agent.steer(duplicateText);
        agent.steer(third);
        assertEquals(3, agent.peekSteeringQueue().size());

        // Identity removal removes exact object instance rather than equal-content match
        assertTrue(agent.removeSteeringMessage(duplicateText));
        assertFalse(agent.removeSteeringMessage(duplicateText));
        List<AgentMessage> remaining = agent.peekSteeringQueue();
        assertEquals(2, remaining.size());
        assertSame(first, remaining.get(0));
        assertSame(third, remaining.get(1));
    }

    @Test
    void throwingFirstListenerStillDeliversAgentEndToLaterListener() {
        ScriptedStream stream = new ScriptedStream().then(text("hello"));
        Agent agent = agent(stream, com.p2s.P2SBackport.listOf());
        List<AgentEvent> laterSeen = new ArrayList<>();
        agent.subscribe(event -> {
            throw new IllegalStateException("always throws");
        });
        agent.subscribe(laterSeen::add);

        AgentLoop.Outcome outcome = agent.prompt(com.p2s.P2SBackport.listOf(AgentMessage.User.of("go")));
        assertEquals(AgentEvent.EndReason.ERROR, outcome.reason());
        assertFalse(laterSeen.isEmpty());
        assertInstanceOf(AgentEvent.AgentEnd.class, laterSeen.get(laterSeen.size() - 1));
    }
}
