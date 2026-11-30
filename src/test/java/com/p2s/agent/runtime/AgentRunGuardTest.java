package com.p2s.agent.runtime;

import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class AgentRunGuardTest {
    @Test
    void drainsFinalUpdatesBeforeBecomingIdle() {
        AgentRunGuard guard = new AgentRunGuard("session", 1);
        AgentRunGuard.RunIdentity run = guard.beginRun();
        java.util.ArrayDeque<Runnable> clientQueue = new ArrayDeque<Runnable>();
        List<String> events = new ArrayList<>();
        clientQueue.add(() -> guard.runIfCurrent(run, () -> events.add("final reply")));
        clientQueue.add(() -> guard.finishRun(run));

        assertTrue(guard.isRunning());
        assertThrows(IllegalStateException.class, guard::beginRun);
        clientQueue.remove().run();
        assertEquals(com.p2s.P2SBackport.listOf("final reply"), events);
        assertTrue(guard.isRunning());
        clientQueue.remove().run();
        assertFalse(guard.isRunning());
    }

    @Test
    void lateCallbacksCannotRestartStreamingAfterCompletion() {
        AgentRunGuard guard = new AgentRunGuard("session", 1);
        AgentRunGuard.RunIdentity run = guard.beginRun();
        assertTrue(guard.finishRun(run));
        List<String> streamed = new ArrayList<>();
        assertFalse(guard.runIfCurrent(run, () -> streamed.add("late token")));
        assertTrue(streamed.isEmpty());
    }

    @Test
    void previousRunCannotWriteOrFinishTheNextRun() {
        AgentRunGuard guard = new AgentRunGuard("session", 1);
        AgentRunGuard.RunIdentity first = guard.beginRun();
        Runnable lateReply = () -> guard.runIfCurrent(first, () -> fail("stale reply was delivered"));
        guard.finishRun(first);
        AgentRunGuard.RunIdentity second = guard.beginRun();

        lateReply.run();
        assertFalse(guard.finishRun(first));
        assertTrue(guard.isCurrent(second));
        assertTrue(guard.isRunning());
    }

    @Test
    void disconnectInvalidatesQueuedToolsAndSessionCannotBeReopened() {
        AgentRunGuard guard = new AgentRunGuard("session", 10);
        AgentRunGuard.RunIdentity run = guard.beginRun();
        Runnable queuedTool = () -> guard.runIfCurrent(run, () -> fail("detached tool was sent"));
        guard.close();

        queuedTool.run();
        assertFalse(guard.isOpen(10));
        assertFalse(guard.finishRun(run));
        assertThrows(IllegalStateException.class, guard::beginRun);
    }

    @Test
    void restoringSameSessionIdDoesNotAcceptItsPreviousRun() {
        AgentRunGuard first = new AgentRunGuard("saved-session", 1);
        AgentRunGuard.RunIdentity oldRun = first.beginRun();
        first.close();
        AgentRunGuard restored = new AgentRunGuard("saved-session", 1);
        AgentRunGuard.RunIdentity newRun = restored.beginRun();

        assertNotEquals(oldRun, newRun);
        assertFalse(restored.isCurrent(oldRun));
        assertTrue(restored.isCurrent(newRun));
    }

    @Test
    void connectionEpochRejectsReconnectedSession() {
        AgentRunGuard guard = new AgentRunGuard("session", 9);
        AgentRunGuard.RunIdentity run = guard.beginRun();
        assertTrue(guard.isOpen(9));
        assertFalse(guard.isOpen(10));
        assertEquals(9, run.connectionEpoch());
    }

    @Test
    void closeIsSerializedWithAlreadyAcceptedUpdates() throws Exception {
        AgentRunGuard guard = new AgentRunGuard("session", 1);
        AgentRunGuard.RunIdentity run = guard.beginRun();
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        java.util.concurrent.ExecutorService workers = Executors.newFixedThreadPool(2);
        try {
            java.util.concurrent.Future<Boolean> update = workers.submit(() -> guard.runIfCurrent(run, () -> {
                entered.countDown();
                try {
                    assertTrue(release.await(5, TimeUnit.SECONDS));
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError(ex);
                }
            }));
            try {
                assertTrue(entered.await(5, TimeUnit.SECONDS));
                java.util.concurrent.Future<?> close = workers.submit(guard::close);
                release.countDown();
                assertTrue(update.get(5, TimeUnit.SECONDS));
                close.get(5, TimeUnit.SECONDS);
                assertFalse(guard.runIfCurrent(run, () -> fail("update after close")));
            } finally {
                release.countDown();
            }
        } finally {
            workers.shutdownNow();
        }
    }
}
