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

import static io.github.hiroaaaa.ballsports.compat.maid.client.MaidBoneFrame.*;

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
    private static final double[] LOCAL_PUCK = new double[3];

    private HockeyMaidClientAnimator() {
    }

    public static boolean inMatch(net.minecraft.entity.Entity maid) {
        return HockeyClient.inMatch(maid);
    }

    private static final HockeyAnimationState.Joints JOINTS = new HockeyAnimationState.Joints();
    private static final float[] PIVOTS = new float[18];

    private static float saveDrop(HockeyAnimationState.Pose pose) {
        boolean save = pose.action == HockeyAnimationState.Action.BUTTERFLY_SAVE
                || pose.action == HockeyAnimationState.Action.GLOVE_SAVE;
        boolean kneeSlide = pose.action == HockeyAnimationState.Action.CELEB_KNEE_SLIDE;
        if (!save && !kneeSlide) return 0;
        // The maid rig parents its limbs. Translate the common hip once, preserving custom proportions.
        HockeyAnimationState.computeJointPivots(pose.bodyPitch, pose.bodyYaw, pose.bodyRoll,
                pose.bodyDropY, 0, 0, JOINTS, PIVOTS);
        float scale = kneeSlide ? .62F : .82F;
        return scale * (PIVOTS[13] + PIVOTS[16]) * .5F;
    }

    private static HockeyAnimationState.Pose sampleFor(LivingEntity entity) {
        if (entity == null || entity.getWorld() == null) {
            return null;
        }
        if (entity instanceof EntityMaid && ((EntityMaid) entity).isYsmModel()) {
            return null;
        }
        if (!(entity.getMainHandStack().getItem() instanceof HockeyStickItem)) {
            return null;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        float tickDelta = mc != null ? mc.getRenderTickCounter().getTickDelta(false) : 0.0F;
        double nowTick = HockeyAnimationState.sampleTime(entity.getWorld().getTime(), tickDelta);

        HockeyAnimationState.PuckTrackState track = HockeyAnimationState.DEFAULT.trackStateFor(entity.getId());
        HockeyAnimationState.Pose pose = track.combined;
        if (track.poseTick == nowTick) return pose;
        track.poseTick = nowTick;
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
            HockeyAnimationState.blendCarryAndStrike(CARRY_POSE, STRIKE_POSE, pose);
            pose.bodyPitch *= 0.85F;
            pose.bodyYaw *= 0.88F;
            pose.bodyRoll *= 0.85F;
            pose.rightLegPitch *= 0.82F;
            pose.leftLegPitch *= 0.82F;
        } else {
            HockeyAnimationState.blendCarryAndStrike(CARRY_POSE, null, pose);
            if (!braking) {
                float stride = (float) (Math.sin((nowTick + entity.getId()) * .42) * Math.min(1, moveSpeed / 6));
                pose.rightLegRoll += .25F * Math.max(0, stride);
                pose.leftLegRoll -= .25F * Math.max(0, -stride);
                pose.bodyRoll -= .06F * stride;
            }
        }
        return pose;
    }

    // Paused models can be rendered repeatedly without a pose reset. Always sample from bind rotations.
    public static boolean applyToBedrock(BedrockModel<?> model, LivingEntity entity) {
        HockeyAnimationState.Pose pose = model == null ? null : sampleFor(entity);
        if (pose == null) {
            return false;
        }
        HashMap<String, BedrockPart> map = model.getModelMap();
        if (map == null || map.isEmpty()) return false;
        Rig<BedrockPart> rig = rig(map, false);
        BedrockPart root = rig.root;
        if (root != null) edit(root).offsetY = finite(root.offsetY + saveDrop(pose) / 16);
        BedrockPart rightLeg = rig.rightLeg;
        BedrockPart leftLeg = rig.leftLeg;
        BedrockPart body = rig.body;
        BedrockPart rightArm = model.getRightArm() != null
                ? model.getRightArm()
                : rig.rightArm;
        BedrockPart leftArm = model.getLeftArm() != null
                ? model.getLeftArm()
                : rig.leftArm;
        BedrockPart head = model.getHead() != null ? model.getHead() : rig.head;

        if (rightLeg != null) {
            edit(rightLeg).xRot = finite(rightLeg.getInitRotX() + pose.rightLegPitch);
            edit(rightLeg).yRot = finite(rightLeg.getInitRotY() + pose.rightLegYaw);
            edit(rightLeg).zRot = finite(rightLeg.getInitRotZ() + pose.rightLegRoll);
        }
        if (leftLeg != null) {
            edit(leftLeg).xRot = finite(leftLeg.getInitRotX() + pose.leftLegPitch);
            edit(leftLeg).yRot = finite(leftLeg.getInitRotY() + pose.leftLegYaw);
            edit(leftLeg).zRot = finite(leftLeg.getInitRotZ() + pose.leftLegRoll);
        }
        if (body != null) {
            edit(body).xRot = finite(body.getInitRotX() + pose.bodyPitch);
            edit(body).yRot = finite(body.getInitRotY() + pose.bodyYaw);
            edit(body).zRot = finite(body.getInitRotZ() + pose.bodyRoll);
        }
        if (rightArm != null) {
            edit(rightArm).xRot = finite(rightArm.getInitRotX() + pose.rightArmPitch);
            edit(rightArm).yRot = finite(rightArm.getInitRotY() + pose.rightArmYaw);
            edit(rightArm).zRot = finite(rightArm.getInitRotZ() + pose.rightArmRoll);
        }
        if (leftArm != null) {
            edit(leftArm).xRot = finite(leftArm.getInitRotX() + pose.leftArmPitch);
            edit(leftArm).yRot = finite(leftArm.getInitRotY() + pose.leftArmYaw);
            edit(leftArm).zRot = finite(leftArm.getInitRotZ() + pose.leftArmRoll);
        }
        if (pose.hasHeadOverride && head != null) {
            edit(head).xRot = finite(head.getInitRotX() + pose.headPitch);
            edit(head).yRot = finite(head.getInitRotY() + pose.headYaw);
        }
        return true;
    }

    public static boolean applyToGecko(AnimatedGeoModel model, LivingEntity entity) {
        HockeyAnimationState.Pose pose = model == null ? null : sampleFor(entity);
        if (pose == null) {
            return false;
        }
        Map<String, AnimatedGeoBone> bones = model.bones();
        if (bones == null || bones.isEmpty()) return false;
        Rig<AnimatedGeoBone> rig = rig(bones, true);
        AnimatedGeoBone root = rig.root;
        // Winefox drives the knees and feet independently during running and jumping.
        // Clear those transforms together with the parent tilt while skating on the ice.
        if (entity.isOnGround() || inMatch(entity)) {
            resetRotation(root);
            for (int i = 0; i < rig.lower.size(); i++) resetRotation(rig.lower.get(i));
        }
        if (root != null && root.getInitialSnapshot() != null) setPositionY(root, root.getPositionY() - saveDrop(pose));
        AnimatedGeoBone rightLeg = rig.rightLeg;
        AnimatedGeoBone leftLeg = rig.leftLeg;
        AnimatedGeoBone body = rig.body;
        AnimatedGeoBone rightArm = rig.rightArm;
        if (rightArm == null) rightArm = model.rightArm();
        AnimatedGeoBone leftArm = rig.leftArm;
        if (leftArm == null) leftArm = model.leftArm();
        AnimatedGeoBone head = model.head() != null ? model.head() : rig.head;

        // TLM GeckoLib negates X/Y rotations relative to Bedrock/Blockbench while preserving Z sign.
        if (rightLeg != null && rightLeg.getInitialSnapshot() != null) {
            float ix = rightLeg.getInitialSnapshot().rotationValueX;
            float iy = rightLeg.getInitialSnapshot().rotationValueY;
            float iz = rightLeg.getInitialSnapshot().rotationValueZ;
            setRotation(rightLeg, ix - pose.rightLegPitch,
                    iy - pose.rightLegYaw,
                    iz + pose.rightLegRoll);
        }
        if (leftLeg != null && leftLeg.getInitialSnapshot() != null) {
            float ix = leftLeg.getInitialSnapshot().rotationValueX;
            float iy = leftLeg.getInitialSnapshot().rotationValueY;
            float iz = leftLeg.getInitialSnapshot().rotationValueZ;
            setRotation(leftLeg, ix - pose.leftLegPitch,
                    iy - pose.leftLegYaw,
                    iz + pose.leftLegRoll);
        }
        if (body != null && body.getInitialSnapshot() != null) {
            setRotation(body, body.getInitialSnapshot().rotationValueX - pose.bodyPitch,
                    body.getInitialSnapshot().rotationValueY - pose.bodyYaw,
                    body.getInitialSnapshot().rotationValueZ + pose.bodyRoll);
        }
        if (rightArm != null && rightArm.getInitialSnapshot() != null) {
            float ix = rightArm.getInitialSnapshot().rotationValueX;
            float iy = rightArm.getInitialSnapshot().rotationValueY;
            float iz = rightArm.getInitialSnapshot().rotationValueZ;
            setRotation(rightArm, ix - pose.rightArmPitch,
                    iy - pose.rightArmYaw,
                    iz + pose.rightArmRoll);
        }
        if (leftArm != null && leftArm.getInitialSnapshot() != null) {
            float ix = leftArm.getInitialSnapshot().rotationValueX;
            float iy = leftArm.getInitialSnapshot().rotationValueY;
            float iz = leftArm.getInitialSnapshot().rotationValueZ;
            setRotation(leftArm, ix - pose.leftArmPitch,
                    iy - pose.leftArmYaw,
                    iz + pose.leftArmRoll);
        }
        if (pose.hasHeadOverride && head != null && head.getInitialSnapshot() != null) {
            setRotation(head, head.getInitialSnapshot().rotationValueX - pose.headPitch,
                    head.getInitialSnapshot().rotationValueY - pose.headYaw,
                    head.getInitialSnapshot().rotationValueZ);
        }
        return true;
    }

    private static void resetRotation(AnimatedGeoBone bone) {
        if (bone != null && bone.getInitialSnapshot() != null) setRotation(bone, bone.getInitialSnapshot().rotationValueX,
                bone.getInitialSnapshot().rotationValueY, bone.getInitialSnapshot().rotationValueZ);
    }

    // Maps are owned by the loaded model. Identity distinguishes resource pack replacements.
    private static final Map<Object, Rig<?>> RIGS = new java.util.IdentityHashMap<>();

    public static void clearRigs() {
        RIGS.clear();
    }

    @SuppressWarnings("unchecked")
    private static <B> Rig<B> rig(Map<String, B> map, boolean geo) {
        Rig<B> rig = (Rig<B>) RIGS.get(map);
        if (rig == null || !rig.matches(map)) {
            if (RIGS.size() >= 64) RIGS.clear();
            rig = new Rig<>(map, geo);
            RIGS.put(map, rig);
        }
        return rig;
    }

    private static final class Rig<B> {
        final B root, rightLeg, leftLeg, body, rightArm, leftArm, head;

        final java.util.List<B> lower = new java.util.ArrayList<>();

        private final Map<String, B> bindings;

        // Some outfit loaders replace parts without replacing the containing map.
        boolean matches(Map<String, B> map) {
            if (map.size() != bindings.size()) return false;
            for (Map.Entry<String, B> e : bindings.entrySet()) {
                if (map.get(e.getKey()) != e.getValue()) return false;
            }
            return true;
        }

        Rig(Map<String, B> map, boolean geo) {
            bindings = new HashMap<>(map);
            root = first(map, "Root", "root", "AllBody");
            rightLeg = first(map, "RightLeg", "legRight", "rightLeg", "right_leg", "leg_right", "RightThigh");
            leftLeg = first(map, "LeftLeg", "legLeft", "leftLeg", "left_leg", "leg_left", "LeftThigh");
            if (geo) {
                if (map != null) for (String name : new String[]{"AllBody", "DownBody", "RightLowerLeg",
                        "LeftLowerLeg", "RightFoot", "LeftFoot"}) {
                    B bone = map.get(name);
                    if (bone != null) lower.add(bone);
                }
                body = first(map, "UpperBody", "UpBody", "body", "Body");
                rightArm = first(map, "RightArm", "armRight", "rightArm", "right_arm");
                leftArm = first(map, "LeftArm", "armLeft", "leftArm", "left_arm");
                head = first(map, "Head", "head");
            } else {
                body = first(map, "upperBody", "UpperBody", "UpBody", "torso", "waist", "body", "Body");
                rightArm = first(map, "armRight", "RightArm", "rightArm", "right_arm");
                leftArm = first(map, "armLeft", "LeftArm", "leftArm", "left_arm");
                head = first(map, "head", "Head");
            }
        }
    }

    private static <B> B first(Map<String, B> map, String... names) {
        if (map != null) for (String name : names) {
            B part = map.get(name);
            if (part != null) return part;
        }
        return null;
    }
}
