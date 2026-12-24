package io.github.hiroaaaa.ballsports.moleroulette.client;

import static io.github.hiroaaaa.ballsports.moleroulette.core.MoleAnimationTimeline.*;
import static io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteGeometry.*;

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
    private static final float[] CORNERS = {-0.26F, 0.26F};
    private static final float[] TRIMS = {2.02F, 2.74F};
    private static final float[] STUDS = {.34F, 1, 1.8F};
    private static final float[] STRIPS = {1.43F, 1.78F};
    private static final float[] STILL = {0, 0, 0};
    private static final double[][] TRAIL = new double[13][3];
    private static final float[][] TRAIL_LAYERS = {
                {0.0F, 0.88F, 1.02F, 1.0F, 0.88F, 0.56F, 0.90F},
                {0.04F, 0.98F, 1.08F, 1.0F, 0.64F, 0.18F, 0.55F}
        };

    private static String hpPips(int hp, int maxHp) {
        if (maxHp > 8) {
            return hp + "/" + maxHp;
        }
        StringBuilder line = new StringBuilder(maxHp);
        for (int i = 0; i < maxHp; i++) line.append(i < hp ? "♥" : "·");
        return line.toString();
    }

    private final String[] labels = new String[32];
    private final float[][] positions = new float[32][4];
    private final int[] colors = new int[32];
    private int labelCount;
    private int labelYaw;
    private final java.util.Map<MoleViewSnapshot,String[]> inventories = new java.util.WeakHashMap<>();
    private final String[] badges = new String[256];
    private net.minecraft.util.Language language;
    private String pending;

    @Override
    public int getRenderDistance() { return 48; }

    private final TextRenderer textRenderer;

    public MoleRouletteRenderer(BlockEntityRendererFactory.Context ctx) {
        this.textRenderer = ctx.getTextRenderer();
    }

    @Override
    public void render(MoleRouletteBlockEntity entity, float tickDelta, MatrixStack matrices,
                       VertexConsumerProvider consumers, int light, int overlay) {
        int yawDeg = MoleRouletteBlock.facingToYawDegrees(entity.facing());
        labelYaw = yawDeg;
        labelCount = 0;
        if (language != net.minecraft.util.Language.getInstance()) {
            language = net.minecraft.util.Language.getInstance();
            java.util.Arrays.fill(badges, null);
            pending = net.minecraft.text.Text.translatable("hud.ballsports.mole_roulette.clue.pending_blocked").getString();
        }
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
        float podiumY = 2.988F;

        // Leave square apertures in the deck. Segmented timber liners close the corners.
        drawBox(matrices.peek(), vc, -1.42F, BASE, -1.42F, 1.42F, .1F, 1.42F,
                .5F, 0, 1, .25F, 1, 1, 1, light);
        for (int i = -3; i <= 3; i++) {
            for (int j = -3; j <= 3; j++) {
                float x = i*.39F, z = j*.39F;
                trim(matrices, vc, x-.193F, .1F, z-.193F, x+.193F, .108F, z+.193F,
                        (i+j)%2 == 0 ? 0x633440 : 0x96452D, light);
            }
        }
        drawFlatRing(matrices.peek(), vc, 0, .116F, 0, .25F, .06F, 0xFFDA74, 0xF000F0);
        matrices.push();
        for (int face = 0; face < 4; face++) {
            cabinetFace(matrices, vc, view, face, light);
            float span = face % 2 == 0 ? 1.42F : WALL;
            drawBox(matrices.peek(), vc, -span, .1F, WALL, span, (float)CEILING_Y, 1.42F,
                    .5F, 0, 1, .25F, 1, 1, 1, light);
            float rail = face % 2 == 0 ? 1.48F : FRAME;
            trim(matrices, vc, -rail, deckY, FRAME, rail, 2.951F, 1.48F, 0x884631, light);
            trim(matrices, vc, -rail, 2.951F, FRAME, rail, 2.96F, 1.48F, 0xFFC05B, light);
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
        float podium = (float)PODIUM_RADIUS;
        cylinder(matrices, vc, 0, 0, podium, deckY, podiumY, light);
        drawFlatRing(matrices.peek(), vc, 0, podiumY, 0, podium, podium, 0x965035, light);
        drawFlatRing(matrices.peek(), vc, 0, podiumY + .008F, 0, podium, .038F, 0xFFD35C, light);
        if (view != null && view.phase.isRunning()) {
            int ringColor = view.phase == MolePhase.ATTACK_PHASE ? 0xEF4444 : 0x38BDF8;
            drawFlatRing(matrices.peek(), vc, 0.0F, podiumY + 0.008F, 0.0F, 0.43F, 0.045F, ringColor, 0xF000F0);
        } else {
            io.github.hiroaaaa.ballsports.moleroulette.core.MoleGameMode m = entity.getSelectedMode();
            int key = m.ordinal()*64 + entity.getSideDifficulty(0).ordinal()*8 + entity.getSideDifficulty(1).ordinal();
            if (m == io.github.hiroaaaa.ballsports.moleroulette.core.MoleGameMode.PVM) key = m.ordinal()*64 + entity.getAiDifficulty().ordinal();
            String badge = badges[key];
            int badgeCol;
            if (m == io.github.hiroaaaa.ballsports.moleroulette.core.MoleGameMode.MVM) {
                if (badge == null) badge = "MvM · " + net.minecraft.text.Text.translatable(entity.getSideDifficulty(0).getTranslationKey()).getString()
                        + "/" + net.minecraft.text.Text.translatable(entity.getSideDifficulty(1).getTranslationKey()).getString();
                badgeCol = 0xFFE879F9;
            } else if (m == io.github.hiroaaaa.ballsports.moleroulette.core.MoleGameMode.PVM) {
                if (badge == null) badge = "PvM · " + net.minecraft.text.Text.translatable(entity.getAiDifficulty().getTranslationKey()).getString();
                badgeCol = 0xFF7DD3FC;
            } else {
                if (badge == null) badge = "PvP";
                badgeCol = 0xFFFDE68A;
            }
            badges[key] = badge;
            drawFloatingLabel(matrices, consumers, badge, 0.0F, podiumY + 0.52F, 0.0F, badgeCol, 0.015F);
        }

        // 3. Corner status/item display pedestals (Side 0 left-back, Side 1 right-back)
        float animTickNow = resolveAnim != null ? resolveAnim.tick() : 0.0F;
        renderCornerPedestal(matrices, consumers, vc, (float) MoleRouletteGeometry.PILLAR_A_X,
                (float) MoleRouletteGeometry.PILLAR_A_Z, deckY, view, 0, entity.getClientSide0Name(), animTickNow, light);
        renderCornerPedestal(matrices, consumers, vc, (float) MoleRouletteGeometry.PILLAR_B_X,
                (float) MoleRouletteGeometry.PILLAR_B_Z, deckY, view, 1, entity.getClientSide1Name(), animTickNow, light);

        // 4. Three triangular mole holes
        for (int h = 0; h < MoleRouletteGeometry.HOLE_COUNT; h++) {
            float hx = (float) MoleRouletteGeometry.holeLocalX(h);
            float hz = (float) MoleRouletteGeometry.holeLocalZ(h);
            float r = (float) MoleRouletteGeometry.HOLE_RADIUS;

            int hue = h == 0 ? 0x52E4FF : h == 1 ? 0xFF7350 : 0xA2FF62;
            matrices.push();
            matrices.multiply(RotationAxis.POSITIVE_Y.rotation((float)Math.atan2(hx, hz)));
            for (int j = 0; j < 5; j++) {
                float d = .28F+j*.14F;
                trim(matrices, vc, -.04F, .124F, d, .04F, .132F, d+.09F, hue, 0xF000F0);
            }
            matrices.pop();
            aperture(matrices, vc, hx, hz, r, light);
            cylinder(matrices, vc, hx, hz, r, 2.16F, RIM_Y, light);
            cylinder(matrices, vc, hx, hz, RIM, deckY, RIM_Y, light);
            drawFlatRing(matrices.peek(), vc, hx, RIM_Y, hz, RIM, RIM-r, 0xA96339, light);
            drawFlatRing(matrices.peek(), vc, hx, RIM_Y+.008F, hz, .38F, .017F, 0xFFD35C, light);
            drawFlatRing(matrices.peek(), vc, hx, 2.152F, hz, .363F, .04F,
                    h == aimedHole ? 0x63FF98 : hue, 0xF000F0);
            boolean here = view != null && view.phase.isHiderConcealed() && view.hiddenHole == h;
            boolean bell = view != null && view.isHoleSuspicious(h);
            if (here) drawFlatRing(matrices.peek(), vc, hx, 2.144F, hz, .32F, .045F, 0x22FF88, 0xF000F0);
            if (bell) drawFlatRing(matrices.peek(), vc, hx, 2.136F, hz, .366F, .04F, 0xFACC15, 0xF000F0);
            String label = MoleRouletteHud.label(view, h);
            float labelScale = Math.min(.022F, .60F / Math.max(1, textRenderer.getWidth(label)));
            drawFloatingLabel(matrices, consumers, label, hx, 2.052F, hz,
                    here ? 0xFF62FF98 : 0xFF000000 | hue, labelScale);

            // Hole state overlays rendered as independent Y-layered markers so board/magnifier/bell coexist cleanly.
            if (view != null) {
                boolean activeBlocked = view.isHoleBlocked(h);
                if (activeBlocked) {
                    // Solid crossed oak planks + iron corner nails + crimson seal ring
                    drawFlatRing(matrices.peek(), vc, hx, RIM_Y+.008F, hz, RIM, .008F, 0xDC2626, 0xF000F0);
                    drawBox(matrices.peek(), vc, hx - BOARD, BOARD_Y, hz - 0.09F,
                            hx + BOARD, BOARD_Y+.05F, hz + 0.09F,
                            0.75F, 0.5F, 1.0F, 0.75F, 0.92F, 0.80F, 0.65F, light);
                    drawBox(matrices.peek(), vc, hx - 0.09F, BOARD_Y+.058F, hz - BOARD,
                            hx + 0.09F, BOARD_Y+.108F, hz + BOARD,
                            0.75F, 0.5F, 1.0F, 0.75F, 0.92F, 0.80F, 0.65F, light);
                    for (float sx : CORNERS) {
                        trim(matrices, vc, hx + sx - 0.03F, BOARD_Y+.05F, hz - 0.03F,
                                hx + sx + 0.03F, BOARD_Y+.064F, hz + 0.03F, 0x334155, light);
                    }
                    for (float sz : CORNERS) {
                        trim(matrices, vc, hx - 0.03F, BOARD_Y+.108F, hz + sz - 0.03F,
                                hx + 0.03F, BOARD_Y+.122F, hz + sz + 0.03F, 0x334155, light);
                    }
                    drawFloatingLabel(matrices, consumers, "✕", hx, BELL_Y+.18F, hz, 0xFFFF6B6B, 0.022F);
                }
                if (view.isHoleExcluded(h)) {
                    // Magnifying glass eliminated marker
                    drawFlatRing(matrices.peek(), vc, hx, CROSS_Y, hz, RIM, .024F, 0xEF4444, 0xF000F0);
                    matrices.push();
                    matrices.translate(hx, CROSS_Y, hz);
                    matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(45));
                    for (int i = 0; i < 2; i++) {
                        drawBox(matrices.peek(), vc, -.29F, i*.034F, -.045F, .29F, i*.034F+.026F, .045F,
                                .58F, .05F, .7F, .08F, 1, 1, 1, 0xF000F0);
                        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(90));
                    }
                    matrices.pop();
                }
                if (view.isHoleSuspicious(h)) {
                    // Pulsing suspicious decoy wave ring
                    float pulse = 0.85F + 0.18F * (float) Math.sin(animTime * 0.42F + h);
                    drawFlatRing(matrices.peek(), vc, hx, CROSS_Y+.008F, hz, .38F * pulse, 0.05F, 0xFACC15, 0xF000F0);
                    matrices.push();
                    matrices.translate(hx, BELL_Y, hz);
                    matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(24 * (float) Math.sin(animTime * .35)));
                    for (int i = 0; i < 3; i++) {
                        float w = .05F + i * .04F;
                        drawBox(matrices.peek(), vc, -w, -.08F * (i + 1), -w, w, -.08F * i, w,
                                .52F, .006F, .95F, .024F, 1, 1, 1, light);
                    }
                    matrices.pop();
                }

                // Hider's private hole indicator (or spectator-only marker)
                if (view.phase.isHiderConcealed() && view.hiddenHole == h) {
                    drawFlatRing(matrices.peek(), vc, hx, AIM_Y+.008F, hz, HALO, .024F, 0x22C55E, 0xF000F0);
                    if (view.isSpectator && view.viewerSide < 0) {
                        drawFloatingLabel(matrices, consumers,
                                net.minecraft.text.Text.translatable("hud.ballsports.mole_roulette.spectator.real_marker").getString(),
                                hx, BELL_Y + .36F, hz, 0xFF4ADE80, 0.022F);
                    }
                }
                // Spectator-only live attacker crosshair marker above hole
                if (view.isSpectator && view.viewerSide < 0 && view.phase == MolePhase.ATTACK_PHASE && view.attackerAimHole == h) {
                    drawFlatRing(matrices.peek(), vc, hx, AIM_Y + .016F, hz, HALO + .03F, .028F, 0xFF38BDF8, 0xF000F0);
                    drawFloatingLabel(matrices, consumers,
                            net.minecraft.text.Text.translatable("hud.ballsports.mole_roulette.spectator.aim_marker").getString(),
                            hx, BELL_Y + .56F, hz, 0xFFFF7B7B, 0.024F);
                }
            }

            // Crosshair aim ring
            if (h == aimedHole) {
                int aimCol = (view != null && view.isHoleBlocked(h)) ? 0x64748B : 0x38BDF8;
                drawFlatRing(matrices.peek(), vc, hx, AIM_Y, hz, HALO, .024F, aimCol, 0xF000F0);
            }

            // Small hole index label (1 / 2 / 3)
            drawFloatingLabel(matrices, consumers, MoleRouletteHud.label(null, h), hx, bell ? BELL_Y+.48F : BELL_Y+.04F, hz, 0xFFFFFFFF, 0.016F);
        }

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
            if (resolveAnim.isHit && !resolveAnim.substituteTriggered && !resolveAnim.variant.isTailPull()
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
            }
        }

        for (int i = 0; i < labelCount; i++) flushLabel(matrices, consumers, i);
        matrices.pop();
    }

    public static final float PALM = 10F / 16F;

    public static void winnerMallet(net.minecraft.entity.LivingEntity actor, net.minecraft.client.model.ModelPart arm,
                                    MatrixStack m, VertexConsumerProvider buffers, int light) {
        m.push();
        arm.rotate(m);
        m.translate(0, PALM, 0);
        // Item +Y points along model +Y, away from the shoulder. Grip is at model pixel 2.625.
        m.scale(FINALE_MALLET_SCALE, FINALE_MALLET_SCALE, FINALE_MALLET_SCALE);
        m.translate(0, 5.375 / 16.0, 0);
        boolean heavy = MoleRouletteClientAnimator.isWinnerHeavyMallet(actor.getId());
        MinecraftClient.getInstance().getItemRenderer().renderItem(
                new ItemStack(heavy ? WhacAMole.HAMMER_GOLD : WhacAMole.HAMMER_RED),
                ModelTransformationMode.NONE, light, OverlayTexture.DEFAULT_UV, m, buffers, actor.getWorld(), 0);
        m.pop();
    }

    // Anchor after flight correction and before body rotations so the face stays readable during a spin.
    static void painMark(MatrixStack m, VertexConsumerProvider buffers,
                         MoleRouletteClientAnimator.ResolveAnim anim, float t, double height) {
        MinecraftClient mc = MinecraftClient.getInstance();
        TextRenderer font = mc.textRenderer;
        int beat = anim.isTailPull() ? GRAB : anim.isHit ? IMPACT : counterBeat(anim.variant);
        if (anim.flight != null && t >= anim.flight.impact) beat = anim.flight.impact;
        boolean shock = !anim.finale && t < beat+10;
        String face = shock ? ">_<" : "T_T";
        m.push();
        m.translate(0,height+.035*Math.sin(.52*t),0);
        m.multiply(mc.getEntityRenderDispatcher().getRotation());
        m.scale(-.029F,-.029F,.029F);
        m.translate(-16,-4,0);
        font.draw(face,-font.getWidth(face)*.5F,0,shock ? 0xFFFFDA83 : 0xFFADF0FF,true,
                m.peek().getPositionMatrix(),buffers,TextRenderer.TextLayerType.NORMAL,0xBA252342,0xF000F0);
        for (int i=0; i<2; i++) {
            float u = (t+i*5)%10/10;
            font.draw(shock ? "!" : "'",i==0 ? -10-u*4 : 8+u*4,shock ? -5-u*4 : 6+u*12,
                    shock ? 0xFFFF9553 : 0xFF74DBFF,true,m.peek().getPositionMatrix(),buffers,
                    TextRenderer.TextLayerType.NORMAL,0,0xF000F0);
        }
        m.pop();
    }

    static void actorProps(net.minecraft.entity.LivingEntity actor, MatrixStack m, VertexConsumerProvider buffers,
                           int light, float yaw, MoleRouletteClientAnimator.ResolveAnim anim,
                           io.github.hiroaaaa.ballsports.core.client.EntityAnimCache.BonePose pose, float delta) {
        float tick = anim.tick();
        boolean victim = anim.entityId == actor.getId();
        boolean pull = anim.isTailPull();
        boolean whip = anim.isTailWhip();
        boolean tailSlam = anim.attackerTailSlam;
        if (anim.finale) return;
        boolean counter = !anim.isHit && !victim && anim.variant ==
                io.github.hiroaaaa.ballsports.moleroulette.core.AnimationVariant.MAID_BONK
                && tick >= EMERGE && tick < LAUNCH+5;
        boolean swing = victim != anim.isHit && !pull && !tailSlam && tick < hitstopEnd(anim.heavy)+6;
        boolean sweep = whip && !victim && tailWhipArcAlpha(tick) > 0.01F;
        boolean slamArc = tailSlam && victim != anim.isHit && tailSlamArcAlpha(tick) > 0.01F;
        boolean kickRing = anim.isFlyingKick() && !victim && tick >= KICK_SNAP + 1 && tick < KICK_LAUNCH + 4;
        if (!counter && !swing && !sweep && !slamArc && !kickRing) return;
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
                    : STILL;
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
            } else if (slamArc) {
                float alpha = tailSlamArcAlpha(tick);
                double[] hOff = MoleRouletteGeometry.holeOffset(anim.resolveTargetHole, anim.facing);
                double hLen = Math.max(1e-6, Math.hypot(hOff[0], hOff[1]));
                double dx = hOff[0] / hLen, dz = hOff[1] / hLen;
                double arcR = anim.heavy ? 1.72 : 1.48;
                m.translate(hOff[0] * 0.42, MoleRouletteGeometry.DECK_Y + 0.42, hOff[1] * 0.42);
                m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees((float) Math.toDegrees(Math.atan2(dx, dz))));
                VertexConsumer trans = buffers.getBuffer(RenderLayer.getEntityTranslucent(ATLAS));
                drawTailSlamArc(m.peek(), trans, alpha, (float) arcR, tick);
            } else {
                // Subtle low-opacity trailing wind ribbon strictly BEHIND the real fox tail's sweeping edge.
                float alpha = tailWhipArcAlpha(tick);
                // Keep the afterimage at the contact position as the fox steps away.
                double[] planted = MoleRouletteGeometry.counterPosition(anim.resolveRealHole, anim.resolveTargetHole,
                        anim.facing, anim.variant, WHIP_CONTACT);
                m.translate(planted[0], planted[1], planted[2]);
                VertexConsumer trans = buffers.getBuffer(RenderLayer.getEntityTranslucent(ATLAS));
                drawTailWhipArc(m.peek(), trans, alpha, tick, anim.resolveRealHole, anim.facing);
            }
        }
        m.pop();
    }

    private static void cabinetFace(MatrixStack m, VertexConsumer vc, MoleViewSnapshot view, int face, int light) {
        int brass = 0xFFC05B, copper = 0xC56538, oak = 0x632F29, dark = 0x301F2D;
        float span = face % 2 == 0 ? 1.444F : 1.42F;
        trim(m, vc, -span, BASE, 1.42F, span, .22F, 1.444F, dark, light);
        trim(m, vc, -span, .22F, 1.42F, span, .27F, 1.444F, copper, light);
        trim(m, vc, -1.38F, .31F, 1.42F, 1.38F, 1.96F, 1.429F, oak, light);
        for (float y : TRIMS) {
            trim(m, vc, -1.41F, y, y < 2.1F ? 1.42F : 1.48F, 1.41F, y+.1F, OUTER, copper, light);
        }
        for (int side = -1; side <= 1; side += 2) {
            float x = side*1.31F;
            trim(m, vc, x-.07F, .28F, 1.429F, x+.07F, 2F, 1.452F, dark, light);
            trim(m, vc, x-.05F, .3F, 1.452F, x+.05F, 1.98F, 1.462F, copper, light);
            for (float y : STUDS) {
                trim(m, vc, x-.065F, y, 1.462F, x+.065F, y+.14F, 1.477F, copper, light);
                trim(m, vc, x-.035F, y+.035F, 1.477F, x+.035F, y+.105F, OUTER, brass, light);
            }
            x = side*.87F;
            trim(m, vc, x-.35F, .38F, 1.429F, x+.35F, 1.87F, 1.44F, copper, light);
            trim(m, vc, x-.3F, .43F, 1.44F, x+.3F, 1.82F, 1.45F, dark, light);
            for (int slat = 0; slat < 8; slat++) {
                float y = .51F + .16F*slat;
                trim(m, vc, x-.29F, y, 1.45F, x+.29F, y+.076F, 1.47F, 0x99452B, light);
            }
        }
        trim(m, vc, -.46F, .7F, 1.429F, .46F, 1.49F, 1.44F, brass, light);
        trim(m, vc, -.42F, .75F, 1.44F, .42F, 1.44F, 1.45F, dark, light);
        int hue = view == null || !view.phase.isRunning() ? 0x83CDAF : view.phase.isHiderConcealed()
                ? (view.phase == MolePhase.ATTACK_PHASE ? 0xFF4731 : 0x45DFFF) : brass;
        for (int i = -2; i <= 2; i++) {
            float x = i*.145F;
            trim(m, vc, x-.055F, .84F, 1.45F, x+.055F, .95F, 1.47F, hue, 0xF000F0);
        }
        if (face%2 == 0) {
            for (float x : CORNERS) {
                trim(m, vc, x-.03F, 1.08F, 1.45F, x+.03F, 1.35F, 1.47F, brass, light);
            }
        }
        if (face%2 == 1) trim(m, vc, -.065F, 1.39F, 1.45F, .065F, 1.74F, OUTER, copper, light);
        trim(m, vc, -.16F, 1.06F, 1.45F, .16F, 1.32F, 1.48F, brass, 0xF000F0);
        trim(m, vc, -.21F, 1.32F, 1.45F, .21F, 1.38F, 1.49F, copper, light);
        trim(m, vc, -1.19F, 1.955F, 1.27F, 1.19F, 2.12F, 1.36F, oak, light);
        trim(m, vc, 1.19F, .11F, 1.19F, 1.36F, 2.12F, 1.36F, oak, light);
        trim(m, vc, .95F, 1.49F, 1.22F, 1.15F, 1.78F, 1.36F, 0xFFCB79, 0xF000F0);
        for (float y : STRIPS) {
            trim(m, vc, .91F, y, 1.18F, 1.18F, y+.06F, 1.36F, copper, light);
        }
    }

    private static void trim(MatrixStack m, VertexConsumer vc, float x, float y, float z, float endX,
                             float endY, float endZ, int color, int light) {
        drawBox(m.peek(), vc, x, y, z, endX, endY, endZ, .558F, .12F, .558F, .12F,
                (color >> 16 & 255)/255F, (color >> 8 & 255)/255F, (color & 255)/255F, light);
    }

    private static void deck(MatrixStack m, VertexConsumer vc, float x, float z, float right, float back, int light) {
        drawBox(m.peek(), vc, x, (float)CEILING_Y, z, right, 2.875F, back,
                (x+1.48F)/6, (z+1.48F)/6, (right+1.48F)/6, (back+1.48F)/6, 1, 1, 1, light);
    }


    private static void cylinder(MatrixStack m, VertexConsumer vc, float x, float z, float radius,
                                 float bottom, float top, int light) {
        for (int i = 0; i < SEGMENTS; i++) {
            float ax = x + radius*circleX(i), az = z + radius*circleZ(i);
            float bx = x + radius*circleX(i+1), bz = z + radius*circleZ(i+1);
            face(m.peek(), vc, ax,bottom,az, bx,bottom,bz, bx,top,bz, ax,top,az,
                    .76F,.51F,.99F,.74F, circleX(i),0,circleZ(i), .9F,1,1,1,light);
        }
    }

    // Each sector connects a circular edge to the square deck cutout without spanning the opening.
    private static void aperture(MatrixStack m, VertexConsumer vc, float x, float z, float r, int light) {
        for (int i = 0; i < SEGMENTS; i++) {
            float u = circleX(i), v = circleZ(i), w = circleX(i+1), q = circleZ(i+1);
            float ra = r*squareScale(i), rb = r*squareScale(i+1);
            for (int side = 0; side < 2; side++) {
                float y = (float)(side == 0 ? DECK_Y : CEILING_Y);
                face(m.peek(), vc, x+r*u,y,z+r*v, x+ra*u,y,z+ra*v, x+rb*w,y,z+rb*q, x+r*w,y,z+r*q,
                        .22F,.22F,.24F,.24F, 0,side == 0 ? 1 : -1,0, 1,1,1,1,light);
            }
        }
    }

    private void renderCornerPedestal(MatrixStack matrices, VertexConsumerProvider consumers, VertexConsumer vc,
                                      float px, float pz, float deckY, MoleViewSnapshot view, int side,
                                      String playerName, float animTick, int light) {
        int pillarCol = side == 0 ? 0xEF4444 : 0x38BDF8;
        drawBox(matrices.peek(), vc, px - TRAY, deckY, pz - TRAY, px + TRAY, 2.94F, pz + TRAY,
                0.5F, 0.25F, 0.75F, 0.5F, 1.0F, 1.0F, 1.0F, light);
        drawFlatRing(matrices.peek(), vc, px, 2.948F, pz, 0.21F, 0.04F, pillarCol, 0xF000F0);

        if (view != null && view.phase.isRunning()) {
            int maxHp = Math.max(1, view.maxHp);
            int hp = view.displayedHp(side, animTick);
            boolean flashing = view.phase.isResolve() && animTick >= view.hpRevealTick
                    && animTick < view.hpRevealTick + 12.0F && view.hp[side] < view.preResolveHp[side];
            float totalW = 0.36F;
            float step = totalW / maxHp;
            float segW = Math.max(0.018F, step * 0.78F);
            for (int i = 0; i < maxHp; i++) {
                float x = px - totalW * 0.5F + i * step;
                float r = flashing ? 1.0F : 1.0F;
                float g = flashing ? 0.92F : 1.0F;
                float b = flashing ? 0.92F : 1.0F;
                drawBox(matrices.peek(), vc, x, 2.956F, pz - .025F, x + segW, 2.996F, pz + .025F,
                        .51F, .005F, .55F, .024F, r, g, b, i < hp ? 0xF000F0 : 0);
            }
            drawFloatingLabel(matrices, consumers, hpPips(hp, maxHp), px, 3.38F, pz,
                    flashing ? 0xFFFFFFFF : (side == 0 ? 0xFFFF8888 : 0xFF7DD3FC), 0.015F);
            if (side == view.viewerSide) return;
            String[] lines = inventories.get(view);
            if (lines == null) {
                lines = new String[2];
                for (int team = 0; team < 2; team++) {
                    StringBuilder inv = new StringBuilder();
                    for (int i = 0; i < view.items[team].length; i++) {
                        if (i > 0) inv.append(' ');
                        inv.append('[').append(view.items[team][i].getBadgeCode()).append(']');
                    }
                    lines[team] = inv.toString();
                }
                inventories.put(view, lines);
            }
            if (!lines[side].isEmpty()) {
                drawFloatingLabel(matrices, consumers, lines[side], px, 3.20F, pz, 0xFFFDE68A, 0.012F);
            }
        } else {
            drawFloatingLabel(matrices, consumers, side == 0 ? "P1" : "P2", px, 3.24F, pz,
                    side == 0 ? 0xFFFF8888 : 0xFF7DD3FC, 0.016F);
        }
    }

    private void drawFloatingLabel(MatrixStack matrices, VertexConsumerProvider consumers,
                                   String text, float x, float y, float z, int color, float scale) {
        int index = labelCount++;
        labels[index] = text;
        colors[index] = color;
        float[] p = positions[index];
        p[0] = x;
        p[1] = y;
        p[2] = z;
        p[3] = scale;
    }

    private void flushLabel(MatrixStack matrices, VertexConsumerProvider consumers, int i) {
        String text = labels[i];
        float[] p = positions[i];
        float scale = p[3];
        int color = colors[i];
        matrices.push();
        matrices.translate(p[0], p[1], p[2]);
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
        int segs = SEGMENTS;
        float inner = Math.max(0F, radius - thickness);
        for (int i = 0; i < segs; i++) {
            float x0i = cx + circleX(i) * inner;
            float z0i = cz + circleZ(i) * inner;
            float x0o = cx + circleX(i) * radius;
            float z0o = cz + circleZ(i) * radius;
            float x1i = cx + circleX(i+1) * inner;
            float z1i = cz + circleZ(i+1) * inner;
            float x1o = cx + circleX(i+1) * radius;
            float z1o = cz + circleZ(i+1) * radius;
            vc.vertex(e.getPositionMatrix(), x0i, y, z0i).color(cr, cg, cb, 0.95F).texture(0.558F, 0.12F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), 0, 1, 0).next();
            vc.vertex(e.getPositionMatrix(), x0o, y, z0o).color(cr, cg, cb, 0.95F).texture(0.558F, 0.12F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), 0, 1, 0).next();
            vc.vertex(e.getPositionMatrix(), x1o, y, z1o).color(cr, cg, cb, 0.95F).texture(0.558F, 0.12F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), 0, 1, 0).next();
            vc.vertex(e.getPositionMatrix(), x1i, y, z1i).color(cr, cg, cb, 0.95F).texture(0.558F, 0.12F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), 0, 1, 0).next();
        }
    }

    private static void drawFlatRingAlpha(MatrixStack.Entry e, VertexConsumer vc,
                                          float cx, float y, float cz, float radius, float thickness,
                                          int rgb, float alpha, int light) {
        if (alpha <= 0.01F) return;
        float cr = ((rgb >> 16) & 255) / 255.0F;
        float cg = ((rgb >> 8) & 255) / 255.0F;
        float cb = (rgb & 255) / 255.0F;
        int segs = SEGMENTS;
        float inner = Math.max(0F, radius - thickness);
        for (int i = 0; i < segs; i++) {
            float x0i = cx + circleX(i) * inner;
            float z0i = cz + circleZ(i) * inner;
            float x0o = cx + circleX(i) * radius;
            float z0o = cz + circleZ(i) * radius;
            float x1i = cx + circleX(i+1) * inner;
            float z1i = cz + circleZ(i+1) * inner;
            float x1o = cx + circleX(i+1) * radius;
            float z1o = cz + circleZ(i+1) * radius;
            vc.vertex(e.getPositionMatrix(), x0i, y, z0i).color(cr, cg, cb, alpha).texture(0.558F, 0.12F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), 0, 1, 0).next();
            vc.vertex(e.getPositionMatrix(), x0o, y, z0o).color(cr, cg, cb, alpha).texture(0.558F, 0.12F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), 0, 1, 0).next();
            vc.vertex(e.getPositionMatrix(), x1o, y, z1o).color(cr, cg, cb, alpha).texture(0.558F, 0.12F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), 0, 1, 0).next();
            vc.vertex(e.getPositionMatrix(), x1i, y, z1i).color(cr, cg, cb, alpha).texture(0.558F, 0.12F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), 0, 1, 0).next();
            vc.vertex(e.getPositionMatrix(), x1i, y, z1i).color(cr, cg, cb, alpha).texture(0.558F, 0.12F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), 0, -1, 0).next();
            vc.vertex(e.getPositionMatrix(), x1o, y, z1o).color(cr, cg, cb, alpha).texture(0.558F, 0.12F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), 0, -1, 0).next();
            vc.vertex(e.getPositionMatrix(), x0o, y, z0o).color(cr, cg, cb, alpha).texture(0.558F, 0.12F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), 0, -1, 0).next();
            vc.vertex(e.getPositionMatrix(), x0i, y, z0i).color(cr, cg, cb, alpha).texture(0.558F, 0.12F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), 0, -1, 0).next();
        }
    }

    private static void drawTailSlamArc(MatrixStack.Entry e, VertexConsumer vc, float alpha, float radius, float tick) {
        if (alpha <= 0.01F) return;
        int segs = 12;
        float sweep = tailSlamSweepProgress(tick);
        float startAng = (float) Math.toRadians(155.0);
        float endAng = startAng - (float) Math.toRadians(165.0) * sweep;
        float innerR = radius * 0.72F;
        for (int i = 0; i < segs; i++) {
            float u0 = i / (float) segs;
            float u1 = (i + 1) / (float) segs;
            float a0 = startAng + (endAng - startAng) * u0;
            float a1 = startAng + (endAng - startAng) * u1;
            float w0 = alpha * (0.25F + 0.75F * u0);
            float w1 = alpha * (0.25F + 0.75F * u1);
            float y0i = (float) Math.sin(a0) * innerR, z0i = (float) Math.cos(a0) * innerR;
            float y0o = (float) Math.sin(a0) * radius, z0o = (float) Math.cos(a0) * radius;
            float y1i = (float) Math.sin(a1) * innerR, z1i = (float) Math.cos(a1) * innerR;
            float y1o = (float) Math.sin(a1) * radius, z1o = (float) Math.cos(a1) * radius;
            vc.vertex(e.getPositionMatrix(), 0.0F, y0i, z0i).color(1.0F, 0.85F, 0.35F, w0 * 0.45F).texture(0.558F, 0.12F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(0xF000F0).normal(e.getNormalMatrix(), 1, 0, 0).next();
            vc.vertex(e.getPositionMatrix(), 0.0F, y0o, z0o).color(1.0F, 0.56F, 0.10F, w0).texture(0.558F, 0.12F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(0xF000F0).normal(e.getNormalMatrix(), 1, 0, 0).next();
            vc.vertex(e.getPositionMatrix(), 0.0F, y1o, z1o).color(1.0F, 0.56F, 0.10F, w1).texture(0.558F, 0.12F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(0xF000F0).normal(e.getNormalMatrix(), 1, 0, 0).next();
            vc.vertex(e.getPositionMatrix(), 0.0F, y1i, z1i).color(1.0F, 0.85F, 0.35F, w1 * 0.45F).texture(0.558F, 0.12F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(0xF000F0).normal(e.getNormalMatrix(), 1, 0, 0).next();
            vc.vertex(e.getPositionMatrix(), 0.0F, y1i, z1i).color(1.0F, 0.85F, 0.35F, w1 * 0.45F).texture(0.558F, 0.12F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(0xF000F0).normal(e.getNormalMatrix(), -1, 0, 0).next();
            vc.vertex(e.getPositionMatrix(), 0.0F, y1o, z1o).color(1.0F, 0.56F, 0.10F, w1).texture(0.558F, 0.12F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(0xF000F0).normal(e.getNormalMatrix(), -1, 0, 0).next();
            vc.vertex(e.getPositionMatrix(), 0.0F, y0o, z0o).color(1.0F, 0.56F, 0.10F, w0).texture(0.558F, 0.12F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(0xF000F0).normal(e.getNormalMatrix(), -1, 0, 0).next();
            vc.vertex(e.getPositionMatrix(), 0.0F, y0i, z0i).color(1.0F, 0.85F, 0.35F, w0 * 0.45F).texture(0.558F, 0.12F)
                    .overlay(OverlayTexture.DEFAULT_UV).light(0xF000F0).normal(e.getNormalMatrix(), -1, 0, 0).next();
        }
    }

    private static void drawTailWhipArc(MatrixStack.Entry e, VertexConsumer vc, float alpha, float tick,
                                        int hole, int facing) {
        if (alpha <= 0.01F) return;
        // Sample the swept world path, including the earlier body yaw, once for both ribbons.
        int segs = 12;
        double[][] points = TRAIL;
        for (int i = 0; i <= segs; i++) whipTrail(hole, facing, tick, i/(float)segs, points[i]);
        for (float[] l : TRAIL_LAYERS) {
            float y = l[0], rIn = l[1], rOut = l[2];
            float cr = l[3], cg = l[4], cb = l[5], layerA = l[6] * alpha;
            for (int i = 0; i < segs; i++) {
                float u0 = i / (float)segs;
                float u1 = (i + 1) / (float)segs;
                float y0 = y + (float)points[i][1], y1 = y + (float)points[i+1][1];
                float w0 = Math.max(0.0F, 1.0F - u0) * layerA;
                float w1 = Math.max(0.0F, 1.0F - u1) * layerA;
                float s0 = (float)points[i][0], c0 = (float)points[i][2];
                float s1 = (float)points[i+1][0], c1 = (float)points[i+1][2];
                vc.vertex(e.getPositionMatrix(), s0 * rIn, y0, c0 * rIn).color(cr, cg, cb, w0 * 0.35F).texture(0.558F, 0.12F)
                        .overlay(OverlayTexture.DEFAULT_UV).light(0xF000F0).normal(e.getNormalMatrix(), 0, 1, 0).next();
                vc.vertex(e.getPositionMatrix(), s0 * rOut, y0, c0 * rOut).color(cr, cg, cb, w0).texture(0.558F, 0.12F)
                        .overlay(OverlayTexture.DEFAULT_UV).light(0xF000F0).normal(e.getNormalMatrix(), 0, 1, 0).next();
                vc.vertex(e.getPositionMatrix(), s1 * rOut, y1, c1 * rOut).color(cr, cg, cb, w1).texture(0.558F, 0.12F)
                        .overlay(OverlayTexture.DEFAULT_UV).light(0xF000F0).normal(e.getNormalMatrix(), 0, 1, 0).next();
                vc.vertex(e.getPositionMatrix(), s1 * rIn, y1, c1 * rIn).color(cr, cg, cb, w1 * 0.35F).texture(0.558F, 0.12F)
                        .overlay(OverlayTexture.DEFAULT_UV).light(0xF000F0).normal(e.getNormalMatrix(), 0, 1, 0).next();
                vc.vertex(e.getPositionMatrix(), s1 * rIn, y1, c1 * rIn).color(cr, cg, cb, w1 * 0.35F).texture(0.558F, 0.12F)
                        .overlay(OverlayTexture.DEFAULT_UV).light(0xF000F0).normal(e.getNormalMatrix(), 0, -1, 0).next();
                vc.vertex(e.getPositionMatrix(), s1 * rOut, y1, c1 * rOut).color(cr, cg, cb, w1).texture(0.558F, 0.12F)
                        .overlay(OverlayTexture.DEFAULT_UV).light(0xF000F0).normal(e.getNormalMatrix(), 0, -1, 0).next();
                vc.vertex(e.getPositionMatrix(), s0 * rOut, y0, c0 * rOut).color(cr, cg, cb, w0).texture(0.558F, 0.12F)
                        .overlay(OverlayTexture.DEFAULT_UV).light(0xF000F0).normal(e.getNormalMatrix(), 0, -1, 0).next();
                vc.vertex(e.getPositionMatrix(), s0 * rIn, y0, c0 * rIn).color(cr, cg, cb, w0 * 0.35F).texture(0.558F, 0.12F)
                        .overlay(OverlayTexture.DEFAULT_UV).light(0xF000F0).normal(e.getNormalMatrix(), 0, -1, 0).next();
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
        vc.vertex(e.getPositionMatrix(), ax, ay, az).color(r * shade, g * shade, b * shade, a).texture(u0, v1)
                .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), nx, ny, nz).next();
        vc.vertex(e.getPositionMatrix(), bx, by, bz).color(r * shade, g * shade, b * shade, a).texture(u1, v1)
                .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), nx, ny, nz).next();
        vc.vertex(e.getPositionMatrix(), cx, cy, cz).color(r * shade, g * shade, b * shade, a).texture(u1, v0)
                .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), nx, ny, nz).next();
        vc.vertex(e.getPositionMatrix(), dx, dy, dz).color(r * shade, g * shade, b * shade, a).texture(u0, v0)
                .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), nx, ny, nz).next();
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
        vc.vertex(e.getPositionMatrix(), ax, ay, az).color(r*shade, g*shade, b*shade, 1.0F).texture(u0, v1)
                .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), nx, ny, nz).next();
        vc.vertex(e.getPositionMatrix(), bx, by, bz).color(r*shade, g*shade, b*shade, 1.0F).texture(u1, v1)
                .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), nx, ny, nz).next();
        vc.vertex(e.getPositionMatrix(), cx, cy, cz).color(r*shade, g*shade, b*shade, 1.0F).texture(u1, v0)
                .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), nx, ny, nz).next();
        vc.vertex(e.getPositionMatrix(), dx, dy, dz).color(r*shade, g*shade, b*shade, 1.0F).texture(u0, v0)
                .overlay(OverlayTexture.DEFAULT_UV).light(light).normal(e.getNormalMatrix(), nx, ny, nz).next();
    }
}
