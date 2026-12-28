package io.github.hiroaaaa.ballsports.sport.soccer.client;

import io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings;
import io.github.hiroaaaa.ballsports.sport.soccer.entity.SoccerBallEntity;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.BlockView;
import net.minecraft.world.RaycastContext;

/** Per-viewer camera and render-only shot playback. No client entity position is changed. */
public final class SoccerCloseupCamera {
    public static final int MIN_PREFERRED_DURATION_TICKS = 16;
    public static final int MAX_DURATION_TICKS = 74;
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
        private double kickerU, kickerW;
        private double[] points;
        private Runnable ripple;
        private Runnable celebration;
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

        public void disableSlowMo() {
            slowMoEnabled = false;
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
            this.points = null;
            this.ripple = null;
            this.celebration = null;
            this.active = true;
            this.slowMoEnabled = slowMo;
            this.shooterEntityId = shooterEntityId;
            this.ballEntityId = ballEntityId;
            this.kickActionId = kickActionId;
            this.startTick = nowTick;
            this.predictedGoalTicks = predictedGoalTicks;
            if (slowMo) {
                int core = Math.max(predictedGoalTicks, slowMoCoreTicks);
                int ramp = Math.max(5, Math.min(10, slowMoRampTicks));
                this.durationTicks = core + ramp;
                this.slowMoCoreEndTicks = core;
                this.slowMoCoreScale = Math.max(.01, Math.min(1, coreScale));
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
            this.earlyExiting = false;
            this.earlyExitStartTick = 0.0;
            this.earlyExitBaseBlend = 0.0;
        }

        public void reset() {
            this.active = false;
            this.slowMoEnabled = false;
            points = null;
            ripple = null;
            celebration = null;
            this.shooterEntityId = -1;
            this.ballEntityId = -1;
            this.kickActionId = 0;
            this.startTick = 0.0;
            this.durationTicks = 0;
            this.predictedGoalTicks = 0;
            this.slowMoCoreEndTicks = 0.0;
            this.initSpeed = 0.0;
            this.sideSign = 1;
            this.earlyExiting = false;
            this.earlyExitStartTick = 0.0;
            this.earlyExitBaseBlend = 0.0;
        }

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
            double exit = Math.max(.74 * durationTicks, slowMoEnabled ? slowMoCoreEndTicks : predictedGoalTicks);
            if (elapsed <= exit) return 1.0;
            return 1.0 - smoothstep((elapsed - exit) / Math.max(1, durationTicks - exit));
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

    private static long strikeStart;
    private static int strikeDuration;
    private static int strikeActor, strikeBall;
    private static Vec3d goalPosition;
    private static Vec3d strikeDirection;
    private static int side;

    static void onScored(MinecraftClient mc, int scorerId, int ballId) {
        if (mc.player == null || mc.currentScreen != null || !BallSportsClientSettings.isSoccerGoalCloseupEnabled()) return;
        Entity scorer = mc.world.getEntityById(scorerId);
        Entity ball = mc.world.getEntityById(ballId);
        if (scorer == null || !(ball instanceof SoccerBallEntity)
                || mc.player.squaredDistanceTo(scorer) > MAX_VIEWER_RANGE * MAX_VIEWER_RANGE) return;
        SoccerFieldSpec field = ((SoccerBallEntity) ball).fieldSpec();
        if (field == null) return;
        strikeActor = scorerId;
        strikeBall = ballId;
        goalPosition = ball.getPos();
        strikeDirection = Vec3d.fromPolar(0, scorer.getYaw());
        double attack = Math.signum(field.toLocalU(goalPosition.x, goalPosition.z));
        double width = field.toLocalW(scorer.getX(), scorer.getZ());
        side = (width >= 0 ? -1 : 1) * (field.alongX ? 1 : -1) * (attack < 0 ? -1 : 1);
        strikeStart = mc.world.getTime();
        strikeDuration = 38;
    }

    /** Normal-speed follow-through for a first-person shooter. Never starts a goal prediction or time window. */
    static void onLocalStrike(MinecraftClient mc, SoccerAnimationState.Action action) {
        if (action != SoccerAnimationState.Action.KICK_SHOOT && action != SoccerAnimationState.Action.VOLLEY
                && action != SoccerAnimationState.Action.FLYING_KICK) return;
        if (STATE.isActive() || SoccerIntroCamera.isCameraActive() || mc.currentScreen != null
                || !mc.options.getPerspective().isFirstPerson() || !BallSportsClientSettings.isSoccerGoalCloseupEnabled()) return;
        strikeStart = mc.world.getTime();
        strikeDuration = action.durationTicks;
        strikeActor = mc.player.getId();
        strikeBall = SoccerClient.participantBallId(strikeActor, strikeStart);
        goalPosition = null;
        side = 1;
        strikeDirection = Vec3d.fromPolar(0, mc.player.getYaw());
    }

    private SoccerCloseupCamera() {
    }

    public static boolean isActive() {
        return strikeDuration > 0 || STATE.isActive() || SoccerIntroCamera.isCameraActive();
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
        strikeDuration = 0;
        int prevBallId = STATE.ballEntityId();
        STATE.reset();
        SoccerAnimationState.clearSlowMoWindow();
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc != null && mc.world != null && prevBallId >= 0) {
            Entity ent = mc.world.getEntityById(prevBallId);
            if (ent instanceof SoccerBallEntity) {
                ((SoccerBallEntity) ent).clearClientCloseupTrail();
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
                DEFAULT_SLOWMO_CORE_TICKS, DEFAULT_SLOWMO_RAMP_TICKS, (float) SLOWMO_CORE_TIME_SCALE, Double.NaN, Double.NaN, null);
    }

    public static void onServerCloseup(MinecraftClient mc,
                                       int shooterEntityId, int ballEntityId, byte kickActionId,
                                       int predictedGoalTicks,
                                       double impactX, double impactY, double impactZ,
                                       double velX, double velY, double velZ,
                                       int slowMoCoreTicks, int slowMoRampTicks, float slowMoCoreScale,
                                       double kickerU, double kickerW, double[] points) {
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
        strikeDuration = 0;
        STATE.trigger(shooterEntityId, ballEntityId, kickActionId, predictedGoalTicks,
                impactX, impactY, impactZ, velX, velY, velZ, nowTick, slowMo,
                slowMoCoreTicks, slowMoRampTicks, slowMoCoreScale);
        STATE.points = points;
        STATE.kickerU = kickerU;
        STATE.kickerW = kickerW;
        if (slowMo) {
            SoccerAnimationState.setSlowMoWindow(nowTick, nowTick + STATE.slowMoCoreEndTicks(),
                    nowTick + STATE.durationTicks(), (float) STATE.slowMoCoreScale());
        } else {
            SoccerAnimationState.clearSlowMoWindow();
        }
        // Ensure the shooter's (player OR maid!) dramatic finisher pose immediately overrides any local basic kick pose.
        SoccerAnimationState.Action finisher = SoccerAnimationState.Action.byId(kickActionId);
        if (finisher != SoccerAnimationState.Action.NONE && finisher != SoccerAnimationState.Action.FLYING_KICK) {
            SoccerAnimationState.trigger(shooterEntityId, finisher, 1.0F, 1, nowTick);
        }
        if (ballEnt instanceof SoccerBallEntity) {
            SoccerBallEntity ball = (SoccerBallEntity) ballEnt;
            if (slowMo) ball.suppressLiveTrail(STATE.durationTicks());
            else ball.markClientCloseupShot(Math.max(STATE.durationTicks(), predictedGoalTicks + 8));
        }
    }

    public static void onCelebration(int shooterId, Runnable action) {
        if (STATE.isSlowMoEnabled() && STATE.shooterEntityId == shooterId && STATE.elapsedTicks(MinecraftClient.getInstance().world.getTime()) < STATE.slowMoCoreEndTicks) STATE.celebration = action;
        else action.run();
    }

    public static void onRipple(int ballId, Runnable action) {
        if (isSlowMoActiveForBall(ballId) && STATE.elapsedTicks(MinecraftClient.getInstance().world.getTime())
                < STATE.slowMoCoreEndTicks) STATE.ripple = action;
        else action.run();
    }

    public static void disableSlowMo() {
        STATE.disableSlowMo();
        SoccerAnimationState.clearSlowMoWindow();
    }

    public static void cancel(int ballId) {
        if (!STATE.isActive() || STATE.ballEntityId != ballId) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null) {
            reset();
            return;
        }
        STATE.beginEarlyExit(mc.world.getTime());
        disableSlowMo();
        STATE.ripple = null;
        STATE.celebration = null;
        Entity ball = mc.world.getEntityById(ballId);
        if (ball instanceof SoccerBallEntity) ((SoccerBallEntity) ball).clearClientCloseupTrail();
    }

