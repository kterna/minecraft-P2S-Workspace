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
    void subagentsAndScriptsCannotCallCaptureBuildView() {
        FakeCaptureHost subHost = new FakeCaptureHost(true);
        Map<String, AgentTool> subTools = AgentToolsV2.create(subHost, null).agentTools(() -> true, null).stream()
                .collect(Collectors.toMap(AgentTool::name, t -> t));
        assertFalse(subTools.containsKey("capture_build_view"));
        assertTrue(ToolCatalogV2.NOT_CALLABLE_FROM_SCRIPTS.contains("capture_build_view"));
    }

    private static final class FakeCaptureHost extends AgentToolsV2.Host {
        private final boolean subagent;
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
