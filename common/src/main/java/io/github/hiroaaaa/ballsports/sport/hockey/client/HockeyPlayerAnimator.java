package io.github.hiroaaaa.ballsports.sport.hockey.client;

import io.github.hiroaaaa.ballsports.sport.hockey.Hockey;
import io.github.hiroaaaa.ballsports.sport.hockey.item.HockeyStickItem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.RotationAxis;

import java.util.HashMap;
import java.util.Map;

/**
 * Lightweight first-person and third-person hockey stick and arm animations:
 * slapshot wind-up, wrist/slap follow-through, lateral deke sweep, and poke-check lunge.
 */
public final class HockeyPlayerAnimator {
    private static final class AnimState {
        byte animId;
        float intensity;
        long startTick;
        int durationTicks;
    }

    private static final Map<Integer, AnimState> STATES = new HashMap<Integer, AnimState>();

    private HockeyPlayerAnimator() {
    }

    public static void trigger(int entityId, byte animId, float intensity, long nowTick) {
        AnimState s = STATES.computeIfAbsent(Integer.valueOf(entityId), k -> new AnimState());
        s.animId = animId;
        s.intensity = Math.max(0.2F, Math.min(1.0F, intensity));
        s.startTick = nowTick;
        s.durationTicks = animId == Hockey.ANIM_SLAP_FOLLOW ? 11
                : (animId == Hockey.ANIM_POKE_LUNGE ? 10 : 8);
    }

    public static void clear() {
        STATES.clear();
    }

    private static float activeProgress(int entityId, long nowTick, float tickDelta, byte[] outAnim) {
        AnimState s = STATES.get(Integer.valueOf(entityId));
        if (s == null || s.animId == Hockey.ANIM_NONE) {
            return -1.0F;
        }
        float elapsed = (nowTick - s.startTick) + tickDelta;
        if (elapsed < 0.0F || elapsed >= s.durationTicks) {
            STATES.remove(Integer.valueOf(entityId));
            return -1.0F;
        }
        outAnim[0] = s.animId;
        return elapsed / s.durationTicks;
    }

