package io.github.hiroaaaa.ballsports.sport.soccer.client;

import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.sport.soccer.Soccer;
import io.github.hiroaaaa.ballsports.sport.soccer.block.SoccerGoalNetBlockEntity;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPossessionState;
import io.github.hiroaaaa.ballsports.sport.soccer.entity.SoccerBallEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * Client-side soccer input, zero-delay charge-release kick dispatch, yaw-swipe curl detection,
 * turf-break protection, and S2C motion/net-deform reception.
 */
public final class SoccerClient {
    public static final int SHOOT_MAX_CHARGE_TICKS = 18;
    public static final int PASS_MAX_CHARGE_TICKS = 10;

    private static boolean chargingShoot;
    private static boolean chargingPass;
    private static int chargeTicks;
    private static int targetBallId = -1;
    private static int togglePresetCooldown;

    private static float prevYaw = Float.NaN;
    private static final float[] YAW_DELTAS = new float[3];
    private static int yawCursor;

    // Per-tick caches so rendering, HUD suppression, and block-break guards stay O(1) with zero per-frame entity scans.
    private static SoccerBallEntity cachedHudBall;
    private static boolean cachedActive;

    private SoccerClient() {
    }

    public static void register() {
        BallSportsServices.client().registerS2C(Soccer.MOTION_CHANNEL, buf -> {
            int entityId = buf.readVarInt();
            int revision = buf.readVarInt();
            double px = buf.readDouble();
            double py = buf.readDouble();
            double pz = buf.readDouble();
            float vx = buf.readFloat();
            float vy = buf.readFloat();
            float vz = buf.readFloat();
            float sx = buf.readFloat();
            float sy = buf.readFloat();
            float sz = buf.readFloat();
            byte mode = buf.readByte();
            int carrierId = buf.readVarInt();
            int scoreRed = buf.readVarInt();
            int scoreBlue = buf.readVarInt();
            MinecraftClient mc = MinecraftClient.getInstance();
            mc.execute(() -> {
                if (mc.world == null) return;
                Entity e = mc.world.getEntityById(entityId);
                if (e instanceof SoccerBallEntity) {
                    ((SoccerBallEntity) e).acceptClientMotion(
                            revision, new Vec3d(px, py, pz), new Vec3d(vx, vy, vz),
                            new Vec3d(sx, sy, sz), mode, carrierId, scoreRed, scoreBlue);
                }
            });
        });

        BallSportsServices.client().registerS2C(Soccer.NET_HIT_CHANNEL, buf -> {
            BlockPos goalPos = buf.readBlockPos();
            float u = buf.readFloat();
            float y = buf.readFloat();
            float w = buf.readFloat();
            float intensity = buf.readFloat();
            MinecraftClient mc = MinecraftClient.getInstance();
            mc.execute(() -> {
                if (mc.world == null || !mc.world.isChunkLoaded(goalPos)) return;
                if (LoadedBlocks.entity(mc.world, goalPos) instanceof SoccerGoalNetBlockEntity) {
                    ((SoccerGoalNetBlockEntity) LoadedBlocks.entity(mc.world, goalPos))
                            .deform().trigger(u, y, w, intensity, mc.world.getTime());
                }
            });
        });

        BallSportsServices.client().registerEndClientTick(SoccerClient::tick);
        BallSportsServices.client().registerClientDisconnect(SoccerClient::reset);
    }

    public static void reset() {
        chargingShoot = false;
        chargingPass = false;
        chargeTicks = 0;
        targetBallId = -1;
        togglePresetCooldown = 0;
        cachedHudBall = null;
        cachedActive = false;
        prevYaw = Float.NaN;
        for (int i = 0; i < YAW_DELTAS.length; i++) {
            YAW_DELTAS[i] = 0.0F;
        }
    }

    public static boolean isCharging() {
        return chargingShoot || chargingPass;
    }

    public static boolean isChargingPass() {
        return chargingPass;
    }

    public static float chargeRatio() {
        if (chargingShoot) {
            return Math.min(1.0F, chargeTicks / (float) SHOOT_MAX_CHARGE_TICKS);
        }
        if (chargingPass) {
            return Math.min(1.0F, chargeTicks / (float) PASS_MAX_CHARGE_TICKS);
        }
        return 0.0F;
    }

