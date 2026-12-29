package io.github.hiroaaaa.ballsports.sport.soccer.client;

import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerMatchMode;
import io.github.hiroaaaa.ballsports.sport.soccer.entity.SoccerBallEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.BlockView;
import net.minecraft.world.RaycastContext;

/**
 * Pre-match coin-toss panoramic orbit camera & smooth push-back controller.
 * - Sweeps smoothly above the sideline during INTRO_TOSS to showcase both lined-up teams and center ball.
 * - Smoothly eases back to 100% alignment with the player's own camera before INTRO_COUNTDOWN reaches 0.
 * - Uses block raycast collision clipping (zero wall clipping) and hides first-person hands via SoccerCloseupCamera.isActive().
 * - Safely exits camera on ESC / screen open without ever locking view; hard-resets on stop / disconnect / dimension change.
 */
public final class SoccerIntroCamera {
    public static final int GO_BANNER_DURATION_TICKS = 22;
    public static final double MAX_VIEWER_RANGE = 64.0;

    /** Pure Java 8 lifecycle & interpolation state machine (unit-testable headless). */
    public static final class State {
        private boolean ceremonyActive;
        private boolean cameraActive;
        private int ballEntityId = -1;
        private double originX;
        private double originY;
        private double originZ;
        private boolean alongX = true;
        private double halfLength = 22.0;
        private double halfWidth = 14.0;
        private int kickoffTeam = SoccerFieldSpec.TEAM_RED;
        private double startTick;
        private int tossTicks = SoccerMatchMode.INTRO_TOSS_TICKS;
        private int countdownTicks = SoccerMatchMode.INTRO_COUNTDOWN_TICKS;
        private int sideSign = 1;
        private boolean sideLocked;
        private int goBannerTicks;

        public boolean isCeremonyActive() {
            return ceremonyActive;
        }

        public boolean isCameraActive() {
            return ceremonyActive && cameraActive;
        }

        public int ballEntityId() {
            return ballEntityId;
        }

        public int kickoffTeam() {
            return kickoffTeam;
        }

        public int totalTicks() {
            return tossTicks + countdownTicks;
        }

        public int goBannerTicks() {
            return goBannerTicks;
        }

        public void trigger(int ballEntityId, double originX, double originY, double originZ,
                            boolean alongX, double halfLength, double halfWidth,
                            int kickoffTeam, int tossTicks, int countdownTicks, double nowTick) {
            this.ceremonyActive = true;
            this.cameraActive = true;
            this.ballEntityId = ballEntityId;
            this.originX = originX;
            this.originY = originY;
            this.originZ = originZ;
            this.alongX = alongX;
            this.halfLength = Math.max(10.0, halfLength);
            this.halfWidth = Math.max(7.0, halfWidth);
            this.kickoffTeam = kickoffTeam == SoccerFieldSpec.TEAM_BLUE
                    ? SoccerFieldSpec.TEAM_BLUE : SoccerFieldSpec.TEAM_RED;
            this.tossTicks = Math.max(10, tossTicks);
            this.countdownTicks = Math.max(10, countdownTicks);
            this.startTick = nowTick;
            this.sideSign = 1;
            this.sideLocked = false;
            this.goBannerTicks = 0;
        }

        /** Exits panoramic camera immediately (e.g. player opened ESC/menu) while ceremony stays synced. */
        public void cancelCameraOnly() {
            this.cameraActive = false;
        }

        public void triggerGoBanner() {
            this.goBannerTicks = GO_BANNER_DURATION_TICKS;
        }

        public void tickGoBanner() {
            if (this.goBannerTicks > 0) {
                this.goBannerTicks--;
            }
        }

        public void finishToPlay() {
            if (this.ceremonyActive) {
                this.ceremonyActive = false;
                this.cameraActive = false;
                this.goBannerTicks = GO_BANNER_DURATION_TICKS;
            }
        }

        public void reset() {
            this.ceremonyActive = false;
            this.cameraActive = false;
            this.ballEntityId = -1;
            this.sideSign = 1;
            this.sideLocked = false;
            this.goBannerTicks = 0;
        }

