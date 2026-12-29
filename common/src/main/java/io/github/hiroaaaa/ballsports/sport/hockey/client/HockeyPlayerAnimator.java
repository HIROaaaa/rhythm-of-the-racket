package io.github.hiroaaaa.ballsports.sport.hockey.client;

import io.github.hiroaaaa.ballsports.sport.hockey.entity.HockeyPuckEntity;
import io.github.hiroaaaa.ballsports.sport.hockey.item.HockeyStickItem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.util.Arm;
import net.minecraft.util.math.Vec3d;
import io.github.hiroaaaa.ballsports.core.util.YsmBridge;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.MathHelper;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyRinkSpec;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyStickState;

/**
 * First-person and third-person player hockey animation driver backed by {@link HockeyAnimationState}.
 *
 * <p>Combines continuous real-time puck tracking with all 9 hockey action animations and welds
 * torso/neck/shoulder/hip sockets in ModelPart Z-Y-X order so limbs never separate during wind-ups
 * or slapshot follow-throughs.
 */
public final class HockeyPlayerAnimator {
    private static final HockeyAnimationState.Pose CARRY_POSE = new HockeyAnimationState.Pose();
    private static final HockeyAnimationState.Pose STRIKE_POSE = new HockeyAnimationState.Pose();
    private static final HockeyAnimationState.Pose BLEND_POSE = new HockeyAnimationState.Pose();
    private static final HockeyAnimationState.Joints JOINTS = new HockeyAnimationState.Joints();
    private static final float[] PIVOTS = new float[18];
    private static final double[] LOCAL_PUCK = new double[3];

    private HockeyPlayerAnimator() {
    }

    public static void trigger(int entityId, byte animId, float intensity, long nowTick) {
        if (animId == io.github.hiroaaaa.ballsports.sport.hockey.Hockey.ANIM_SLAP_DEMO) {
            HockeyAnimationState.DEFAULT.triggerSlapDemo(entityId, nowTick);
            return;
        }
        HockeyAnimationState.DEFAULT.trigger(
                entityId, HockeyAnimationState.Action.byId(animId), intensity, nowTick);
    }

    public static void clear() {
        HockeyAnimationState.DEFAULT.clearAll();
    }

    private static void sampleCombined(AbstractClientPlayerEntity player, float tickDelta,
                                       boolean useLookYaw, HockeyAnimationState.Pose out) {
        long worldTime = player.getWorld() != null ? player.getWorld().getTime() : 0L;
        double nowTick = worldTime + tickDelta;
        HockeyAnimationState.PuckTrackState track = HockeyAnimationState.DEFAULT.trackStateFor(player.getId());
        double dtSec = Double.isNaN(track.lastSampleTick) || nowTick < track.lastSampleTick
                ? 0.05 : Math.max(0.0, Math.min(0.25, (nowTick - track.lastSampleTick) * 0.05));
        track.lastSampleTick = nowTick;

        HockeyPuckEntity puck = HockeyClient.findTrackedPuckForEntity(player, tickDelta, useLookYaw, LOCAL_PUCK);
        double vx = (player.getX() - player.prevX) * 20.0;
        double vz = (player.getZ() - player.prevZ) * 20.0;
        double moveSpeed = Math.hypot(vx, vz);
        boolean braking = player.isSneaking() && moveSpeed > 0.6;
        HockeyAnimationState.solvePuckTracking(
                puck != null, LOCAL_PUCK[0], LOCAL_PUCK[1], LOCAL_PUCK[2],
                moveSpeed, braking, dtSec, track);

        HockeyAnimationState.evaluateCarryPose(track, false, CARRY_POSE);
        boolean hasStrike = HockeyAnimationState.DEFAULT.sample(player.getId(), nowTick, STRIKE_POSE);
        if (hasStrike) {
            HockeyAnimationState.blendCarryAndStrike(CARRY_POSE, STRIKE_POSE, out);
        } else {
            HockeyAnimationState.blendCarryAndStrike(CARRY_POSE, null, out);
        }
    }