    public static Vec3d visualCenter(SoccerBallEntity ball, float delta) {
        if (!isSlowMoActiveForBall(ball.getId()) || STATE.points == null || STATE.points.length < 6) return null;
        double elapsed = STATE.elapsedTicks(ball.getWorld().getTime() + delta);
        double tail = Math.max(0, elapsed - STATE.slowMoCoreEndTicks);
        double sample = Math.min(elapsed, STATE.slowMoCoreEndTicks) * STATE.slowMoCoreScale
                + tail * (.5 + .5 * STATE.slowMoCoreScale);
        int i = Math.min((int) sample, STATE.points.length / 3 - 2) * 3;
        double t = Math.min(1, sample - i / 3);
        double[] p = STATE.points;
        double u = p[i] + (p[i+3] - p[i]) * t;
        double y = p[i+1] + (p[i+4] - p[i+1]) * t;
        double w = p[i+2] + (p[i+5] - p[i+2]) * t;
        SoccerFieldSpec field = ball.fieldSpec();
        return new Vec3d(field.toWorldX(u,w), field.toWorldY(y), field.toWorldZ(u,w));
    }

    public static void tick(MinecraftClient mc) {
        if (strikeDuration > 0 && (mc == null || mc.world == null || mc.currentScreen != null
                || (goalPosition == null && !mc.options.getPerspective().isFirstPerson())
                || !BallSportsClientSettings.isSoccerGoalCloseupEnabled()
                || mc.world.getTime() - strikeStart >= strikeDuration)) strikeDuration = 0;
        if (!STATE.isActive()) {
            return;
        }
        if (mc == null || mc.world == null || mc.player == null || mc.currentScreen != null
                || !BallSportsClientSettings.isSoccerGoalCloseupEnabled()) {
            reset();
            return;
        }
        double nowTick = mc.world.getTime();
        STATE.sampleBlend(nowTick);
        if (!STATE.isActive()) {
            SoccerAnimationState.clearSlowMoWindow();
            return;
        }
        if (STATE.slowMoEnabled && !BallSportsClientSettings.isSoccerGoalCloseupSlowMoEnabled()) {
            disableSlowMo();
        }
        if (STATE.ripple != null && (!STATE.slowMoEnabled || STATE.elapsedTicks(nowTick) >= STATE.slowMoCoreEndTicks)) {
            STATE.ripple.run();
            STATE.ripple = null;
        }
        if (STATE.celebration != null && (!STATE.slowMoEnabled || STATE.elapsedTicks(nowTick) >= STATE.slowMoCoreEndTicks)) {
            STATE.celebration.run();
            STATE.celebration = null;
        }
        Entity ballEnt = mc.world.getEntityById(STATE.ballEntityId());
        if (!(ballEnt instanceof SoccerBallEntity) || !ballEnt.isAlive()) {
            reset();
            return;
        }
        SoccerBallEntity ball = (SoccerBallEntity) ballEnt;
        Vec3d center = visualCenter(ball, 0);
        if (center != null && STATE.elapsedTicks(nowTick) <= STATE.slowMoCoreEndTicks) {
            mc.world.addParticle(net.minecraft.particle.ParticleTypes.END_ROD, center.x, center.y, center.z, 0, .004, 0);
        }
        if (ball.isGoalLocked() || STATE.points != null && STATE.points.length > 0) return;
        Vec3d vel = ball.getAuthoritativeClientVelMs();
        if (STATE.checkVelocityDeviation(vel.x, vel.y, vel.z, nowTick)) cancel(ball.getId());
    }

