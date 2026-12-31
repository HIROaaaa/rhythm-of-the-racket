package io.github.hiroaaaa.ballsports.whacamole.client;

import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.core.client.EntityAnimCache;
import io.github.hiroaaaa.ballsports.whacamole.WhacAMoleMachineBlock;
import io.github.hiroaaaa.ballsports.whacamole.core.MaidActionState;
import io.github.hiroaaaa.ballsports.whacamole.core.WhacAMoleGeometry;
import io.github.hiroaaaa.ballsports.whacamole.item.ToyHammerItem;
import net.minecraft.block.BlockState;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.state.property.Properties;
import net.minecraft.util.Arm;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client-side animation sampler for:
 * 1) Player first-person and third-person high-raise overhead Toy Hammer smash;
 * 2) Six expressive Touhou Little Maid pose states driven in both Bedrock & GeckoLib models:
 *    READY, SMASH, FEVER_RUSH, CHEER, BOMBED_DIZZY, MISS_POUT.
 */
public final class WhacAMoleClientAnimator {
    private static final long PLAYER_SWING_NANOS = 280_000_000L; // snappy overhead smash

    private static final class MaidAnimEntry {
        MaidActionState state = MaidActionState.NONE;
        int targetHole = -1;
        BlockPos machinePos;
        long startNanos;
        long expireNanos;
    }

    private static final Map<Integer, MaidAnimEntry> MAID_ANIMS = new ConcurrentHashMap<Integer, MaidAnimEntry>();
    private static final Map<UUID, Long> PLAYER_SWINGS = new ConcurrentHashMap<UUID, Long>();

    private WhacAMoleClientAnimator() {
    }

    public static void clear() {
        MAID_ANIMS.clear();
        PLAYER_SWINGS.clear();
    }

    public static void triggerPlayerSwing(UUID playerId) {
        if (playerId != null) {
            PLAYER_SWINGS.put(playerId, Long.valueOf(System.nanoTime()));
        }
    }

    public static float playerSwingProgress(UUID playerId) {
        if (playerId == null) {
            return -1.0F;
        }
        Long start = PLAYER_SWINGS.get(playerId);
        if (start == null) {
            return -1.0F;
        }
        long elapsed = System.nanoTime() - start.longValue();
        if (elapsed < 0L || elapsed > PLAYER_SWING_NANOS) {
            PLAYER_SWINGS.remove(playerId);
            return -1.0F;
        }
        return (float) elapsed / (float) PLAYER_SWING_NANOS;
    }

    public static void applyMaidPacket(int entityId, int actionId, int targetHole,
                                       int durationTicks, BlockPos machinePos) {
        MaidActionState st = MaidActionState.byId(actionId);
        if (st == MaidActionState.NONE) {
            MAID_ANIMS.remove(Integer.valueOf(entityId));
            return;
        }
        long now = System.nanoTime();
        MaidAnimEntry entry = MAID_ANIMS.computeIfAbsent(Integer.valueOf(entityId), k -> new MaidAnimEntry());
        boolean sameState = entry.state == st && now <= entry.expireNanos;
        entry.state = st;
        entry.targetHole = targetHole;
        entry.machinePos = machinePos;
        if (!sameState) {
            entry.startNanos = now;
        }
        long durMs = durationTicks > 0 ? durationTicks * 50L : (st == MaidActionState.READY ? 1200L : 600L);
        entry.expireNanos = now + durMs * 1_000_000L;
    }

