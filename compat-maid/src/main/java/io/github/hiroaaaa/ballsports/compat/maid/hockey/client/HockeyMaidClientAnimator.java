package io.github.hiroaaaa.ballsports.compat.maid.hockey.client;

import com.github.tartaricacid.simplebedrockmodel.client.bedrock.model.BedrockPart;
import com.github.tartaricacid.touhoulittlemaid.client.model.bedrock.BedrockModel;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.animated.AnimatedGeoBone;
import com.github.tartaricacid.touhoulittlemaid.geckolib3.geo.animated.AnimatedGeoModel;
import io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyAnimationState;
import io.github.hiroaaaa.ballsports.sport.hockey.client.HockeyClient;
import io.github.hiroaaaa.ballsports.sport.hockey.entity.HockeyPuckEntity;
import io.github.hiroaaaa.ballsports.sport.hockey.item.HockeyStickItem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.LivingEntity;

import java.util.HashMap;
import java.util.Map;

/**
 * Client-side ice hockey skeleton animation & real-time puck-tracking driver for
 * Touhou Little Maid Bedrock & GeckoLib models.
 *
 * <p>Explicitly skips YSM maids, degrades cleanly when optional bones are missing,
 * and requires zero hard dependencies from {@code common/} or {@code compat/maid/core/}.
 */
public final class HockeyMaidClientAnimator {
    private static final HockeyAnimationState.Pose CARRY_POSE = new HockeyAnimationState.Pose();
    private static final HockeyAnimationState.Pose STRIKE_POSE = new HockeyAnimationState.Pose();
    private static final HockeyAnimationState.Pose BLEND_POSE = new HockeyAnimationState.Pose();
    private static final double[] LOCAL_PUCK = new double[3];

    private HockeyMaidClientAnimator() {
    }

    public static boolean inMatch(net.minecraft.entity.Entity maid) {
        for (io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity board :
                io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.trackedClientBoards()) {
            if (board.isHockey() && board.getWorld() == maid.getWorld() && board.isMatchActiveOrIntermission()
                    && (board.isInSoccerTeam(maid.getUuid(), true) || board.isInSoccerTeam(maid.getUuid(), false))) return true;
        }
        return false;
    }

    private static final HockeyAnimationState.Joints JOINTS = new HockeyAnimationState.Joints();
    private static final float[] PIVOTS = new float[18];

    private static float saveDrop() {
        boolean save = BLEND_POSE.action == HockeyAnimationState.Action.BUTTERFLY_SAVE
                || BLEND_POSE.action == HockeyAnimationState.Action.GLOVE_SAVE;
        boolean kneeSlide = BLEND_POSE.action == HockeyAnimationState.Action.CELEB_KNEE_SLIDE;
        if (!save && !kneeSlide) return 0;
        // The maid rig parents its limbs. Translate the common hip once, preserving custom proportions.
        HockeyAnimationState.computeJointPivots(BLEND_POSE.bodyPitch, BLEND_POSE.bodyYaw, BLEND_POSE.bodyRoll,
                BLEND_POSE.bodyDropY, 0, 0, JOINTS, PIVOTS);
        float scale = kneeSlide ? .62F : .82F;
        return scale * (PIVOTS[13] + PIVOTS[16]) * .5F;
    }

