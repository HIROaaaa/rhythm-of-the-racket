package io.github.hiroaaaa.ballsports.sport.hockey.client;

import io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyRinkSpec;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.BlockView;
import net.minecraft.world.RaycastContext;

/**
 * Side-angle push-in goal closeup camera for Ice Hockey (player &amp; maid scorers).
 * Strictly clamps camera candidates inside the rink interior boards and raycasts against
 * colliders so the lens never clips outside the boards or gets occluded by goal cages.
 */
public final class HockeyCloseupCamera {
    public static final int DEFAULT_DURATION_TICKS = 56;
    public static final int EXIT_BLEND_TICKS = 8;
    public static final double MAX_VIEWER_RANGE = 48.0;
    public static final double BOARD_MARGIN = 0.75;
    public static final double MIN_LOCAL_Y = 0.95;
    public static final double MAX_LOCAL_Y = 3.15;
    public static final double SLOWMO_CORE_TICKS = 18.0;
    public static final double SLOWMO_RAMP_TICKS = 6.0;
    public static final double SLOWMO_TIME_SCALE = 0.42;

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

    public static final class State {
        boolean active;
        boolean slowMoEnabled;
        int scorerEntityId = -1;
        int puckEntityId = -1;
        HockeyRinkSpec rink;
        int goalSide;
        double startTick;
        int durationTicks = DEFAULT_DURATION_TICKS;
        double goalX, goalY, goalZ;
        double scorerX, scorerY, scorerZ;
        int sideSign = 1;

        public boolean isActive() {
            return active;
        }

        public void trigger(int scorerId, int puckId, HockeyRinkSpec spec, int goalSide,
                            double goalX, double goalY, double goalZ,
                            double scorerX, double scorerY, double scorerZ,
                            double nowTick, boolean slowMo) {
            if (spec == null) return;
            this.active = true;
            this.slowMoEnabled = slowMo;
            this.scorerEntityId = scorerId;
            this.puckEntityId = puckId;
            this.rink = spec;
            this.goalSide = goalSide;
            this.startTick = nowTick;
            this.durationTicks = DEFAULT_DURATION_TICKS;
            this.goalX = goalX;
            this.goalY = goalY;
            this.goalZ = goalZ;
            this.scorerX = scorerX;
            this.scorerY = scorerY;
            this.scorerZ = scorerZ;
            double sw = spec.toLocalW(scorerX, scorerZ);
            // Place camera toward the wider open half of the rink to maximize board clearance.
            this.sideSign = sw >= 0.0 ? -1 : 1;
        }

        public void reset() {
            this.active = false;
            this.slowMoEnabled = false;
            this.scorerEntityId = -1;
            this.puckEntityId = -1;
            this.rink = null;
        }

        public void disableSlowMo() {
            this.slowMoEnabled = false;
        }

        public double sampleBlend(double nowTick) {
            if (!active) return 0.0;
            double elapsed = nowTick - startTick;
            if (elapsed < 0.0 || elapsed >= durationTicks) {
                active = false;
                return 0.0;
            }
            double inB = smoothstep(elapsed / 4.0);
            double outB = smoothstep((durationTicks - elapsed) / EXIT_BLEND_TICKS);
            return Math.min(inB, outB);
        }

        public double sampleTimeScale(double nowTick) {
            if (!active || !slowMoEnabled) return 1.0;
            double elapsed = nowTick - startTick;
            if (elapsed < 0.0 || elapsed >= SLOWMO_CORE_TICKS + SLOWMO_RAMP_TICKS) return 1.0;
            if (elapsed <= SLOWMO_CORE_TICKS) return SLOWMO_TIME_SCALE;
            double t = smoothstep((elapsed - SLOWMO_CORE_TICKS) / SLOWMO_RAMP_TICKS);
            return SLOWMO_TIME_SCALE + (1.0 - SLOWMO_TIME_SCALE) * t;
        }
    }

    private static final double[] SOLVED = new double[6];
    private static final State STATE = new State();

    private HockeyCloseupCamera() {
    }

    public static boolean isActive() {
        return STATE.isActive();
    }

    public static void reset() {
        STATE.reset();
    }

    public static void disableSlowMo() {
        STATE.disableSlowMo();
    }

