package io.github.hiroaaaa.ballsports.sport.soccer.client;

import io.github.hiroaaaa.ballsports.core.util.YsmBridge;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import org.joml.Quaternionf;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.entity.model.PlayerEntityModel;

/**
 * Applies procedural soccer leg/torso/arm/head animations onto vanilla {@link PlayerEntityModel}.
 * Zero per-frame allocations; explicit YSM models are already skipped upstream in PlayerEntityModelMixin.
 */
public final class SoccerPlayerAnimator {
    private static final SoccerAnimationState.Pose SCRATCH = new SoccerAnimationState.Pose();

    private static final SoccerAnimationState.Joints JOINTS = new SoccerAnimationState.Joints();

    private static void attach(ModelPart part, float side, float height) {
        part.setPivot(JOINTS.x(side, height), JOINTS.y(side, height), JOINTS.z(side, height));
    }

    /** Sample once just before the guarded render transform. */
    public static SoccerAnimationState.Pose rootPose(Entity entity, float delta) {
        if (!(entity instanceof LivingEntity) || entity.getWorld() == null
                || (entity instanceof AbstractClientPlayerEntity && !SoccerClient.acceptsInput((AbstractClientPlayerEntity) entity))
                || !SoccerAnimationState.sample(entity.getId(), entity.getWorld().getTime() + delta, SCRATCH)
                || (SCRATCH.action != SoccerAnimationState.Action.GK_DIVE
                    && SCRATCH.action != SoccerAnimationState.Action.CELEBRATE_TURN
                    && !YsmBridge.usesSportsRoot(entity))) return null;
        return SCRATCH;
    }

    public static void applyRoot(LivingEntity entity, MatrixStack matrices, SoccerAnimationState.Pose pose) {
        if (pose.action == SoccerAnimationState.Action.CELEBRATE_TURN) {
            matrices.translate(0, pose.lift, 0);
            matrices.multiply(new Quaternionf().rotationY(pose.turn));
            return;
        }
        if (pose.action != SoccerAnimationState.Action.GK_DIVE) {
            io.github.hiroaaaa.ballsports.core.client.BallSportsAnimations.rotateRoot(
                    matrices, entity.bodyYaw, entity.getHeight(), pose.bodyPitch, pose.bodyYaw,
                    pose.bodyRoll, pose.hasPivotDrop ? pose.bodyDropY : 0);
            return;
        }
        float roll = pose.bodyRoll;
        float yaw = (float) Math.toRadians(entity.bodyYaw);
        double pivot = entity.getHeight() * .52;
        matrices.translate(0, pivot, 0);
        matrices.multiply(new Quaternionf().rotationAxis(roll, -(float) Math.sin(yaw), 0, (float) Math.cos(yaw)));
        matrices.translate(0, -pivot, 0);
    }

    private SoccerPlayerAnimator() {
    }

    public static boolean apply(AbstractClientPlayerEntity player, PlayerEntityModel<?> model, float tickDelta) {
        if (player == null || model == null || YsmBridge.usesSportsRoot(player) || player.getWorld() == null || !SoccerClient.acceptsInput(player)) {
            return false;
        }
        double nowTick = player.getWorld().getTime() + tickDelta;
        if (!SoccerAnimationState.sample(player.getId(), nowTick, SCRATCH)) {
            return false;
        }
        float w = SCRATCH.weight;
        float legBlend = Math.min(1.0F, w * 1.35F);
        float armBlend = Math.min(1.0F, w * 1.15F);

        model.body.pitch += SCRATCH.bodyPitch;
        model.body.yaw += SCRATCH.bodyYaw;
        boolean dive = SCRATCH.action == SoccerAnimationState.Action.GK_DIVE;
        if (!dive) model.body.roll += SCRATCH.bodyRoll;

        // Vanilla limbs are siblings. Rebuild their sockets even when the base stance is crouched.
        JOINTS.set(model.body.pitch, model.body.yaw, model.body.roll,
                model.rightLeg.pivotY + (SCRATCH.hasPivotDrop && !dive ? SCRATCH.bodyDropY : 0),
                model.rightLeg.pivotZ);
        attach(model.body, 0, 12);
        attach(model.head, 0, 12);
        attach(model.rightArm, -5, 10);
        attach(model.leftArm, 5, 10);
        attach(model.rightLeg, -1.9F, 0);
        attach(model.leftLeg, 1.9F, 0);

        if (SCRATCH.hasHeadOverride) {
            model.head.pitch += SCRATCH.headPitch;
            model.head.yaw += SCRATCH.headYaw;
            if (SCRATCH.action == SoccerAnimationState.Action.FLYING_KICK) model.head.roll += SCRATCH.bodyRoll * .6F;
        }

        model.rightLeg.pitch = lerp(model.rightLeg.pitch, SCRATCH.rightLegPitch, legBlend);
        model.rightLeg.yaw = lerp(model.rightLeg.yaw, SCRATCH.rightLegYaw, legBlend);
        model.rightLeg.roll = lerp(model.rightLeg.roll, SCRATCH.rightLegRoll, legBlend);

        model.leftLeg.pitch = lerp(model.leftLeg.pitch, SCRATCH.leftLegPitch, legBlend);
        model.leftLeg.yaw = lerp(model.leftLeg.yaw, SCRATCH.leftLegYaw, legBlend);
        model.leftLeg.roll = lerp(model.leftLeg.roll, SCRATCH.leftLegRoll, legBlend);

        model.rightArm.pitch = lerp(model.rightArm.pitch, SCRATCH.rightArmPitch, armBlend);
        model.rightArm.yaw = lerp(model.rightArm.yaw, SCRATCH.rightArmYaw, armBlend);
        model.rightArm.roll = lerp(model.rightArm.roll, SCRATCH.rightArmRoll, armBlend);

        model.leftArm.pitch = lerp(model.leftArm.pitch, SCRATCH.leftArmPitch, armBlend);
        model.leftArm.yaw = lerp(model.leftArm.yaw, SCRATCH.leftArmYaw, armBlend);
        model.leftArm.roll = lerp(model.leftArm.roll, SCRATCH.leftArmRoll, armBlend);

        return true;
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }
}
