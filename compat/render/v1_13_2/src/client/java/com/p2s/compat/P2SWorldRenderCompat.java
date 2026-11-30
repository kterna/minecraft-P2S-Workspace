package com.p2s.compat;

import com.p2s.preview.OrbitCamera;
import net.minecraft.client.GlStateManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.render.block.BlockRenderManager;
import net.minecraft.client.render.model.BakedModel;
import net.minecraft.client.render.model.BakedQuad;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.WorldView;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.opengl.GL11;

import java.util.List;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/** World render callback and primitive abstraction for MC 1.13.2 (pre-Camera GlStateManager + Tessellator). */
public final class P2SWorldRenderCompat {
    private static final List<Consumer<RenderContext>> AFTER_TRANSLUCENT_LISTENERS = new CopyOnWriteArrayList<>();

    private P2SWorldRenderCompat() {
    }

    public interface RenderContext {
        Vec3 cameraPos();

        void drawLineBox(AABB worldBox, float r, float g, float b, float a);

        void renderGhostBlock(BlockState state, BlockPos pos, float alpha);
    }

    public static void registerAfterTranslucent(Consumer<RenderContext> renderer) {
        if (renderer != null) {
            AFTER_TRANSLUCENT_LISTENERS.add(renderer);
        }
    }

    public static void fireAfterTranslucent(float partialTick) {
        if (AFTER_TRANSLUCENT_LISTENERS.isEmpty()) {
            return;
        }
        final Minecraft mc = Minecraft.getInstance();
        final Entity cameraEntity = mc.getCameraEntity();
        if (cameraEntity == null) {
            return;
        }
        final double feetX = cameraEntity.lastRenderX + (cameraEntity.x - cameraEntity.lastRenderX) * partialTick;
        final double feetY = cameraEntity.lastRenderY + (cameraEntity.y - cameraEntity.lastRenderY) * partialTick;
        final double feetZ = cameraEntity.lastRenderZ + (cameraEntity.z - cameraEntity.lastRenderZ) * partialTick;
        final Vec3 cam = OrbitCamera.active()
                ? OrbitCamera.position()
                : new Vec3(feetX, feetY + cameraEntity.getEyeHeight(), feetZ);
        final BlockRenderManager blocks = mc.getBlockRenderManager();
        final BlockColors blockColors = mc.getBlockColors();

        GlStateManager.pushMatrix();
        GlStateManager.method_4412(-feetX, -feetY, -feetZ);
        try {
            RenderContext ctx = new RenderContext() {
                @Override
                public Vec3 cameraPos() {
                    return cam;
                }

                @Override
                public void drawLineBox(AABB worldBox, float r, float g, float b, float a) {
                    if (worldBox == null) {
                        return;
                    }
                    GlStateManager.enableBlend();
                    GlStateManager.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
                    GlStateManager.method_4407();
                    GlStateManager.depthMask(false);
                    GlStateManager.method_4393();
                    GlStateManager.method_4455(2.0F);
                    WorldRenderer.drawBoxOutline(worldBox, r, g, b, a);
                }

                @Override
                public void renderGhostBlock(BlockState state, BlockPos pos, float alpha) {
                    if (state == null || pos == null || blocks == null || state.getRenderShape() == RenderShape.INVISIBLE) {
                        return;
                    }
                    BakedModel model = blocks.method_3349(state);
                    if (model == null) {
                        return;
                    }
                    GlStateManager.enableBlend();
                    GlStateManager.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
                    GlStateManager.method_4397();
                    mc.getTextureManager().bindTextureInner(SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE);
                    GlStateManager.depthMask(false);
                    GlStateManager.method_4393();

                    GlStateManager.pushMatrix();
                    GlStateManager.method_4412(pos.getX() + 0.01, pos.getY() + 0.01, pos.getZ() + 0.01);
                    GlStateManager.method_4384(0.98f, 0.98f, 0.98f);

                    Tessellator tessellator = Tessellator.getInstance();
                    BufferBuilder builder = tessellator.getBuffer();
                    Random random = new Random(42L);
                    int alphaByte = Math.max(0, Math.min(255, Math.round(alpha * 255.0F)));

                    builder.begin(GL11.GL_QUADS, VertexFormats.POSITION_TEXTURE_COLOR);
                    WorldView worldView = (WorldView) mc.level;
                    for (Direction dir : Direction.values()) {
                        random.setSeed(42L);
                        emitQuads(builder, model.method_4707(state, dir, random), state, pos, worldView, blockColors, dir, alphaByte);
                    }
                    random.setSeed(42L);
                    emitQuads(builder, model.method_4707(state, null, random), state, pos, worldView, blockColors, null, alphaByte);
                    tessellator.draw();

                    GlStateManager.popMatrix();
                }
            };

            for (Consumer<RenderContext> listener : AFTER_TRANSLUCENT_LISTENERS) {
                listener.accept(ctx);
            }
        } finally {
            GlStateManager.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            GlStateManager.method_4455(1.0F);
            GlStateManager.depthMask(true);
            GlStateManager.method_4397();
            GlStateManager.disableBlend();
            GlStateManager.popMatrix();
        }
    }

    private static void emitQuads(BufferBuilder builder, List<BakedQuad> quads, BlockState state, BlockPos pos,
                                  WorldView world, BlockColors blockColors, Direction dir, int alphaByte) {
        if (quads == null || quads.isEmpty()) {
            return;
        }
        float dirShade = faceShade(dir);
        for (BakedQuad quad : quads) {
            float rShade = dirShade;
            float gShade = dirShade;
            float bShade = dirShade;
            if (quad.hasColor() && blockColors != null && world != null) {
                int color = blockColors.method_1697(state, world, pos, quad.getColorIndex());
                if (color != -1) {
                    rShade *= ((color >> 16) & 0xFF) / 255.0F;
                    gShade *= ((color >> 8) & 0xFF) / 255.0F;
                    bShade *= (color & 0xFF) / 255.0F;
                }
            }
            int r = clampByte(Math.round(rShade * 255.0F));
            int g = clampByte(Math.round(gShade * 255.0F));
            int b = clampByte(Math.round(bShade * 255.0F));

            int[] data = quad.getVertexData();
            int vertexCount = data.length / 7;
            for (int i = 0; i < vertexCount; i++) {
                int base = i * 7;
                float vx = Float.intBitsToFloat(data[base]);
                float vy = Float.intBitsToFloat(data[base + 1]);
                float vz = Float.intBitsToFloat(data[base + 2]);
                float u = Float.intBitsToFloat(data[base + 4]);
                float v = Float.intBitsToFloat(data[base + 5]);
                builder.vertex(vx, vy, vz).texture(u, v).color(r, g, b, alphaByte).next();
            }
        }
    }

    private static float faceShade(Direction dir) {
        if (dir == null) {
            return 0.9F;
        }
        switch (dir) {
            case DOWN:
                return 0.55F;
            case NORTH:
            case SOUTH:
                return 0.85F;
            case WEST:
            case EAST:
                return 0.7F;
            default:
                return 1.0F;
        }
    }

    private static int clampByte(int value) {
        return Math.max(0, Math.min(255, value));
    }
}
