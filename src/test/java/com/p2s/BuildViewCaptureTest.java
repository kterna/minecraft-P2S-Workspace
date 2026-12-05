package com.p2s;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.p2s.agent.core.AbortSignal;
import com.p2s.agent.core.AgentTool;
import com.p2s.agent.tool.ToolCatalogV2;
import com.p2s.compat.P2SCapturedFrame;
import com.p2s.image.ClientImageStore;
import com.p2s.preview.BuildViewCaptureManager;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class BuildViewCaptureTest {
    @TempDir
    Path tempDir;

    @AfterEach
    void resetImageStore() {
        ClientImageStore.useDirectoryForTests(null);
    }

    private static P2SCapturedFrame solidFrame(int w, int h, int rgb) {
        int[] px = new int[w * h];
        int argb = 0xFF000000 | (rgb & 0x00FFFFFF);
        for (int i = 0; i < px.length; i++) {
            px[i] = argb;
        }
        return new P2SCapturedFrame(w, h, px);
    }

    @Test
    void composeQuadGridCreatesAnnotatedPngWithinMaxEdge() throws Exception {
        List<BuildViewCaptureManager.ViewSpec> specs = BuildViewCaptureManager.defaultQuadViews();
        assertEquals(4, specs.size());

        int[] colors = {0x336699, 0x448855, 0x995533, 0x665588};
        List<BuildViewCaptureManager.LabeledFrame> frames = new ArrayList<>();
        for (int i = 0; i < specs.size(); i++) {
            frames.add(new BuildViewCaptureManager.LabeledFrame(specs.get(i), solidFrame(320, 180, colors[i]), false));
        }

        BuildViewCaptureManager.ComposedImage out = BuildViewCaptureManager.composeGridPng(frames, 800);
        assertNotNull(out.pngBytes);
        assertTrue(out.pngBytes.length > 500);
        assertTrue(out.width <= 800 && out.height <= 800, "Dimensions must stay within maxEdge: " + out.width + "x" + out.height);

        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(out.pngBytes));
        assertNotNull(decoded);
        assertEquals(out.width, decoded.getWidth());
        assertEquals(out.height, decoded.getHeight());
    }

    @Test
    void threeViewsComposeIntoOneRowWithoutAnEmptyCell() throws Exception {
        List<BuildViewCaptureManager.ViewSpec> specs = BuildViewCaptureManager.defaultQuadViews().subList(0, 3);
        List<BuildViewCaptureManager.LabeledFrame> frames = new ArrayList<>();
        for (BuildViewCaptureManager.ViewSpec spec : specs) {
            frames.add(new BuildViewCaptureManager.LabeledFrame(spec, solidFrame(320, 240, 0x808080), false));
        }
        BuildViewCaptureManager.ComposedImage out = BuildViewCaptureManager.composeGridPng(frames, 1024);
        assertTrue(out.width > out.height * 3, "Three tiles side by side: " + out.width + "x" + out.height);
        assertTrue(out.width <= 1024);
    }

    @Test
    void meanLumaFlagsDarkCaptures() throws Exception {
        List<BuildViewCaptureManager.LabeledFrame> night = new ArrayList<>();
        night.add(new BuildViewCaptureManager.LabeledFrame(BuildViewCaptureManager.defaultQuadViews().get(0),
                solidFrame(320, 240, 0x101418), false));
        double dark = BuildViewCaptureManager.meanLuma(BuildViewCaptureManager.composeGridPng(night, 512).pngBytes);
        assertTrue(dark >= 0 && dark < BuildViewCaptureManager.DARK_LUMA, "dark=" + dark);

        List<BuildViewCaptureManager.LabeledFrame> day = new ArrayList<>();
        day.add(new BuildViewCaptureManager.LabeledFrame(BuildViewCaptureManager.defaultQuadViews().get(0),
                solidFrame(320, 240, 0x9EC3E6), false));
        double bright = BuildViewCaptureManager.meanLuma(BuildViewCaptureManager.composeGridPng(day, 512).pngBytes);
        assertTrue(bright > BuildViewCaptureManager.DARK_LUMA, "bright=" + bright);
        assertEquals(-1, BuildViewCaptureManager.meanLuma(new byte[]{1, 2, 3}));
    }

    @Test
    void captureBuildViewToolReturnsVisualAttachmentAndEnforcesRunLimit() throws Exception {
        ClientImageStore.useDirectoryForTests(tempDir.resolve("images"));
        FakeCaptureHost host = new FakeCaptureHost(false);
        Map<String, AgentTool> tools = AgentToolsV2.create(host, null).agentTools(() -> true, null).stream()
                .collect(Collectors.toMap(AgentTool::name, t -> t));

        assertTrue(tools.containsKey("capture_build_view"));

        // Capture 3 times (allowed limit = 3)
        for (int i = 0; i < AgentToolsV2.MAX_BUILD_VIEW_CAPTURES_PER_RUN; i++) {
            JsonObject args = new JsonObject();
            args.addProperty("label", "Inspect pass " + (i + 1));
            com.p2s.agent.core.AgentToolResult res = tools.get("capture_build_view")
                    .execute("cap-" + i, args, AbortSignal.create());
            JsonObject content = res.content();
            assertTrue(content.get("ok").getAsBoolean(), content.toString());
            assertFalse(content.get("image_id").getAsString().isEmpty());
            assertEquals(4, content.getAsJsonArray("views").size());
            assertFalse(res.images().isEmpty(), "Tool result must attach the captured build photo visually");
        }

        // 4th call must be rejected by per-run limit
        JsonObject limitRes = tools.get("capture_build_view")
                .execute("cap-limit", new JsonObject(), AbortSignal.create()).content();
        assertFalse(limitRes.get("ok").getAsBoolean());
        assertTrue(limitRes.get("error").getAsString().contains("Limit reached"));
    }

    @Test
    void passesFocusedBoundsAndCustomCameraAnglesToTheRenderer() throws Exception {
        ClientImageStore.useDirectoryForTests(tempDir.resolve("images"));
        FakeCaptureHost host = new FakeCaptureHost(false);
        AgentTool capture = AgentToolsV2.create(host, null).agentTools(() -> true, null).stream()
                .filter(t -> t.name().equals("capture_build_view")).findFirst().get();
        JsonObject args = com.google.gson.JsonParser.parseString(
                "{\"from\":[8,-57,17],\"to\":[12,-50,21],\"max_edge\":768,"
                + "\"shots\":[{\"position\":[9.5,-55,18.5],\"look_at\":[9.5,-55,20.5]},"
                + "{\"yaw\":35,\"pitch\":-30,\"fov\":70}]}").getAsJsonObject();
        assertTrue(capture.execute("close-ups", args, AbortSignal.create()).content().get("ok").getAsBoolean());
        assertEquals(13, host.request.targetBox().maxX);
        assertEquals(768, host.request.maxEdge());
        assertEquals(2, host.request.views().size());
        assertEquals(0, host.request.views().get(0).yaw(), 0.001);
        assertEquals(-30, host.request.views().get(1).pitch(), 0.001);

        args.remove("to");
        assertFalse(capture.execute("missing-corner", args, AbortSignal.create()).content().get("ok").getAsBoolean());
    }

    @Test
    void subagentsAndScriptsCannotCallCaptureBuildView() {
        FakeCaptureHost subHost = new FakeCaptureHost(true);
        Map<String, AgentTool> subTools = AgentToolsV2.create(subHost, null).agentTools(() -> true, null).stream()
                .collect(Collectors.toMap(AgentTool::name, t -> t));
        assertFalse(subTools.containsKey("capture_build_view"));
        assertTrue(ToolCatalogV2.NOT_CALLABLE_FROM_SCRIPTS.contains("capture_build_view"));
    }

    private static final class FakeCaptureHost extends AgentToolsV2.Host {
        private final boolean subagent;
        private BuildViewCaptureManager.CaptureRequest request;
        private final Map<String, JsonElement> store = new HashMap<>();

        private FakeCaptureHost(boolean subagent) {
            this.subagent = subagent;
        }

        @Override public JsonObject server(String tool, JsonObject args) {
            JsonObject ok = new JsonObject();
            ok.addProperty("ok", true);
            return ok;
        }
        @Override public JsonObject onClient(java.util.function.Supplier<JsonObject> action) { return action.get(); }
        @Override public String sessionId() { return "cap-session"; }
        @Override public Set<String> skillScope() { return P2SBackport.setOf(); }
        @Override public Map<String, JsonElement> scriptStore() { return store; }
        @Override public boolean isSubagent() { return subagent; }
        @Override public boolean allowImageGeneration() { return false; }

        @Override
        BuildViewCaptureManager.CaptureResult captureBuildView(
                BuildViewCaptureManager.CaptureRequest request,
                AbortSignal signal
        ) {
            this.request = request;
            try {
                List<BuildViewCaptureManager.LabeledFrame> frames = new ArrayList<>();
                List<String> names = new ArrayList<>();
                for (int i = 0; i < request.views().size(); i++) {
                    BuildViewCaptureManager.ViewSpec spec = request.views().get(i);
                    frames.add(new BuildViewCaptureManager.LabeledFrame(spec, solidFrame(240, 180, 0x406080 + i * 0x101010), false));
                    names.add(spec.id());
                }
                BuildViewCaptureManager.ComposedImage img = BuildViewCaptureManager.composeGridPng(frames, request.maxEdge());
                return BuildViewCaptureManager.CaptureResult.success(img.pngBytes, img.width, img.height, names, new AABB(0, 64, 0, 10, 72, 10));
            } catch (Exception e) {
                return BuildViewCaptureManager.CaptureResult.failure(e.getMessage());
            }
        }
    }
}