    public static void applyFirstPersonStick(MatrixStack matrices, AbstractClientPlayerEntity player,
                                             boolean leftHanded, float tickDelta) {
        MinecraftClient mc = MinecraftClient.getInstance();
        float mirror = leftHanded ? -1.0F : 1.0F;
        long now = mc.world != null ? mc.world.getTime() : 0L;

        // Slapshot wind-up when local player holds LMB
        if (mc.player == player && HockeyClient.isChargingShot()) {
            float r = HockeyClient.chargeRatio();
            boolean slap = HockeyClient.isSlapshotWindup();
            if (slap) {
                matrices.translate(0.18F * mirror * r, 0.24F * r, 0.14F * r);
                matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(48.0F * r));
                matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-24.0F * mirror * r));
                matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(-22.0F * mirror * r));
            } else {
                matrices.translate(0.08F * mirror * r, -0.04F * r, 0.10F * r);
                matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(16.0F * r));
            }
            return;
        }

        byte[] anim = new byte[1];
        float p = activeProgress(player.getId(), now, tickDelta, anim);
        if (p < 0.0F) {
            return;
        }
        float snap = (float) Math.sin(p * Math.PI);
        if (anim[0] == Hockey.ANIM_SLAP_FOLLOW) {
            matrices.translate(-0.18F * mirror * snap, -0.08F * snap, -0.24F * snap);
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-54.0F * snap));
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(26.0F * mirror * snap));
        } else if (anim[0] == Hockey.ANIM_WRIST_FOLLOW) {
            matrices.translate(-0.10F * mirror * snap, 0.02F * snap, -0.18F * snap);
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-28.0F * snap));
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(16.0F * mirror * snap));
        } else if (anim[0] == Hockey.ANIM_DEKE_LEFT || anim[0] == Hockey.ANIM_DEKE_RIGHT) {
            float dir = anim[0] == Hockey.ANIM_DEKE_RIGHT ? 1.0F : -1.0F;
            matrices.translate(0.24F * dir * snap, -0.04F * snap, -0.08F * snap);
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-34.0F * dir * snap));
        } else if (anim[0] == Hockey.ANIM_POKE_LUNGE) {
            matrices.translate(0.0F, -0.06F * snap, -0.34F * snap);
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-24.0F * snap));
        }
    }

    public static void applyThirdPersonStick(MatrixStack matrices, AbstractClientPlayerEntity player,
                                             boolean leftHanded, float tickDelta) {
        MinecraftClient mc = MinecraftClient.getInstance();
        long now = mc.world != null ? mc.world.getTime() : 0L;
        if (mc.player == player && HockeyClient.isSlapshotWindup()) {
            float r = HockeyClient.chargeRatio();
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(35.0F * r));
            return;
        }
        byte[] anim = new byte[1];
        float p = activeProgress(player.getId(), now, tickDelta, anim);
        if (p >= 0.0F) {
            float snap = (float) Math.sin(p * Math.PI);
            if (anim[0] == Hockey.ANIM_POKE_LUNGE) {
                matrices.translate(0.0F, 0.0F, -0.22F * snap);
            } else if (anim[0] == Hockey.ANIM_SLAP_FOLLOW) {
                matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-42.0F * snap));
            }
        }
    }

    public static boolean applyPlayerPose(AbstractClientPlayerEntity player, PlayerEntityModel<?> model, float tickDelta) {
        if (player == null || !(player.getMainHandStack().getItem() instanceof HockeyStickItem)) {
            return false;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        long now = mc.world != null ? mc.world.getTime() : 0L;
        byte[] anim = new byte[1];
        float p = activeProgress(player.getId(), now, tickDelta, anim);
        boolean chargingSlap = mc.player == player && HockeyClient.isSlapshotWindup();
        if (p < 0.0F && !chargingSlap) {
            // Subtle two-hand athletic carry posture
            model.rightArm.pitch = -0.58F;
            model.rightArm.yaw = -0.18F;
            model.leftArm.pitch = -0.52F;
            model.leftArm.yaw = 0.42F;
            return true;
        }
        if (chargingSlap) {
            float r = HockeyClient.chargeRatio();
            model.rightArm.pitch = -0.58F - 1.35F * r;
            model.rightArm.yaw = -0.35F * r;
            model.leftArm.pitch = -0.78F - 0.65F * r;
            model.leftArm.yaw = 0.55F;
            return true;
        }
        float snap = (float) Math.sin(p * Math.PI);
        if (anim[0] == Hockey.ANIM_SLAP_FOLLOW) {
            model.rightArm.pitch = -1.65F + 1.30F * p;
            model.leftArm.pitch = -1.25F + 0.90F * p;
            model.body.yaw = -0.38F * snap;
        } else if (anim[0] == Hockey.ANIM_WRIST_FOLLOW) {
            model.rightArm.pitch = -0.68F - 0.25F * snap;
            model.leftArm.pitch = -0.62F - 0.18F * snap;
            model.body.yaw = -0.22F * snap;
        } else if (anim[0] == Hockey.ANIM_DEKE_LEFT || anim[0] == Hockey.ANIM_DEKE_RIGHT) {
            float dir = anim[0] == Hockey.ANIM_DEKE_RIGHT ? 1.0F : -1.0F;
            model.rightArm.yaw = -0.45F * dir * snap;
            model.leftArm.yaw = 0.45F * (1.0F - dir * 0.5F) * snap;
            model.body.yaw = 0.25F * dir * snap;
        } else if (anim[0] == Hockey.ANIM_POKE_LUNGE) {
            model.rightArm.pitch = -1.32F * snap - 0.25F;
            model.leftArm.pitch = -0.25F;
            model.body.pitch = 0.22F * snap;
        }
        return true;
    }
}
