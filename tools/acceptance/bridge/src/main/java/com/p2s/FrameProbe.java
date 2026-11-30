package com.p2s;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.p2s.store.SessionPersistence;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Bounded in-memory measurements. Nothing is written or marshalled on the per-frame path. */
public final class FrameProbe {
    private static final long[] FRAMES = new long[8192];
    private static final List<Mark> MARKS = new ArrayList<>();
    private static volatile boolean recording;
    private static int frames, dropped;
    private static String renderer;
    private static final String SAMPLE =
            " The player asked for a stone observation deck with an oak handrail. "
            + "Keep the walkway two blocks wide and compare the north stair to the south landing.";
    private record Mark(long nano, String name, String thread, String session, int chat, int history) {}

    private FrameProbe() {}

    static void install() {
        WorldRenderEvents.START.register(context -> {
            if (!recording) return;
            if (frames < FRAMES.length) FRAMES[frames++] = System.nanoTime();
            else dropped++;
        });
    }

    public static void mark(String name, SessionPersistence.SavedSession session) {
        if (!recording) return;
        long nano = System.nanoTime();
        synchronized (MARKS) {
            if (recording && MARKS.size() < 256) {
                MARKS.add(new Mark(nano, name, Thread.currentThread().getName(),
                        session == null ? "" : session.id(), session == null ? 0 : session.chatLog().size(),
                        session == null ? 0 : session.llmHistory().size()));
            }
        }
    }

    static JsonObject action(String name, JsonObject body) {
        JsonObject out = new JsonObject();
        out.addProperty("ok",true);
        switch (name) {
            case "perf.start" -> {
                if (recording) throw new IllegalStateException("a frame recording is already active");
                renderer = GL11.glGetString(GL11.GL_RENDERER);
                frames = dropped = 0;
                synchronized (MARKS) { MARKS.clear(); recording = true; }
            }
            case "perf.stop" -> {
                if (!recording) throw new IllegalStateException("no active frame recording");
                synchronized (MARKS) {
                    recording = false;
                    JsonArray marks = new JsonArray();
                    for (Mark m : MARKS) {
                        JsonObject v = new JsonObject();
                        v.addProperty("nano", m.nano()); v.addProperty("name", m.name());
                        v.addProperty("thread", m.thread()); v.addProperty("session", m.session());
                        v.addProperty("chat", m.chat()); v.addProperty("history", m.history());
                        marks.add(v);
                    }
                    out.add("marks", marks);
                }
                JsonArray stamps = new JsonArray(frames);
                for (int i=0; i<frames; i++) stamps.add(FRAMES[i]);
                out.add("worldFrameStarts", stamps);
                out.addProperty("dropped",dropped);
                out.addProperty("renderer",renderer);
            }
            case "perf.seed_session" -> {
                int n = body.get("messages").getAsInt();
                String project = ClientSessionState.getProjectId();
                if (recording || !List.of(20, 320).contains(n) || project == null || project.isBlank()
                        || ClientAgentManager.isAgentRunning())
                    throw new IllegalArgumentException("select an idle fixture project and request 20 or 320 messages");
                String id = "perf-" + UUID.randomUUID();
                long now = System.currentTimeMillis();
                List<JsonObject> history = new ArrayList<>(n);
                List<SessionPersistence.ChatMessageEntry> log = new ArrayList<>(n);
                for (int i=0; i<n; i++) {
                    String role = i % 2 == 0 ? "user" : "assistant";
                    String text = String.format(java.util.Locale.ROOT, "Performance fixture message %03d.", i) + SAMPLE;
                    JsonObject msg = new JsonObject();
                    msg.addProperty("role",role); msg.addProperty("content",text);
                    history.add(msg);
                    log.add(new SessionPersistence.ChatMessageEntry("p"+i, role, text, "normal", ""));
                }
                SessionPersistence.saveSession(new SessionPersistence.SavedSession(id, project, "Acceptance frame fixture",
                        now, now, n, history, log, List.of(), "", "", null, new JsonObject(), 0, ""));
                out.addProperty("id",id);
            }
            default -> throw new IllegalArgumentException("unknown performance action");
        }
        return out;
    }
}
