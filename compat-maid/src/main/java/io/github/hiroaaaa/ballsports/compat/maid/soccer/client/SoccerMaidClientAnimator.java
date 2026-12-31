package io.github.hiroaaaa.ballsports.compat.maid.soccer.client;

import com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockPart;
import com.github.tartaricacid.touhoulittlemaid.client.model.bedrock.BedrockModel;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.animated.AnimatedGeoBone;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.animated.AnimatedGeoModel;
import io.github.hiroaaaa.ballsports.sport.soccer.client.SoccerAnimationState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.LivingEntity;

import java.util.HashMap;
import java.util.Map;

/**
 * Client-side soccer skeleton animation driver for Touhou Little Maid Bedrock & GeckoLib models.
 * Smoothly skips explicit YSM maids and degrades cleanly when optional bones are absent.
 */
public final class SoccerMaidClientAnimator {
    private static final SoccerAnimationState.Pose SCRATCH = new SoccerAnimationState.Pose();

    private SoccerMaidClientAnimator() {
    }

    private static boolean sampleFor(LivingEntity entity) {
        if (entity == null || entity.getWorld() == null) {
            return false;
        }
        if (entity instanceof EntityMaid && ((EntityMaid) entity).isYsmModel()) {
            return false;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        float tickDelta = mc != null ? mc.getRenderTickCounter().getTickDelta(false) : 0.0F;
        double nowTick = entity.getWorld().getTime() + tickDelta;
        return SoccerAnimationState.sample(entity.getId(), nowTick, SCRATCH);
    }

    public static boolean applyToBedrock(BedrockModel<?> model, LivingEntity entity) {
        if (model == null || !sampleFor(entity)) {
            return false;
        }
        float w = SCRATCH.weight;
        float legBlend = Math.min(1.0F, w * 1.35F);
        float armBlend = Math.min(1.0F, w * 1.15F);
        HashMap<String, BedrockPart> map = model.getModelMap();
        if (map == null || map.isEmpty()) return false;

        BedrockPart rightLeg = firstBedrock(map, "RightLeg", "legRight", "rightLeg", "right_leg", "leg_right", "RightThigh");
        BedrockPart leftLeg = firstBedrock(map, "LeftLeg", "legLeft", "leftLeg", "left_leg", "leg_left", "LeftThigh");
        BedrockPart body = firstBedrock(map, "upperBody", "torso", "waist", "body");
        BedrockPart rightArm = model.getRightArm() != null
                ? model.getRightArm()
                : firstBedrock(map, "armRight", "RightArm", "rightArm", "right_arm");
        BedrockPart leftArm = model.getLeftArm() != null
                ? model.getLeftArm()
                : firstBedrock(map, "armLeft", "LeftArm", "leftArm", "left_arm");
        BedrockPart head = model.getHead() != null ? model.getHead() : firstBedrock(map, "head", "Head");

        if (rightLeg != null) {
            rightLeg.xRot = lerp(rightLeg.xRot, rightLeg.getInitRotX() + SCRATCH.rightLegPitch, legBlend);
            rightLeg.yRot = lerp(rightLeg.yRot, rightLeg.getInitRotY() + SCRATCH.rightLegYaw, legBlend);
            rightLeg.zRot = lerp(rightLeg.zRot, rightLeg.getInitRotZ() + SCRATCH.rightLegRoll, legBlend);
        }
        if (leftLeg != null) {
            leftLeg.xRot = lerp(leftLeg.xRot, leftLeg.getInitRotX() + SCRATCH.leftLegPitch, legBlend);
            leftLeg.yRot = lerp(leftLeg.yRot, leftLeg.getInitRotY() + SCRATCH.leftLegYaw, legBlend);
            leftLeg.zRot = lerp(leftLeg.zRot, leftLeg.getInitRotZ() + SCRATCH.leftLegRoll, legBlend);
        }
        if (body != null) {
            body.xRot += SCRATCH.bodyPitch;
            body.yRot += SCRATCH.bodyYaw;
            if (SCRATCH.action != SoccerAnimationState.Action.GK_DIVE) body.zRot += SCRATCH.bodyRoll;
        }
        if (rightArm != null) {
            rightArm.xRot = lerp(rightArm.xRot, rightArm.getInitRotX() + SCRATCH.rightArmPitch, armBlend);
            rightArm.yRot = lerp(rightArm.yRot, rightArm.getInitRotY() + SCRATCH.rightArmYaw, armBlend);
            rightArm.zRot = lerp(rightArm.zRot, rightArm.getInitRotZ() + SCRATCH.rightArmRoll, armBlend);
        }
        if (leftArm != null) {
            leftArm.xRot = lerp(leftArm.xRot, leftArm.getInitRotX() + SCRATCH.leftArmPitch, armBlend);
            leftArm.yRot = lerp(leftArm.yRot, leftArm.getInitRotY() + SCRATCH.leftArmYaw, armBlend);
            leftArm.zRot = lerp(leftArm.zRot, leftArm.getInitRotZ() + SCRATCH.leftArmRoll, armBlend);
        }
        if (SCRATCH.hasHeadOverride && head != null) {
            head.xRot += SCRATCH.headPitch;
            head.yRot += SCRATCH.headYaw;
            if (SCRATCH.action == SoccerAnimationState.Action.FLYING_KICK) head.zRot += SCRATCH.bodyRoll * .6F;
        }
        return true;
    }

    public static boolean applyToGecko(AnimatedGeoModel model, LivingEntity entity) {
        if (model == null || !sampleFor(entity)) {
            return false;
        }
        float w = SCRATCH.weight;
        float legBlend = Math.min(1.0F, w * 1.35F);
        float armBlend = Math.min(1.0F, w * 1.15F);
        Map<String, AnimatedGeoBone> bones = model.bones();
        if (bones == null || bones.isEmpty()) return false;

        AnimatedGeoBone rightLeg = firstGeo(bones, "RightLeg", "legRight", "rightLeg", "right_leg", "leg_right", "RightThigh");
        AnimatedGeoBone leftLeg = firstGeo(bones, "LeftLeg", "legLeft", "leftLeg", "left_leg", "leg_left", "LeftThigh");
        AnimatedGeoBone body = firstGeo(bones, "UpperBody", "UpBody", "body", "Body", "AllBody");
        AnimatedGeoBone rightArm = firstGeo(bones, "RightArm", "armRight", "rightArm", "right_arm");
        if (rightArm == null) rightArm = model.rightArm();
        AnimatedGeoBone leftArm = firstGeo(bones, "LeftArm", "armLeft", "leftArm", "left_arm");
        if (leftArm == null) leftArm = model.leftArm();
        AnimatedGeoBone head = model.head() != null ? model.head() : firstGeo(bones, "Head", "head");

        // TLM GeckoLib negates X/Y rotations relative to Bedrock/Blockbench while preserving Z sign.
        if (rightLeg != null && rightLeg.getInitialSnapshot() != null) {
            float ix = rightLeg.getInitialSnapshot().rotationValueX;
            float iy = rightLeg.getInitialSnapshot().rotationValueY;
            float iz = rightLeg.getInitialSnapshot().rotationValueZ;
            rightLeg.setRotation(
                    lerp(rightLeg.getRotationX(), ix - SCRATCH.rightLegPitch, legBlend),
                    lerp(rightLeg.getRotationY(), iy - SCRATCH.rightLegYaw, legBlend),
                    lerp(rightLeg.getRotationZ(), iz + SCRATCH.rightLegRoll, legBlend));
        }
        if (leftLeg != null && leftLeg.getInitialSnapshot() != null) {
            float ix = leftLeg.getInitialSnapshot().rotationValueX;
            float iy = leftLeg.getInitialSnapshot().rotationValueY;
            float iz = leftLeg.getInitialSnapshot().rotationValueZ;
            leftLeg.setRotation(
                    lerp(leftLeg.getRotationX(), ix - SCRATCH.leftLegPitch, legBlend),
                    lerp(leftLeg.getRotationY(), iy - SCRATCH.leftLegYaw, legBlend),
                    lerp(leftLeg.getRotationZ(), iz + SCRATCH.leftLegRoll, legBlend));
        }
        if (body != null && body.getInitialSnapshot() != null) {
            body.addRotation(-SCRATCH.bodyPitch, -SCRATCH.bodyYaw,
                    SCRATCH.action == SoccerAnimationState.Action.GK_DIVE ? 0 : SCRATCH.bodyRoll);
        }
        if (rightArm != null && rightArm.getInitialSnapshot() != null) {
            float ix = rightArm.getInitialSnapshot().rotationValueX;
            float iy = rightArm.getInitialSnapshot().rotationValueY;
            float iz = rightArm.getInitialSnapshot().rotationValueZ;
            rightArm.setRotation(
                    lerp(rightArm.getRotationX(), ix - SCRATCH.rightArmPitch, armBlend),
                    lerp(rightArm.getRotationY(), iy - SCRATCH.rightArmYaw, armBlend),
                    lerp(rightArm.getRotationZ(), iz + SCRATCH.rightArmRoll, armBlend));
        }
        if (leftArm != null && leftArm.getInitialSnapshot() != null) {
            float ix = leftArm.getInitialSnapshot().rotationValueX;
            float iy = leftArm.getInitialSnapshot().rotationValueY;
            float iz = leftArm.getInitialSnapshot().rotationValueZ;
            leftArm.setRotation(
                    lerp(leftArm.getRotationX(), ix - SCRATCH.leftArmPitch, armBlend),
                    lerp(leftArm.getRotationY(), iy - SCRATCH.leftArmYaw, armBlend),
                    lerp(leftArm.getRotationZ(), iz + SCRATCH.leftArmRoll, armBlend));
        }
        if (SCRATCH.hasHeadOverride && head != null) {
            head.addRotation(-SCRATCH.headPitch, -SCRATCH.headYaw,
                    SCRATCH.action == SoccerAnimationState.Action.FLYING_KICK ? SCRATCH.bodyRoll * .6F : 0.0F);
        }
        return true;
    }

    private static BedrockPart firstBedrock(HashMap<String, BedrockPart> map, String... names) {
        if (map == null) {
            return null;
        }
        for (int i = 0; i < names.length; i++) {
            BedrockPart p = map.get(names[i]);
            if (p != null) {
                return p;
            }
        }
        return null;
    }

    private static AnimatedGeoBone firstGeo(Map<String, AnimatedGeoBone> map, String... names) {
        if (map == null) {
            return null;
        }
        for (int i = 0; i < names.length; i++) {
            AnimatedGeoBone b = map.get(names[i]);
            if (b != null) {
                return b;
            }
        }
        return null;
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }
}
