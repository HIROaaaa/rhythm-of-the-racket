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
 * Guaranteed-goal cinematic closeup camera & client visual time-dilation controller.
 * - Activates when SoccerGoalPredictor confirmed a guaranteed goal (player OR maid shot, close or long range)
 *   and the client closeup toggle is enabled.
 * - Visual slow-motion (0.34x core segment for ~19 client ticks, smoothly ramping back to 1.0x) drives the
 *   camera pan, skeletal animations (player + maid + diving GK), and local visual ball trajectory/trail
 *   strictly client-side without touching ServerTickRateManager or affecting other players.
 * - Block raycast collision clipping + mirror-side fallback prevents turf/post/wall clipping.
 * - Auto-cancels smoothly on unexpected mid-flight deflection before goal lock and hard-resets instantly
 *   on ESC / screen open / setting disabled / disconnect / world change.
 */
public final class SoccerCloseupCamera {
    public static final int MIN_PREFERRED_DURATION_TICKS = 16;
    public static final int MAX_DURATION_TICKS = 24;
    public static final int SLOWMO_MIN_DURATION_TICKS = 36;
    public static final int SLOWMO_MAX_DURATION_TICKS = 46;
    public static final int DEFAULT_SLOWMO_CORE_TICKS = 34;
    public static final int DEFAULT_SLOWMO_RAMP_TICKS = 7;
    public static final double SLOWMO_CORE_TIME_SCALE = 0.24;
    public static final double SLOWMO_ENTRY_RAMP_TICKS = 1.5;
    public static final double SLOWMO_EXIT_RAMP_TICKS = 7.0;
    public static final double MAX_VIEWER_RANGE = 48.0;
    public static final double DEVIATION_MIN_COS = 0.25;
    public static final double DEVIATION_MIN_SPEED_RATIO = 0.20;
    public static final double DEVIATION_GRACE_TICKS = 4.0;
    public static final double EARLY_EXIT_BLEND_TICKS = 5.0;
    public static final double MIN_HOLD_BEFORE_GOAL_EXIT = 10.0;
    public static final double MIN_HOLD_BEFORE_GOAL_EXIT_SLOWMO = 28.0;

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

    /** Pure Java 8 lifecycle, slow-motion time-dilation, & deviation-guard state machine. */
    public static final class State {
        private boolean active;
        private boolean slowMoEnabled;
        private int shooterEntityId = -1;
        private int ballEntityId = -1;
        private byte kickActionId;
        private double startTick;
        private int durationTicks;
        private int predictedGoalTicks;
        private double slowMoCoreEndTicks;
        private double slowMoCoreScale = SLOWMO_CORE_TIME_SCALE;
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
            return computeDurationTicks(predictedGoalTicks, false);
        }

        public static int computeDurationTicks(int predictedGoalTicks, boolean slowMo) {
            int safePred = Math.max(1, predictedGoalTicks);
            if (slowMo) {
                return Math.max(SLOWMO_MIN_DURATION_TICKS, Math.min(SLOWMO_MAX_DURATION_TICKS,
                        DEFAULT_SLOWMO_CORE_TICKS + DEFAULT_SLOWMO_RAMP_TICKS));
            }
            return Math.max(MIN_PREFERRED_DURATION_TICKS, Math.min(MAX_DURATION_TICKS, safePred + 4));
        }

        public boolean isActive() {
            return active;
        }