    /**
     * First-person dramatic raised overhead slam + bouncy rubber rebound for Toy Hammer.
     */
    public static void applyFirstPersonHammer(MatrixStack matrices, PlayerEntity player, boolean leftHanded) {
        float p = playerSwingProgress(player.getUuid());
        if (p < 0.0F) {
            return;
        }
        float sign = leftHanded ? -1.0F : 1.0F;
        float pitchDeg;
        float yLift;
        float zPush;
        if (p < 0.25F) {
            // Quick high raise windup
            float k = smoothstep(p / 0.25F);
            pitchDeg = 46.0F * k;
            yLift = 0.20F * k;
            zPush = 0.06F * k;
        } else if (p < 0.50F) {
            // Snap downward cleave
            float k = (p - 0.25F) / 0.25F;
            float snap = k * k;
            pitchDeg = 46.0F - 134.0F * snap;
            yLift = 0.20F - 0.42F * snap;
            zPush = 0.06F - 0.24F * snap;
        } else if (p < 0.68F) {
            // Brief hit-stop bounce rebound
            float k = (p - 0.50F) / 0.18F;
            float rebound = (float) Math.sin(k * Math.PI) * 14.0F;
            pitchDeg = -88.0F + rebound;
            yLift = -0.22F + 0.05F * k;
            zPush = -0.18F + 0.04F * k;
        } else {
            // Smooth return to idle grip
            float k = smoothstep((p - 0.68F) / 0.32F);
            pitchDeg = -88.0F * (1.0F - k);
            yLift = -0.22F * (1.0F - k);
            zPush = -0.18F * (1.0F - k);
        }
        matrices.translate(0.04F * sign, yLift, zPush);
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(pitchDeg));
    }

    /**
     * Player third-person arm/body smash pose when holding and swinging a Toy Hammer.
     */
    public static boolean posePlayer(PlayerEntity player, PlayerEntityModel<?> model, float tickDelta) {
        if (model == null) return false;
        EntityAnimCache.BonePose pose = samplePlayer(player);
        if (pose == null) return false;
        if (player.getMainArm() == Arm.LEFT) {
            model.leftArm.pitch = pose.leftArmRotX;
            model.leftArm.yaw = 0;
        } else {
            model.rightArm.pitch = pose.rightArmRotX;
            model.rightArm.yaw = 0;
        }
        model.body.pitch = pose.bodyRotX;
        return true;
    }

    public static EntityAnimCache.BonePose samplePlayer(PlayerEntity player) {
        if (player == null) {
            return null;
        }
        boolean holdingHammer = ToyHammerItem.isToyHammer(player.getMainHandStack());
        if (!holdingHammer) {
            return null;
        }
        float p = playerSwingProgress(player.getUuid());
        if (p < 0.0F) {
            return null;
        }
        float deg = (float) (Math.PI / 180.0);
        float armX;
        float bodyX;
        if (p < 0.25F) {
            float k = smoothstep(p / 0.25F);
            armX = -152.0F * k * deg;
            bodyX = -10.0F * k * deg;
        } else if (p < 0.50F) {
            float k = (p - 0.25F) / 0.25F;
            armX = (-152.0F + 128.0F * (k * k)) * deg;
            bodyX = (-10.0F + 28.0F * (k * k)) * deg;
        } else {
            float k = smoothstep((p - 0.50F) / 0.50F);
            armX = -24.0F * (1.0F - k) * deg;
            bodyX = 18.0F * (1.0F - k) * deg;
        }
        EntityAnimCache.BonePose pose = new EntityAnimCache.BonePose();
        if (player.getMainArm() == Arm.LEFT) pose.leftArmRotX = armX;
        else pose.rightArmRotX = armX;
        pose.bodyRotX = bodyX;
        return pose;
    }

    /**
     * Samples the active expressive Whac-A-Mole pose for Touhou Little Maid models.
     * Returns null when the maid is not currently performing a Whac-A-Mole animation.
     */
    public static EntityAnimCache.BonePose sampleMaid(LivingEntity entity) {
        if (entity == null) {
            return null;
        }
        MaidAnimEntry e = MAID_ANIMS.get(Integer.valueOf(entity.getId()));
        if (e == null) {
            return null;
        }
        long now = System.nanoTime();
        if (now > e.expireNanos) {
            MAID_ANIMS.remove(Integer.valueOf(entity.getId()));
            return null;
        }
        double sec = Math.max(0.0, (now - e.startNanos) * 1.0e-9);
        float durSec = Math.max(0.08F, (e.expireNanos - e.startNanos) * 1.0e-9F);
        float p = MathHelper.clamp((float) sec / durSec, 0.0F, 1.0F);
        float deg = (float) (Math.PI / 180.0);

        EntityAnimCache.BonePose out = new EntityAnimCache.BonePose();
        out.swingActive = true;

        switch (e.state) {
            case READY: {
                // Crouched attentive stance, hammer held high with gentle side sway, eyes tracking target hole.
                float sway = (float) Math.sin(sec * 5.2);
                out.bodyRotX = 14.0F * deg;
                out.bodyRotY = 6.0F * sway * deg;
                out.rightArmRotX = (-122.0F + 6.0F * sway) * deg;
                out.rightArmRotY = 10.0F * sway * deg;
                out.rightArmRotZ = 14.0F * deg;
                out.rightForeArmRotX = -32.0F * deg;
                out.leftArmRotX = -38.0F * deg;
                out.leftArmRotZ = -18.0F * deg;
                applyMaidHeadTrack(entity, e, out, 18.0F * deg);
                break;
            }
            case SMASH: {
                // Exaggerated overhead raise -> rapid downward cleave with hit-stop hold!
                float armX;
                float bodyX;
                float foreX;
                if (p < 0.24F) {
                    float k = smoothstep(p / 0.24F);
                    armX = -172.0F * k;
                    bodyX = -12.0F * k;
                    foreX = -46.0F * k;
                } else if (p < 0.42F) {
                    float k = (p - 0.24F) / 0.18F;
                    float slam = k * k;
                    armX = -172.0F + 148.0F * slam;
                    bodyX = -12.0F + 38.0F * slam;
                    foreX = -46.0F + 34.0F * slam;
                } else if (p < 0.62F) {
                    // Hit-stop impact pause!
                    armX = -24.0F;
                    bodyX = 26.0F;
                    foreX = -12.0F;
                } else {
                    float k = smoothstep((p - 0.62F) / 0.38F);
                    armX = -24.0F + (-102.0F) * k;
                    bodyX = 26.0F - 12.0F * k;
                    foreX = -12.0F - 20.0F * k;
                }
                out.rightArmRotX = armX * deg;
                out.rightArmRotZ = 10.0F * deg;
                out.rightForeArmRotX = foreX * deg;
                out.leftArmRotX = -34.0F * deg;
                out.leftArmRotZ = -22.0F * deg;
                out.bodyRotX = bodyX * deg;
                applyMaidHeadTrack(entity, e, out, 20.0F * deg);
                break;
            }
            case FEVER_RUSH: {
                // Rapid high-tempo alternating hammer flurry + excited hop bob!
                float wave = (float) Math.sin(sec * 22.0);
                float bounce = (float) Math.abs(Math.sin(sec * 11.0));
                out.rightArmRotX = (-98.0F - 64.0F * wave) * deg;
                out.rightArmRotZ = (14.0F + 10.0F * wave) * deg;
                out.rightForeArmRotX = (-26.0F - 22.0F * Math.max(0.0F, wave)) * deg;
                out.leftArmRotX = (-68.0F + 44.0F * wave) * deg;
                out.leftArmRotZ = -22.0F * deg;
                out.bodyRotX = (14.0F + 8.0F * bounce) * deg;
                out.bodyRotY = 10.0F * wave * deg;
                applyMaidHeadTrack(entity, e, out, 16.0F * deg);
                break;
            }
            case CHEER: {
                // High-held victory hammer salute, joyful jumping & twirl!
                out.celebrateActive = true;
                float bounce = (float) Math.abs(Math.sin(sec * 8.0));
                float wave = (float) Math.sin(sec * 9.5);
                out.rightArmRotX = (-162.0F + 10.0F * bounce) * deg;
                out.rightArmRotY = 8.0F * deg;
                out.rightArmRotZ = (-18.0F - 10.0F * wave) * deg;
                out.leftArmRotX = (-150.0F + 12.0F * bounce) * deg;
                out.leftArmRotZ = (26.0F - 10.0F * wave) * deg;
                out.bodyRotX = -8.0F * bounce * deg;
                out.bodyRotY = (float) Math.sin(sec * 6.0) * 28.0F * deg;
                out.bodyRotZ = 4.0F * wave * deg;
                break;
            }
            case BOMBED_DIZZY: {
                // Staggers back, both hands clutching head shaking side-to-side (0.6s dizzy stun!).
                float shake = (float) Math.sin(sec * 26.0);
                float envelope = 1.0F - smoothstep(Math.max(0.0F, (p - 0.75F) / 0.25F));
                out.bodyRotX = -18.0F * envelope * deg;
                out.bodyRotZ = 9.0F * shake * envelope * deg;
                out.rightArmRotX = -132.0F * envelope * deg;
                out.rightArmRotY = -28.0F * envelope * deg;
                out.rightArmRotZ = -18.0F * envelope * deg;
                out.rightForeArmRotX = -72.0F * envelope * deg;
                out.leftArmRotX = -132.0F * envelope * deg;
                out.leftArmRotY = 28.0F * envelope * deg;
                out.leftArmRotZ = 18.0F * envelope * deg;
                out.leftForeArmRotX = -72.0F * envelope * deg;
                out.hasHeadOverride = true;
                out.headWorldRotX = -8.0F * envelope * deg;
                out.headWorldRotY = 24.0F * shake * envelope * deg;
                break;
            }
            case MISS_POUT: {
                // Cute annoyed wrist-shake & stomp twist.
                float wiggle = (float) Math.sin(sec * 16.0);
                float fade = 1.0F - smoothstep(Math.max(0.0F, (p - 0.65F) / 0.35F));
                out.rightArmRotX = (-42.0F + 16.0F * wiggle) * fade * deg;
                out.rightArmRotZ = (28.0F + 10.0F * wiggle) * fade * deg;
                out.leftArmRotX = -32.0F * fade * deg;
                out.leftArmRotZ = -28.0F * fade * deg;
                out.bodyRotY = 18.0F * wiggle * fade * deg;
                out.bodyRotX = 8.0F * fade * deg;
                out.hasHeadOverride = true;
                out.headWorldRotX = 14.0F * fade * deg;
                out.headWorldRotY = -14.0F * wiggle * fade * deg;
                break;
            }
            default:
                return null;
        }
        return out;
    }

    private static void applyMaidHeadTrack(LivingEntity maid, MaidAnimEntry e,
                                           EntityAnimCache.BonePose out, float basePitchRad) {
        out.hasHeadOverride = true;
        out.headWorldRotX = basePitchRad;
        out.headWorldRotY = 0.0F;
        if (e.machinePos == null || e.targetHole < 0 || e.targetHole >= 9 || maid.getWorld() == null) {
            return;
        }
        BlockState st = LoadedBlocks.stateOrAir(maid.getWorld(), e.machinePos);
        if (!st.contains(Properties.HORIZONTAL_FACING)) {
            return;
        }
        int yawDeg = WhacAMoleMachineBlock.facingToYawDegrees(st.get(Properties.HORIZONTAL_FACING));
        double[] off = WhacAMoleGeometry.localToWorldOffset(
                WhacAMoleGeometry.holeLocalX(e.targetHole),
                WhacAMoleGeometry.holeLocalZ(e.targetHole),
                yawDeg);
        double tx = e.machinePos.getX() + off[0];
        double ty = e.machinePos.getY() + WhacAMoleGeometry.DECK_Y + 0.14;
        double tz = e.machinePos.getZ() + off[1];
        double dx = tx - maid.getX();
        double dy = ty - (maid.getY() + maid.getEyeHeight(maid.getPose()));
        double dz = tz - maid.getZ();
        double horiz = Math.max(0.15, Math.hypot(dx, dz));
        float worldYaw = (float) (Math.atan2(-dx, dz) * (180.0 / Math.PI));
        float relYaw = MathHelper.wrapDegrees(worldYaw - maid.bodyYaw);
        relYaw = MathHelper.clamp(relYaw, -42.0F, 42.0F);
        float pitch = (float) -Math.atan2(dy, horiz);
        out.headWorldRotX = MathHelper.clamp(pitch, -0.35F, 0.72F);
        out.headWorldRotY = relYaw * (float) (Math.PI / 180.0);
    }

    private static float smoothstep(float t) {
        float c = MathHelper.clamp(t, 0.0F, 1.0F);
        return c * c * (3.0F - 2.0F * c);
    }
}