    public static CameraOverride computeCameraOverride(BlockView area, Entity focusedEntity,
                                                       Vec3d vanillaPos, float vanillaYaw, float vanillaPitch,
                                                       float tickDelta) {
        if (!STATE.isActive() || (strikeDuration > 0 && goalPosition != null)) {
            if (strikeDuration > 0) return sideView(area, focusedEntity, vanillaPos, vanillaYaw, vanillaPitch, tickDelta);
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

        Entity ballEnt = mc.world.getEntityById(STATE.ballEntityId());
        if (!(ballEnt instanceof SoccerBallEntity)) {
            reset();
            return null;
        }
        SoccerBallEntity ball = (SoccerBallEntity) ballEnt;
        SoccerFieldSpec field = ball.fieldSpec();
        Vec3d center = visualCenter(ball, tickDelta);
        if (center == null) center = ball.getLerpedPos(tickDelta).add(0, field.ballRadius, 0);
        if (!Double.isFinite(STATE.kickerU) || !Double.isFinite(STATE.kickerW)) {
            Entity shooter = mc.world.getEntityById(STATE.shooterEntityId());
            Vec3d origin = shooter == null ? center : shooter.getPos();
            STATE.kickerU = field.toLocalU(origin.x, origin.z);
            STATE.kickerW = field.toLocalW(origin.x, origin.z);
        }
        double goalU = field.toLocalU(STATE.impactX, STATE.impactZ);
        SoccerBroadcastView view = new SoccerBroadcastView(STATE.kickerU, STATE.kickerW, goalU,
                field.toLocalU(center.x, center.z), field.toLocalY(center.y), field.toLocalW(center.x, center.z),
                STATE.samplePanProgress(nowTick), STATE.kickActionId == SoccerAnimationState.Action.FLYING_KICK.id);
        STATE.sideSign = view.side;
        Vec3d focus = new Vec3d(field.toWorldX(view.focusU, view.focusW),
                field.toWorldY(view.focusY), field.toWorldZ(view.focusU, view.focusW));
        Vec3d chosenEye = new Vec3d(field.toWorldX(view.u, view.w), field.toWorldY(view.y), field.toWorldZ(view.u, view.w));
        if (area != null) {
            Vec3d below = new Vec3d(chosenEye.x, field.originY + .35, chosenEye.z);
            chosenEye = clipAgainstBlocks(area, focusedEntity, below, chosenEye);
            chosenEye = clipAgainstBlocks(area, focusedEntity, focus, chosenEye);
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

    // Frame the actual shooter/ball segment, then dolly in on the scorer as the celebration unfolds.
    private static CameraOverride sideView(BlockView area, Entity viewer, Vec3d vanilla, float yaw, float pitch, float delta) {
        MinecraftClient mc = MinecraftClient.getInstance();
        Entity actor = mc.world == null ? null : mc.world.getEntityById(strikeActor);
        if (actor == null || !actor.isAlive() || viewer != mc.player || mc.currentScreen != null
                || (goalPosition == null && !mc.options.getPerspective().isFirstPerson())
                || !BallSportsClientSettings.isSoccerGoalCloseupEnabled()) {
            strikeDuration = 0;
            return null;
        }
        double elapsed = mc.world.getTime() + delta - strikeStart;
        double blend = State.smoothstep((strikeDuration - elapsed) / 4);
        if (goalPosition == null) blend *= State.smoothstep(elapsed / 2);
        Vec3d player = actor.getLerpedPos(delta).add(0, actor.getHeight() * .56, 0);
        Entity ball = mc.world.getEntityById(strikeBall);
        Vec3d target = goalPosition != null ? goalPosition : ball instanceof SoccerBallEntity
                ? ball.getLerpedPos(delta) : player.add(strikeDirection.multiply(2));
        double dx = target.x - player.x, dz = target.z - player.z;
        double length = Math.hypot(dx, dz);
        Vec3d line = length > .5 ? new Vec3d(dx / length, 0, dz / length) : strikeDirection;
        double follow = goalPosition == null ? 1 : 1 - State.smoothstep((elapsed - 5) / 20);
        Vec3d focus = player.lerp(target, .48 * follow);
        double offset = side * (3.45 + length * .68 * follow);
        Vec3d eye = focus.add(-line.z * offset, 1.35 + follow * .9, line.x * offset);
        if (area != null) eye = clipAgainstBlocks(area, viewer, focus, eye);
        Vec3d ray = eye.subtract(focus);
        if (ray.length() < .6 || blend <= .005) return null;
        float azimuth = (float) Math.toDegrees(Math.atan2(ray.x, -ray.z));
        float elevation = (float) Math.toDegrees(Math.atan2(ray.y, ray.horizontalLength()));
        Vec3d pos = vanilla.lerp(eye, blend);
        return new CameraOverride(pos.x, pos.y, pos.z, yaw + MathHelper.wrapDegrees(azimuth - yaw) * (float) blend,
                pitch + (elevation - pitch) * (float) blend, true);
    }

    private static Vec3d clipAgainstBlocks(BlockView area, Entity focusedEntity, Vec3d focus, Vec3d eye) {
        BlockHitResult hit = area.raycast(new RaycastContext(
                focus, eye, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, focusedEntity));
        if (hit.getType() != HitResult.Type.BLOCK) return eye;
        Vec3d ray = hit.getPos().subtract(focus);
        return focus.add(ray.normalize().multiply(SoccerBroadcastView.clearance(ray.length())));
    }
}
