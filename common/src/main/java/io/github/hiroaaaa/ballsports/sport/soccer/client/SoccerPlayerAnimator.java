package io.github.hiroaaaa.ballsports.sport.soccer.client;

import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.entity.model.PlayerEntityModel;

/**
 * Applies procedural soccer leg/torso/arm/head animations onto vanilla {@link PlayerEntityModel}.
 * Zero per-frame allocations; explicit YSM models are already skipped upstream in PlayerEntityModelMixin.
 */
public final class SoccerPlayerAnimator {
    private static final SoccerAnimationState.Pose SCRATCH = new SoccerAnimationState.Pose();

    private SoccerPlayerAnimator() {
    }

    public static boolean apply(AbstractClientPlayerEntity player, PlayerEntityModel<?> model, float tickDelta) {
        if (player == null || model == null || player.getWorld() == null) {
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
        model.body.roll += SCRATCH.bodyRoll;

        if (SCRATCH.hasPivotDrop) {
            float drop = SCRATCH.bodyDropY;
            model.head.pivotY += drop;
            model.body.pivotY += drop;
            model.rightArm.pivotY += drop;
            model.leftArm.pivotY += drop;
            model.rightLeg.pivotY += drop * 0.85F;
            model.leftLeg.pivotY += drop * 0.85F;
        }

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
