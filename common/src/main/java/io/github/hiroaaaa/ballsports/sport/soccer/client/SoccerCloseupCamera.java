package io.github.hiroaaaa.ballsports.sport.soccer.client;

import io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings;
import io.github.hiroaaaa.ballsports.sport.soccer.entity.SoccerBallEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.BlockView;
import net.minecraft.world.RaycastContext;

/**
 * Guaranteed-goal cinematic closeup camera controller.
 * - Activates only when SoccerGoalPredictor confirmed a guaranteed goal and client toggle is enabled
 * - Short, crisp framing (15..22 ticks, strictly <= predictedGoalTicks) easing smoothly from vanilla view
 *   to a low-angle front-side shooter closeup, subtly panning toward the goal corner, then easing back
 * - Block raycast collision clipping + mirror-side fallback prevents turf/post/wall clipping
 * - Auto-cancels smoothly on unexpected mid-flight deflection and hard-resets instantly on ESC/screen/disconnect/world-change
 */
public final class SoccerCloseupCamera {
    public static final int MIN_PREFERRED_DURATION_TICKS = 16;
    public static final int MAX_DURATION_TICKS = 24;
    public static final double MAX_VIEWER_RANGE = 48.0;
    public static final double DEVIATION_MIN_COS = 0.25;
    public static final double DEVIATION_MIN_SPEED_RATIO = 0.20;
    public static final double DEVIATION_GRACE_TICKS = 4.0;
    public static final double EARLY_EXIT_BLEND_TICKS = 5.0;
    public static final double MIN_HOLD_BEFORE_GOAL_EXIT = 10.0;

    /** Immutable evaluated camera override returned to CameraMixin. */
    public static final class CameraOverride {
        public final double x;
        public final double y;
        public final double z;
        public final float yaw;
        public final float pitch;
        public final boolean forceThirdPerson;

