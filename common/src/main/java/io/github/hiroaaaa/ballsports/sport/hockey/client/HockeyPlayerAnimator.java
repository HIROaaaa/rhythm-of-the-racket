package io.github.hiroaaaa.ballsports.sport.hockey.client;

import io.github.hiroaaaa.ballsports.sport.hockey.entity.HockeyPuckEntity;
import io.github.hiroaaaa.ballsports.sport.hockey.item.HockeyStickItem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.RotationAxis;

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

    public static void applyFirstPersonStick(MatrixStack matrices, AbstractClientPlayerEntity player,
                                             boolean leftHanded, float tickDelta) {
        if (player == null || matrices == null) {
            return;
        }
        float mirror = leftHanded ? -1.0F : 1.0F;
        sampleCombined(player, tickDelta, true, BLEND_POSE);

        matrices.translate(BLEND_POSE.fpTx * mirror, BLEND_POSE.fpTy, BLEND_POSE.fpTz);
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(BLEND_POSE.fpRyDeg * mirror));
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(BLEND_POSE.fpRxDeg));
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(BLEND_POSE.fpRzDeg * mirror));
    }

    public static void applyThirdPersonStick(MatrixStack matrices, AbstractClientPlayerEntity player,
                                             boolean leftHanded, float tickDelta) {
        if (player == null || matrices == null || player.getWorld() == null) {
            return;
        }
        double nowTick = player.getWorld().getTime() + tickDelta;
        if (!HockeyAnimationState.DEFAULT.sample(player.getId(), nowTick, STRIKE_POSE)) {
            return;
        }
        float mirror = leftHanded ? -1.0F : 1.0F;
        if (Math.abs(STRIKE_POSE.tpTz) > 1.0e-4F) {
            matrices.translate(0.0F, 0.0F, STRIKE_POSE.tpTz);
        }
        if (Math.abs(STRIKE_POSE.tpRxDeg) > 1.0e-3F) {
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(STRIKE_POSE.tpRxDeg));
        }
        if (Math.abs(STRIKE_POSE.tpRzDeg) > 1.0e-3F) {
            matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(STRIKE_POSE.tpRzDeg * mirror));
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
