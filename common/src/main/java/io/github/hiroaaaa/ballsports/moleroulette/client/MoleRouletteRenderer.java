package io.github.hiroaaaa.ballsports.moleroulette.client;

import static io.github.hiroaaaa.ballsports.moleroulette.core.MoleAnimationTimeline.*;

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
    public static final float FINALE_MALLET_SCALE = 0.42F;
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
        for (int i = -3; i <= 3; i++) {
            for (int j = -3; j <= 3; j++) {
                float x = i*.39F, z = j*.39F;
                trim(matrices, vc, x-.193F, .1F, z-.193F, x+.193F, .108F, z+.193F,
                        (i+j)%2 == 0 ? 0x633440 : 0x96452D, light);
            }
        }
        drawFlatRing(matrices.peek(), vc, 0, .114F, 0, .25F, .06F, 0xFFDA74, 0xF000F0);
        matrices.push();
        for (int face = 0; face < 4; face++) {
            cabinetFace(matrices, vc, view, face, light);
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
        rim(matrices, vc, 0, 0, .55F, deckY, deckY+.055F, light);
        rim(matrices, vc, 0, 0, .49F, deckY, podiumY, light);
        if (view != null && view.phase.isRunning()) {
            int ringColor = view.phase == MolePhase.ATTACK_PHASE ? 0xEF4444 : 0x38BDF8;
            drawFlatRing(matrices.peek(), vc, 0.0F, podiumY + 0.008F, 0.0F, 0.43F, 0.045F, ringColor, 0xF000F0);
        } else {
            io.github.hiroaaaa.ballsports.moleroulette.core.MoleGameMode m = entity.getSelectedMode();
            String badge;
            int badgeCol;
            if (m == io.github.hiroaaaa.ballsports.moleroulette.core.MoleGameMode.MVM) {
                badge = "MvM · " + net.minecraft.text.Text.translatable(entity.getSideDifficulty(0).getTranslationKey()).getString()
                        + "/" + net.minecraft.text.Text.translatable(entity.getSideDifficulty(1).getTranslationKey()).getString();
                badgeCol = 0xFFE879F9;
            } else if (m == io.github.hiroaaaa.ballsports.moleroulette.core.MoleGameMode.PVM) {
                badge = "PvM · " + net.minecraft.text.Text.translatable(entity.getAiDifficulty().getTranslationKey()).getString();
                badgeCol = 0xFF7DD3FC;
            } else {
                badge = "PvP";
                badgeCol = 0xFFFDE68A;
            }
            drawFloatingLabel(matrices, consumers, badge, 0.0F, podiumY + 0.52F, 0.0F, badgeCol, 0.015F);
            vc = consumers.getBuffer(RenderLayer.getEntityCutoutNoCull(ATLAS));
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
            int hue = h == 0 ? 0x52E4FF : h == 1 ? 0xFF7350 : 0xA2FF62;
            matrices.push();
            matrices.multiply(RotationAxis.POSITIVE_Y.rotation((float)Math.atan2(hx, hz)));
            for (int j = 0; j < 5; j++) {
                float d = .29F+j*.14F;
                trim(matrices, vc, -.04F, .11F, d, .04F, .115F, d+.09F, hue, 0xF000F0);
            }
            matrices.pop();
            rim(matrices, vc, hx, hz, .425F, 1.94F, 2.015F, light);
            rim(matrices, vc, hx, hz, .418F, deckY, deckY+.035F, light);
            rim(matrices, vc, hx, hz, .365F, 1.97F, deckY+.05F, light);
            drawFlatRing(matrices.peek(), vc, hx, 1.935F, hz, .47F, .13F,
                    h == aimedHole ? 0x63FF98 : hue, 0xF000F0);
            boolean here = view != null && view.phase.isHiderConcealed() && view.hiddenHole == h;
            boolean bell = view != null && view.isHoleSuspicious(h);
            if (here) drawFlatRing(matrices.peek(), vc, hx, 1.93F, hz, .32F, .045F, 0x22FF88, 0xF000F0);
            if (bell) drawFlatRing(matrices.peek(), vc, hx, 1.92F, hz, .52F, .04F, 0xFACC15, 0xF000F0);
            drawFloatingLabel(matrices, consumers, MoleRouletteHud.label(view, h), hx, 1.91F, hz,
                    here ? 0xFF62FF98 : 0xFF000000 | hue, here || bell ? .014F : .034F);
            vc = consumers.getBuffer(RenderLayer.getEntityCutoutNoCull(ATLAS));

            // Hole state overlays rendered as independent Y-layered markers so board/magnifier/bell coexist cleanly.
            if (view != null) {
                boolean activeBlocked = view.isHoleBlocked(h);
                boolean pendingBlocked = view.isHolePendingBlocked(h);
                if (activeBlocked) {
                    // Solid crossed oak planks + iron corner nails + crimson seal ring
                    drawFlatRing(matrices.peek(), vc, hx, deckY + 0.056F, hz, r + 0.08F, 0.055F, 0xDC2626, 0xF000F0);
                    drawBox(matrices.peek(), vc, hx - r - 0.04F, deckY + 0.058F, hz - 0.12F,
                            hx + r + 0.04F, deckY + 0.118F, hz + 0.12F,
                            0.75F, 0.5F, 1.0F, 0.75F, 0.92F, 0.80F, 0.65F, light);
                    drawBox(matrices.peek(), vc, hx - 0.12F, deckY + 0.119F, hz - r - 0.04F,
                            hx + 0.12F, deckY + 0.172F, hz + r + 0.04F,
                            0.75F, 0.5F, 1.0F, 0.75F, 0.92F, 0.80F, 0.65F, light);
                    for (float sx : new float[]{-0.26F, 0.26F}) {
                        trim(matrices, vc, hx + sx - 0.03F, deckY + 0.118F, hz - 0.03F,
                                hx + sx + 0.03F, deckY + 0.132F, hz + 0.03F, 0x334155, light);
                    }
                    for (float sz : new float[]{-0.26F, 0.26F}) {
                        trim(matrices, vc, hx - 0.03F, deckY + 0.172F, hz + sz - 0.03F,
                                hx + 0.03F, deckY + 0.186F, hz + sz + 0.03F, 0x334155, light);
                    }
                    drawFloatingLabel(matrices, consumers, "✕", hx, deckY + 0.36F, hz, 0xFFFF6B6B, 0.022F);
                    vc = consumers.getBuffer(RenderLayer.getEntityCutoutNoCull(ATLAS));
                }
                if (view.isHoleExcluded(h)) {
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
                }
                if (view.isHoleSuspicious(h)) {
                    // Pulsing suspicious decoy wave ring
                    float pulse = 0.85F + 0.18F * (float) Math.sin(animTime * 0.42F + h);
                    drawFlatRing(matrices.peek(), vc, hx, deckY + 0.064F, hz, (r + 0.10F) * pulse, 0.05F, 0xFACC15, 0xF000F0);
                    matrices.push();
                    matrices.translate(hx, deckY + .62F, hz);
                    matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(24 * (float) Math.sin(animTime * .35)));
                    for (int i = 0; i < 3; i++) {
                        float w = .05F + i * .04F;
                        drawBox(matrices.peek(), vc, -w, -.08F * (i + 1), -w, w, -.08F * i, w,
                                .52F, .006F, .95F, .024F, 1, 1, 1, light);
                    }
                    matrices.pop();
                }
                if (pendingBlocked) {
                    // Translucent amber ghost plank preview indicating next-round seal (even if hole also has bell/X!).
                    float pulse = 0.58F + 0.18F * (float) Math.sin(animTime * 0.28F);
                    float previewY = activeBlocked ? deckY + 0.22F : deckY + 0.095F;
                    drawFlatRing(matrices.peek(), vc, hx, deckY + 0.070F, hz, r + 0.15F, 0.045F, 0xF59E0B, 0xF000F0);
                    VertexConsumer trans = consumers.getBuffer(RenderLayer.getEntityTranslucent(ATLAS));
                    drawBoxAlpha(matrices.peek(), trans, hx - r - 0.03F, previewY, hz - 0.10F,
                            hx + r + 0.03F, previewY + 0.045F, hz + 0.10F,
                            0.75F, 0.5F, 1.0F, 0.75F, 1.0F, 0.78F, 0.34F, pulse, 0xF000F0);
                    drawBoxAlpha(matrices.peek(), trans, hx - 0.10F, previewY + 0.046F, hz - r - 0.03F,
                            hx + 0.10F, previewY + 0.088F, hz + r + 0.03F,
                            0.75F, 0.5F, 1.0F, 0.75F, 1.0F, 0.78F, 0.34F, pulse, 0xF000F0);
                    drawFloatingLabel(matrices, consumers,
                            net.minecraft.text.Text.translatable("hud.ballsports.mole_roulette.clue.pending_blocked").getString(),
                            hx, previewY + 0.34F, hz, 0xFFFBBF24, 0.014F);
                    vc = consumers.getBuffer(RenderLayer.getEntityCutoutNoCull(ATLAS));
                }

                // Hider's private hole indicator (only populated for the hider itself!)
                if (view.phase.isHiderConcealed() && view.hiddenHole == h) {
                    drawFlatRing(matrices.peek(), vc, hx, deckY + 0.068F, hz, r + 0.10F, 0.045F, 0x22C55E, 0xF000F0);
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

        vc = consumers.getBuffer(RenderLayer.getEntityCutoutNoCull(ATLAS));
        if (view != null && view.phase.isResolve() && resolveAnim != null && resolveAnim.resolveRealHole >= 0 && resolveAnim.resolveRealHole < MoleRouletteGeometry.HOLE_COUNT) {
            float p = resolveAnim.progress();
            float tick = resolveAnim.tick();
            float hx = (float) MoleRouletteGeometry.holeLocalX(resolveAnim.resolveRealHole);
            float hz = (float) MoleRouletteGeometry.holeLocalZ(resolveAnim.resolveRealHole);
            if (resolveAnim.substituteTriggered && tick >= 6 && tick < IMPACT) {
                float lift = (float) Math.sin(Math.min(1.0F, (tick-6)/(IMPACT-6)) * Math.PI) * 0.55F;
                drawBox(matrices.peek(), vc, hx-.34F, deckY+.31F+lift, hz-.05F, hx+.34F, deckY+.4F+lift, hz+.05F,
                        .5F, 0, 1, .25F, 1, 1, 1, light);
                drawBox(matrices.peek(), vc, hx - 0.15F, deckY + 0.08F + lift, hz - 0.15F,
                        hx + 0.15F, deckY + 0.56F + lift, hz + 0.15F,
                        0.5F, 0.75F, 0.75F, 1.0F, 1.0F, 1.0F, 1.0F, 0xF000F0);
            }
            if (resolveAnim.isHit && !resolveAnim.substituteTriggered && !resolveAnim.variant.isWineFoxSpecial()
                    && tick >= RELEASE && tick < SINK) {
                net.minecraft.entity.Entity victim = entity.getWorld().getEntityById(resolveAnim.entityId);
                float head = victim == null ? deckY + 2 : (float)(victim.getLerpedPos(tickDelta).y
                        - entity.getPos().getY()) + victim.getHeight() + .2F;
                for (int i = 0; i < 3; i++) {
                    double theta = p * 35 + i * 2.094;
                    drawFloatingLabel(matrices, consumers, "★", hx + .54F*(float)Math.sin(theta),
                            head + .08F*(float)Math.cos(3*theta), hz + .54F*(float)Math.cos(theta),
                            0xFFFFD349, .066F);
                }
                vc = consumers.getBuffer(RenderLayer.getEntityCutoutNoCull(ATLAS));
            }
            if (resolveAnim.flight != null && !resolveAnim.flight.wall() && tick >= resolveAnim.flight.impact) {
                double[] local = MoleRouletteGeometry.worldCenterOffsetToLocal(resolveAnim.flight.x,
                        resolveAnim.flight.z, resolveAnim.facing);
                double length = Math.hypot(local[0], local[1]);
                for (int i = 0; i < 3; i++) {
                    double angle = tick*.36+i*2.094;
                    drawFloatingLabel(matrices, consumers, "★", (float)(local[0]*(1+.63/length)+.42*Math.sin(angle)),
                            (float)(resolveAnim.flight.y+.84+.08*Math.cos(angle*3)),
                            (float)(local[1]*(1+.63/length)+.42*Math.cos(angle)), 0xFFFFD349, .04F);
                }
                vc = consumers.getBuffer(RenderLayer.getEntityCutoutNoCull(ATLAS));
            }
        }

        matrices.pop();
    }

    static void actorProps(net.minecraft.entity.LivingEntity actor, MatrixStack m, VertexConsumerProvider buffers,
                           int light, float yaw, MoleRouletteClientAnimator.ResolveAnim anim,
                           io.github.hiroaaaa.ballsports.core.client.EntityAnimCache.BonePose pose, float delta) {
        float tick = anim.tick();
        boolean victim = anim.entityId == actor.getId();
        boolean fox = anim.variant.isWineFoxSpecial();
        if (anim.finale) {
            if (victim) return;
            // TLM maids draw their mallet directly on the right-hand bone matrix via MaidMoleMalletHelper.
            if (MoleRouletteClientAnimator.hasBoneMallet(actor.getId())) return;
            // Fixed Y-UP fallback for vanilla player winners (scale 0.42F, palm-aligned).
            io.github.hiroaaaa.ballsports.moleroulette.core.MolePose joints =
                    MoleRouletteClientAnimator.joints(actor.getId());
            m.push();
            m.translate(0, joints.hop, 0);
            m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-yaw));
            m.translate(0.0, actor.getHeight() * 0.78, 0.0);
            m.multiply(RotationAxis.POSITIVE_Z.rotation(-pose.bodyRotZ));
            m.translate(-0.31, 0.0, 0.0);
            m.multiply(RotationAxis.POSITIVE_Z.rotation(pose.rightArmRotZ));
            m.multiply(RotationAxis.POSITIVE_Y.rotation(-pose.rightArmRotY));
            m.multiply(RotationAxis.POSITIVE_X.rotation(-pose.rightArmRotX));
            m.translate(0.0, -0.52, 0.0);
            m.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-115.0F));
            float size = FINALE_MALLET_SCALE;
            m.scale(size, size, size);
            m.translate(0.0, 5.375 / 16.0, 0.0);
            MinecraftClient.getInstance().getItemRenderer().renderItem(
                    new ItemStack(anim.heavy ? WhacAMole.HAMMER_GOLD : WhacAMole.HAMMER_RED),
                    ModelTransformationMode.NONE, light, OverlayTexture.DEFAULT_UV, m, buffers, actor.getWorld(), 0);
            m.pop();
            return;
        }
        boolean counter = !anim.isHit && !victim && anim.variant ==
                io.github.hiroaaaa.ballsports.moleroulette.core.AnimationVariant.MAID_BONK
                && tick >= EMERGE && tick < LAUNCH+5;
        boolean swing = victim != anim.isHit && !(anim.isHit && fox) && tick < hitstopEnd(anim.heavy)+6;
        boolean sweep = fox && !anim.isHit && !victim && tailWhipArcAlpha(tick) > 0.01F;
        boolean kickRing = anim.isFlyingKick() && !victim && tick >= KICK_SNAP + 1 && tick < KICK_LAUNCH + 4;
        if (!counter && !swing && !sweep && !kickRing) return;
        net.minecraft.util.math.Vec3d origin = net.minecraft.util.math.Vec3d.ofBottomCenter(anim.pos)
                .subtract(actor.getLerpedPos(delta));
        m.push();
        m.translate(origin.x,origin.y,origin.z);
        if (swing) {
            double[] face = MoleRouletteGeometry.hammer(anim.resolveTargetHole,anim.facing,anim.isHit,
                    anim.substituteTriggered,anim.heavy,tick);
            float reach = MoleRouletteGeometry.hammerReach(tick, anim.heavy);
            float[] jit = (anim.isHit && anim.variant != io.github.hiroaaaa.ballsports.moleroulette.core.AnimationVariant.DOLL_SWAP)
                    ? hitstopJitter(tick, IMPACT, hitstopEnd(anim.heavy) - IMPACT, anim.heavy)
                    : new float[]{0, 0, 0};
            m.translate(face[0] + jit[0], face[1] + jit[1], face[2] + jit[2]);
            m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-yaw));
            float windAngle = (anim.heavy ? 32.0F : 22.0F) * progress(tick, 0, HIT_HOLD) * (1 - reach);
            m.multiply(RotationAxis.POSITIVE_X.rotationDegrees(90 * reach - windAngle));
            float size = anim.heavy ? 1.66F : 1.24F;
            m.scale(size,size,size);
            // Pin the striking face (8, 12.75, 14.4) in the 16-unit toy hammer model.
            m.translate(0,-4.75/16,-.4);
            MinecraftClient.getInstance().getItemRenderer().renderItem(new ItemStack(anim.heavy
                    ? WhacAMole.HAMMER_GOLD : WhacAMole.HAMMER_RED), ModelTransformationMode.NONE, light,
                    OverlayTexture.DEFAULT_UV,m,buffers,actor.getWorld(),0);
        } else {
            double[] path = MoleRouletteGeometry.counterPosition(anim.resolveRealHole,anim.resolveTargetHole,
                    anim.facing,anim.variant,tick);
            if (counter) {
                VertexConsumer vc = buffers.getBuffer(RenderLayer.getEntityCutoutNoCull(ATLAS));
                double[] face = MoleRouletteGeometry.counterContact(anim.resolveRealHole,anim.resolveTargetHole,
                        anim.facing,anim.variant,tick);
                float slam = progress(tick, BONK_SNAP, COUNTER);
                float drop = slam * slam * slam;
                float raise = 1.0F - drop + progress(tick, LAUNCH, LAUNCH + 5);
                float[] jit = hitstopJitter(tick, COUNTER, 5, false);
                m.translate(face[0] + jit[0], face[1] + raise * 0.92 + jit[1], face[2] + jit[2]);
                m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-yaw));
                m.multiply(RotationAxis.POSITIVE_X.rotationDegrees(78 - 74 * raise));
                m.translate(0, -.34, -.17);
                trim(m, vc, -.045F, -.46F, -.045F, .045F, .36F, .045F, 0xA45A2B, light);
                trim(m, vc, -.28F, .18F, -.17F, .28F, .5F, .17F, 0xDE9143, light);
            } else if (kickRing) {
                // Crisp translucent white/pale-cyan wind-pressure ring right at the kicking foot sole.
                float alpha = tick <= KICK_CONTACT
                        ? 0.55F + 0.35F * progress(tick, KICK_SNAP, KICK_CONTACT)
                        : 0.90F * (1.0F - progress(tick, KICK_CONTACT, KICK_LAUNCH + 4));
                double[] contact = MoleRouletteGeometry.counterContact(
                        anim.resolveRealHole, anim.resolveTargetHole, anim.facing, anim.variant, tick);
                double px = path[0] * 0.25 + contact[0] * 0.75;
                double pz = path[2] * 0.25 + contact[2] * 0.75;
                double py = Math.max(MoleRouletteGeometry.DECK_Y + 0.55, contact[1]);
                m.translate(px, py, pz);
                m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-yaw));
                m.multiply(RotationAxis.POSITIVE_X.rotationDegrees(90.0F));
                float r = 0.28F + 0.24F * progress(tick, KICK_CONTACT, KICK_LAUNCH + 4);
                VertexConsumer trans = buffers.getBuffer(RenderLayer.getEntityTranslucent(ATLAS));
                drawFlatRingAlpha(m.peek(), trans, 0.0F, 0.0F, 0.0F, r, 0.065F, 0xD8F6FF, alpha, 0xF000F0);
                drawFlatRingAlpha(m.peek(), trans, 0.0F, 0.03F, 0.0F, r * 0.72F, 0.045F, 0xFFFFFF, alpha * 0.85F, 0xF000F0);
            } else {
                // Subtle low-opacity trailing wind ribbon strictly BEHIND the real fox tail's sweeping edge.
                float alpha = tailWhipArcAlpha(tick);
                m.translate(path[0], path[1] + 0.88, path[2]);
                m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-yaw));
                VertexConsumer trans = buffers.getBuffer(RenderLayer.getEntityTranslucent(ATLAS));
                drawTailWhipArc(m.peek(), trans, alpha, tick);
            }
        }
        m.pop();
    }

    private static void cabinetFace(MatrixStack m, VertexConsumer vc, MoleViewSnapshot view, int face, int light) {
        int brass = 0xFFC05B, copper = 0xC56538, oak = 0x632F29, dark = 0x301F2D;
        trim(m, vc, -1.53F, 0, 1.49F, 1.53F, .22F, 1.56F, dark, light);
        trim(m, vc, -1.52F, .22F, 1.49F, 1.52F, .27F, 1.54F, copper, light);
        trim(m, vc, -1.36F, .31F, 1.5F, 1.36F, 1.96F, 1.515F, oak, light);
        for (int side : new int[]{-1, 1}) {
            float x = side*1.39F;
            trim(m, vc, x-.13F, .14F, 1.45F, x+.13F, 2.1F, 1.55F, dark, light);
            trim(m, vc, x-.07F, .2F, 1.55F, x+.07F, 2, 1.57F, copper, light);
            for (float y : new float[]{.19F, 1, 1.86F}) {
                trim(m, vc, x-.135F, y, 1.48F, x+.135F, y+.16F, 1.58F, copper, light);
                trim(m, vc, x-.035F, y+.045F, 1.58F, x+.035F, y+.115F, 1.6F, brass, light);
            }
            x = side*.87F;
            trim(m, vc, x-.35F, .38F, 1.515F, x+.35F, 1.87F, 1.54F, copper, light);
            trim(m, vc, x-.3F, .43F, 1.54F, x+.3F, 1.82F, 1.545F, dark, light);
            for (int slat = 0; slat < 8; slat++) {
                float y = .51F + .16F*slat;
                trim(m, vc, x-.29F, y, 1.545F, x+.29F, y+.076F, 1.58F, 0x99452B, light);
            }
        }
        trim(m, vc, -.46F, .7F, 1.515F, .46F, 1.49F, 1.55F, brass, light);
        trim(m, vc, -.42F, .75F, 1.55F, .42F, 1.44F, 1.56F, dark, light);
        int hue = view == null || !view.phase.isRunning() ? 0x83CDAF : view.phase.isHiderConcealed()
                ? (view.phase == MolePhase.ATTACK_PHASE ? 0xFF4731 : 0x45DFFF) : brass;
        for (int i = -2; i <= 2; i++) {
            float x = i*.145F;
            trim(m, vc, x-.055F, .84F, 1.56F, x+.055F, .95F, 1.59F, hue, 0xF000F0);
        }
        if (face%2 == 0) {
            for (float x : new float[]{-.26F, .26F}) {
                trim(m, vc, x-.03F, 1.08F, 1.56F, x+.03F, 1.35F, 1.585F, brass, light);
            }
        }
        if (face%2 == 1) trim(m, vc, -.065F, 1.39F, 1.51F, .065F, 1.74F, 1.69F, copper, light);
        trim(m, vc, -.16F, 1.06F, 1.56F, .16F, 1.32F, 1.65F, brass, 0xF000F0);
        trim(m, vc, -.21F, 1.32F, 1.56F, .21F, 1.38F, 1.68F, copper, light);
        trim(m, vc, -1.36F, 1.955F, 1.27F, 1.36F, 2.12F, 1.37F, oak, light);
        trim(m, vc, 1.16F, .11F, 1.16F, 1.36F, 2.1F, 1.36F, oak, light);
        trim(m, vc, .95F, 1.48F, 1.22F, 1.15F, 1.78F, 1.37F, 0xFFCB79, 0xF000F0);
        for (float y : new float[]{1.43F, 1.78F}) {
            trim(m, vc, .91F, y, 1.18F, 1.18F, y+.06F, 1.37F, copper, light);
        }
    }

    private static void trim(MatrixStack m, VertexConsumer vc, float x, float y, float z, float endX,
                             float endY, float endZ, int color, int light) {
        drawBox(m.peek(), vc, x, y, z, endX, endY, endZ, .558F, .12F, .558F, .12F,
                (color >> 16 & 255)/255F, (color >> 8 & 255)/255F, (color & 255)/255F, light);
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
            if (side == view.viewerSide) return;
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

    private static void drawFlatRingAlpha(MatrixStack.Entry e, VertexConsumer vc,
                                          float cx, float y, float cz, float radius, float thickness,
                                          int rgb, float alpha, int light) {
        if (alpha <= 0.01F) return;
        float cr = ((rgb >> 16) & 255) / 255.0F;
        float cg = ((rgb >> 8) & 255) / 255.0F;
        float cb = (rgb & 255) / 255.0F;
        int segs = 20;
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
            vc.vertex(e, x0i, y, z0i).color(cr, cg, cb, alpha).texture(0.558F, 0.12F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, 0, 1, 0);
            vc.vertex(e, x0o, y, z0o).color(cr, cg, cb, alpha).texture(0.558F, 0.12F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, 0, 1, 0);
            vc.vertex(e, x1o, y, z1o).color(cr, cg, cb, alpha).texture(0.558F, 0.12F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, 0, 1, 0);
            vc.vertex(e, x1i, y, z1i).color(cr, cg, cb, alpha).texture(0.558F, 0.12F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, 0, 1, 0);
            vc.vertex(e, x1i, y, z1i).color(cr, cg, cb, alpha).texture(0.558F, 0.12F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, 0, -1, 0);
            vc.vertex(e, x1o, y, z1o).color(cr, cg, cb, alpha).texture(0.558F, 0.12F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, 0, -1, 0);
            vc.vertex(e, x0o, y, z0o).color(cr, cg, cb, alpha).texture(0.558F, 0.12F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, 0, -1, 0);
            vc.vertex(e, x0i, y, z0i).color(cr, cg, cb, alpha).texture(0.558F, 0.12F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, 0, -1, 0);
        }
    }

    private static void drawTailWhipArc(MatrixStack.Entry e, VertexConsumer vc, float alpha, float tick) {
        if (alpha <= 0.01F) return;
        // Thin trailing wind-pressure ribbon lagging ~18 deg behind the real tail so the tail model leads cleanly.
        float sweepSpan = (float)Math.toRadians(92.0);
        float sp = tailWhipSweepProgress(tick);
        float tailCurrent = -1.16F + 2.88F * sp;
        float trailHead = tailCurrent - (float)Math.toRadians(18.0);
        int segs = 12;
        float[][] layers = {
                {0.0F, 1.04F, 1.34F, 1.0F, 0.88F, 0.56F, 0.90F},
                {0.04F, 1.24F, 1.48F, 1.0F, 0.64F, 0.18F, 0.55F}
        };
        for (float[] l : layers) {
            float y = l[0], rIn = l[1], rOut = l[2];
            float cr = l[3], cg = l[4], cb = l[5], layerA = l[6] * alpha;
            for (int i = 0; i < segs; i++) {
                float u0 = i / (float)segs;
                float u1 = (i + 1) / (float)segs;
                float a0 = trailHead - sweepSpan * u0;
                float a1 = trailHead - sweepSpan * u1;
                float w0 = Math.max(0.0F, 1.0F - u0) * layerA;
                float w1 = Math.max(0.0F, 1.0F - u1) * layerA;
                float c0 = (float)Math.cos(a0), s0 = (float)Math.sin(a0);
                float c1 = (float)Math.cos(a1), s1 = (float)Math.sin(a1);
                vc.vertex(e, s0 * rIn, y, c0 * rIn).color(cr, cg, cb, w0 * 0.35F).texture(0.558F, 0.12F)
                        .overlay(OverlayTexture.DEFAULT_UV).light(0xF000F0).normal(e, 0, 1, 0);
                vc.vertex(e, s0 * rOut, y, c0 * rOut).color(cr, cg, cb, w0).texture(0.558F, 0.12F)
                        .overlay(OverlayTexture.DEFAULT_UV).light(0xF000F0).normal(e, 0, 1, 0);
                vc.vertex(e, s1 * rOut, y, c1 * rOut).color(cr, cg, cb, w1).texture(0.558F, 0.12F)
                        .overlay(OverlayTexture.DEFAULT_UV).light(0xF000F0).normal(e, 0, 1, 0);
                vc.vertex(e, s1 * rIn, y, c1 * rIn).color(cr, cg, cb, w1 * 0.35F).texture(0.558F, 0.12F)
                        .overlay(OverlayTexture.DEFAULT_UV).light(0xF000F0).normal(e, 0, 1, 0);
                vc.vertex(e, s1 * rIn, y, c1 * rIn).color(cr, cg, cb, w1 * 0.35F).texture(0.558F, 0.12F)
                        .overlay(OverlayTexture.DEFAULT_UV).light(0xF000F0).normal(e, 0, -1, 0);
                vc.vertex(e, s1 * rOut, y, c1 * rOut).color(cr, cg, cb, w1).texture(0.558F, 0.12F)
                        .overlay(OverlayTexture.DEFAULT_UV).light(0xF000F0).normal(e, 0, -1, 0);
                vc.vertex(e, s0 * rOut, y, c0 * rOut).color(cr, cg, cb, w0).texture(0.558F, 0.12F)
                        .overlay(OverlayTexture.DEFAULT_UV).light(0xF000F0).normal(e, 0, -1, 0);
                vc.vertex(e, s0 * rIn, y, c0 * rIn).color(cr, cg, cb, w0 * 0.35F).texture(0.558F, 0.12F)
                        .overlay(OverlayTexture.DEFAULT_UV).light(0xF000F0).normal(e, 0, -1, 0);
            }
        }
    }

    private static void drawBoxAlpha(MatrixStack.Entry e, VertexConsumer vc,
                                     float x0, float y0, float z0, float x1, float y1, float z1,
                                     float u0, float v0, float u1, float v1,
                                     float r, float g, float b, float a, int light) {
        faceAlpha(e, vc, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, u0, v0, u1, v1, 0, 0, -1, 0.92F, r, g, b, a, light);
        faceAlpha(e, vc, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, u0, v0, u1, v1, 0, 0, 1, 0.85F, r, g, b, a, light);
        faceAlpha(e, vc, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, u0, v0, u1, v1, -1, 0, 0, 0.88F, r, g, b, a, light);
        faceAlpha(e, vc, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, u0, v0, u1, v1, 1, 0, 0, 0.88F, r, g, b, a, light);
        faceAlpha(e, vc, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, u0, v0, u1, v1, 0, 1, 0, 1.00F, r, g, b, a, light);
        faceAlpha(e, vc, x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1, u0, v0, u1, v1, 0, -1, 0, 0.65F, r, g, b, a, light);
    }

    private static void faceAlpha(MatrixStack.Entry e, VertexConsumer vc,
                                  float ax, float ay, float az, float bx, float by, float bz,
                                  float cx, float cy, float cz, float dx, float dy, float dz,
                                  float u0, float v0, float u1, float v1,
                                  float nx, float ny, float nz, float shade,
                                  float r, float g, float b, float a, int light) {
        vc.vertex(e, ax, ay, az).color(r * shade, g * shade, b * shade, a).texture(u0, v1)
                .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, nx, ny, nz);
        vc.vertex(e, bx, by, bz).color(r * shade, g * shade, b * shade, a).texture(u1, v1)
                .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, nx, ny, nz);
        vc.vertex(e, cx, cy, cz).color(r * shade, g * shade, b * shade, a).texture(u1, v0)
                .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, nx, ny, nz);
        vc.vertex(e, dx, dy, dz).color(r * shade, g * shade, b * shade, a).texture(u0, v0)
                .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, nx, ny, nz);
    }

    private static void drawBox(MatrixStack.Entry e, VertexConsumer vc,
                                float x0, float y0, float z0, float x1, float y1, float z1,
                                float u0, float v0, float u1, float v1,
                                float r, float g, float b, int light) {
        face(e, vc, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, u0, v0, u1, v1, 0, 0, -1, 0.92F, r, g, b, light);
        face(e, vc, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, u0, v0, u1, v1, 0, 0, 1, 0.85F, r, g, b, light);
        face(e, vc, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, u0, v0, u1, v1, -1, 0, 0, 0.88F, r, g, b, light);
        face(e, vc, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, u0, v0, u1, v1, 1, 0, 0, 0.88F, r, g, b, light);
        face(e, vc, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, u0, v0, u1, v1, 0, 1, 0, 1.00F, r, g, b, light);
        face(e, vc, x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1, u0, v0, u1, v1, 0, -1, 0, 0.65F, r, g, b, light);
    }

    private static void face(MatrixStack.Entry e, VertexConsumer vc,
                             float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz,
                             float u0, float v0, float u1, float v1,
                             float nx, float ny, float nz, float shade, float r, float g, float b, int light) {
        vc.vertex(e, ax, ay, az).color(r*shade, g*shade, b*shade, 1.0F).texture(u0, v1)
                .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, nx, ny, nz);
        vc.vertex(e, bx, by, bz).color(r*shade, g*shade, b*shade, 1.0F).texture(u1, v1)
                .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, nx, ny, nz);
        vc.vertex(e, cx, cy, cz).color(r*shade, g*shade, b*shade, 1.0F).texture(u1, v0)
                .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, nx, ny, nz);
        vc.vertex(e, dx, dy, dz).color(r*shade, g*shade, b*shade, 1.0F).texture(u0, v0)
                .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e, nx, ny, nz);
    }
}