    private static final Matrix4f FRAME = new Matrix4f();
    private static int frameId = -1;

    public static void captureFrame(int id, MatrixStack matrices) {
        frameId = id;
        FRAME.set(matrices.peek().getPositionMatrix());
    }

    public static void releaseFrame(int id) {
        if (frameId == id) frameId = -1;
    }

    public static boolean shouldRenderFirstPersonWorldStick(boolean perspectiveFirstPerson,
                                                            boolean cameraThirdPerson,
                                                            boolean hockeyCloseupActive,
                                                            boolean externalCameraActive,
                                                            boolean celebrating) {
        return perspectiveFirstPerson && !cameraThirdPerson
                && !hockeyCloseupActive && !externalCameraActive && !celebrating;
    }

    public static boolean shouldAlignThirdPersonStick(HockeyAnimationState.Action action) {
        return action == null || !action.isCelebration();
    }

    public static boolean worldStick(MinecraftClient mc) {
        if (mc == null || mc.player == null || mc.world == null || mc.getCameraEntity() != mc.player
                || mc.options.hudHidden || mc.player.isSpectator() || mc.player.isSleeping()
                || !HockeyClient.isHoldingStick(mc)) {
            return false;
        }
        boolean cameraThirdPerson = mc.gameRenderer != null && mc.gameRenderer.getCamera() != null
                && mc.gameRenderer.getCamera().isThirdPerson();
        boolean externalCamera = io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera.isTopDownOrBlending();
        boolean celebrating = HockeyAnimationState.DEFAULT.sample(mc.player.getId(), mc.world.getTime(), STRIKE_POSE)
                && STRIKE_POSE.action.isCelebration();
        return !YsmBridge.hasExplicitYsmModel(mc.player)
                && shouldRenderFirstPersonWorldStick(
                        mc.options.getPerspective().isFirstPerson(),
                        cameraThirdPerson,
                        HockeyCloseupCamera.isActive(),
                        externalCamera,
                        celebrating);
    }