        public CameraOverride(double x, double y, double z, float yaw, float pitch, boolean forceThirdPerson) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.pitch = pitch;
            this.forceThirdPerson = forceThirdPerson;
        }
    }

    /** Pure Java 8 lifecycle & deviation-guard state machine (unit-testable without MC client). */
    public static final class State {
        private boolean active;
        private int shooterEntityId = -1;
        private int ballEntityId = -1;
        private byte kickActionId;
        private double startTick;
        private int durationTicks;
        private int predictedGoalTicks;
        private double impactX;
        private double impactY;
        private double impactZ;
        private double initVelX;
        private double initVelY;
        private double initVelZ;
        private double initSpeed;
        private int sideSign = 1;
        private boolean sideLocked;
        private boolean earlyExiting;
        private double earlyExitStartTick;
        private double earlyExitBaseBlend;

        public static int computeDurationTicks(int predictedGoalTicks) {
            int safePred = Math.max(1, predictedGoalTicks);
            return Math.max(MIN_PREFERRED_DURATION_TICKS, Math.min(MAX_DURATION_TICKS, safePred + 4));
        }

        public boolean isActive() {
            return active;
        }

        public boolean isEarlyExiting() {
            return active && earlyExiting;
        }

        public int shooterEntityId() {
            return shooterEntityId;
        }

        public int ballEntityId() {
            return ballEntityId;
        }

        public byte kickActionId() {
            return kickActionId;
        }

        public int durationTicks() {
            return durationTicks;
        }

        public int predictedGoalTicks() {
            return predictedGoalTicks;
        }

        public void trigger(int shooterEntityId, int ballEntityId, byte kickActionId,
                            int predictedGoalTicks,
                            double impactX, double impactY, double impactZ,
                            double velX, double velY, double velZ,
                            double nowTick) {
            if (predictedGoalTicks <= 0) {
                return;
            }
            this.active = true;
            this.shooterEntityId = shooterEntityId;
            this.ballEntityId = ballEntityId;
            this.kickActionId = kickActionId;
            this.startTick = nowTick;
            this.predictedGoalTicks = predictedGoalTicks;
            this.durationTicks = computeDurationTicks(predictedGoalTicks);
            this.impactX = impactX;
            this.impactY = impactY;
            this.impactZ = impactZ;
            this.initVelX = velX;
            this.initVelY = velY;
            this.initVelZ = velZ;
            this.initSpeed = Math.sqrt(velX * velX + velY * velY + velZ * velZ);
            this.sideSign = 1;
            this.sideLocked = false;
            this.earlyExiting = false;
            this.earlyExitStartTick = 0.0;
            this.earlyExitBaseBlend = 0.0;
        }

        public void reset() {
            this.active = false;
            this.shooterEntityId = -1;
            this.ballEntityId = -1;
            this.kickActionId = 0;
            this.startTick = 0.0;
            this.durationTicks = 0;
            this.predictedGoalTicks = 0;
            this.initSpeed = 0.0;
            this.sideSign = 1;
            this.sideLocked = false;
            this.earlyExiting = false;
            this.earlyExitStartTick = 0.0;
            this.earlyExitBaseBlend = 0.0;
        }

        /**
         * Monitors live ball velocity during flight; if external interference causes an unexpected
         * sharp direction or speed collapse before the goal line, triggers a smooth early exit.
         */
        public boolean checkVelocityDeviation(double curVx, double curVy, double curVz, double nowTick) {
            if (!active || earlyExiting || initSpeed < 1.0) {
                return false;
            }
            double elapsed = nowTick - startTick;
            // Skip early packet-sync ticks and post-goal net deceleration window.
            if (elapsed < DEVIATION_GRACE_TICKS || elapsed >= predictedGoalTicks - 1.0 || elapsed >= durationTicks - 2.0) {
                return false;
            }
            double curSpd = Math.sqrt(curVx * curVx + curVy * curVy + curVz * curVz);
            if (curSpd < initSpeed * DEVIATION_MIN_SPEED_RATIO) {
                beginEarlyExit(nowTick);
                return true;
            }
            double initH = Math.hypot(initVelX, initVelZ);
            double curH = Math.hypot(curVx, curVz);
            if (initH > 1.0 && curH > 1.0) {
                double cosH = (initVelX * curVx + initVelZ * curVz) / (initH * curH);
                if (cosH < DEVIATION_MIN_COS) {
                    beginEarlyExit(nowTick);
                    return true;
                }
            }
            return false;
        }

        public double elapsedTicks(double nowTick) {
            return active ? Math.max(0.0, nowTick - startTick) : 0.0;
        }

        public void beginEarlyExit(double nowTick) {
            if (!active || earlyExiting) {
                return;
            }
            this.earlyExitBaseBlend = rawBlend(nowTick);
            this.earlyExiting = true;
            this.earlyExitStartTick = nowTick;
        }

        public double sampleBlend(double nowTick) {
            if (!active) {
                return 0.0;
            }
            if (earlyExiting) {
                double t = (nowTick - earlyExitStartTick) / EARLY_EXIT_BLEND_TICKS;
                if (t >= 1.0 || earlyExitBaseBlend <= 1.0e-4) {
                    reset();
                    return 0.0;
                }
                return earlyExitBaseBlend * (1.0 - smoothstep(t));
            }
            double elapsed = nowTick - startTick;
            if (elapsed < -40.0 || elapsed >= durationTicks) {
                reset();
                return 0.0;
            }
            return rawBlend(nowTick);
        }

        private double rawBlend(double nowTick) {
            if (!active || durationTicks <= 0) {
                return 0.0;
            }
            double elapsed = Math.max(0.0, nowTick - startTick);
            double p = clamp01(elapsed / durationTicks);
            if (p < 0.24) {
                return smoothstep(p / 0.24);
            }
            if (p <= 0.72) {
                return 1.0;
            }
            return 1.0 - smoothstep((p - 0.72) / 0.28);
        }

        public double samplePanProgress(double nowTick) {
            if (!active || durationTicks <= 0) {
                return 0.0;
            }
            double elapsed = Math.max(0.0, nowTick - startTick);
            double p = clamp01(elapsed / durationTicks);
            if (p <= 0.18) {
                return 0.0;
            }
            return smoothstep(clamp01((p - 0.18) / 0.62));
        }

        private static double clamp01(double v) {
            return v < 0.0 ? 0.0 : (v > 1.0 ? 1.0 : v);
        }

        private static double smoothstep(double t) {
            double c = clamp01(t);
            return c * c * (3.0 - 2.0 * c);
        }
    }

    private static final State STATE = new State();

    private SoccerCloseupCamera() {
    }

    public static boolean isActive() {
        return STATE.isActive();
    }

    public static void reset() {
        STATE.reset();
    }

    /** Gentle broadcast-style Dutch angle (<= 1.8 deg) for NeoForge ViewportEvent.ComputeCameraAngles. */
    public static float subtleRollDeg(float tickDelta) {
        if (!STATE.isActive()) {
            return 0.0F;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.world == null || mc.currentScreen != null
                || !BallSportsClientSettings.isSoccerGoalCloseupEnabled()) {
            return 0.0F;
        }
        double blend = STATE.sampleBlend(mc.world.getTime() + tickDelta);
        return (float) (STATE.sideSign * 1.8 * blend);
    }

    public static void onServerCloseup(MinecraftClient mc,
                                       int shooterEntityId, int ballEntityId, byte kickActionId,
                                       int predictedGoalTicks,
                                       double impactX, double impactY, double impactZ,
                                       double velX, double velY, double velZ) {
        if (mc == null || mc.world == null || mc.player == null || mc.currentScreen != null) {
            return;
        }
        if (!BallSportsClientSettings.isSoccerGoalCloseupEnabled()) {
            return;
        }
        Entity shooter = mc.world.getEntityById(shooterEntityId);
        Entity ballEnt = mc.world.getEntityById(ballEntityId);
        if (shooter == null && ballEnt == null) {
            return;
        }
        Vec3d refPos = shooter != null ? shooter.getPos() : ballEnt.getPos();
        if (mc.player.squaredDistanceTo(refPos) > MAX_VIEWER_RANGE * MAX_VIEWER_RANGE) {
            return;
        }
        double nowTick = mc.world.getTime();
        STATE.trigger(shooterEntityId, ballEntityId, kickActionId, predictedGoalTicks,
                impactX, impactY, impactZ, velX, velY, velZ, nowTick);
        // Ensure the shooter's dramatic finisher pose immediately overrides any local basic kick pose.
        SoccerAnimationState.Action finisher = SoccerAnimationState.Action.byId(kickActionId);
        if (finisher != SoccerAnimationState.Action.NONE) {
            SoccerAnimationState.trigger(shooterEntityId, finisher, 1.0F, 1, nowTick);
        }
        if (ballEnt instanceof SoccerBallEntity) {
            ((SoccerBallEntity) ballEnt).markClientCloseupShot(Math.max(STATE.durationTicks(), predictedGoalTicks + 6));
        }
    }

    public static void tick(MinecraftClient mc) {
        if (!STATE.isActive()) {
            return;
        }
        if (mc == null || mc.world == null || mc.player == null || mc.currentScreen != null
                || !BallSportsClientSettings.isSoccerGoalCloseupEnabled()) {
            STATE.reset();
            return;
        }
        double nowTick = mc.world.getTime();
        if (STATE.sampleBlend(nowTick) <= 0.0) {
            return;
        }
        Entity ballEnt = mc.world.getEntityById(STATE.ballEntityId());
        if (!(ballEnt instanceof SoccerBallEntity) || !ballEnt.isAlive()) {
            STATE.reset();
            return;
        }
        SoccerBallEntity ball = (SoccerBallEntity) ballEnt;
        if (ball.isGoalLocked()) {
            // Allow the finisher & goal-net impact pan to hold visibly before easing back cleanly.
            if (STATE.elapsedTicks(nowTick) >= MIN_HOLD_BEFORE_GOAL_EXIT) {
                STATE.beginEarlyExit(nowTick);
            }
            return;
        }
        Vec3d vel = ball.getWorldVelocityMs();
        if (STATE.checkVelocityDeviation(vel.x, vel.y, vel.z, nowTick)) {
            ball.clearClientCloseupTrail();
        }
    }

    public static CameraOverride computeCameraOverride(BlockView area, Entity focusedEntity,
                                                       Vec3d vanillaPos, float vanillaYaw, float vanillaPitch,
                                                       float tickDelta) {
        if (!STATE.isActive()) {
            return null;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.world == null || mc.player == null || mc.currentScreen != null
                || focusedEntity != mc.player
                || !BallSportsClientSettings.isSoccerGoalCloseupEnabled()) {
            STATE.reset();
            return null;
        }

        double nowTick = mc.world.getTime() + tickDelta;
        double blend = STATE.sampleBlend(nowTick);
        if (blend <= 1.0e-4) {
            return null;
        }

        Entity shooter = mc.world.getEntityById(STATE.shooterEntityId());
        Entity ballEnt = mc.world.getEntityById(STATE.ballEntityId());
        if (shooter == null && ballEnt == null) {
            STATE.reset();
            return null;
        }

        Vec3d shooterPos = shooter != null ? shooter.getLerpedPos(tickDelta) : ballEnt.getLerpedPos(tickDelta);
        double dirX = STATE.impactX - shooterPos.x;
        double dirZ = STATE.impactZ - shooterPos.z;
        double dirLen = Math.hypot(dirX, dirZ);
        if (dirLen < 1.0e-4) {
            dirX = STATE.initVelX;
            dirZ = STATE.initVelZ;
            dirLen = Math.max(1.0e-4, Math.hypot(dirX, dirZ));
        }
        double fx = dirX / dirLen;
        double fz = dirZ / dirLen;
        double rx = -fz;
        double rz = fx;

        double pan = STATE.samplePanProgress(nowTick);

        // Focus eases from shooter's kicking leg & ball launch toward the target goal corner.
        Vec3d kickFocus = new Vec3d(
                shooterPos.x + fx * 0.65,
                shooterPos.y + 0.88,
                shooterPos.z + fz * 0.65);
        Vec3d ballOrGoal = ballEnt != null
                ? ballEnt.getLerpedPos(tickDelta).add(0.0, 0.22, 0.0).lerp(
                        new Vec3d(STATE.impactX, STATE.impactY, STATE.impactZ), 0.35)
                : new Vec3d(STATE.impactX, STATE.impactY, STATE.impactZ);
        Vec3d focus = kickFocus.lerp(ballOrGoal, pan * 0.58);

        double forwardOff = 2.05 + pan * 0.45;
        double sideOff = 1.55;
        double eyeY = shooterPos.y + 0.96 + pan * 0.16;
        double minEyeY = shooterPos.y + 0.35;

        Vec3d candPlus = new Vec3d(
                shooterPos.x + fx * forwardOff + rx * sideOff,
                eyeY,
                shooterPos.z + fz * forwardOff + rz * sideOff);
        Vec3d candMinus = new Vec3d(
                shooterPos.x + fx * forwardOff - rx * sideOff,
                eyeY,
                shooterPos.z + fz * forwardOff - rz * sideOff);

        if (!STATE.sideLocked && area != null) {
            boolean plusClear = isSightClear(area, focusedEntity, focus, candPlus);
            boolean minusClear = isSightClear(area, focusedEntity, focus, candMinus);
            if (!plusClear && minusClear) {
                STATE.sideSign = -1;
            } else {
                STATE.sideSign = 1;
            }
            STATE.sideLocked = true;
        }

        Vec3d chosenEye = STATE.sideSign >= 0 ? candPlus : candMinus;
        if (area != null) {
            chosenEye = clipAgainstBlocks(area, focusedEntity, focus, chosenEye, minEyeY);
        }

        Vec3d viewRay = chosenEye.subtract(focus);
        float targetYaw = (float) Math.toDegrees(Math.atan2(viewRay.x, -viewRay.z));
        float targetPitch = (float) Math.toDegrees(Math.atan2(viewRay.y, Math.max(1.0e-4, viewRay.horizontalLength())));

        double outX = vanillaPos.x + (chosenEye.x - vanillaPos.x) * blend;
        double outY = vanillaPos.y + (chosenEye.y - vanillaPos.y) * blend;
        double outZ = vanillaPos.z + (chosenEye.z - vanillaPos.z) * blend;
        float outYaw = vanillaYaw + MathHelper.wrapDegrees(targetYaw - vanillaYaw) * (float) blend;
        float outPitch = vanillaPitch + (targetPitch - vanillaPitch) * (float) blend;

        return new CameraOverride(outX, outY, outZ, outYaw, outPitch, blend > 0.005);
    }

    private static boolean isSightClear(BlockView area, Entity focusedEntity, Vec3d focus, Vec3d eye) {
        BlockHitResult hit = area.raycast(new RaycastContext(
                focus, eye, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, focusedEntity));
        return hit.getType() == HitResult.Type.MISS;
    }

    private static Vec3d clipAgainstBlocks(BlockView area, Entity focusedEntity,
                                           Vec3d focus, Vec3d eye, double minY) {
        BlockHitResult hit = area.raycast(new RaycastContext(
                focus, eye, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, focusedEntity));
        Vec3d result = eye;
        if (hit.getType() == HitResult.Type.BLOCK) {
            Vec3d hitPos = hit.getPos();
            Vec3d fromFocus = hitPos.subtract(focus);
            double dist = fromFocus.length();
            if (dist > 0.30) {
                double pulled = Math.max(0.55, dist - 0.24);
                result = focus.add(fromFocus.multiply(pulled / dist));
            } else {
                result = focus.add(0.0, 0.45, 0.0);
            }
        }
        if (result.y < minY) {
            result = new Vec3d(result.x, minY, result.z);
        }
        return result;
    }
}