    /** O(1) cached lookup of the nearest soccer ball (within 26 blocks), refreshed once per client tick. */
    public static SoccerBallEntity cachedHudBall(MinecraftClient mc) {
        if (mc == null || mc.world == null || mc.player == null) {
            return null;
        }
        SoccerBallEntity ball = cachedHudBall;
        return (ball != null && ball.isAlive() && ball.getWorld() == mc.world) ? ball : null;
    }

    /** True when player is actively playing soccer (O(1) cached; prevents accidental left-click turf breaking). */
    public static boolean active(MinecraftClient mc) {
        if (mc == null || mc.player == null || mc.currentScreen != null) {
            return false;
        }
        if (chargingShoot || chargingPass) {
            return true;
        }
        if (Soccer.isSoccerItem(mc.player)) {
            return mc.player.getMainHandStack().isOf(Soccer.BALL_ITEM);
        }
        return mc.player.getMainHandStack().isEmpty() && cachedActive;
    }

    private static SoccerBallEntity kickTarget(MinecraftClient mc) {
        if (mc == null || mc.player == null) {
            return null;
        }
        SoccerBallEntity cached = cachedHudBall(mc);
        if (cached != null && cached.squaredDistanceTo(mc.player) <= 16.0) {
            return cached;
        }
        return Soccer.findNearbyBall(mc.player, 4.0);
    }

    public static boolean attack(MinecraftClient mc) {
        if (mc == null || mc.player == null || mc.currentScreen != null) {
            return false;
        }
        if (mc.player.getMainHandStack().isOf(Soccer.PITCH_BUILDER)) {
            if (togglePresetCooldown <= 0) {
                togglePresetCooldown = 6;
                final float pitch = mc.player.getPitch();
                final float yaw = mc.player.getYaw();
                BallSportsServices.PLATFORM.sendToServer(Soccer.ACTION_CHANNEL, buf -> {
                    buf.writeVarInt(-1);
                    buf.writeByte(Soccer.ACTION_TOGGLE_PITCH_PRESET);
                    buf.writeFloat(0.0F);
                    buf.writeFloat(0.0F);
                    buf.writeFloat(pitch);
                    buf.writeFloat(yaw);
                });
            }
            return true;
        }
        SoccerBallEntity ball = kickTarget(mc);
        if (ball == null) {
            // Still guard turf-breaking when inside pitch bare-handed or holding soccer ball.
            return active(mc);
        }
        if (!chargingShoot) {
            chargingShoot = true;
            chargingPass = false;
            chargeTicks = 0;
            targetBallId = ball.getId();
        }
        return true;
    }

    public static boolean use(MinecraftClient mc) {
        if (mc == null || mc.player == null || mc.currentScreen != null) {
            return false;
        }
        // Let SoccerBallItem and SoccerPitchBuilderItem run their own right-click reset/build/place actions!
        if (Soccer.isSoccerItem(mc.player)) {
            return false;
        }
        if (!mc.player.getMainHandStack().isEmpty()) {
            return false;
        }
        // Sneak + right-click directly on a ball entity must reach SoccerBallEntity.interact() to pick up free balls.
        if (mc.player.isSneaking()
                && mc.crosshairTarget instanceof net.minecraft.util.hit.EntityHitResult
                && ((net.minecraft.util.hit.EntityHitResult) mc.crosshairTarget).getEntity() instanceof SoccerBallEntity) {
            return false;
        }
        SoccerBallEntity ball = kickTarget(mc);
        if (ball != null) {
            if (!chargingPass) {
                chargingPass = true;
                chargingShoot = false;
                chargeTicks = 0;
                targetBallId = ball.getId();
            }
            return true;
        }
        // Context-sensitive bare-handed RMB away from ball during an active 3v3/5v5 match: call for pass or press!
        SoccerBallEntity hudBall = cachedHudBall(mc);
        if (hudBall != null && (hudBall.matchModeId() == 1 || hudBall.matchModeId() == 3)) {
            sendContextCall(mc, hudBall.getId());
            return true;
        }
        return false;
    }

