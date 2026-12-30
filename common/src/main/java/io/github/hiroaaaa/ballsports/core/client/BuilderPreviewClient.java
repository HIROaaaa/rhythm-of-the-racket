package io.github.hiroaaaa.ballsports.core.client;

import com.mojang.blaze3d.systems.RenderSystem;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.util.BuilderPreviewState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.BuiltBuffer;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;

/**
 * Client-side 3D X-ray wireframe preview renderer for one-click builders.
 * Disables depth testing so the full box remains visible through terrain, trees, and walls.
 */
public final class BuilderPreviewClient {
    private static final float EDGE_EXPAND = 0.015F;
    private static final float OUTER_THICKNESS = 0.065F;
    private static final float INNER_THICKNESS = 0.026F;

    private static Identifier activeItemId;
    private static int minX;
    private static int minY;
    private static int minZ;
    private static int maxX;
    private static int maxY;
    private static int maxZ;
    private static long expireTick = -1L;

    private BuilderPreviewClient() {
    }

    public static void register() {
        BallSportsServices.client().registerS2C(BuilderPreviewState.CHANNEL, buf -> {
            final int action = buf.readByte();
            final MinecraftClient mc = MinecraftClient.getInstance();
            if (action == BuilderPreviewState.ACTION_SHOW) {
                final Identifier id = buf.readIdentifier();
                final int x0 = buf.readInt();
                final int y0 = buf.readInt();
                final int z0 = buf.readInt();
                final int x1 = buf.readInt();
                final int y1 = buf.readInt();
                final int z1 = buf.readInt();
                final int duration = buf.readInt();
                mc.execute(() -> {
                    activeItemId = id;
                    minX = x0;
                    minY = y0;
                    minZ = z0;
                    maxX = x1;
                    maxY = y1;
                    maxZ = z1;
                    long now = mc.world != null ? mc.world.getTime() : 0L;
                    expireTick = now + Math.max(100, duration);
                });
            } else {
                mc.execute(BuilderPreviewClient::reset);
            }
        });
    }

    public static void reset() {
        activeItemId = null;
        expireTick = -1L;
    }

    public static boolean isActive() {
        return activeItemId != null;
    }

    public static void tick(MinecraftClient mc) {
        if (activeItemId == null) {
            return;
        }
        if (mc == null || mc.world == null || mc.player == null) {
            reset();
            return;
        }
        if (mc.world.getTime() >= expireTick) {
            reset();
            return;
        }
        if (!isHoldingItem(mc.player.getMainHandStack(), activeItemId)
                && !isHoldingItem(mc.player.getOffHandStack(), activeItemId)) {
            reset();
        }
    }

    private static boolean isHoldingItem(ItemStack stack, Identifier itemId) {
        if (stack == null || stack.isEmpty() || itemId == null) {
            return false;
        }
        Identifier id = Registries.ITEM.getId(stack.getItem());
        return itemId.equals(id);
    }

    public static void renderWorld(MatrixStack matrices, Vec3d camPos) {
        if (activeItemId == null || matrices == null || camPos == null) {
            return;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null || mc.player == null) {
            return;
        }
        float x0 = (float) (minX - camPos.x) - EDGE_EXPAND;
        float y0 = (float) (minY - camPos.y) - EDGE_EXPAND;
        float z0 = (float) (minZ - camPos.z) - EDGE_EXPAND;
        float x1 = (float) (maxX + 1.0 - camPos.x) + EDGE_EXPAND;
        float y1 = (float) (maxY + 1.0 - camPos.y) + EDGE_EXPAND;
        float z1 = (float) (maxZ + 1.0 - camPos.z) + EDGE_EXPAND;

        // Only the active builder preview changes GL state. Shader packs can enter with non-default flags.
        net.minecraft.client.gl.ShaderProgram shader = RenderSystem.getShader();
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean write = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        int src = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
        int dst = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int srcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
        int dstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        matrices.push();
        try {
            Matrix4f mat = matrices.peek().getPositionMatrix();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.setShader(GameRenderer::getPositionColorProgram);
            // 1. Faint translucent faces for immediate 3D volume readability through terrain
            drawQuads(mat, x0, y0, z0, x1, y1, z1, 0.14F, 0.85F, 0.98F, 0.085F);

            // 2. Outer high-contrast glowing cyan wireframe bars (GPU-independent thickness)
            drawWireframeBars(mat, x0, y0, z0, x1, y1, z1, OUTER_THICKNESS, 0.12F, 0.88F, 1.00F, 0.88F);

            // 3. Inner bright gold-white core bars for crisp double-layer silhouette
            drawWireframeBars(mat, x0, y0, z0, x1, y1, z1, INNER_THICKNESS, 1.00F, 0.94F, 0.45F, 0.98F);
        } finally {
            matrices.pop();
            RenderSystem.setShader(() -> shader);
            if (cull) RenderSystem.enableCull();
            RenderSystem.depthMask(write);
            if (depth) RenderSystem.enableDepthTest();
            RenderSystem.blendFuncSeparate(src, dst, srcAlpha, dstAlpha);
            if (!blend) RenderSystem.disableBlend();
        }
    }

