package com.p2s;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector4f;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

/** Read the preview mod's public model and capture the actual world before GUI overlays. */
final class PreviewObserver {
    private static final String STORE = "com.p2s.preview.ClientPreviewStore";
    private static final String ORBIT = "com.p2s.preview.OrbitCamera";

    private static final AtomicReference<Frame> waiting = new AtomicReference<>();
    private record Frame(Path path, JsonArray points, BooleanSupplier isolated, CompletableFuture<JsonObject> reply) {}

    static void register() {
        WorldRenderEvents.END.register(PreviewObserver::capture);
    }

    private static Object invoke(Class<?> clazz, String name) throws ReflectiveOperationException {
        return clazz.getMethod(name).invoke(null);
    }

    static JsonObject state(Minecraft mc) {
        JsonObject info = new JsonObject();
        try {
            Class<?> store = Class.forName(STORE), orbit = Class.forName(ORBIT);
            info.addProperty("supported", true);
            info.addProperty("hidden", (boolean) invoke(store, "hidden"));
            JsonObject o = new JsonObject();
            o.addProperty("active", (boolean) invoke(orbit,"active"));
            o.addProperty("dragging", (boolean) invoke(orbit,"dragging"));
            o.addProperty("yaw", (float) invoke(orbit,"yaw"));
            o.addProperty("pitch", (float) invoke(orbit,"pitch"));
            o.add("position", xyz((Vec3) invoke(orbit,"position")));
            info.add("orbit",o);
            var camera = mc.gameRenderer.getMainCamera();
            JsonObject c = new JsonObject();
            c.addProperty("yaw",camera.getYRot());
            c.addProperty("pitch",camera.getXRot());
            c.add("position",xyz(camera.getPosition()));
            info.add("camera",c);
            info.add("player",xyz(mc.player.position()));
            info.addProperty("selectedPath", ClientSessionState.getSelectedWorkspacePath());
            JsonArray files = new JsonArray();
            for (var file : (List<?>) invoke(store,"files")) {
                JsonObject f = ((JsonObject) file.getClass().getMethod("summary").invoke(file)).deepCopy();
                f.addProperty("ghosts",((List<?>) file.getClass().getMethod("ghosts").invoke(file)).size());
                files.add(f);
            }
            info.add("files",files);
        } catch (ClassNotFoundException absent) {
            info.addProperty("supported",false);
            info.addProperty("reason","Target mod does not expose the world-preview classes");
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("World preview API mismatch", e);
        }
        return info;
    }

    static JsonObject setHidden(boolean hidden) {
        try {
            Class.forName(STORE).getMethod("setHidden", boolean.class).invoke(null, hidden);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("World preview visibility is unavailable", e);
        }
        JsonObject r = new JsonObject();r.addProperty("hidden",hidden);return r;
    }

    static CompletableFuture<JsonObject> nextFrame(Path gameDir, JsonObject body, BooleanSupplier isolated) {
        String name = body.get("name").getAsString();
        if (!name.matches("[a-zA-Z0-9_-]{1,80}")) throw new IllegalArgumentException("Invalid frame name");
        JsonArray points = body.getAsJsonArray("points");
        if (points == null || points.size() > 160) throw new IllegalArgumentException("At most 160 frame landmarks");
        for (JsonElement p : points) {
            if (!p.isJsonArray() || p.getAsJsonArray().size()!=3) throw new IllegalArgumentException("Expected XYZ coordinates");
            for (JsonElement n : p.getAsJsonArray()) if (!Double.isFinite(n.getAsDouble())) throw new IllegalArgumentException("Invalid coordinate");
        }
        var future = new CompletableFuture<JsonObject>();
        var path = gameDir.getParent().resolve("preview-captures").resolve(name+".png");
        var frame = new Frame(path,points.deepCopy(),isolated,future);
        if (!waiting.compareAndSet(null,frame)) throw new IllegalStateException("Another frame is pending");
        future.orTimeout(7, java.util.concurrent.TimeUnit.SECONDS).whenComplete((r,e)->waiting.compareAndSet(frame,null));
        return future;
    }

    private static void capture(WorldRenderContext ctx) {
        Frame frame = waiting.getAndSet(null);
        if (frame == null) return;
        try {
            if (!frame.isolated().getAsBoolean()) throw new IllegalStateException("Private world closed");
            Minecraft mc = Minecraft.getInstance();
            Files.createDirectories(frame.path().getParent());
            if (Files.exists(frame.path())) throw new IllegalStateException("Frame exists");
            var target = mc.getMainRenderTarget();
            try (var image = Screenshot.takeScreenshot(target)) {
                image.writeToFile(frame.path());
            }
            JsonObject result = new JsonObject();
            result.addProperty("file",frame.path().getFileName().toString());
            result.addProperty("width",target.width);result.addProperty("height",target.height);
            Vec3 cam = ctx.camera().getPosition();result.add("camera",xyz(cam));
            JsonArray projected = new JsonArray();
            for (var p : frame.points()) {
                var v = p.getAsJsonArray();
                var clip = new Vector4f((float)(v.get(0).getAsDouble()-cam.x),
                        (float)(v.get(1).getAsDouble()-cam.y),(float)(v.get(2).getAsDouble()-cam.z),1);
                ctx.positionMatrix().transform(clip);
                ctx.projectionMatrix().transform(clip);
                JsonArray screen = new JsonArray();
                if (clip.w > 0) {
                    screen.add((clip.x/clip.w+1)*target.width/2);
                    screen.add((1-clip.y/clip.w)*target.height/2);
                    screen.add(clip.z/clip.w);
                }
                projected.add(screen);
            }
            result.add("screen",projected);frame.reply().complete(result);
        } catch (Exception e) {
            frame.reply().completeExceptionally(e);
        }
    }

    private static JsonArray xyz(Vec3 p) {
        JsonArray a=new JsonArray();a.add(p.x);a.add(p.y);a.add(p.z);return a;
    }
}