    private static void tick(MinecraftClient mc) {
        if (togglePresetCooldown > 0) {
            togglePresetCooldown--;
        }
        if (mc == null || mc.player == null || mc.world == null || mc.currentScreen != null) {
            chargingShoot = false;
            chargingPass = false;
            chargeTicks = 0;
            cachedHudBall = null;
            cachedActive = false;
            prevYaw = Float.NaN;
            return;
        }

        SoccerBallEntity nearby = Soccer.findNearbyBall(mc.player, 26.0);
        cachedHudBall = nearby;
        if (nearby == null) {
            cachedActive = false;
        } else if (nearby.isFieldBound()) {
            cachedActive = nearby.squaredDistanceTo(mc.player) <= 18.0 * 18.0
                    && nearby.fieldSpec().isInsidePitchOrGoals(
                            mc.player.getX(), mc.player.getY(), mc.player.getZ(), 1.5);
        } else {
            // Free ball off-field: protect ground blocks only when right beside the ball so mining stays natural.
            cachedActive = nearby.squaredDistanceTo(mc.player) <= 4.5 * 4.5;
        }

        // Track crosshair yaw swipe rate solely from mouse rotation (never from A/D strafe!).
        float curYaw = mc.player.getYaw();
        if (!Float.isNaN(prevYaw)) {
            float delta = MathHelper.wrapDegrees(curYaw - prevYaw);
            YAW_DELTAS[yawCursor] = delta;
            yawCursor = (yawCursor + 1) % YAW_DELTAS.length;
        }
        prevYaw = curYaw;

        if (chargingShoot) {
            if (mc.options.attackKey.isPressed()) {
                chargeTicks = Math.min(SHOOT_MAX_CHARGE_TICKS, chargeTicks + 1);
            } else {
                sendKick(mc, SoccerPossessionState.KickAction.SHOOT, chargeRatio());
                chargingShoot = false;
                chargeTicks = 0;
                targetBallId = -1;
            }
        } else if (chargingPass) {
            if (mc.options.useKey.isPressed()) {
                chargeTicks = Math.min(PASS_MAX_CHARGE_TICKS, chargeTicks + 1);
            } else {
                sendKick(mc, SoccerPossessionState.KickAction.PASS, chargeRatio());
                chargingPass = false;
                chargeTicks = 0;
                targetBallId = -1;
            }
        }
    }

    private static float smoothedYawSwipe() {
        float sum = 0.0F;
        for (float d : YAW_DELTAS) {
            sum += d;
        }
        return sum / YAW_DELTAS.length;
    }

    private static void sendKick(MinecraftClient mc, SoccerPossessionState.KickAction action, float charge) {
        int id = targetBallId;
        if (id < 0) {
            SoccerBallEntity near = kickTarget(mc);
            if (near == null) return;
            id = near.getId();
        }
        final int ballId = id;
        final float safeCharge = Math.max(0.0F, Math.min(1.0F, charge));
        final float swipe = smoothedYawSwipe();
        final float pitch = mc.player.getPitch();
        final float yaw = mc.player.getYaw();
        BallSportsServices.PLATFORM.sendToServer(Soccer.ACTION_CHANNEL, buf -> {
            buf.writeVarInt(ballId);
            buf.writeByte(action.id);
            buf.writeFloat(safeCharge);
            buf.writeFloat(swipe);
            buf.writeFloat(pitch);
            buf.writeFloat(yaw);
        });
    }

    private static void sendContextCall(MinecraftClient mc, int ballId) {
        final float pitch = mc.player.getPitch();
        final float yaw = mc.player.getYaw();
        BallSportsServices.PLATFORM.sendToServer(Soccer.ACTION_CHANNEL, buf -> {
            buf.writeVarInt(ballId);
            buf.writeByte(Soccer.ACTION_CONTEXT_CALL);
            buf.writeFloat(0.0F);
            buf.writeFloat(0.0F);
            buf.writeFloat(pitch);
            buf.writeFloat(yaw);
        });
    }
}