    public static double sampleTimeScale(double nowTick) {
        return STATE.sampleTimeScale(nowTick);
    }

    public static void onServerGoalCloseup(int scorerId, int puckId, HockeyRinkSpec spec, int goalSide,
                                           double goalX, double goalY, double goalZ,
                                           double scorerX, double scorerY, double scorerZ) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.world == null || mc.player == null || mc.currentScreen != null) return;
        if (!BallSportsClientSettings.isHockeyGoalCloseupEnabled()) return;
        if (spec == null) return;
        double dx = mc.player.getX() - spec.originX;
        double dz = mc.player.getZ() - spec.originZ;
        if (dx * dx + dz * dz > MAX_VIEWER_RANGE * MAX_VIEWER_RANGE) return;
        STATE.trigger(scorerId, puckId, spec, goalSide, goalX, goalY, goalZ,
                scorerX, scorerY, scorerZ, mc.world.getTime(),
                BallSportsClientSettings.isHockeyGoalCloseupSlowMoEnabled());
    }

    public static void tick(MinecraftClient mc) {
        if (!STATE.isActive()) return;
        if (mc == null || mc.world == null || mc.player == null || mc.currentScreen != null
                || !BallSportsClientSettings.isHockeyGoalCloseupEnabled()) {
            reset();
            return;
        }
        if (STATE.slowMoEnabled && !BallSportsClientSettings.isHockeyGoalCloseupSlowMoEnabled()) {
            disableSlowMo();
        }
        STATE.sampleBlend(mc.world.getTime());
    }

    /**
     * Pure Java 8 side-angle push-in camera solver clamped strictly inside the rink boards.
     * Writes {@code [eyeU, eyeY, eyeW, focusU, focusY, focusW]} in rink-local coordinates.
     */
    public static void solveLocalSidePush(HockeyRinkSpec spec,
                                          double scorerU, double scorerY, double scorerW,
                                          double goalU, double goalY, double goalW,
                                          int sideSign, double elapsedTicks, double durationTicks,
                                          double[] out6) {
        double pushT = smoothstep((elapsedTicks - 14.0) / Math.max(1.0, durationTicks - 24.0));
        double du = goalU - scorerU;
        double dw = goalW - scorerW;
        double dist = Math.hypot(du, dw);
        double dirU = dist > 0.35 ? du / dist : (goalU >= 0.0 ? 1.0 : -1.0);
        double dirW = dist > 0.35 ? dw / dist : 0.0;
        // Side perpendicular vector in (u, w) plane
        double perpU = -dirW * sideSign;
        double perpW = dirU * sideSign;

        // Focus shifts from scorer-goal midpoint (early) smoothly onto the celebrating scorer (late)
        double focusPull = 0.42 * (1.0 - pushT);
        double focusU = scorerU + (goalU - scorerU) * focusPull;
        double focusY = scorerY + 0.95 + (goalY - (scorerY + 0.95)) * focusPull * 0.45;
        double focusW = scorerW + (goalW - scorerW) * focusPull;

        // Push-in distance shrinks from 4.2m side establishing shot to 2.35m celebration closeup
        double sideDist = 4.2 - 1.85 * pushT;
        double backLead = -0.55 + 0.85 * pushT;
        double rawEyeU = focusU + perpU * sideDist + dirU * backLead;
        double rawEyeW = focusW + perpW * sideDist + dirW * backLead;
        double rawEyeY = 1.95 - 0.55 * pushT;

        double maxU = Math.max(1.0, spec.halfLength - BOARD_MARGIN);
        double maxW = Math.max(1.0, spec.halfWidth - BOARD_MARGIN);
        out6[0] = clamp(rawEyeU, -maxU, maxU);
        out6[1] = clamp(rawEyeY, MIN_LOCAL_Y, MAX_LOCAL_Y);
        out6[2] = clamp(rawEyeW, -maxW, maxW);
        out6[3] = focusU;
        out6[4] = clamp(focusY, 0.5, MAX_LOCAL_Y);
        out6[5] = focusW;
    }

    public static CameraOverride computeCameraOverride(BlockView area, Entity focusedEntity,
                                                       Vec3d vanillaPos, float vanillaYaw, float vanillaPitch,
                                                       float tickDelta) {
        if (!STATE.isActive() || STATE.rink == null) {
            return null;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.world == null || mc.player == null || mc.currentScreen != null
                || focusedEntity != mc.player
                || !BallSportsClientSettings.isHockeyGoalCloseupEnabled()) {
            reset();
            return null;
        }
        double nowTick = HockeyAnimationState.sampleTime(mc.world.getTime(), tickDelta);
        double blend = STATE.sampleBlend(nowTick);
        if (blend <= 0.005) {
            return null;
        }

        double sx = STATE.scorerX, sy = STATE.scorerY, sz = STATE.scorerZ;
        Entity scorer = mc.world.getEntityById(STATE.scorerEntityId);
        if (scorer != null && scorer.isAlive()) {
            Vec3d lerped = scorer.getLerpedPos(tickDelta);
            sx = lerped.x;
            sy = lerped.y;
            sz = lerped.z;
        }

        HockeyRinkSpec spec = STATE.rink;
        double scorerU = spec.toLocalU(sx, sz);
        double scorerY = spec.toLocalY(sy);
        double scorerW = spec.toLocalW(sx, sz);
        double goalU = spec.toLocalU(STATE.goalX, STATE.goalZ);
        double goalY = spec.toLocalY(STATE.goalY);
        double goalW = spec.toLocalW(STATE.goalX, STATE.goalZ);

        double[] solved = SOLVED;
        double elapsed = nowTick - STATE.startTick;
        solveLocalSidePush(spec, scorerU, scorerY, scorerW, goalU, goalY, goalW,
                STATE.sideSign, elapsed, STATE.durationTicks, solved);
        Vec3d focus = new Vec3d(spec.toWorldX(solved[3], solved[5]), spec.toWorldY(solved[4]), spec.toWorldZ(solved[3], solved[5]));
        Vec3d eye = new Vec3d(spec.toWorldX(solved[0], solved[2]), spec.toWorldY(solved[1]), spec.toWorldZ(solved[0], solved[2]));

        if (area != null) {
            Vec3d clipped = clipAgainstBlocks(area, focusedEntity, focus, eye);
            if (clipped.squaredDistanceTo(focus) < 1.2 * 1.2) {
                // Flip side once if primary side is obstructed by goal cage or post
                solveLocalSidePush(spec, scorerU, scorerY, scorerW, goalU, goalY, goalW,
                        -STATE.sideSign, elapsed, STATE.durationTicks, solved);
                Vec3d altEye = new Vec3d(spec.toWorldX(solved[0], solved[2]), spec.toWorldY(solved[1]), spec.toWorldZ(solved[0], solved[2]));
                Vec3d altClipped = clipAgainstBlocks(area, focusedEntity, focus, altEye);
                if (altClipped.squaredDistanceTo(focus) > clipped.squaredDistanceTo(focus)) {
                    clipped = altClipped;
                }
            }
            eye = clipped;
        }

        Vec3d ray = eye.subtract(focus);
        if (ray.lengthSquared() < 0.36) {
            return null;
        }
        float targetYaw = (float) Math.toDegrees(Math.atan2(ray.x, -ray.z));
        float targetPitch = (float) Math.toDegrees(Math.atan2(ray.y, Math.max(1.0e-4, ray.horizontalLength())));
        Vec3d pos = vanillaPos.lerp(eye, blend);
        float outYaw = vanillaYaw + MathHelper.wrapDegrees(targetYaw - vanillaYaw) * (float) blend;
        float outPitch = vanillaPitch + (targetPitch - vanillaPitch) * (float) blend;
        return new CameraOverride(pos.x, pos.y, pos.z, outYaw, outPitch, true);
    }

    private static Vec3d clipAgainstBlocks(BlockView area, Entity focusedEntity, Vec3d focus, Vec3d eye) {
        BlockHitResult hit = area.raycast(new RaycastContext(
                focus, eye, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, focusedEntity));
        if (hit.getType() != HitResult.Type.BLOCK) {
            return eye;
        }
        Vec3d ray = hit.getPos().subtract(focus);
        double len = ray.length();
        double safeLen = Math.max(0.55, len - 0.32);
        return focus.add(ray.normalize().multiply(safeLen));
    }

    private static double smoothstep(double t) {
        double x = clamp(t, 0.0, 1.0);
        return x * x * (3.0 - 2.0 * x);
    }

    private static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
