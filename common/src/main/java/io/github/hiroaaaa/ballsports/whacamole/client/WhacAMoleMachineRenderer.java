package io.github.hiroaaaa.ballsports.whacamole.client;

import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.whacamole.WhacAMoleMachineBlock;
import io.github.hiroaaaa.ballsports.whacamole.WhacAMoleMachineBlockEntity;
import io.github.hiroaaaa.ballsports.whacamole.core.MoleType;
import io.github.hiroaaaa.ballsports.whacamole.core.WhacAMoleEngine;
import io.github.hiroaaaa.ballsports.whacamole.core.WhacAMoleGeometry;
import io.github.hiroaaaa.ballsports.whacamole.core.WhacGameMode;
import io.github.hiroaaaa.ballsports.whacamole.core.WhacHoleState;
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
 * Renders the 3x3 arcade moles (smooth rise, peek wobble, Y-axis bonk squash 1.0 -> 0.25,
 * flying helmet, dizzy stars), retro LED scoreboard digits, fever flash border,
 * and crosshair aim highlight ring strictly offset to eliminate Z-fighting.
 */
public class WhacAMoleMachineRenderer implements BlockEntityRenderer<WhacAMoleMachineBlockEntity> {
    private static final Identifier ATLAS = BallSportsMod.id("textures/entity/whac_moles.png");
    private final TextRenderer textRenderer;

    private final java.util.Map<WhacAMoleMachineBlockEntity, Labels> labels = new java.util.WeakHashMap<>();

    private static final class Labels {
        int second = -1, scoreA, scoreB, combo;
        boolean dual;
        String time, score, streak;

        void update(WhacAMoleMachineBlockEntity entity) {
            int sec = Math.max(0, (entity.getClientRemainingTicks() + 19) / 20);
            if (second != sec) {
                second = sec;
                time = String.format("%02d:%02d", sec / 60, sec % 60);
            }
            if (score == null || scoreA != entity.getClientScoreA() || scoreB != entity.getClientScoreB()
                    || dual != entity.getClientMode().isDualMachinePk()) {
                scoreA = entity.getClientScoreA();
                scoreB = entity.getClientScoreB();
                dual = entity.getClientMode().isDualMachinePk();
                score = dual ? String.format("%03d : %03d", scoreA, scoreB) : String.format("%04d PTS", scoreA);
            }
            if (combo != entity.getClientCombo()) {
                combo = entity.getClientCombo();
                streak = "COMBO x" + combo;
            }
        }
    }

    public WhacAMoleMachineRenderer(BlockEntityRendererFactory.Context ctx) {
        this.textRenderer = ctx.getTextRenderer();
    }