        public boolean isSlowMoEnabled() {
            return active && slowMoEnabled;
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

        public double slowMoCoreEndTicks() {
            return slowMoCoreEndTicks;
        }

        public double slowMoCoreScale() {
            return slowMoCoreScale;
        }

        public void trigger(int shooterEntityId, int ballEntityId, byte kickActionId,
                            int predictedGoalTicks,
                            double impactX, double impactY, double impactZ,
                            double velX, double velY, double velZ,
                            double nowTick) {
            trigger(shooterEntityId, ballEntityId, kickActionId, predictedGoalTicks,
                    impactX, impactY, impactZ, velX, velY, velZ, nowTick, false);
        }

        public void trigger(int shooterEntityId, int ballEntityId, byte kickActionId,
                            int predictedGoalTicks,
                            double impactX, double impactY, double impactZ,
                            double velX, double velY, double velZ,
                            double nowTick, boolean slowMo) {
            trigger(shooterEntityId, ballEntityId, kickActionId, predictedGoalTicks,
                    impactX, impactY, impactZ, velX, velY, velZ, nowTick, slowMo,
                    DEFAULT_SLOWMO_CORE_TICKS, DEFAULT_SLOWMO_RAMP_TICKS, SLOWMO_CORE_TIME_SCALE);
        }

        public void trigger(int shooterEntityId, int ballEntityId, byte kickActionId,
                            int predictedGoalTicks,
                            double impactX, double impactY, double impactZ,
                            double velX, double velY, double velZ,
                            double nowTick, boolean slowMo,
                            int slowMoCoreTicks, int slowMoRampTicks, double coreScale) {
            if (predictedGoalTicks <= 0) {
                return;
            }
            this.active = true;
            this.slowMoEnabled = slowMo;
            this.shooterEntityId = shooterEntityId;
            this.ballEntityId = ballEntityId;
            this.kickActionId = kickActionId;
            this.startTick = nowTick;
            this.predictedGoalTicks = predictedGoalTicks;
            if (slowMo) {
                int core = Math.max(20, Math.min(40, slowMoCoreTicks));
                int ramp = Math.max(5, Math.min(10, slowMoRampTicks));
                this.durationTicks = core + ramp;
                this.slowMoCoreEndTicks = core;
                this.slowMoCoreScale = Math.max(0.18, Math.min(0.50, coreScale));
            } else {
                this.durationTicks = computeDurationTicks(predictedGoalTicks, false);
                this.slowMoCoreEndTicks = 0.0;
                this.slowMoCoreScale = 1.0;
            }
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
            this.slowMoEnabled = false;
            this.shooterEntityId = -1;
            this.ballEntityId = -1;
            this.kickActionId = 0;
            this.startTick = 0.0;
            this.durationTicks = 0;
            this.predictedGoalTicks = 0;
            this.slowMoCoreEndTicks = 0.0;
            this.initSpeed = 0.0;
            this.sideSign = 1;
            this.sideLocked = false;
            this.earlyExiting = false;
            this.earlyExitStartTick = 0.0;
            this.earlyExitBaseBlend = 0.0;
        }

        /**
         * Returns the instantaneous visual time-scale in [SLOWMO_CORE_TIME_SCALE .. 1.0].
         * Smoothly enters 0.34x slow-motion, holds across the core strike & flight window (18..24 ticks),
         * then smoothly accelerates back to 1.0x before handoff.
         */
        public double sampleTimeScale(double nowTick) {
            if (!active || !slowMoEnabled) {
                return 1.0;
            }
            double coreScale = this.slowMoCoreScale;
            if (earlyExiting) {
                double t = clamp01((nowTick - earlyExitStartTick) / EARLY_EXIT_BLEND_TICKS);
                return coreScale + (1.0 - coreScale) * smoothstep(t);
            }
            double elapsed = nowTick - startTick;
            if (elapsed < 0.0 || elapsed >= durationTicks) {
                return 1.0;
            }
            if (elapsed < SLOWMO_ENTRY_RAMP_TICKS) {
                double t = smoothstep(elapsed / SLOWMO_ENTRY_RAMP_TICKS);
                return 1.0 - (1.0 - coreScale) * t;
            }
            if (elapsed <= slowMoCoreEndTicks) {
                return coreScale;
            }
            double exitSpan = Math.max(1.0, durationTicks - slowMoCoreEndTicks);
            double t = smoothstep((elapsed - slowMoCoreEndTicks) / exitSpan);
            return coreScale + (1.0 - coreScale) * t;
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
            if (p < 0.20) {
                return smoothstep(p / 0.20);
            }
            if (p <= 0.74) {
                return 1.0;
            }
            return 1.0 - smoothstep((p - 0.74) / 0.26);
        }

        public double samplePanProgress(double nowTick) {
            if (!active || durationTicks <= 0) {
                return 0.0;
            }
            double elapsed = Math.max(0.0, nowTick - startTick);
            double p = clamp01(elapsed / durationTicks);
            if (p <= 0.16) {
                return 0.0;
            }
            return smoothstep(clamp01((p - 0.16) / 0.66));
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
        return STATE.isActive() || SoccerIntroCamera.isCameraActive();
    }

    public static boolean isSlowMoActiveForBall(int ballEntityId) {
        return STATE.isActive() && STATE.isSlowMoEnabled() && STATE.ballEntityId() == ballEntityId;
    }

    public static double activeTimeScale(double nowTick) {
        return STATE.sampleTimeScale(nowTick);
    }

    public static double activeTimeScaleForBall(int ballEntityId, double nowTick) {
        return isSlowMoActiveForBall(ballEntityId) ? STATE.sampleTimeScale(nowTick) : 1.0;
    }

    public static double activeBlendForBall(int ballEntityId, double nowTick) {
        return (STATE.isActive() && STATE.ballEntityId() == ballEntityId) ? STATE.sampleBlend(nowTick) : 0.0;
    }

    public static void reset() {
        int prevBallId = STATE.ballEntityId();
        STATE.reset();
        SoccerAnimationState.clearSlowMoWindow();
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc != null && mc.world != null && prevBallId >= 0) {
            Entity ent = mc.world.getEntityById(prevBallId);
            if (ent instanceof SoccerBallEntity) {
                ((SoccerBallEntity) ent).clearClientSlowMoReplay();
            }
        }
    }

