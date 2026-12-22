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
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.item.ItemStack;
import io.github.hiroaaaa.ballsports.whacamole.WhacAMole;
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
 * pedestals, and resolve props (mallet slam / substitute doll pop).
 */
public class MoleRouletteRenderer implements BlockEntityRenderer<MoleRouletteBlockEntity> {
    private static final Identifier ATLAS = BallSportsMod.id("textures/entity/mole_roulette_atlas.png");
    private int labelYaw;
    private final TextRenderer textRenderer;

    public MoleRouletteRenderer(BlockEntityRendererFactory.Context ctx) {
        this.textRenderer = ctx.getTextRenderer();
    }

    @Override
    public void render(MoleRouletteBlockEntity entity, float tickDelta, MatrixStack matrices,
                       VertexConsumerProvider consumers, int light, int overlay) {
        int yawDeg = MoleRouletteBlock.facingToYawDegrees(entity.facing());
        labelYaw = yawDeg;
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

        // Leave square apertures in the deck. Segmented timber liners close the corners.
        drawBox(matrices.peek(), vc, -1.49F, 0, -1.49F, 1.49F, .1F, 1.49F,
                .5F, 0, 1, .25F, 1, 1, 1, light);
        matrices.push();
        for (int face = 0; face < 4; face++) {
            for (int board = 0; board < 6; board++) {
                float x = -1.5F + board * .5F;
                drawBox(matrices.peek(), vc, x, .1F, 1.375F, x+.5F, 2.13F, 1.5F,
                        .5F, 0, 1, .25F, 1, 1, 1, light);
            }
            for (float y : new float[]{.04F, 1.02F, 2.02F, 2.74F}) {
                drawBox(matrices.peek(), vc, -1.5F, y, 1.37F, 1.5F, y+.1F, 1.505F,
                        .75F, .5F, 1, .75F, 1, .72F, .48F, light);
            }
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(90));
        }
        matrices.pop();
        deck(matrices, vc, -1.48F, -1.48F, 1.48F, -1.34F, light);
        deck(matrices, vc, -1.48F, -1.34F, -.34F, -.66F, light);
        deck(matrices, vc, .34F, -1.34F, 1.48F, -.66F, light);
        deck(matrices, vc, -1.48F, -.66F, 1.48F, .22F, light);
        deck(matrices, vc, -1.48F, .22F, -1.22F, .90F, light);
        deck(matrices, vc, -.54F, .22F, .54F, .90F, light);
        deck(matrices, vc, 1.22F, .22F, 1.48F, .90F, light);
        deck(matrices, vc, -1.48F, .90F, 1.48F, 1.48F, light);
        for (int i = -5; i <= 5; i++) {
            float width = (float)Math.sqrt(.25 - i * i * .0081);
            drawBox(matrices.peek(), vc, -width, deckY, i*.09F-.045F, width, podiumY, i*.09F+.045F,
                    .76F, .52F, .99F, .73F, 1, 1, 1, light);
        }
        rim(matrices, vc, 0, 0, .49F, deckY, podiumY, light);
        if (view != null && view.phase.isRunning()) {
            int ringColor = view.phase == MolePhase.ATTACK_PHASE ? 0xEF4444 : 0x38BDF8;
            drawFlatRing(matrices.peek(), vc, 0.0F, podiumY + 0.008F, 0.0F, 0.43F, 0.045F, ringColor, 0xF000F0);
        }

        // 3. Corner status/item display pedestals (Side 0 left-back, Side 1 right-back)
        renderCornerPedestal(matrices, consumers, vc, (float) MoleRouletteGeometry.PILLAR_A_X,
                (float) MoleRouletteGeometry.PILLAR_A_Z, deckY, view, 0, entity.getClientSide0Name(), light);
        vc = consumers.getBuffer(RenderLayer.getEntityCutoutNoCull(ATLAS));
        renderCornerPedestal(matrices, consumers, vc, (float) MoleRouletteGeometry.PILLAR_B_X,
                (float) MoleRouletteGeometry.PILLAR_B_Z, deckY, view, 1, entity.getClientSide1Name(), light);