    @Override
    public void render(WhacAMoleMachineBlockEntity entity, float tickDelta, MatrixStack matrices,
                       VertexConsumerProvider consumers, int light, int overlay) {
        int yawDeg = WhacAMoleMachineBlock.facingToYawDegrees(entity.facing());
        long time = entity.getWorld() != null ? entity.getWorld().getTime() : 0L;
        float animTime = time + tickDelta;
        int aimedHole = WhacAMoleClient.getAimedHoleFor(entity.getPos());

        matrices.push();
        matrices.translate(0.5F, 0.0F, 0.5F);
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-yawDeg));
        matrices.translate(-0.5F, 0.0F, -0.5F);

        boolean distant = io.github.hiroaaaa.ballsports.core.client.RenderDetail.distant(entity.getPos());

        VertexConsumer vc = consumers.getBuffer(RenderLayer.getEntityCutoutNoCull(ATLAS));
        for (int i = 0; i < WhacAMoleEngine.GRID_SIZE; i++) {
            WhacHoleState hole = entity.getClientHole(i);
            if (i != aimedHole && !hole.isOccupied() && hole.helmetFlyTicks <= 0) continue;
            double hx = WhacAMoleGeometry.holeLocalX(i);
            double hz = WhacAMoleGeometry.holeLocalZ(i);

            // Subtle aim ring hovering 0.008 above deck surface so zero Z-fighting.
            if (i == aimedHole) {
                int rgb = aimRingColor(hole);
                renderAimRing(matrices, vc, (float) hx, (float) WhacAMoleGeometry.DECK_Y + 0.008F,
                        (float) hz, (float) WhacAMoleGeometry.HOLE_RING_RADIUS, rgb, 0xF000F0);
            }

            if (!hole.isOccupied() && hole.helmetFlyTicks <= 0) {
                continue;
            }
            float ext = hole.heightFactor(tickDelta);
            float sqY = hole.squashScaleY(tickDelta);
            float bulge = sqY < 0.99F ? (1.0F + (1.0F - sqY) * 0.42F) : 1.0F;
            float wobble = (hole.stage == WhacHoleState.Stage.UP)
                    ? (float) Math.sin(animTime * 0.42F + i * 1.3F) * 0.10F
                    : 0.0F;

            if (ext > 0.02F) {
                renderMole(matrices, vc, hole, (float) hx, (float) WhacAMoleGeometry.DECK_Y, (float) hz,
                        ext, sqY, bulge, wobble, animTime, i, light, distant);
            }

            if (hole.helmetFlyTicks > 0) {
                float p = 1.0F - (hole.helmetFlyTicks - tickDelta) / 10.0F;
                if (p < 0.0F) p = 0.0F;
                if (p > 1.0F) p = 1.0F;
                matrices.push();
                matrices.translate((float) hx + p * 0.18F,
                        (float) WhacAMoleGeometry.DECK_Y + 0.24F + p * 0.35F - p * p * 0.45F,
                        (float) hz + p * 0.08F);
                matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(p * 320.0F));
                matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(p * 180.0F));
                drawCube(matrices.peek(), vc, -0.095F, 0.0F, -0.095F, 0.095F, 0.065F, 0.095F,
                        0.25F, 0.25F, 0.50F, 0.50F, 1.0F, 1.0F, 1.0F, light);
                matrices.pop();
            }
        }

        if (!distant) renderScoreboard(entity, animTime, matrices, consumers, light);
        matrices.pop();
    }

    private int aimRingColor(WhacHoleState hole) {
        if (hole.isHittable()) {
            if (hole.type == MoleType.BOMB) return 0xFF453A;
            if (hole.type == MoleType.GOLDEN) return 0xFFD93D;
            if (hole.type == MoleType.CLOCK) return 0x45EAF2;
            return 0x6BFF8C;
        }
        return 0x66E3FF;
    }

    private void renderMole(MatrixStack matrices, VertexConsumer vc, WhacHoleState hole,
                            float x, float deckY, float z, float ext, float sqY, float bulge,
                            float wobble, float animTime, int holeIdx, int light, boolean distant) {
        float bodyH = 0.23F;
        float liftY = deckY + (ext - 0.85F) * bodyH * 0.92F;
        // Clamp bottom so squashed mole never floats above deck.
        if (hole.stage == WhacHoleState.Stage.BONKED) {
            liftY = deckY + 0.005F;
        } else {
            liftY = Math.max(deckY - bodyH * 0.72F, liftY);
        }

        matrices.push();
        matrices.translate(x, liftY, z);
        matrices.multiply(RotationAxis.POSITIVE_Z.rotation(wobble));
        matrices.scale(bulge, sqY, bulge);

        // Select atlas tile coordinates (4x4 grid of 16x16 tiles in 64x64 texture).
        float bodyU0 = 0.0F, bodyV0 = 0.0F;
        float faceU0 = 0.5F, faceV0 = 0.0F;
        if (hole.type == MoleType.GOLDEN) {
            bodyU0 = 0.0F; bodyV0 = 0.25F;
            faceU0 = 0.75F; faceV0 = 0.0F;
        } else if (hole.type == MoleType.BOMB) {
            bodyU0 = 0.5F; bodyV0 = 0.25F;
            faceU0 = 0.75F; faceV0 = 0.25F;
        } else if (hole.type == MoleType.CLOCK) {
            bodyU0 = 0.0F; bodyV0 = 0.5F;
            faceU0 = 0.25F; faceV0 = 0.5F;
        }

        float w = 0.088F;
        float h = bodyH * Math.min(1.0F, ext * 1.15F);
        int useLight = (hole.type == MoleType.GOLDEN || hole.type == MoleType.CLOCK) ? 0xF000F0 : light;

        // Body cube with dedicated face UV on north side (facing the player).
        drawMoleBody(matrices.peek(), vc, -w, 0.0F, -w, w, h, w,
                bodyU0, bodyV0, bodyU0 + 0.25F, bodyV0 + 0.25F,
                faceU0, faceV0, faceU0 + 0.25F, faceV0 + 0.25F, useLight);

        // Ears for organic moles
        if (!distant && (hole.type == MoleType.NORMAL || hole.type == MoleType.GOLDEN || hole.type == MoleType.HELMET)) {
            float earU = hole.type == MoleType.GOLDEN ? 0.0F : 0.75F;
            float earV = hole.type == MoleType.GOLDEN ? 0.25F : 0.75F;
            drawCube(matrices.peek(), vc, -w - 0.022F, h - 0.055F, -0.02F, -w, h - 0.005F, 0.02F,
                    earU, earV, earU + 0.25F, earV + 0.25F, 1.0F, 1.0F, 1.0F, useLight);
            drawCube(matrices.peek(), vc, w, h - 0.055F, -0.02F, w + 0.022F, h - 0.005F, 0.02F,
                    earU, earV, earU + 0.25F, earV + 0.25F, 1.0F, 1.0F, 1.0F, useLight);
        }

        // Yellow safety hard-hat on uncracked HELMET mole
        if (hole.type == MoleType.HELMET && hole.helmetOn) {
            drawCube(matrices.peek(), vc, -w - 0.015F, h, -w - 0.015F, w + 0.015F, h + 0.032F, w + 0.015F,
                    0.25F, 0.25F, 0.50F, 0.50F, 1.0F, 1.0F, 1.0F, useLight);
            drawCube(matrices.peek(), vc, -w + 0.005F, h + 0.032F, -w + 0.005F, w - 0.005F, h + 0.072F, w - 0.005F,
                    0.25F, 0.25F, 0.50F, 0.50F, 1.0F, 1.0F, 1.0F, useLight);
        }

        // Bomb pulsing spark fuse
        if (hole.type == MoleType.BOMB) {
            float pulse = 0.85F + 0.35F * (float) Math.sin(animTime * 1.1F + holeIdx);
            drawCube(matrices.peek(), vc, -0.015F, h, -0.015F, 0.015F, h + 0.055F, 0.015F,
                    0.75F, 0.75F, 1.0F, 1.0F, 1.0F, 1.0F, 1.0F, light);
            float r = 0.032F * pulse;
            drawCube(matrices.peek(), vc, -r, h + 0.055F, -r, r, h + 0.055F + r * 2.0F, r,
                    0.0F, 0.75F, 0.25F, 1.0F, 1.0F, 1.0F, 1.0F, 0xF000F0);
        }

        // Orbiting golden dizzy stars when bonked!
        if (!distant && hole.stage == WhacHoleState.Stage.BONKED) {
            for (int s = 0; s < 3; s++) {
                double ang = animTime * 0.65 + (s * Math.PI * 2.0 / 3.0);
                float sx = (float) Math.cos(ang) * 0.11F;
                float sz = (float) Math.sin(ang) * 0.11F;
                float sy = h + 0.14F + (float) Math.sin(ang * 2.0) * 0.02F;
                drawCube(matrices.peek(), vc, sx - 0.018F, sy - 0.018F, sz - 0.018F,
                        sx + 0.018F, sy + 0.018F, sz + 0.018F,
                        0.75F, 0.50F, 1.0F, 0.75F, 1.0F, 1.0F, 1.0F, 0xF000F0);
            }
        }

        matrices.pop();
    }

    private void renderScoreboard(WhacAMoleMachineBlockEntity entity, float animTime,
                                  MatrixStack matrices, VertexConsumerProvider consumers, int light) {
        boolean fever = entity.isClientFever();
        boolean flash = fever && (((int) (animTime * 0.5F)) & 1) == 0;
        int fullLight = 0xF000F0;

        // Backboard front face sits at z=13.2/16 (0.825); render LED digits proud at 13.02/16 (0.81375),
        // centered squarely inside the dark recessed LED panel area below the awning header.
        matrices.push();
        matrices.translate(0.5F, 0.93F, 13.02F / 16.0F);
        float scale = 0.0094F;
        matrices.scale(-scale, -scale, scale);

        if (fever) {
            VertexConsumer vc = consumers.getBuffer(RenderLayer.getEntityCutoutNoCull(ATLAS));
            int borderCol = flash ? 0xFFE65C : 0xFF9F1C;
            float cr = ((borderCol >> 16) & 255) / 255.0F;
            float cg = ((borderCol >> 8) & 255) / 255.0F;
            float cb = (borderCol & 255) / 255.0F;
            // Subtle glowing top/bottom fever strips around scoreboard digits.
            drawQuadZ(matrices.peek(), vc, -29.0F, -22.0F, 29.0F, -19.5F, 0.02F, cr, cg, cb, fullLight);
            drawQuadZ(matrices.peek(), vc, -29.0F, 16.5F, 29.0F, 19.0F, 0.02F, cr, cg, cb, fullLight);
        }

        WhacGameMode mode = entity.getClientMode();
        String topLabel;
        if (fever) {
            topLabel = flash ? "★ FEVER ×1.5 ★" : "  FEVER ×1.5  ";
        } else if (mode == WhacGameMode.COOP) {
            topLabel = "2P CO-OP";
        } else if (mode == WhacGameMode.PK_PVP) {
            topLabel = "PK · P1vP2";
        } else if (mode == WhacGameMode.PK_PVM) {
            topLabel = "PK · vs MAID";
        } else {
            topLabel = "1P ARCADE";
        }
        drawCenteredText(matrices, consumers, topLabel, -17.5F, fever ? (flash ? 0xFFFFE066 : 0xFFFFB703) : 0xFF7DD3FC, 0.85F, fullLight);

        Labels cached = labels.computeIfAbsent(entity, key -> new Labels());
        cached.update(entity);
        String timerStr = entity.isRunning() ? cached.time
                : (entity.getClientResultTicks() > 0 ? "FINISH" : "READY");
        int timerColor = fever ? 0xFFFFE66D : (entity.isRunning() ? 0xFF7CFF8A : 0xFFFDE68A);
        drawCenteredText(matrices, consumers, timerStr, -5.5F, timerColor, 1.15F, fullLight);

        drawCenteredText(matrices, consumers, cached.score, 7.5F, 0xFFFFFFFF, 1.0F, fullLight);

        if (entity.isRunning() && entity.getClientCombo() >= 2) {
            drawCenteredText(matrices, consumers, cached.streak, 17.5F,
                    entity.getClientCombo() >= 5 ? 0xFFFFC857 : 0xFF9BE7FF, 0.72F, fullLight);
        }

        matrices.pop();
    }

    private void drawCenteredText(MatrixStack matrices, VertexConsumerProvider consumers,
                                  String text, float y, int color, float extraScale, int light) {
        matrices.push();
        matrices.translate(0.0F, y, 0.0F);
        matrices.scale(extraScale, extraScale, 1.0F);
        int x = -textRenderer.getWidth(text) / 2;
        textRenderer.draw(text, x, 0, color, false, matrices.peek().getPositionMatrix(),
                consumers, TextRenderer.TextLayerType.NORMAL, 0, light);
        matrices.pop();
    }

    private static void renderAimRing(MatrixStack matrices, VertexConsumer vc,
                                      float cx, float y, float cz, float r, int rgb, int light) {
        float cr = ((rgb >> 16) & 255) / 255.0F;
        float cg = ((rgb >> 8) & 255) / 255.0F;
        float cb = (rgb & 255) / 255.0F;
        int segs = 12;
        float inner = r - 0.015F;
        MatrixStack.Entry e = matrices.peek();
        for (int i = 0; i < segs; i++) {
            double a0 = (Math.PI * 2.0 * i) / segs;
            double a1 = (Math.PI * 2.0 * (i + 1)) / segs;
            float x0i = cx + (float) Math.cos(a0) * inner;
            float z0i = cz + (float) Math.sin(a0) * inner;
            float x0o = cx + (float) Math.cos(a0) * r;
            float z0o = cz + (float) Math.sin(a0) * r;
            float x1i = cx + (float) Math.cos(a1) * inner;
            float z1i = cz + (float) Math.sin(a1) * inner;
            float x1o = cx + (float) Math.cos(a1) * r;
            float z1o = cz + (float) Math.sin(a1) * r;
            vc.vertex(e.getPositionMatrix(), x0i, y, z0i).color(cr, cg, cb, 0.90F).texture(0.30F, 0.80F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), 0.0F, 1.0F, 0.0F).next();
            vc.vertex(e.getPositionMatrix(), x0o, y, z0o).color(cr, cg, cb, 0.90F).texture(0.30F, 0.80F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), 0.0F, 1.0F, 0.0F).next();
            vc.vertex(e.getPositionMatrix(), x1o, y, z1o).color(cr, cg, cb, 0.90F).texture(0.30F, 0.80F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), 0.0F, 1.0F, 0.0F).next();
            vc.vertex(e.getPositionMatrix(), x1i, y, z1i).color(cr, cg, cb, 0.90F).texture(0.30F, 0.80F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), 0.0F, 1.0F, 0.0F).next();
        }
    }

    private static void drawQuadZ(MatrixStack.Entry e, VertexConsumer vc,
                                  float x0, float y0, float x1, float y1, float z,
                                  float r, float g, float b, int light) {
        vc.vertex(e.getPositionMatrix(), x0, y1, z).color(r, g, b, 1.0F).texture(0.30F, 0.80F)
                .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), 0.0F, 0.0F, 1.0F).next();
        vc.vertex(e.getPositionMatrix(), x1, y1, z).color(r, g, b, 1.0F).texture(0.30F, 0.80F)
                .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), 0.0F, 0.0F, 1.0F).next();
        vc.vertex(e.getPositionMatrix(), x1, y0, z).color(r, g, b, 1.0F).texture(0.30F, 0.80F)
                .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), 0.0F, 0.0F, 1.0F).next();
        vc.vertex(e.getPositionMatrix(), x0, y0, z).color(r, g, b, 1.0F).texture(0.30F, 0.80F)
                .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), 0.0F, 0.0F, 1.0F).next();
    }

    private static void drawMoleBody(MatrixStack.Entry e, VertexConsumer vc,
                                     float x0, float y0, float z0, float x1, float y1, float z1,
                                     float bu0, float bv0, float bu1, float bv1,
                                     float fu0, float fv0, float fu1, float fv1, int light) {
        // North (front face facing player) gets the expressive mole face tile!
        face(e, vc, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, fu0, fv0, fu1, fv1, 0, 0, -1, 0.96F, light);
        face(e, vc, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, bu0, bv0, bu1, bv1, 0, 0, 1, 0.85F, light);
        face(e, vc, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, bu0, bv0, bu1, bv1, -1, 0, 0, 0.88F, light);
        face(e, vc, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, bu0, bv0, bu1, bv1, 1, 0, 0, 0.88F, light);
        face(e, vc, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, bu0, bv0, bu1, bv1, 0, 1, 0, 1.00F, light);
        face(e, vc, x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1, bu0, bv0, bu1, bv1, 0, -1, 0, 0.65F, light);
    }

    private static void drawCube(MatrixStack.Entry e, VertexConsumer vc,
                                 float x0, float y0, float z0, float x1, float y1, float z1,
                                 float u0, float v0, float u1, float v1,
                                 float r, float g, float b, int light) {
        face(e, vc, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, u0, v0, u1, v1, 0, 0, -1, 0.94F, light);
        face(e, vc, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, u0, v0, u1, v1, 0, 0, 1, 0.85F, light);
        face(e, vc, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, u0, v0, u1, v1, -1, 0, 0, 0.88F, light);
        face(e, vc, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, u0, v0, u1, v1, 1, 0, 0, 0.88F, light);
        face(e, vc, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, u0, v0, u1, v1, 0, 1, 0, 1.00F, light);
        face(e, vc, x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1, u0, v0, u1, v1, 0, -1, 0, 0.68F, light);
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