        /**
         * Returns camera blend weight in [0.0 .. 1.0]:
         * - Ramps 0 -> 1 over first 8 ticks of INTRO_TOSS
         * - Holds 1.0 across panoramic sweep during INTRO_TOSS + first 12 ticks of INTRO_COUNTDOWN
         * - Smoothly eases 1 -> 0 over remaining countdown, hitting 0.0 at totalTicks - 4 (100% player view before whistle!)
         */
        public double sampleCameraBlend(double nowTick) {
            if (!ceremonyActive || !cameraActive) {
                return 0.0;
            }
            double elapsed = nowTick - startTick;
            int total = totalTicks();
            if (elapsed < -40.0 || elapsed >= total) {
                this.cameraActive = false;
                return 0.0;
            }
            if (elapsed < 0.0) {
                return 0.0;
            }
            double fadeInEnd = 8.0;
            if (elapsed < fadeInEnd) {
                return smoothstep(elapsed / fadeInEnd);
            }
            double easeBackStart = tossTicks + 12.0;
            double easeBackEnd = Math.max(easeBackStart + 10.0, total - 4.0);
            if (elapsed <= easeBackStart) {
                return 1.0;
            }
            if (elapsed >= easeBackEnd) {
                return 0.0;
            }
            return 1.0 - smoothstep((elapsed - easeBackStart) / (easeBackEnd - easeBackStart));
        }