        // 4. Three triangular mole holes
        for (int h = 0; h < MoleRouletteGeometry.HOLE_COUNT; h++) {
            float hx = (float) MoleRouletteGeometry.holeLocalX(h);
            float hz = (float) MoleRouletteGeometry.holeLocalZ(h);
            float r = (float) MoleRouletteGeometry.HOLE_RADIUS;

            vc = consumers.getBuffer(RenderLayer.getEntityCutoutNoCull(ATLAS));
            rim(matrices, vc, hx, hz, .365F, 2.125F, deckY+.05F, light);
            drawFlatRing(matrices.peek(), vc, hx, 2.12F, hz, .38F, .05F,
                    h == aimedHole ? 0x63FF98 : 0xFFCE69, 0xF000F0);
            drawFloatingLabel(matrices, consumers, String.valueOf(h+1), hx, 2.04F, hz, 0xFFFFDF80, .024F);
            vc = consumers.getBuffer(RenderLayer.getEntityCutoutNoCull(ATLAS));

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
                    matrices.push();
                    matrices.translate(hx, deckY + .20F, hz);
                    matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(45));
                    for (int i = 0; i < 2; i++) {
                        drawBox(matrices.peek(), vc, -.29F, i*.043F, -.045F, .29F, i*.043F+.042F, .045F,
                                .58F, .05F, .7F, .08F, 1, 1, 1, 0xF000F0);
                        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(90));
                    }
                    matrices.pop();
                } else if (view.isHoleSuspicious(h)) {
                    // Pulsing suspicious decoy wave ring
                    float pulse = 0.85F + 0.18F * (float) Math.sin(animTime * 0.42F + h);
                    drawFlatRing(matrices.peek(), vc, hx, deckY + 0.062F, hz, (r + 0.09F) * pulse, 0.05F, 0xFACC15, 0xF000F0);
                    matrices.push();
                    matrices.translate(hx, deckY+.58F, hz);
                    matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(24*(float)Math.sin(animTime*.35)));
                    for (int i = 0; i < 3; i++) {
                        float w = .05F + i*.04F;
                        drawBox(matrices.peek(), vc, -w, -.08F*(i+1), -w, w, -.08F*i, w,
                                .52F, .006F, .95F, .024F, 1, 1, 1, light);
                    }
                    matrices.pop();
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

        MinecraftClient mc = MinecraftClient.getInstance();
        vc = consumers.getBuffer(RenderLayer.getEntityCutoutNoCull(ATLAS));
        if (view != null && view.phase.isResolve() && resolveAnim != null && resolveAnim.hole >= 0 && resolveAnim.hole < MoleRouletteGeometry.HOLE_COUNT) {
            float p = resolveAnim.progress();
            float tick = resolveAnim.tick();
            float hx = (float) MoleRouletteGeometry.holeLocalX(resolveAnim.hole);
            float hz = (float) MoleRouletteGeometry.holeLocalZ(resolveAnim.hole);
            if (resolveAnim.substituteTriggered && tick >= 12 && tick < 22) {
                float lift = (float) Math.sin(Math.min(1.0F, (tick-12)*.05F) * Math.PI) * 0.55F;
                drawBox(matrices.peek(), vc, hx-.34F, deckY+.31F+lift, hz-.05F, hx+.34F, deckY+.4F+lift, hz+.05F,
                        .5F, 0, 1, .25F, 1, 1, 1, light);
                drawBox(matrices.peek(), vc, hx - 0.15F, deckY + 0.08F + lift, hz - 0.15F,
                        hx + 0.15F, deckY + 0.56F + lift, hz + 0.15F,
                        0.5F, 0.75F, 0.75F, 1.0F, 1.0F, 1.0F, 1.0F, 0xF000F0);
            }
            if (resolveAnim.isHit && !resolveAnim.substituteTriggered && tick >= (resolveAnim.variant.isWineFoxSpecial() ? 55 : 26) && tick < (resolveAnim.variant.isWineFoxSpecial() ? 68 : 49)) {
                net.minecraft.entity.Entity victim = entity.getWorld().getEntityById(resolveAnim.entityId);
                float head = victim == null ? deckY + 2 : (float)(victim.getLerpedPos(tickDelta).y
                        - entity.getPos().getY()) + victim.getHeight() + .2F;
                for (int i = 0; i < 3; i++) {
                    double theta = p * 16 + i * 2.094;
                    drawFloatingLabel(matrices, consumers, "★", hx + .36F*(float)Math.sin(theta),
                            head + .08F*(float)Math.cos(3*theta), hz + .36F*(float)Math.cos(theta),
                            0xFFFFD349, .018F);
                }
                vc = consumers.getBuffer(RenderLayer.getEntityCutoutNoCull(ATLAS));
            }
            boolean pull = resolveAnim.variant.isWineFoxSpecial() && resolveAnim.isHit;
            if (pull && tick < 35) {
                matrices.push();
                matrices.translate(hx, deckY - .72F*Math.max(0, 1-tick/10), hz);
                for (int i = 0; i < 5; i++) {
                    matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(9*(float)Math.sin(.3*tick+i*.6)));
                    float w = i == 4 ? .07F : .12F;
                    drawBox(matrices.peek(), vc, -w, 0, -w, w, .155F, w,
                            i == 4 ? .54F : .76F, i == 4 ? .01F : .53F, i == 4 ? .6F : .84F,
                            i == 4 ? .02F : .56F, 1, 1, 1, light);
                    matrices.translate(0, .15, 0);
                }
                matrices.pop();
            }
            boolean counter = !resolveAnim.isHit && resolveAnim.variant == io.github.hiroaaaa.ballsports.moleroulette.core.AnimationVariant.MAID_BONK && tick >= 26;
            boolean cheer = resolveAnim.terminal && tick >= 65;
            if (view.attackHole >= 0 && (cheer || tick < (pull ? 14 : resolveAnim.isHit ? 30 : 22) || counter && tick < 45)) {
                float start = counter ? 32 : resolveAnim.isHit ? 14 : 7;
                float slam = Math.min(1, Math.max(0, (tick-start)/(counter ? 6 : resolveAnim.isHit ? 8 : 5)));
                double dx = MoleRouletteGeometry.holeLocalX(view.attackHole);
                double dz = MoleRouletteGeometry.holeLocalZ(view.attackHole);
                matrices.push();
                double reach = cheer ? .42 : counter ? -.55 : .44;
                matrices.translate(dx*reach, deckY + (cheer ? 2.1 : 1.35), dz*reach);
                matrices.multiply(RotationAxis.POSITIVE_Y.rotation((float)Math.atan2(dx, dz)));
                matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(cheer ? (tick-65)*36 : 10 + 92*slam*slam));
                matrices.scale(1.25F, 1.25F, 1.25F);
                mc.getItemRenderer().renderItem(new ItemStack(view.heavyMalletActive ? WhacAMole.HAMMER_GOLD : WhacAMole.HAMMER_RED),
                        ModelTransformationMode.NONE, light, OverlayTexture.DEFAULT_UV, matrices, consumers, entity.getWorld(), 0);
                matrices.pop();
            }
        }

        matrices.pop();
    }

    private static void deck(MatrixStack m, VertexConsumer vc, float x, float z, float right, float back, int light) {
        drawBox(m.peek(), vc, x, 2.125F, z, right, 2.875F, back,
                (x+1.48F)/6, (z+1.48F)/6, (right+1.48F)/6, (back+1.48F)/6, 1, 1, 1, light);
    }

    private static void rim(MatrixStack m, VertexConsumer vc, float x, float z, float radius, float bottom, float top, int light) {
        m.push();
        m.translate(x, 0, z);
        for (int i = 0; i < 24; i++) {
            float half = radius * .16F;
            drawBox(m.peek(), vc, -half, bottom, radius-.045F, half, top, radius+.045F,
                    .76F, .51F, .99F, .74F, 1, 1, 1, light);
            m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(15));
        }
        drawFlatRing(m.peek(), vc, 0, top+.002F, 0, radius+.034F, .038F, 0xFFD35C, light);
        m.pop();
    }

    private void renderCornerPedestal(MatrixStack matrices, VertexConsumerProvider consumers, VertexConsumer vc,
                                      float px, float pz, float deckY, MoleViewSnapshot view, int side,
                                      String playerName, int light) {
        int pillarCol = side == 0 ? 0xEF4444 : 0x38BDF8;
        drawBox(matrices.peek(), vc, px - 0.22F, deckY, pz - 0.22F, px + 0.22F, 3.02F, pz + 0.22F,
                0.5F, 0.25F, 0.75F, 0.5F, 1.0F, 1.0F, 1.0F, light);
        drawFlatRing(matrices.peek(), vc, px, 3.03F, pz, 0.21F, 0.04F, pillarCol, 0xF000F0);

        if (view != null && view.phase.isRunning()) {
            int hp = view.hp[side];
            StringBuilder pips = new StringBuilder();
            for (int i = 0; i < MoleRouletteEngine.MAX_HP; i++) {
                float x = px - .18F + i*.065F;
                drawBox(matrices.peek(), vc, x, 3.035F, pz-.025F, x+.05F, 3.09F, pz+.025F,
                        .51F, .005F, .55F, .024F, 1, 1, 1, i < hp ? 0xF000F0 : 0);
                pips.append(i < hp ? "♥" : "·");
            }
            drawFloatingLabel(matrices, consumers, pips.toString(), px, 3.38F, pz,
                    side == 0 ? 0xFFFF8888 : 0xFF7DD3FC, 0.015F);
            StringBuilder inv = new StringBuilder();
            for (int i = 0; i < view.items[side].length; i++) {
                if (i > 0) inv.append(' ');
                inv.append('[').append(view.items[side][i].getBadgeCode()).append(']');
            }
            if (inv.length() > 0) {
                drawFloatingLabel(matrices, consumers, inv.toString(), px, 3.20F, pz, 0xFFFDE68A, 0.012F);
            }
        } else {
            drawFloatingLabel(matrices, consumers, side == 0 ? "P1" : "P2", px, 3.24F, pz,
                    side == 0 ? 0xFFFF8888 : 0xFF7DD3FC, 0.016F);
        }
    }

    private void drawFloatingLabel(MatrixStack matrices, VertexConsumerProvider consumers,
                                   String text, float x, float y, float z, int color, float scale) {
        matrices.push();
        matrices.translate(x, y, z);
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(labelYaw));
        matrices.multiply(MinecraftClient.getInstance().getEntityRenderDispatcher().getRotation());
        matrices.scale(-scale, -scale, scale);
        int w = -textRenderer.getWidth(text) / 2;
        textRenderer.draw(text, w, 0, color, false, matrices.peek().getPositionMatrix(),
                consumers, TextRenderer.TextLayerType.NORMAL, 0x55000000, 0xF000F0);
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
            vc.vertex(e, x0i, y, z0i).color(cr, cg, cb, 0.95F).texture(0.558F, 0.12F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, 0, 1, 0);
            vc.vertex(e, x0o, y, z0o).color(cr, cg, cb, 0.95F).texture(0.558F, 0.12F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, 0, 1, 0);
            vc.vertex(e, x1o, y, z1o).color(cr, cg, cb, 0.95F).texture(0.558F, 0.12F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, 0, 1, 0);
            vc.vertex(e, x1i, y, z1i).color(cr, cg, cb, 0.95F).texture(0.558F, 0.12F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, 0, 1, 0);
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
        vc.vertex(e, ax, ay, az).color(shade, shade, shade, 1.0F).texture(u0, v1)
                .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, nx, ny, nz);
        vc.vertex(e, bx, by, bz).color(shade, shade, shade, 1.0F).texture(u1, v1)
                .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, nx, ny, nz);
        vc.vertex(e, cx, cy, cz).color(shade, shade, shade, 1.0F).texture(u1, v0)
                .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, nx, ny, nz);
        vc.vertex(e, dx, dy, dz).color(shade, shade, shade, 1.0F).texture(u0, v0)
                .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, nx, ny, nz);
    }
}