    /** Gentle broadcast-style Dutch angle (<= 2.2 deg) for NeoForge ViewportEvent.ComputeCameraAngles. */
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
        return (float) (STATE.sideSign * (STATE.isSlowMoEnabled() ? 2.2 : 1.8) * blend);
    }

    public static void onServerCloseup(MinecraftClient mc,
                                       int shooterEntityId, int ballEntityId, byte kickActionId,
                                       int predictedGoalTicks,
                                       double impactX, double impactY, double impactZ,
                                       double velX, double velY, double velZ) {
        onServerCloseup(mc, shooterEntityId, ballEntityId, kickActionId, predictedGoalTicks,
                impactX, impactY, impactZ, velX, velY, velZ,
                DEFAULT_SLOWMO_CORE_TICKS, DEFAULT_SLOWMO_RAMP_TICKS, (float) SLOWMO_CORE_TIME_SCALE);
    }

    public static void onServerCloseup(MinecraftClient mc,
                                       int shooterEntityId, int ballEntityId, byte kickActionId,
                                       int predictedGoalTicks,
                                       double impactX, double impactY, double impactZ,
                                       double velX, double velY, double velZ,
                                       int slowMoCoreTicks, int slowMoRampTicks, float slowMoCoreScale) {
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
        boolean slowMo = BallSportsClientSettings.isSoccerGoalCloseupSlowMoEnabled();
        STATE.trigger(shooterEntityId, ballEntityId, kickActionId, predictedGoalTicks,
                impactX, impactY, impactZ, velX, velY, velZ, nowTick, slowMo,
                slowMoCoreTicks, slowMoRampTicks, slowMoCoreScale);
        // Stretch shooter & diving GK skeletal playback synchronously with the server's ball-only slow-mo window!
        if (slowMo) {
            SoccerAnimationState.setSlowMoWindow(nowTick, nowTick + STATE.slowMoCoreEndTicks(),
                    nowTick + STATE.durationTicks(), (float) STATE.slowMoCoreScale());
        } else {
            SoccerAnimationState.clearSlowMoWindow();
        }
        // Ensure the shooter's (player OR maid!) dramatic finisher pose immediately overrides any local basic kick pose.
        SoccerAnimationState.Action finisher = SoccerAnimationState.Action.byId(kickActionId);
        if (finisher != SoccerAnimationState.Action.NONE) {
            SoccerAnimationState.trigger(shooterEntityId, finisher, 1.0F, 1, nowTick);
        }
        if (ballEnt instanceof SoccerBallEntity) {
            SoccerBallEntity ball = (SoccerBallEntity) ballEnt;
            ball.markClientCloseupShot(Math.max(STATE.durationTicks(), predictedGoalTicks + 8));
            if (slowMo) {
                ball.beginClientSlowMoReplay(new Vec3d(velX, velY, velZ),
                        nowTick, STATE.slowMoCoreEndTicks(), STATE.durationTicks(), STATE.slowMoCoreScale());
            }
        }
    }

    public static void tick(MinecraftClient mc) {
        if (!STATE.isActive()) {
            return;
        }
        if (mc == null || mc.world == null || mc.player == null || mc.currentScreen != null
                || !BallSportsClientSettings.isSoccerGoalCloseupEnabled()) {
            reset();
            return;
        }
        double nowTick = mc.world.getTime();
        if (STATE.sampleBlend(nowTick) <= 0.0) {
            SoccerAnimationState.clearSlowMoWindow();
            return;
        }
        Entity ballEnt = mc.world.getEntityById(STATE.ballEntityId());
        if (!(ballEnt instanceof SoccerBallEntity) || !ballEnt.isAlive()) {
            reset();
            return;
        }
        SoccerBallEntity ball = (SoccerBallEntity) ballEnt;
        if (ball.isGoalLocked()) {
            // In slow-motion mode, allow the visual ball flight & finisher windup to finish dramatically before easing back.
            double minHold = STATE.isSlowMoEnabled() ? MIN_HOLD_BEFORE_GOAL_EXIT_SLOWMO : MIN_HOLD_BEFORE_GOAL_EXIT;
            if (STATE.elapsedTicks(nowTick) >= minHold) {
                STATE.beginEarlyExit(nowTick);
            }
            return;
        }
        Vec3d vel = ball.getAuthoritativeClientVelMs();
        if (STATE.checkVelocityDeviation(vel.x, vel.y, vel.z, nowTick)) {
            ball.clearClientCloseupTrail();
            ball.clearClientSlowMoReplay();
            SoccerAnimationState.clearSlowMoWindow();
        }
    }

    public static CameraOverride computeCameraOverride(BlockView area, Entity focusedEntity,
                                                       Vec3d vanillaPos, float vanillaYaw, float vanillaPitch,
                                                       float tickDelta) {
        if (!STATE.isActive()) {
            return SoccerIntroCamera.computeCameraOverride(
                    area, focusedEntity, vanillaPos, vanillaYaw, vanillaPitch, tickDelta);
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.world == null || mc.player == null || mc.currentScreen != null
                || focusedEntity != mc.player
                || !BallSportsClientSettings.isSoccerGoalCloseupEnabled()) {
            reset();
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
            reset();
            return null;
        }

        Vec3d shooterPos = shooter != null ? shooter.getLerpedPos(tickDelta) : ballEnt.getLerpedPos(tickDelta);
        // Scale framing subtly for shorter entities (e.g. Touhou Little Maid) so both players & maids stay centered.
        double heightScale = shooter != null
                ? MathHelper.clamp(shooter.getStandingEyeHeight() / 1.62, 0.72, 1.10)
                : 1.0;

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

        // Focus eases from shooter's kicking leg & launch point toward the flying ball / target goal corner.
        Vec3d kickFocus = new Vec3d(
                shooterPos.x + fx * 0.62,
                shooterPos.y + 0.86 * heightScale,
                shooterPos.z + fz * 0.62);
        Vec3d ballVisualPos = ballEnt != null ? ballEnt.getLerpedPos(tickDelta).add(0.0, 0.22, 0.0) : null;
        Vec3d goalImpact = new Vec3d(STATE.impactX, STATE.impactY, STATE.impactZ);
        Vec3d ballOrGoal = ballVisualPos != null
                ? ballVisualPos.lerp(goalImpact, STATE.isSlowMoEnabled() ? 0.25 : 0.35)
                : goalImpact;
        Vec3d focus = kickFocus.lerp(ballOrGoal, pan * 0.62);

        double forwardOff = 2.00 + pan * 0.50;
        double sideOff = 1.50;
        double eyeY = shooterPos.y + (0.94 + pan * 0.16) * heightScale;
        double minEyeY = shooterPos.y + 0.34;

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