        /** Returns normalized panoramic orbit progress [0..1] across the intro sweep. */
        public double sampleOrbitProgress(double nowTick) {
            if (!ceremonyActive) {
                return 1.0;
            }
            double elapsed = Math.max(0.0, nowTick - startTick);
            double span = Math.max(1.0, tossTicks + countdownTicks * 0.45);
            return clamp01(elapsed / span);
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
    private static ClientWorld boundWorld;
    private static SoccerMatchMode.Phase lastObservedPhase = SoccerMatchMode.Phase.IDLE;

    private SoccerIntroCamera() {
    }

    public static boolean isCameraActive() {
        return STATE.isCameraActive();
    }

    public static boolean isCeremonyActive() {
        return STATE.isCeremonyActive();
    }

    public static int goBannerTicks() {
        return STATE.goBannerTicks();
    }

    public static void reset() {
        STATE.reset();
        boundWorld = null;
        lastObservedPhase = SoccerMatchMode.Phase.IDLE;
    }

    public static void onServerIntro(MinecraftClient mc, int ballEntityId, boolean active,
                                     double originX, double originY, double originZ,
                                     boolean alongX, double halfLength, double halfWidth,
                                     int kickoffTeam, int tossTicks, int countdownTicks) {
        if (!active) {
            if (STATE.ballEntityId() == ballEntityId) {
                reset();
            }
            return;
        }
        if (mc == null || mc.world == null || mc.player == null || mc.player.isSpectator()
                || SoccerClient.participantBallId(mc.player.getId(), mc.world.getTime()) != ballEntityId) {
            return;
        }
        double distSq = mc.player.squaredDistanceTo(originX, originY, originZ);
        if (distSq > MAX_VIEWER_RANGE * MAX_VIEWER_RANGE) {
            return;
        }
        boundWorld = mc.world;
        STATE.trigger(ballEntityId, originX, originY, originZ, alongX, halfLength, halfWidth,
                kickoffTeam, tossTicks, countdownTicks, mc.world.getTime());
        if (mc.currentScreen != null) {
            // Player already had a menu open: keep ceremony synced without hijacking camera.
            STATE.cancelCameraOnly();
        }
    }

    public static void tick(MinecraftClient mc) {
        STATE.tickGoBanner();
        if (mc == null || mc.world == null || mc.player == null) {
            reset();
            return;
        }
        if (boundWorld != null && boundWorld != mc.world) {
            // Dimension / world changed -> immediately release camera & lock!
            reset();
            return;
        }

        SoccerBallEntity ball = SoccerClient.cachedHudBall(mc);
        SoccerMatchMode.Phase curPhase = SoccerMatchMode.Phase.IDLE;
        if (ball != null && ball.isAlive() && ball.matchModeId() != SoccerMatchMode.Mode.SANDBOX.id) {
            curPhase = SoccerMatchMode.unpackPhase(ball.matchHudMeta());
        }

        // Trigger crisp "KICKOFF!" HUD flash right when countdown transitions to KICKOFF_HOLD / PLAYING.
        if (lastObservedPhase == SoccerMatchMode.Phase.INTRO_COUNTDOWN
                && (curPhase == SoccerMatchMode.Phase.KICKOFF_HOLD || curPhase == SoccerMatchMode.Phase.PLAYING)) {
            STATE.finishToPlay();
            STATE.triggerGoBanner();
        }
        lastObservedPhase = curPhase;

        if (!STATE.isCeremonyActive()) {
            return;
        }
        if (mc.currentScreen != null) {
            // ESC / pause / settings / scoreboard opened -> immediately exit panoramic camera, never lock view!
            STATE.cancelCameraOnly();
        }
        Entity ent = mc.world.getEntityById(STATE.ballEntityId());
        if (!(ent instanceof SoccerBallEntity) || !ent.isAlive()) {
            reset();
            return;
        }
        SoccerBallEntity b = (SoccerBallEntity) ent;
        SoccerMatchMode.Phase bp = SoccerMatchMode.unpackPhase(b.matchHudMeta());
        if (b.matchModeId() == SoccerMatchMode.Mode.SANDBOX.id
                || bp == SoccerMatchMode.Phase.IDLE
                || bp == SoccerMatchMode.Phase.FINISHED) {
            reset();
            return;
        }
        if (bp == SoccerMatchMode.Phase.KICKOFF_HOLD || bp == SoccerMatchMode.Phase.PLAYING) {
            STATE.finishToPlay();
            return;
        }
        double elapsed = mc.world.getTime() - STATE.startTick;
        if (elapsed >= STATE.totalTicks() + 10) {
            STATE.finishToPlay();
        }
    }

    public static SoccerCloseupCamera.CameraOverride computeCameraOverride(
            BlockView area, Entity focusedEntity,
            Vec3d vanillaPos, float vanillaYaw, float vanillaPitch, float tickDelta) {
        if (!STATE.isCameraActive()) {
            return null;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.world == null || mc.player == null || mc.currentScreen != null
                || focusedEntity != mc.player || (boundWorld != null && boundWorld != mc.world)) {
            STATE.cancelCameraOnly();
            return null;
        }

        double nowTick = mc.world.getTime() + tickDelta;
        double blend = STATE.sampleCameraBlend(nowTick);
        if (blend <= 1.0e-4) {
            return null;
        }

        double progress = STATE.sampleOrbitProgress(nowTick);
        // Smooth 52-degree medium panoramic sweep from sideline looking across lined-up squads & center spot.
        double sweepRad = Math.toRadians(-26.0 + 52.0 * progress);
        double radius = Math.min(13.2, Math.max(8.2, STATE.halfWidth * 0.72));
        double eyeY = STATE.originY + 5.3 + 0.55 * Math.sin(progress * Math.PI);
        double minEyeY = STATE.originY + 1.25;

        double focusShiftU = STATE.kickoffTeam * 1.15 * Math.max(0.0, Math.min(1.0, (progress - 0.35) * 1.8));
        double focusX = STATE.originX + (STATE.alongX ? focusShiftU : 0.0);
        double focusZ = STATE.originZ + (STATE.alongX ? 0.0 : focusShiftU);
        Vec3d focus = new Vec3d(focusX, STATE.originY + 1.15, focusZ);

        double localU = Math.sin(sweepRad) * radius * 0.72;
        double localW = Math.cos(sweepRad) * radius;

        Vec3d candPlus = new Vec3d(
                STATE.originX + (STATE.alongX ? localU : localW),
                eyeY,
                STATE.originZ + (STATE.alongX ? localW : localU));
        Vec3d candMinus = new Vec3d(
                STATE.originX + (STATE.alongX ? localU : -localW),
                eyeY,
                STATE.originZ + (STATE.alongX ? -localW : localU));

        if (!STATE.sideLocked && area != null) {
            boolean plusClear = isSightClear(area, focusedEntity, focus, candPlus);
            boolean minusClear = isSightClear(area, focusedEntity, focus, candMinus);
            STATE.sideSign = (!plusClear && minusClear) ? -1 : 1;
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

        return new SoccerCloseupCamera.CameraOverride(outX, outY, outZ, outYaw, outPitch, blend > 0.01);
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
            if (dist > 0.40) {
                double pulled = Math.max(0.85, dist - 0.28);
                result = focus.add(fromFocus.multiply(pulled / dist));
            } else {
                result = focus.add(0.0, 0.65, 0.0);
            }
        }
        if (result.y < minY) {
            result = new Vec3d(result.x, minY, result.z);
        }
        return result;
    }
}
