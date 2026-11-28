package com.p2s.compat;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockAndBiomeGetter;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.opengl.GL11;

import java.util.List;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/** World render callback and primitive abstraction for MC 1.14.4 (pre-PoseStack Blaze3D GlStateManager + Tesselator). */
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

    public static void fireAfterTranslucent(Camera camera) {
        if (AFTER_TRANSLUCENT_LISTENERS.isEmpty() || camera == null) {
            return;
        }
        final Vec3 cam = camera.getPosition();
        final Minecraft mc = Minecraft.getInstance();
        final BlockRenderDispatcher blocks = mc.getBlockRenderer();
        final BlockColors blockColors = mc.getBlockColors();

        GlStateManager.pushMatrix();
        GlStateManager.translated(-cam.x, -cam.y, -cam.z);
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
                    GlStateManager.blendFuncSeparate(
                            GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                            GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO
                    );
                    GlStateManager.disableTexture();
                    GlStateManager.depthMask(false);
                    GlStateManager.disableLighting();
                    GlStateManager.lineWidth(2.0F);
                    LevelRenderer.renderLineBox(worldBox, r, g, b, a);
                }

                @Override
                public void renderGhostBlock(BlockState state, BlockPos pos, float alpha) {
                    if (state == null || pos == null || blocks == null || state.getRenderShape() == RenderShape.INVISIBLE) {
                        return;
                    }
                    BakedModel model = blocks.getBlockModel(state);
                    if (model == null) {
                        return;
                    }
                    GlStateManager.enableBlend();
                    GlStateManager.blendFuncSeparate(
                            GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                            GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO
                    );
                    GlStateManager.enableTexture();
                    mc.getTextureManager().bind(TextureAtlas.LOCATION_BLOCKS);
                    GlStateManager.depthMask(false);
                    GlStateManager.disableLighting();

                    GlStateManager.pushMatrix();
                    GlStateManager.translated(pos.getX() + 0.01, pos.getY() + 0.01, pos.getZ() + 0.01);
                    GlStateManager.scalef(0.98f, 0.98f, 0.98f);

                    Tesselator tesselator = Tesselator.getInstance();
                    BufferBuilder builder = tesselator.getBuilder();
                    Random random = new Random(42L);
                    int alphaByte = Math.max(0, Math.min(255, Math.round(alpha * 255.0F)));

                    builder.begin(GL11.GL_QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
                    for (Direction dir : Direction.values()) {
                        random.setSeed(42L);
                        emitQuads(builder, model.getQuads(state, dir, random), state, pos, mc.level, blockColors, dir, alphaByte);
                    }
                    random.setSeed(42L);
                    emitQuads(builder, model.getQuads(state, null, random), state, pos, mc.level, blockColors, null, alphaByte);
                    tesselator.end();

                    GlStateManager.popMatrix();
                }
            };

            for (Consumer<RenderContext> listener : AFTER_TRANSLUCENT_LISTENERS) {
                listener.accept(ctx);
            }
        } finally {
            GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
            GlStateManager.lineWidth(1.0F);
            GlStateManager.depthMask(true);
            GlStateManager.enableTexture();
            GlStateManager.disableBlend();
            GlStateManager.popMatrix();
        }
    }

    private static void emitQuads(BufferBuilder builder, List<BakedQuad> quads, BlockState state, BlockPos pos,
                                  BlockAndBiomeGetter level, BlockColors blockColors, Direction dir, int alphaByte) {
        if (quads == null || quads.isEmpty()) {
            return;
        }
        float dirShade = faceShade(dir);
        for (BakedQuad quad : quads) {
            float rShade = dirShade;
            float gShade = dirShade;
            float bShade = dirShade;
            if (quad.isTinted() && blockColors != null) {
                int color = blockColors.getColor(state, level, pos, quad.getTintIndex());
                if (color != -1) {
                    rShade *= ((color >> 16) & 0xFF) / 255.0F;
                    gShade *= ((color >> 8) & 0xFF) / 255.0F;
                    bShade *= (color & 0xFF) / 255.0F;
                }
            }
            int r = clampByte(Math.round(rShade * 255.0F));
            int g = clampByte(Math.round(gShade * 255.0F));
            int b = clampByte(Math.round(bShade * 255.0F));

            int[] data = quad.getVertices();
            int vertexCount = data.length / 7;
            for (int i = 0; i < vertexCount; i++) {
                int base = i * 7;
                float vx = Float.intBitsToFloat(data[base]);
                float vy = Float.intBitsToFloat(data[base + 1]);
                float vz = Float.intBitsToFloat(data[base + 2]);
                float u = Float.intBitsToFloat(data[base + 4]);
                float v = Float.intBitsToFloat(data[base + 5]);
                builder.vertex(vx, vy, vz).uv(u, v).color(r, g, b, alphaByte).endVertex();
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