    // Use the puck's world projection, including camera bob, sprint FOV and the actual eye position.
    public static void renderFirstPersonStick(MatrixStack matrices, Vec3d camera) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (!worldStick(mc) || matrices == null || camera == null) return;
        AbstractClientPlayerEntity player = mc.player;
        float delta = mc.getRenderTickCounter().getTickDelta(false);
        matrices.push();
        try {
            placeStick(matrices, player, player.getMainArm() == Arm.LEFT, delta, camera);
            VertexConsumerProvider.Immediate buffers = mc.getBufferBuilders().getEntityVertexConsumers();
            mc.getItemRenderer().renderItem(player.getMainHandStack(), ModelTransformationMode.NONE,
                    mc.getEntityRenderDispatcher().getLight(player, delta), OverlayTexture.DEFAULT_UV,
                    matrices, buffers, mc.world, player.getId());
            buffers.draw();
        } finally {
            matrices.pop();
        }
    }

    public static void applyThirdPersonStick(MatrixStack matrices, AbstractClientPlayerEntity player,
                                             boolean leftHanded, float tickDelta) {
        if (frameId != player.getId() || player.getWorld() == null) return;
        HockeyAnimationState.DEFAULT.sample(player.getId(), player.getWorld().getTime() + tickDelta, STRIKE_POSE);
        if (!shouldAlignThirdPersonStick(STRIKE_POSE.action)) return;
        placeStick(matrices, player, leftHanded, tickDelta, null);
    }

    // Work in a right/up/negative-forward frame. The shaft passes through the rendered hand,
    // while the blade spans the puck tangent independently of arm swing and vanilla equip bob.
    private static void placeStick(MatrixStack matrices, AbstractClientPlayerEntity player,
                                   boolean left, float delta, Vec3d camera) {
        boolean first = camera != null;
        int side = left ? -1 : 1;
        HockeyPuckEntity puck = HockeyClient.findTrackedPuckForEntity(player, delta, true, LOCAL_PUCK);
        boolean held = puck != null && puck.carrierEntityId() == player.getId();
        HockeyAnimationState.DEFAULT.sample(player.getId(), player.getWorld().getTime() + delta, STRIKE_POSE);
        float travel = STRIKE_POSE.bladeTravel;
        boolean reach = held || (puck != null && STRIKE_POSE.action == HockeyAnimationState.Action.NONE
                && Math.hypot(LOCAL_PUCK[0], LOCAL_PUCK[1]) < 1.45 && LOCAL_PUCK[0] > .15);
        float fwd = reach ? (float) LOCAL_PUCK[0] : (float) HockeyStickState.BLADE_LEAD_DIST;
        float lat = reach ? (float) LOCAL_PUCK[1] : 0;
        float y = reach ? (float) LOCAL_PUCK[2] : 0;
        float viewYaw = MathHelper.lerpAngleDegrees(delta, player.prevYaw, player.getYaw());
        float along = travel - (float) HockeyRinkSpec.DEFAULT_PUCK_RADIUS - .023F;
        float across = side * (.23F + .70F * travel * travel);
        Vector3f heel = new Vector3f(lat + across,
                y + .01F + .42F * travel * travel, -fwd - along);
        Vector3f blade = new Vector3f(side, 0, 0);
        if (STRIKE_POSE.action == HockeyAnimationState.Action.BUTTERFLY_SAVE) {
            heel.lerp(new Vector3f(side * .33F, .025F, -.40F), STRIKE_POSE.weight);
            blade.x *= 1 + .55F * STRIKE_POSE.weight;
        } else if (STRIKE_POSE.action == HockeyAnimationState.Action.CELEB_HOT_STICK) {
            heel.lerp(new Vector3f(side * .28F, .02F, -.72F), STRIKE_POSE.weight);
        }
        Matrix4f position = matrices.peek().getPositionMatrix();
        Vector3f grip;
        if (first) {
            Vec3d anchor = reach ? puck.getLerpedPos(delta) : player.getLerpedPos(delta);
            // Subtract before converting to float to avoid jitter at large world coordinates.
            if (reach) heel.add(-lat, -y, fwd);
            Vector3f hand = new Vector3f(side * (.41F + STRIKE_POSE.fpTx * .24F), -.24F, -.43F)
                    .rotate(MinecraftClient.getInstance().gameRenderer.getCamera().getRotation());
            grip = anchorGrip(position, hand, viewYaw, (float) (anchor.x - camera.x),
                    (float) (anchor.y - camera.y), (float) (anchor.z - camera.z));
        } else {
            grip = position.getTranslation(new Vector3f());
            position.set(FRAME).rotateY((float) Math.toRadians(180 - viewYaw));
            new Matrix4f(position).invert().transformPosition(grip);
        }
        alignModel(position, grip, heel, blade, first, side);
        position.normal(matrices.peek().getNormalMatrix());
    }

    static Vector3f anchorGrip(Matrix4f position, Vector3f hand, float yaw, float x, float y, float z) {
        float rotation = (float) Math.toRadians(180 - yaw);
        position.translate(x, y, z).rotateY(rotation);
        return hand.sub(x, y, z).rotateY(-rotation);
    }

    static void alignModel(Matrix4f position, Vector3f grip, Vector3f heel, Vector3f blade, boolean first, int side) {
        Vector3f shaft = grip.sub(heel).mul(first ? .92F : 1.03F);
        Vector3f width = shaft.cross(blade, new Vector3f());
        if (width.lengthSquared() < .00001F) width.set(0, 0, 1);
        width.normalize(first ? .85F : .94F);
        // The model heel is (8,0,8) in sixteenths. Undo the item's hand display transform only.
        position.mul(new Matrix4f().set(
                width.x,width.y,width.z,0, shaft.x,shaft.y,shaft.z,0,
                blade.x,blade.y,blade.z,0, heel.x,heel.y,heel.z,1)).translate(0,.5F,0);
        if (!first) {
            position.scale(1/.95F,1/1.2F,1/.95F).rotateX((float) Math.toRadians(-55))
                    .translate(0,2.4F/16,3.2F/16);
        }
    }

    public static boolean applyPlayerPose(AbstractClientPlayerEntity player, PlayerEntityModel<?> model, float tickDelta) {
        if (player == null || model == null || !(player.getMainHandStack().getItem() instanceof HockeyStickItem)) {
            return false;
        }
        sampleCombined(player, tickDelta, false, BLEND_POSE);

        // Apply athletic torso rotation
        model.body.pitch += BLEND_POSE.bodyPitch;
        model.body.yaw += BLEND_POSE.bodyYaw;
        model.body.roll += BLEND_POSE.bodyRoll;

        // Weld all 6 sibling sockets around the hip anchor so shoulders/neck/torso never separate.
        float baseHipY = model.rightLeg.pivotY;
        float baseHipZ = model.rightLeg.pivotZ;
        float dropY = BLEND_POSE.hasPivotDrop ? BLEND_POSE.bodyDropY : 0.0F;
        HockeyAnimationState.computeJointPivots(
                model.body.pitch, model.body.yaw, model.body.roll,
                dropY, baseHipY, baseHipZ, JOINTS, PIVOTS);
        applySocket(model.body, 0);
        applySocket(model.head, 3);
        applySocket(model.rightArm, 6);
        applySocket(model.leftArm, 9);
        applySocket(model.rightLeg, 12);
        applySocket(model.leftLeg, 15);

        if (BLEND_POSE.hasHeadOverride) {
            model.head.pitch += BLEND_POSE.headPitch;
            model.head.yaw += BLEND_POSE.headYaw;
        }

        // Two-hand stick grip tracking + strike keyframes
        model.rightArm.pitch = BLEND_POSE.rightArmPitch;
        model.rightArm.yaw = BLEND_POSE.rightArmYaw;
        model.rightArm.roll = BLEND_POSE.rightArmRoll;

        model.leftArm.pitch = BLEND_POSE.leftArmPitch;
        model.leftArm.yaw = BLEND_POSE.leftArmYaw;
        model.leftArm.roll = BLEND_POSE.leftArmRoll;

        // Blend subtle athletic knee crouch/edge carve over vanilla leg stride
        float legBlend = BLEND_POSE.action == HockeyAnimationState.Action.NONE ? 0.35F
                : Math.min(0.85F, 0.35F + BLEND_POSE.weight * 0.50F);
        if (BLEND_POSE.action == HockeyAnimationState.Action.BUTTERFLY_SAVE
                || BLEND_POSE.action.isCelebration()) legBlend = BLEND_POSE.weight;
        model.rightLeg.pitch = lerp(model.rightLeg.pitch, BLEND_POSE.rightLegPitch, legBlend);
        model.rightLeg.yaw = lerp(model.rightLeg.yaw, BLEND_POSE.rightLegYaw, legBlend);
        model.rightLeg.roll = lerp(model.rightLeg.roll, BLEND_POSE.rightLegRoll, legBlend);

        model.leftLeg.pitch = lerp(model.leftLeg.pitch, BLEND_POSE.leftLegPitch, legBlend);
        model.leftLeg.yaw = lerp(model.leftLeg.yaw, BLEND_POSE.leftLegYaw, legBlend);
        model.leftLeg.roll = lerp(model.leftLeg.roll, BLEND_POSE.leftLegRoll, legBlend);
        return true;
    }

    private static void applySocket(ModelPart part, int offset) {
        part.setPivot(PIVOTS[offset], PIVOTS[offset + 1], PIVOTS[offset + 2]);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }
}
