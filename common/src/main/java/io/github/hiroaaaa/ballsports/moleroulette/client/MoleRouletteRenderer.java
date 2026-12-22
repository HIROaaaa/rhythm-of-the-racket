package io.github.hiroaaaa.ballsports.moleroulette.client;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteBlock;
import io.github.hiroaaaa.ballsports.moleroulette.MoleRouletteBlockEntity;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleItemType;
import io.github.hiroaaaa.ballsports.moleroulette.core.MolePhase;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteEngine;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteGeometry;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleViewSnapshot;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.block.entity.BlockEntityRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;

/**
 * Renders the 3x3 Mole Roulette cabinet, raised central attacker podium, 3 triangular holes,
 * clue overlays (blocked planks, magnifying glass X, suspicious decoy pulse), corner HP/item
 * pedestals, and Phase 1 resolve props (mallet slam / substitute doll pop).
 */
public class MoleRouletteRenderer implements BlockEntityRenderer<MoleRouletteBlockEntity> {
    private static final Identifier ATLAS = BallSportsMod.id("textures/entity/mole_roulette_atlas.png");
    private final TextRenderer textRenderer;

    public MoleRouletteRenderer(BlockEntityRendererFactory.Context ctx) {
        this.textRenderer = ctx.getTextRenderer();
    }