    private static boolean sampleFor(LivingEntity entity) {
        if (entity == null || entity.getWorld() == null) {
            return false;
        }
        if (entity instanceof EntityMaid && ((EntityMaid) entity).isYsmModel()) {
            return false;
        }
        if (!(entity.getMainHandStack().getItem() instanceof HockeyStickItem)) {
            return false;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        float tickDelta = mc != null ? mc.getRenderTickCounter().getTickDelta(false) : 0.0F;
        double nowTick = entity.getWorld().getTime() + tickDelta;

        HockeyAnimationState.PuckTrackState track = HockeyAnimationState.DEFAULT.trackStateFor(entity.getId());
        double dtSec = Double.isNaN(track.lastSampleTick) || nowTick < track.lastSampleTick
                ? 0.05 : Math.max(0.0, Math.min(0.25, (nowTick - track.lastSampleTick) * 0.05));
        track.lastSampleTick = nowTick;

        // Passive visual awareness: tracks any puck within 2.6m ahead even without scoreboard/AI.
        HockeyPuckEntity puck = HockeyClient.findTrackedPuckForEntity(entity, tickDelta, false, LOCAL_PUCK);
        double vx = (entity.getX() - entity.prevX) * 20.0;
        double vz = (entity.getZ() - entity.prevZ) * 20.0;
        double moveSpeed = Math.hypot(vx, vz);
        boolean braking = entity.isSneaking() && moveSpeed > 0.6;
        HockeyAnimationState.solvePuckTracking(
                puck != null, LOCAL_PUCK[0], LOCAL_PUCK[1], LOCAL_PUCK[2],
                moveSpeed, braking, dtSec, track);

        // Maid-scaled amplitudes (~0.85x body/leg) keep arms attached cleanly on smaller maid proportions.
        HockeyAnimationState.evaluateCarryPose(track, true, CARRY_POSE);
        boolean hasStrike = HockeyAnimationState.DEFAULT.sample(entity.getId(), nowTick, STRIKE_POSE);
        if (hasStrike) {
            HockeyAnimationState.blendCarryAndStrike(CARRY_POSE, STRIKE_POSE, BLEND_POSE);
            BLEND_POSE.bodyPitch *= 0.85F;
            BLEND_POSE.bodyYaw *= 0.88F;
            BLEND_POSE.bodyRoll *= 0.85F;
            BLEND_POSE.rightLegPitch *= 0.82F;
            BLEND_POSE.leftLegPitch *= 0.82F;
        } else {
            HockeyAnimationState.blendCarryAndStrike(CARRY_POSE, null, BLEND_POSE);
            if (!braking) {
                float stride = (float) (Math.sin((nowTick + entity.getId()) * .42) * Math.min(1, moveSpeed / 6));
                BLEND_POSE.rightLegRoll += .25F * Math.max(0, stride);
                BLEND_POSE.leftLegRoll -= .25F * Math.max(0, -stride);
                BLEND_POSE.bodyRoll -= .06F * stride;
            }
        }
        return true;
    }

    // Paused models can be rendered repeatedly without a pose reset. Always sample from bind rotations.
    public static boolean applyToBedrock(BedrockModel<?> model, LivingEntity entity) {
        if (model == null || !sampleFor(entity)) {
            return false;
        }
        HashMap<String, BedrockPart> map = model.getModelMap();
        BedrockPart root = firstBedrock(map, "Root", "root", "AllBody");
        if (root != null) root.offsetY = saveDrop() / 16;
        BedrockPart rightLeg = firstBedrock(map, "RightLeg", "legRight", "rightLeg", "right_leg", "leg_right", "RightThigh");
        BedrockPart leftLeg = firstBedrock(map, "LeftLeg", "legLeft", "leftLeg", "left_leg", "leg_left", "LeftThigh");
        BedrockPart body = firstBedrock(map, "upperBody", "UpperBody", "UpBody", "torso", "waist", "body", "Body");
        BedrockPart rightArm = model.getRightArm() != null
                ? model.getRightArm()
                : firstBedrock(map, "armRight", "RightArm", "rightArm", "right_arm");
        BedrockPart leftArm = model.getLeftArm() != null
                ? model.getLeftArm()
                : firstBedrock(map, "armLeft", "LeftArm", "leftArm", "left_arm");
        BedrockPart head = model.getHead() != null ? model.getHead() : firstBedrock(map, "head", "Head");

        if (rightLeg != null) {
            rightLeg.xRot = rightLeg.getInitRotX() + BLEND_POSE.rightLegPitch;
            rightLeg.yRot = rightLeg.getInitRotY() + BLEND_POSE.rightLegYaw;
            rightLeg.zRot = rightLeg.getInitRotZ() + BLEND_POSE.rightLegRoll;
        }
        if (leftLeg != null) {
            leftLeg.xRot = leftLeg.getInitRotX() + BLEND_POSE.leftLegPitch;
            leftLeg.yRot = leftLeg.getInitRotY() + BLEND_POSE.leftLegYaw;
            leftLeg.zRot = leftLeg.getInitRotZ() + BLEND_POSE.leftLegRoll;
        }
        if (body != null) {
            body.xRot = body.getInitRotX() + BLEND_POSE.bodyPitch;
            body.yRot = body.getInitRotY() + BLEND_POSE.bodyYaw;
            body.zRot = body.getInitRotZ() + BLEND_POSE.bodyRoll;
        }
        if (rightArm != null) {
            rightArm.xRot = rightArm.getInitRotX() + BLEND_POSE.rightArmPitch;
            rightArm.yRot = rightArm.getInitRotY() + BLEND_POSE.rightArmYaw;
            rightArm.zRot = rightArm.getInitRotZ() + BLEND_POSE.rightArmRoll;
        }
        if (leftArm != null) {
            leftArm.xRot = leftArm.getInitRotX() + BLEND_POSE.leftArmPitch;
            leftArm.yRot = leftArm.getInitRotY() + BLEND_POSE.leftArmYaw;
            leftArm.zRot = leftArm.getInitRotZ() + BLEND_POSE.leftArmRoll;
        }
        if (BLEND_POSE.hasHeadOverride && head != null) {
            head.xRot = head.getInitRotX() + BLEND_POSE.headPitch;
            head.yRot = head.getInitRotY() + BLEND_POSE.headYaw;
        }
        return true;
    }

    public static boolean applyToGecko(AnimatedGeoModel model, LivingEntity entity) {
        if (model == null || !sampleFor(entity)) {
            return false;
        }
        Map<String, AnimatedGeoBone> bones = model.bones();
        AnimatedGeoBone root = firstGeo(bones, "Root", "root", "AllBody");
        // Winefox drives the knees and feet independently during running and jumping.
        // Clear those transforms together with the parent tilt while skating on the ice.
        if (entity.isOnGround() || inMatch(entity)) {
            resetRotation(root);
            resetRotation(bones.get("AllBody"));
            resetRotation(bones.get("DownBody"));
            resetRotation(bones.get("RightLowerLeg"));
            resetRotation(bones.get("LeftLowerLeg"));
            resetRotation(bones.get("RightFoot"));
            resetRotation(bones.get("LeftFoot"));
        }
        if (root != null) root.setPositionY(-saveDrop());
        AnimatedGeoBone rightLeg = firstGeo(bones, "RightLeg", "legRight", "rightLeg", "right_leg", "leg_right", "RightThigh");
        AnimatedGeoBone leftLeg = firstGeo(bones, "LeftLeg", "legLeft", "leftLeg", "left_leg", "leg_left", "LeftThigh");
        AnimatedGeoBone body = firstGeo(bones, "UpperBody", "UpBody", "body", "Body");
        AnimatedGeoBone rightArm = firstGeo(bones, "RightArm", "armRight", "rightArm", "right_arm");
        if (rightArm == null) rightArm = model.rightArm();
        AnimatedGeoBone leftArm = firstGeo(bones, "LeftArm", "armLeft", "leftArm", "left_arm");
        if (leftArm == null) leftArm = model.leftArm();
        AnimatedGeoBone head = model.head() != null ? model.head() : firstGeo(bones, "Head", "head");

        // TLM GeckoLib negates X/Y rotations relative to Bedrock/Blockbench while preserving Z sign.
        if (rightLeg != null) {
            float ix = rightLeg.getInitialSnapshot().rotationValueX;
            float iy = rightLeg.getInitialSnapshot().rotationValueY;
            float iz = rightLeg.getInitialSnapshot().rotationValueZ;
            rightLeg.setRotation(
                    ix - BLEND_POSE.rightLegPitch,
                    iy - BLEND_POSE.rightLegYaw,
                    iz + BLEND_POSE.rightLegRoll);
        }
        if (leftLeg != null) {
            float ix = leftLeg.getInitialSnapshot().rotationValueX;
            float iy = leftLeg.getInitialSnapshot().rotationValueY;
            float iz = leftLeg.getInitialSnapshot().rotationValueZ;
            leftLeg.setRotation(
                    ix - BLEND_POSE.leftLegPitch,
                    iy - BLEND_POSE.leftLegYaw,
                    iz + BLEND_POSE.leftLegRoll);
        }
        if (body != null) {
            body.setRotation(
                    body.getInitialSnapshot().rotationValueX - BLEND_POSE.bodyPitch,
                    body.getInitialSnapshot().rotationValueY - BLEND_POSE.bodyYaw,
                    body.getInitialSnapshot().rotationValueZ + BLEND_POSE.bodyRoll);
        }
        if (rightArm != null) {
            float ix = rightArm.getInitialSnapshot().rotationValueX;
            float iy = rightArm.getInitialSnapshot().rotationValueY;
            float iz = rightArm.getInitialSnapshot().rotationValueZ;
            rightArm.setRotation(
                    ix - BLEND_POSE.rightArmPitch,
                    iy - BLEND_POSE.rightArmYaw,
                    iz + BLEND_POSE.rightArmRoll);
        }
        if (leftArm != null) {
            float ix = leftArm.getInitialSnapshot().rotationValueX;
            float iy = leftArm.getInitialSnapshot().rotationValueY;
            float iz = leftArm.getInitialSnapshot().rotationValueZ;
            leftArm.setRotation(
                    ix - BLEND_POSE.leftArmPitch,
                    iy - BLEND_POSE.leftArmYaw,
                    iz + BLEND_POSE.leftArmRoll);
        }
        if (BLEND_POSE.hasHeadOverride && head != null) {
            head.setRotation(
                    head.getInitialSnapshot().rotationValueX - BLEND_POSE.headPitch,
                    head.getInitialSnapshot().rotationValueY - BLEND_POSE.headYaw,
                    head.getInitialSnapshot().rotationValueZ);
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

    private static void resetRotation(AnimatedGeoBone bone) {
        if (bone != null) bone.setRotation(bone.getInitialSnapshot().rotationValueX,
                bone.getInitialSnapshot().rotationValueY, bone.getInitialSnapshot().rotationValueZ);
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
}