    private static void drawQuads(Matrix4f m, float x0, float y0, float z0, float x1, float y1, float z1,
                                  float r, float g, float b, float a) {
        BufferBuilder buf = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        // Bottom (-Y) & Top (+Y)
        quad(buf, m, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, r, g, b, a * 1.35F);
        quad(buf, m, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, r, g, b, a * 1.15F);
        // North (-Z) & South (+Z)
        quad(buf, m, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0, r, g, b, a);
        quad(buf, m, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, r, g, b, a);
        // West (-X) & East (+X)
        quad(buf, m, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, r, g, b, a);
        quad(buf, m, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1, r, g, b, a);
        flush(buf);
    }

    private static void drawWireframeBars(Matrix4f m, float x0, float y0, float z0, float x1, float y1, float z1,
                                          float thickness, float r, float g, float b, float a) {
        float h = thickness * 0.5F;
        BufferBuilder buf = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        // 4 edges along X
        addBar(buf, m, x0 - h, y0 - h, z0 - h, x1 + h, y0 + h, z0 + h, r, g, b, a);
        addBar(buf, m, x0 - h, y0 - h, z1 - h, x1 + h, y0 + h, z1 + h, r, g, b, a);
        addBar(buf, m, x0 - h, y1 - h, z0 - h, x1 + h, y1 + h, z0 + h, r, g, b, a);
        addBar(buf, m, x0 - h, y1 - h, z1 - h, x1 + h, y1 + h, z1 + h, r, g, b, a);
        // 4 edges along Z
        addBar(buf, m, x0 - h, y0 - h, z0 - h, x0 + h, y0 + h, z1 + h, r, g, b, a);
        addBar(buf, m, x1 - h, y0 - h, z0 - h, x1 + h, y0 + h, z1 + h, r, g, b, a);
        addBar(buf, m, x0 - h, y1 - h, z0 - h, x0 + h, y1 + h, z1 + h, r, g, b, a);
        addBar(buf, m, x1 - h, y1 - h, z0 - h, x1 + h, y1 + h, z1 + h, r, g, b, a);
        // 4 vertical corner edges along Y
        addBar(buf, m, x0 - h, y0 - h, z0 - h, x0 + h, y1 + h, z0 + h, r, g, b, a);
        addBar(buf, m, x1 - h, y0 - h, z0 - h, x1 + h, y1 + h, z0 + h, r, g, b, a);
        addBar(buf, m, x0 - h, y0 - h, z1 - h, x0 + h, y1 + h, z1 + h, r, g, b, a);
        addBar(buf, m, x1 - h, y0 - h, z1 - h, x1 + h, y1 + h, z1 + h, r, g, b, a);
        flush(buf);
    }

    private static void addBar(BufferBuilder buf, Matrix4f m,
                               float x0, float y0, float z0, float x1, float y1, float z1,
                               float r, float g, float b, float a) {
        quad(buf, m, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, r, g, b, a);
        quad(buf, m, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, r, g, b, a);
        quad(buf, m, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0, r, g, b, a);
        quad(buf, m, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, r, g, b, a);
        quad(buf, m, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, r, g, b, a);
        quad(buf, m, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1, r, g, b, a);
    }

    private static void quad(BufferBuilder buf, Matrix4f m,
                             float ax, float ay, float az,
                             float bx, float by, float bz,
                             float cx, float cy, float cz,
                             float dx, float dy, float dz,
                             float r, float g, float b, float a) {
        buf.vertex(m, ax, ay, az).color(r, g, b, a);
        buf.vertex(m, bx, by, bz).color(r, g, b, a);
        buf.vertex(m, cx, cy, cz).color(r, g, b, a);
        buf.vertex(m, dx, dy, dz).color(r, g, b, a);
    }

    private static void flush(BufferBuilder buf) {
        BuiltBuffer built = buf.endNullable();
        if (built != null) {
            BufferRenderer.drawWithGlobalProgram(built);
        }
    }
}