    @Override
    public void render(MoleRouletteBlockEntity entity, float tickDelta, MatrixStack matrices,
                       VertexConsumerProvider consumers, int light, int overlay) {
        int yawDeg = MoleRouletteBlock.facingToYawDegrees(entity.facing());
        MoleViewSnapshot view = entity.getClientView();
        long time = entity.getWorld() != null ? entity.getWorld().getTime() : 0L;
        float animTime = time + tickDelta;
        int aimedHole = MoleRouletteClient.getAimedHoleFor(entity.getPos());
        MoleRouletteClientAnimator.ResolveAnim resolveAnim = MoleRouletteClientAnimator.getMachineAnim(entity.getPos());

        matrices.push();
        matrices.translate(0.5F, 0.0F, 0.5F);
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-yawDeg));

        VertexConsumer vc = consumers.getBuffer(RenderLayer.getEntityCutoutNoCull(ATLAS));
        float deckY = (float) MoleRouletteGeometry.DECK_Y;
        float podiumY = (float) MoleRouletteGeometry.PODIUM_Y;

        // 1. Main 3x3 carnival wood deck base
        drawBox(matrices.peek(), vc, -1.48F, 0.0F, -1.48F, 1.48F, deckY, 1.48F,
                0.0F, 0.0F, 0.5F, 0.5F, 1.0F, 1.0F, 1.0F, light);
        // Trim border band (slightly proud horizontally, zero coplanar overlap)
        drawBox(matrices.peek(), vc, -1.49F, deckY - 0.07F, -1.49F, 1.49F, deckY + 0.004F, 1.49F,
                0.5F, 0.0F, 1.0F, 0.25F, 1.0F, 1.0F, 1.0F, light);

        // 2. Central raised attacker podium
        drawBox(matrices.peek(), vc, -0.46F, deckY, -0.46F, 0.46F, podiumY, 0.46F,
                0.0F, 0.5F, 0.5F, 1.0F, 1.0F, 1.0F, 1.0F, light);
        if (view != null && view.phase.isRunning()) {
            int ringColor = view.phase == MolePhase.ATTACK_PHASE ? 0xEF4444 : 0x38BDF8;
            drawFlatRing(matrices.peek(), vc, 0.0F, podiumY + 0.008F, 0.0F, 0.43F, 0.045F, ringColor, 0xF000F0);
        }

        // 3. Corner status/item display pedestals (Side 0 left-back, Side 1 right-back)
        renderCornerPedestal(matrices, consumers, vc, (float) MoleRouletteGeometry.PILLAR_A_X,
                (float) MoleRouletteGeometry.PILLAR_A_Z, deckY, view, 0, entity.getClientSide0Name(), light);
        renderCornerPedestal(matrices, consumers, vc, (float) MoleRouletteGeometry.PILLAR_B_X,
                (float) MoleRouletteGeometry.PILLAR_B_Z, deckY, view, 1, entity.getClientSide1Name(), light);

        // 4. Three triangular mole holes
        for (int h = 0; h < MoleRouletteGeometry.HOLE_COUNT; h++) {
            float hx = (float) MoleRouletteGeometry.holeLocalX(h);
            float hz = (float) MoleRouletteGeometry.holeLocalZ(h);
            float r = (float) MoleRouletteGeometry.HOLE_RADIUS;

            // Dark recessed hole disc + rim
            drawBox(matrices.peek(), vc, hx - r - 0.06F, deckY + 0.005F, hz - r - 0.06F,
                    hx + r + 0.06F, deckY + 0.045F, hz + r + 0.06F,
                    0.5F, 0.0F, 1.0F, 0.25F, 0.95F, 0.95F, 0.95F, light);
            drawBox(matrices.peek(), vc, hx - r, deckY + 0.046F, hz - r,
                    hx + r, deckY + 0.052F, hz + r,
                    0.5F, 0.5F, 0.75F, 0.75F, 1.0F, 1.0F, 1.0F, light);

            // Hole state overlays strictly offset in Y to avoid Z-fighting
            if (view != null) {
                if (view.isHoleBlocked(h)) {
                    // Cross wooden plank seal
                    drawBox(matrices.peek(), vc, hx - r - 0.03F, deckY + 0.058F, hz - 0.11F,
                            hx + r + 0.03F, deckY + 0.115F, hz + 0.11F,
                            0.75F, 0.5F, 1.0F, 0.75F, 1.0F, 1.0F, 1.0F, light);
                    drawBox(matrices.peek(), vc, hx - 0.11F, deckY + 0.116F, hz - r - 0.03F,
                            hx + 0.11F, deckY + 0.165F, hz + r + 0.03F,
                            0.75F, 0.5F, 1.0F, 0.75F, 1.0F, 1.0F, 1.0F, light);
                } else if (view.isHoleExcluded(h)) {
                    // Magnifying glass eliminated marker
                    drawFlatRing(matrices.peek(), vc, hx, deckY + 0.060F, hz, r + 0.07F, 0.055F, 0xEF4444, 0xF000F0);
                    drawFloatingLabel(matrices, consumers, "✕", hx, deckY + 0.42F, hz, 0xFFFF5555, 0.025F);
                } else if (view.isHoleSuspicious(h)) {
                    // Pulsing suspicious decoy wave ring
                    float pulse = 0.85F + 0.18F * (float) Math.sin(animTime * 0.42F + h);
                    drawFlatRing(matrices.peek(), vc, hx, deckY + 0.062F, hz, (r + 0.09F) * pulse, 0.05F, 0xFACC15, 0xF000F0);
                    drawFloatingLabel(matrices, consumers, "?", hx, deckY + 0.48F + 0.04F * (float) Math.sin(animTime * 0.35F), hz, 0xFFFFE066, 0.026F);
                }

                // Hider's private hole indicator (only populated for the hider itself!)
                if (view.phase.isHiderConcealed() && view.hiddenHole == h) {
                    drawFlatRing(matrices.peek(), vc, hx, deckY + 0.066F, hz, r + 0.10F, 0.045F, 0x22C55E, 0xF000F0);
                }
            }

            // Crosshair aim ring
            if (h == aimedHole) {
                int aimCol = (view != null && view.isHoleBlocked(h)) ? 0x64748B : 0x38BDF8;
                drawFlatRing(matrices.peek(), vc, hx, deckY + 0.074F, hz, r + 0.13F, 0.045F, aimCol, 0xF000F0);
            }

            // Small hole index label (1 / 2 / 3)
            drawFloatingLabel(matrices, consumers, String.valueOf(h + 1), hx, deckY + 0.24F, hz, 0xFFFFFFFF, 0.016F);
        }

        // 5. Phase 1 Resolve prop animations (mallet drop + substitute doll pop!)
        if (resolveAnim != null && resolveAnim.hole >= 0 && resolveAnim.hole < MoleRouletteGeometry.HOLE_COUNT) {
            float p = resolveAnim.progress();
            float hx = (float) MoleRouletteGeometry.holeLocalX(resolveAnim.hole);
            float hz = (float) MoleRouletteGeometry.holeLocalZ(resolveAnim.hole);
            if (resolveAnim.substituteTriggered) {
                float lift = (float) Math.sin(Math.min(1.0F, p * 1.4F) * Math.PI) * 0.55F;
                drawBox(matrices.peek(), vc, hx - 0.15F, deckY + 0.08F + lift, hz - 0.15F,
                        hx + 0.15F, deckY + 0.56F + lift, hz + 0.15F,
                        0.5F, 0.75F, 0.75F, 1.0F, 1.0F, 1.0F, 1.0F, 0xF000F0);
            }
            if (resolveAnim.isHit && p < 0.65F) {
                float slam = Math.min(1.0F, p / 0.25F);
                float my = deckY + 0.12F + (1.0F - slam * slam) * 1.25F;
                drawBox(matrices.peek(), vc, hx - 0.18F, my, hz - 0.12F,
                        hx + 0.18F, my + 0.24F, hz + 0.12F,
                        0.75F, 0.75F, 1.0F, 1.0F, 1.0F, 1.0F, 1.0F, 0xF000F0);
            }
        }

        matrices.pop();
    }

    private void renderCornerPedestal(MatrixStack matrices, VertexConsumerProvider consumers, VertexConsumer vc,
                                      float px, float pz, float deckY, MoleViewSnapshot view, int side,
                                      String playerName, int light) {
        int pillarCol = side == 0 ? 0xEF4444 : 0x38BDF8;
        drawBox(matrices.peek(), vc, px - 0.22F, deckY, pz - 0.22F, px + 0.22F, 1.02F, pz + 0.22F,
                0.5F, 0.25F, 0.75F, 0.5F, 1.0F, 1.0F, 1.0F, light);
        drawFlatRing(matrices.peek(), vc, px, 1.03F, pz, 0.21F, 0.04F, pillarCol, 0xF000F0);

        if (view != null && view.phase.isRunning()) {
            int hp = view.hp[side];
            StringBuilder pips = new StringBuilder();
            for (int i = 0; i < MoleRouletteEngine.MAX_HP; i++) {
                pips.append(i < hp ? "♥" : "·");
            }
            drawFloatingLabel(matrices, consumers, pips.toString(), px, 1.38F, pz,
                    side == 0 ? 0xFFFF8888 : 0xFF7DD3FC, 0.015F);
            StringBuilder inv = new StringBuilder();
            for (int i = 0; i < view.items[side].length; i++) {
                if (i > 0) inv.append(' ');
                inv.append('[').append(view.items[side][i].getBadgeCode()).append(']');
            }
            if (inv.length() > 0) {
                drawFloatingLabel(matrices, consumers, inv.toString(), px, 1.20F, pz, 0xFFFDE68A, 0.012F);
            }
        } else {
            drawFloatingLabel(matrices, consumers, side == 0 ? "P1" : "P2", px, 1.24F, pz,
                    side == 0 ? 0xFFFF8888 : 0xFF7DD3FC, 0.016F);
        }
    }

    private void drawFloatingLabel(MatrixStack matrices, VertexConsumerProvider consumers,
                                   String text, float x, float y, float z, int color, float scale) {
        matrices.push();
        matrices.translate(x, y, z);
        matrices.scale(-scale, -scale, scale);
        int w = -textRenderer.getWidth(text) / 2;
        textRenderer.draw(text, w, 0, color, false, matrices.peek().getPositionMatrix(),
                consumers, TextRenderer.TextLayerType.SEE_THROUGH, 0x55000000, 0xF000F0);
        // Mirror back side so readable from all directions
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180.0F));
        textRenderer.draw(text, w, 0, color, false, matrices.peek().getPositionMatrix(),
                consumers, TextRenderer.TextLayerType.SEE_THROUGH, 0x55000000, 0xF000F0);
        matrices.pop();
    }

    private static void drawFlatRing(MatrixStack.Entry e, VertexConsumer vc,
                                     float cx, float y, float cz, float radius, float thickness,
                                     int rgb, int light) {
        float cr = ((rgb >> 16) & 255) / 255.0F;
        float cg = ((rgb >> 8) & 255) / 255.0F;
        float cb = (rgb & 255) / 255.0F;
        int segs = 16;
        float inner = Math.max(0.02F, radius - thickness);
        for (int i = 0; i < segs; i++) {
            double a0 = (Math.PI * 2.0 * i) / segs;
            double a1 = (Math.PI * 2.0 * (i + 1)) / segs;
            float x0i = cx + (float) Math.cos(a0) * inner;
            float z0i = cz + (float) Math.sin(a0) * inner;
            float x0o = cx + (float) Math.cos(a0) * radius;
            float z0o = cz + (float) Math.sin(a0) * radius;
            float x1i = cx + (float) Math.cos(a1) * inner;
            float z1i = cz + (float) Math.sin(a1) * inner;
            float x1o = cx + (float) Math.cos(a1) * radius;
            float z1o = cz + (float) Math.sin(a1) * radius;
            vc.vertex(e.getPositionMatrix(), x0i, y, z0i).color(cr, cg, cb, 0.95F).texture(0.62F, 0.37F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), 0, 1, 0).next();
            vc.vertex(e.getPositionMatrix(), x0o, y, z0o).color(cr, cg, cb, 0.95F).texture(0.62F, 0.37F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), 0, 1, 0).next();
            vc.vertex(e.getPositionMatrix(), x1o, y, z1o).color(cr, cg, cb, 0.95F).texture(0.62F, 0.37F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), 0, 1, 0).next();
            vc.vertex(e.getPositionMatrix(), x1i, y, z1i).color(cr, cg, cb, 0.95F).texture(0.62F, 0.37F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), 0, 1, 0).next();
        }
    }

    private static void drawBox(MatrixStack.Entry e, VertexConsumer vc,
                                float x0, float y0, float z0, float x1, float y1, float z1,
                                float u0, float v0, float u1, float v1,
                                float r, float g, float b, int light) {
        face(e, vc, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, u0, v0, u1, v1, 0, 0, -1, 0.92F, light);
        face(e, vc, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, u0, v0, u1, v1, 0, 0, 1, 0.85F, light);
        face(e, vc, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, u0, v0, u1, v1, -1, 0, 0, 0.88F, light);
        face(e, vc, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, u0, v0, u1, v1, 1, 0, 0, 0.88F, light);
        face(e, vc, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, u0, v0, u1, v1, 0, 1, 0, 1.00F, light);
        face(e, vc, x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1, u0, v0, u1, v1, 0, -1, 0, 0.65F, light);
    }

    private static void face(MatrixStack.Entry e, VertexConsumer vc,
                             float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz,
                             float u0, float v0, float u1, float v1,
                             float nx, float ny, float nz, float shade, int light) {
        vc.vertex(e.getPositionMatrix(), ax, ay, az).color(shade, shade, shade, 1.0F).texture(u0, v1)
                .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), nx, ny, nz).next();
        vc.vertex(e.getPositionMatrix(), bx, by, bz).color(shade, shade, shade, 1.0F).texture(u1, v1)
                .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), nx, ny, nz).next();
        vc.vertex(e.getPositionMatrix(), cx, cy, cz).color(shade, shade, shade, 1.0F).texture(u1, v0)
                .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), nx, ny, nz).next();
        vc.vertex(e.getPositionMatrix(), dx, dy, dz).color(shade, shade, shade, 1.0F).texture(u0, v0)
                .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), nx, ny, nz).next();
    }
}
