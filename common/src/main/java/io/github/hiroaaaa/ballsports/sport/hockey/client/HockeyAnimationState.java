package io.github.hiroaaaa.ballsports.sport.hockey.client;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pure Java 8 unified hockey animation state machine, joint-weld kinematics,
 * and real-time puck-tracking solver shared by first-person player, third-person player,
 * and Touhou Little Maid Bedrock/GeckoLib animators.
 *
 * <p>Zero Minecraft imports and zero coupling to {@code sport/soccer/} so unit tests
 * run standalone and {@code arch_check.js} stays strictly isolated.
 */
public final class HockeyAnimationState {
    private static final int MAX_TRACKED_ENTITIES = 256;

    public static final double TRACK_MAX_DIST = 2.60;
    public static final double TRACK_FADE_START_DIST = 2.00;
    public static final double TRACK_BEHIND_CUTOFF = -0.15;
    public static final float MAX_AIM_YAW_RAD = 0.65F;
    public static final float MIN_REACH_PITCH_RAD = -0.45F;
    public static final float MAX_REACH_PITCH_RAD = 0.42F;
    public static final float MAX_BLADE_TILT_RAD = 0.35F;
    public static final int SLAP_DEMO_WINDUP_TICKS = 8;

    // Promote before adding the partial tick so long-running worlds retain sub-frame precision.
    public static double sampleTime(long tick, float partial) {
        return (double) tick + partial;
    }

    public static final HockeyAnimationState DEFAULT = new HockeyAnimationState();

    public enum Action {
        NONE(0, 0),
        WRIST_SHOT(1, 10),
        SLAPSHOT_WINDUP(2, 0),
        SLAPSHOT_STRIKE(3, 14),
        PASS(4, 9),
        SAUCER_PASS(5, 11),
        DEKE_LEFT(6, 10),
        DEKE_RIGHT(7, 10),
        POKE_CHECK(8, 11),
        HOCKEY_STOP(9, 0),
        BUTTERFLY_SAVE(11, 14),
        GLOVE_SAVE(12, 11),
        CELEB_HOT_STICK(13, 52),
        CELEB_KNEE_SLIDE(14, 52),
        CELEB_SALUTE(15, 52),
        CELEB_WINDMILL_PUMP(16, 52);

        public final byte id;
        public final int durationTicks;

        Action(int id, int durationTicks) {
            this.id = (byte) id;
            this.durationTicks = durationTicks;
        }

        public boolean isContinuous() {
            return this == SLAPSHOT_WINDUP || this == HOCKEY_STOP;
        }

        public boolean isCelebration() {
            return this == CELEB_HOT_STICK || this == CELEB_KNEE_SLIDE
                    || this == CELEB_SALUTE || this == CELEB_WINDMILL_PUMP;
        }

        public static Action byId(int id) {
            for (Action a : values()) {
                if (a.id == id) {
                    return a;
                }
            }
            return NONE;
        }
    }

    /**
     * Local X and Y axes of the torso in ModelPart Z-Y-X rotation order, anchored at the hips.
     * Rebuilds sibling limb sockets so shoulders/neck/torso never detach during torso pitch/yaw/roll.
     */
    public static final class Joints {
        private float xx, xy, xz, yx, yy, yz, hipY, hipZ;

        public void set(float pitch, float yaw, float roll, float y, float z) {
            float cx = (float) Math.cos(pitch), sx = (float) Math.sin(pitch);
            float cy = (float) Math.cos(yaw), sy = (float) Math.sin(yaw);
            float cz = (float) Math.cos(roll), sz = (float) Math.sin(roll);
            xx = cz * cy;
            xy = sz * cy;
            xz = -sy;
            yx = cz * sy * sx - sz * cx;
            yy = sz * sy * sx + cz * cx;
            yz = cy * sx;
            hipY = y;
            hipZ = z;
        }

        public float x(float side, float height) { return xx * side - yx * height; }
        public float y(float side, float height) { return hipY + xy * side - yy * height; }
        public float z(float side, float height) { return hipZ + xz * side - yz * height; }
    }

    /**
     * Computes all 6 vanilla player sockets welded to the hip anchor.
     * Output layout (18 floats): body, head, rightArm, leftArm, rightLeg, leftLeg (each x, y, z).
     */
    public static void computeJointPivots(float bodyPitch, float bodyYaw, float bodyRoll,
                                          float bodyDropY, float baseHipY, float baseHipZ,
                                          Joints scratch, float[] out18) {
        Joints j = scratch != null ? scratch : new Joints();
        j.set(bodyPitch, bodyYaw, bodyRoll, baseHipY + bodyDropY, baseHipZ);
        writeSocket(j, 0.0F, 12.0F, out18, 0);
        writeSocket(j, 0.0F, 12.0F, out18, 3);
        writeSocket(j, -5.0F, 10.0F, out18, 6);
        writeSocket(j, 5.0F, 10.0F, out18, 9);
        writeSocket(j, -1.9F, 0.0F, out18, 12);
        writeSocket(j, 1.9F, 0.0F, out18, 15);
    }

    private static void writeSocket(Joints j, float side, float height, float[] out, int offset) {
        out[offset] = j.x(side, height);
        out[offset + 1] = j.y(side, height);
        out[offset + 2] = j.z(side, height);
    }

    /** Reusable zero-allocation output pose in standard Minecraft/Bedrock radians + stick offsets. */
    public static final class Pose {
        public Action action = Action.NONE;
        public float weight;
        public float carryYield;

        public float bodyPitch;
        public float bodyYaw;
        public float bodyRoll;
        public float bodyDropY;
        public boolean hasPivotDrop;

        public float headPitch;
        public float headYaw;
        public boolean hasHeadOverride;

        public float rightArmPitch;
        public float rightArmYaw;
        public float rightArmRoll;

        public float leftArmPitch;
        public float leftArmYaw;
        public float leftArmRoll;

        public float rightLegPitch;
        public float rightLegYaw;
        public float rightLegRoll;

        public float leftLegPitch;
        public float leftLegYaw;
        public float leftLegRoll;

        // First-person held-stick relative transform (meters & degrees)
        public float fpTx;
        public float fpTy;
        public float fpTz;
        public float fpRxDeg;
        public float fpRyDeg;
        public float fpRzDeg;

        // Third-person held-stick subtle blade orientation tweaks
        public float bladeTravel;
        public float tpTz;
        public float tpRxDeg;
        public float tpRzDeg;

        public void clear() {
            action = Action.NONE;
            weight = 0.0F;
            carryYield = 0.0F;
            bodyPitch = 0.0F;
            bodyYaw = 0.0F;
            bodyRoll = 0.0F;
            bodyDropY = 0.0F;
            hasPivotDrop = false;
            headPitch = 0.0F;
            headYaw = 0.0F;
            hasHeadOverride = false;
            rightArmPitch = 0.0F;
            rightArmYaw = 0.0F;
            rightArmRoll = 0.0F;
            leftArmPitch = 0.0F;
            leftArmYaw = 0.0F;
            leftArmRoll = 0.0F;
            rightLegPitch = 0.0F;
            rightLegYaw = 0.0F;
            rightLegRoll = 0.0F;
            leftLegPitch = 0.0F;
            leftLegYaw = 0.0F;
            leftLegRoll = 0.0F;
            fpTx = 0.0F;
            fpTy = 0.0F;
            fpTz = 0.0F;
            fpRxDeg = 0.0F;
            fpRyDeg = 0.0F;
            fpRzDeg = 0.0F;
            bladeTravel = 0.0F;
            tpTz = 0.0F;
            tpRxDeg = 0.0F;
            tpRzDeg = 0.0F;
        }
    }

    /** Per-entity smoothed real-time puck tracking parameters. */
    public static final class PuckTrackState {
        public float aimYaw;
        public float reachPitch;
        public float bladeTilt;
        public float stickhandlePhase;
        public float stickhandleSway;
        public float trackWeight;
        public double lastSampleTick = Double.NaN;
        public final Pose combined = new Pose();
        public double poseTick = Double.NaN;

        public void reset() {
            aimYaw = 0.0F;
            reachPitch = 0.0F;
            bladeTilt = 0.0F;
            stickhandlePhase = 0.0F;
            stickhandleSway = 0.0F;
            trackWeight = 0.0F;
            lastSampleTick = poseTick = Double.NaN;
        }
    }

    private static final class Entry {
        Action action = Action.NONE;
        double startTick;
        float intensity = 1.0F;
        float smoothedIntensity;
        boolean slapDemoChain;
        boolean continuous;
        double lastContinuousTick;
        double lastSmoothTick = Double.NaN;
    }

    private final Map<Integer, Entry> entries = new ConcurrentHashMap<Integer, Entry>();
    private final Map<Integer, PuckTrackState> trackStates = new ConcurrentHashMap<Integer, PuckTrackState>();

    public HockeyAnimationState() {
    }

    public void clearAll() {
        entries.clear();
        trackStates.clear();
    }

    /** Also expire off-screen actors whose poses are no longer sampled. */
    public void prune(long now) {
        if (!entries.isEmpty()) entries.values().removeIf(e -> e.continuous
                ? now - e.lastContinuousTick > 120
                : now - e.startTick >= (e.slapDemoChain
                        ? SLAP_DEMO_WINDUP_TICKS + Action.SLAPSHOT_STRIKE.durationTicks : e.action.durationTicks));
        if (!trackStates.isEmpty()) trackStates.values().removeIf(t ->
                Double.isNaN(t.lastSampleTick) || now - t.lastSampleTick > 120);
    }

    private void invalidatePose(int id) {
        PuckTrackState track = trackStates.get(id);
        if (track != null) track.poseTick = Double.NaN;
    }

    public boolean celebrating(int id, long now) {
        Entry e = entries.get(id);
        return e != null && e.action.isCelebration() && now >= e.startTick && now - e.startTick < e.action.durationTicks;
    }

    public void clearEntity(int entityId) {
        entries.remove(Integer.valueOf(entityId));
        trackStates.remove(Integer.valueOf(entityId));
    }

    public PuckTrackState trackStateFor(int entityId) {
        Integer key = Integer.valueOf(entityId);
        PuckTrackState st = trackStates.get(key);
        if (st == null) {
            if (trackStates.size() >= MAX_TRACKED_ENTITIES) {
                trimOldestTracks();
            }
            st = new PuckTrackState();
            PuckTrackState prev = trackStates.putIfAbsent(key, st);
            return prev != null ? prev : st;
        }
        return st;
    }

    public void trigger(int entityId, Action action, float intensity, double nowTick) {
        invalidatePose(entityId);
        if (action == null || action == Action.NONE) {
            entries.remove(Integer.valueOf(entityId));
            return;
        }
        if (action.isContinuous()) {
            setContinuous(entityId, action, intensity, nowTick);
            return;
        }
        ensureCapacity(entries);
        Entry e = entries.computeIfAbsent(Integer.valueOf(entityId), k -> new Entry());
        e.action = action;
        e.startTick = nowTick;
        e.intensity = clamp(Float.isFinite(intensity) ? intensity : 1.0F, 0.20F, 1.0F);
        e.smoothedIntensity = e.intensity;
        e.slapDemoChain = false;
        e.continuous = false;
    }

    /** Chains SLAPSHOT_WINDUP (0->1 over 8 ticks) straight into SLAPSHOT_STRIKE (14 ticks). */
    public void triggerSlapDemo(int entityId, double nowTick) {
        invalidatePose(entityId);
        ensureCapacity(entries);
        Entry e = entries.computeIfAbsent(Integer.valueOf(entityId), k -> new Entry());
        e.action = Action.SLAPSHOT_WINDUP;
        e.startTick = nowTick;
        e.intensity = 1.0F;
        e.smoothedIntensity = 0.0F;
        e.slapDemoChain = true;
        e.continuous = false;
    }

    public void setContinuous(int entityId, Action action, float intensity, double nowTick) {
        invalidatePose(entityId);
        Integer key = Integer.valueOf(entityId);
        float safe = Float.isFinite(intensity) ? clamp01(intensity) : 0.0F;
        if (action == null || action == Action.NONE || !action.isContinuous() || safe <= 0.01F) {
            Entry existing = entries.get(key);
            if (existing != null && existing.continuous && (action == null || action == Action.NONE || existing.action == action)) {
                entries.remove(key);
            }
            return;
        }
        ensureCapacity(entries);
        Entry e = entries.computeIfAbsent(key, k -> new Entry());
        if (action == Action.HOCKEY_STOP && !e.continuous && e.action != Action.NONE
                && nowTick - e.startTick < e.action.durationTicks) return;
        if (e.action != action || !e.continuous) {
            e.action = action;
            e.startTick = nowTick;
            e.lastSmoothTick = Double.NaN;
            e.smoothedIntensity = safe;
            e.slapDemoChain = false;
            e.continuous = true;
        }
        e.intensity = safe;
        e.lastContinuousTick = nowTick;
    }

    /** Samples active strike/windup/stop pose for the given entity at {@code nowTick}. Returns false if idle. */
    public boolean sample(int entityId, double nowTick, Pose out) {
        out.clear();
        Integer key = Integer.valueOf(entityId);
        Entry e = entries.get(key);
        if (e == null || e.action == Action.NONE) {
            return false;
        }
        if (e.slapDemoChain) {
            double elapsed = nowTick - e.startTick;
            if (elapsed < 0.0) {
                return false;
            }
            if (elapsed < SLAP_DEMO_WINDUP_TICKS) {
                float charge = smooth01((float) (elapsed / SLAP_DEMO_WINDUP_TICKS));
                evaluateSlapshotWindup(charge, out);
                return true;
            }
            double strikeElapsed = elapsed - SLAP_DEMO_WINDUP_TICKS;
            if (strikeElapsed >= Action.SLAPSHOT_STRIKE.durationTicks) {
                entries.remove(key);
                return false;
            }
            float p = (float) (strikeElapsed / Action.SLAPSHOT_STRIKE.durationTicks);
            evaluateSlapshotStrike(p, 1.0F, out);
            return true;
        }
        if (e.continuous) {
            if (nowTick - e.lastContinuousTick > 120.0) {
                // Safety timeout so disconnected/missed stop packets never lock a pose forever.
                entries.remove(key);
                return false;
            }
            if (nowTick > e.lastSmoothTick || Double.isNaN(e.lastSmoothTick)) {
                e.smoothedIntensity = lerp(e.smoothedIntensity, e.intensity, 0.35F);
                e.lastSmoothTick = nowTick;
            }
            if (e.action == Action.SLAPSHOT_WINDUP) {
                evaluateSlapshotWindup(e.smoothedIntensity, out);
                return true;
            }
            if (e.action == Action.HOCKEY_STOP) {
                evaluateHockeyStop(e.smoothedIntensity, out);
                return true;
            }
            return false;
        }
        double elapsed = nowTick - e.startTick;
        if (elapsed < 0.0 || elapsed >= e.action.durationTicks) {
            entries.remove(key);
            return false;
        }
        float p = (float) (elapsed / e.action.durationTicks);
        float amp = e.intensity;
        switch (e.action) {
            case BUTTERFLY_SAVE:
            case GLOVE_SAVE:
                evaluateSave(e.action, p, out);
                return true;
            case WRIST_SHOT:
                evaluateWristShot(p, amp, out);
                return true;
            case SLAPSHOT_STRIKE:
                evaluateSlapshotStrike(p, amp, out);
                return true;
            case PASS:
                evaluatePass(p, amp, out);
                return true;
            case SAUCER_PASS:
                evaluateSaucerPass(p, amp, out);
                return true;
            case DEKE_LEFT:
                evaluateDeke(p, -1.0F, amp, out);
                return true;
            case DEKE_RIGHT:
                evaluateDeke(p, 1.0F, amp, out);
                return true;
            case POKE_CHECK:
                evaluatePokeCheck(p, amp, out);
                return true;
            case CELEB_HOT_STICK:
                evaluateCelebHotStick(p, out);
                return true;
            case CELEB_KNEE_SLIDE:
                evaluateCelebKneeSlide(p, out);
                return true;
            case CELEB_SALUTE:
                evaluateCelebSalute(p, out);
                return true;
            case CELEB_WINDMILL_PUMP:
                evaluateCelebWindmillPump(p, out);
                return true;
            default:
                return false;
        }
    }

    /**
     * Real-time puck tracking solver in entity body-facing horizontal frame:
     * {@code +localFwd} = straight ahead, {@code +localLat} = entity's RIGHT side.
     */
    public static void solvePuckTracking(boolean hasPuck, double localFwd, double localLat, double localY,
                                         double moveSpeedBlocksPerSec, boolean braking,
                                         double dtSec, PuckTrackState state) {
        double dt = clampDouble(Double.isFinite(dtSec) ? dtSec : 0.05, 0.0, 0.25);
        double dist = Math.hypot(localFwd, localLat);
        boolean inCone = hasPuck
                && Double.isFinite(localFwd) && Double.isFinite(localLat) && Double.isFinite(localY)
                && localFwd >= TRACK_BEHIND_CUTOFF
                && dist <= TRACK_MAX_DIST;

        float targetYaw = 0.0F;
        float targetPitch = 0.0F;
        float targetTilt = 0.0F;
        float targetWeight = 0.0F;

        if (inCone) {
            float rawYaw = (float) Math.atan2(localLat, Math.max(0.35, localFwd));
            float rawPitch = (float) (-0.18 + (dist - 0.95) * 0.28 + (-localY) * 0.14);
            float rawTilt = (float) (localLat * 0.26);

            float distFade = 1.0F - smoothstep((float) TRACK_FADE_START_DIST, (float) TRACK_MAX_DIST, (float) dist);
            float fwdFade = smoothstep((float) TRACK_BEHIND_CUTOFF, 0.12F, (float) localFwd);
            targetWeight = clamp01(distFade * fwdFade);
            targetYaw = clamp(rawYaw, -MAX_AIM_YAW_RAD, MAX_AIM_YAW_RAD) * targetWeight;
            targetPitch = clamp(rawPitch, MIN_REACH_PITCH_RAD, MAX_REACH_PITCH_RAD) * targetWeight;
            targetTilt = clamp(rawTilt, -MAX_BLADE_TILT_RAD, MAX_BLADE_TILT_RAD) * targetWeight;
        }

        double kAim = inCone ? 14.0 : 16.0;
        double kWeight = inCone ? 10.0 : 12.0;
        float aAim = (float) (1.0 - Math.exp(-kAim * dt));
        float aWeight = (float) (1.0 - Math.exp(-kWeight * dt));

        state.aimYaw = lerp(state.aimYaw, targetYaw, aAim);
        state.reachPitch = lerp(state.reachPitch, targetPitch, aAim);
        state.bladeTilt = lerp(state.bladeTilt, targetTilt, aAim);
        state.trackWeight = lerp(state.trackWeight, targetWeight, aWeight);

        if (state.trackWeight < 0.002F && !inCone) {
            state.trackWeight = 0.0F;
        }
        if (Math.abs(state.aimYaw) < 0.001F && targetYaw == 0.0F) {
            state.aimYaw = 0.0F;
        }
        if (Math.abs(state.reachPitch) < 0.001F && targetPitch == 0.0F) {
            state.reachPitch = 0.0F;
        }
        if (Math.abs(state.bladeTilt) < 0.001F && targetTilt == 0.0F) {
            state.bladeTilt = 0.0F;
        }

        // Gentle stickhandling weave when moving forward/carrying; decays cleanly when idle or braking.
        double speed = Double.isFinite(moveSpeedBlocksPerSec) ? Math.max(0.0, moveSpeedBlocksPerSec) : 0.0;
        float moveFactor = braking ? 0.0F : smoothstep(0.55F, 3.2F, (float) speed);
        float targetSway = 0.0F;
        if (moveFactor > 0.01F && state.trackWeight > 0.05F) {
            state.stickhandlePhase += (float) (dt * (4.2 + Math.min(4.0, speed) * 0.45));
            if (state.stickhandlePhase > (float) (Math.PI * 2.0)) {
                state.stickhandlePhase -= (float) (Math.PI * 2.0);
            }
            targetSway = (float) Math.sin(state.stickhandlePhase) * 0.065F * moveFactor * state.trackWeight;
        }
        state.stickhandleSway = lerp(state.stickhandleSway, targetSway, (float) (1.0 - Math.exp(-12.0 * dt)));
    }

    /**
     * Evaluates athletic two-hand stick carry posture dynamically driven by puck tracking.
     * In ModelPart right-hand coords, +yaw turns forward toward -X (entity RIGHT).
     */
    public static void evaluateCarryPose(PuckTrackState track, boolean maidScale, Pose out) {
        out.clear();
        float s = maidScale ? 0.85F : 1.0F;
        float yaw = track != null ? clamp(track.aimYaw + track.stickhandleSway, -MAX_AIM_YAW_RAD, MAX_AIM_YAW_RAD) : 0.0F;
        float reach = track != null ? clamp(track.reachPitch, MIN_REACH_PITCH_RAD, MAX_REACH_PITCH_RAD) : 0.0F;
        float tilt = track != null ? clamp(track.bladeTilt, -MAX_BLADE_TILT_RAD, MAX_BLADE_TILT_RAD) : 0.0F;
        float tw = track != null ? clamp01(track.trackWeight) : 0.0F;

        out.action = Action.NONE;
        out.weight = 1.0F;
        out.carryYield = 0.0F;

        // Athletic crouch: torso leans gently forward, knees bend, hips drop slightly
        out.bodyPitch = (0.18F + Math.max(0.0F, reach) * 0.22F * tw) * s;
        out.bodyYaw = yaw * 0.40F * s;
        out.bodyRoll = yaw * 0.08F * s;
        out.bodyDropY = (0.45F + 0.35F * tw) * s;
        out.hasPivotDrop = true;

        out.headPitch = -0.10F * s + reach * 0.16F * tw;
        out.headYaw = yaw * 0.28F * tw;
        out.hasHeadOverride = tw > 0.05F;

        // Right arm low on shaft, pointing toward puck; left arm crosses in front to grip upper/mid shaft
        out.rightArmPitch = -0.68F + reach * 0.62F * tw;
        out.rightArmYaw = -0.14F + yaw * 0.65F;
        out.rightArmRoll = 0.08F + tilt * 0.35F;

        out.leftArmPitch = -0.62F + reach * 0.38F * tw;
        out.leftArmYaw = 0.48F + yaw * 0.55F;
        out.leftArmRoll = -0.18F + tilt * 0.20F;

        // Balanced athletic knee stagger
        out.rightLegPitch = (0.16F + 0.06F * tw) * s;
        out.rightLegYaw = 0.04F * s;
        out.rightLegRoll = 0.05F * s;

        out.leftLegPitch = (0.12F + 0.05F * tw) * s;
        out.leftLegYaw = -0.04F * s;
        out.leftLegRoll = -0.05F * s;

        // First-person low carry along bottom edge of view (crosshair unobstructed)
        out.fpTx = 0.14F * yaw + 0.08F * trackSway(track);
        out.fpTy = -0.10F - 0.10F * tw - Math.max(0.0F, reach) * 0.08F;
        out.fpTz = -0.06F * tw - Math.max(0.0F, reach) * 0.22F;
        out.fpRxDeg = -8.0F - reach * 22.0F;
        out.fpRyDeg = -yaw * 34.0F;
        out.fpRzDeg = 4.0F + tilt * 24.0F;
    }

    private static float trackSway(PuckTrackState track) {
        return track != null ? track.stickhandleSway : 0.0F;
    }

    /** Returns how much dynamic carry tracking stays active alongside the sampled strike pose. */
    public static float carryBlendWeight(Pose strikePose) {
        if (strikePose == null || strikePose.action == Action.NONE || strikePose.weight <= 0.001F) {
            return 1.0F;
        }
        return clamp01(1.0F - strikePose.carryYield);
    }

    /** Smoothly blends dynamic carry pose with active strike/windup/stop pose (mutually yielding). */
    public static void blendCarryAndStrike(Pose carry, Pose strike, Pose out) {
        float strikeW = (strike != null && strike.action != Action.NONE) ? clamp01(strike.weight) : 0.0F;
        float carryW = carryBlendWeight(strike);
        if (strikeW <= 0.001F) {
            copyPose(carry, out);
            return;
        }
        out.action = strike.action;
        out.weight = Math.max(carry.weight * carryW, strikeW);
        out.carryYield = strike.carryYield;

        float cw = carryW;
        float sw = strikeW;
        float sum = cw + sw;
        if (sum > 1.0F) {
            cw /= sum;
            sw /= sum;
        }
        out.bodyPitch = carry.bodyPitch * cw + strike.bodyPitch * sw;
        out.bodyYaw = carry.bodyYaw * cw + strike.bodyYaw * sw;
        out.bodyRoll = carry.bodyRoll * cw + strike.bodyRoll * sw;
        out.bodyDropY = carry.bodyDropY * cw + strike.bodyDropY * sw;
        out.hasPivotDrop = carry.hasPivotDrop || strike.hasPivotDrop;

        out.hasHeadOverride = carry.hasHeadOverride || strike.hasHeadOverride;
        out.headPitch = carry.headPitch * cw + strike.headPitch * sw;
        out.headYaw = carry.headYaw * cw + strike.headYaw * sw;

        out.rightArmPitch = carry.rightArmPitch * cw + strike.rightArmPitch * sw;
        out.rightArmYaw = carry.rightArmYaw * cw + strike.rightArmYaw * sw;
        out.rightArmRoll = carry.rightArmRoll * cw + strike.rightArmRoll * sw;

        out.leftArmPitch = carry.leftArmPitch * cw + strike.leftArmPitch * sw;
        out.leftArmYaw = carry.leftArmYaw * cw + strike.leftArmYaw * sw;
        out.leftArmRoll = carry.leftArmRoll * cw + strike.leftArmRoll * sw;

        out.rightLegPitch = carry.rightLegPitch * cw + strike.rightLegPitch * sw;
        out.rightLegYaw = carry.rightLegYaw * cw + strike.rightLegYaw * sw;
        out.rightLegRoll = carry.rightLegRoll * cw + strike.rightLegRoll * sw;

        out.leftLegPitch = carry.leftLegPitch * cw + strike.leftLegPitch * sw;
        out.leftLegYaw = carry.leftLegYaw * cw + strike.leftLegYaw * sw;
        out.leftLegRoll = carry.leftLegRoll * cw + strike.leftLegRoll * sw;

        out.fpTx = carry.fpTx * cw + strike.fpTx * sw;
        out.fpTy = carry.fpTy * cw + strike.fpTy * sw;
        out.fpTz = carry.fpTz * cw + strike.fpTz * sw;
        out.fpRxDeg = carry.fpRxDeg * cw + strike.fpRxDeg * sw;
        out.fpRyDeg = carry.fpRyDeg * cw + strike.fpRyDeg * sw;
        out.fpRzDeg = carry.fpRzDeg * cw + strike.fpRzDeg * sw;

        out.bladeTravel = strike.bladeTravel;
        out.tpTz = carry.tpTz * cw + strike.tpTz * sw;
        out.tpRxDeg = carry.tpRxDeg * cw + strike.tpRxDeg * sw;
        out.tpRzDeg = carry.tpRzDeg * cw + strike.tpRzDeg * sw;
    }

    private static void evaluateSave(Action action, float p, Pose out) {
        boolean low = action == Action.BUTTERFLY_SAVE;
        out.action = action;
        out.weight = out.carryYield = envInOut(p, .15F, .60F);
        out.hasPivotDrop = out.hasHeadOverride = true;
        out.bodyDropY = low ? 5.4F : 1.1F;
        out.bodyPitch = low ? .36F : .12F;
        out.headPitch = -out.bodyPitch;
        out.bodyYaw = low ? 0 : .48F;
        out.bodyRoll = low ? 0 : -.22F;
        out.rightLegPitch = out.leftLegPitch = low ? .85F : .25F;
        out.leftLegRoll = -(out.rightLegRoll = low ? .97F : .26F);
        out.leftLegYaw = -(out.rightLegYaw = low ? -.55F : -.18F);
        out.rightArmPitch = low ? -.65F : -.92F;
        out.leftArmPitch = low ? -.9F : -2.18F;
        out.rightArmYaw = -.51F;
        out.leftArmYaw = .82F;
        out.rightArmRoll = .42F;
        out.leftArmRoll = -.57F;
        out.tpRzDeg = low ? 65 : 18;
        out.fpRzDeg = out.tpRzDeg;
        out.fpTy = low ? -.18F : .12F;
    }

    /** Hot Stick: blade laid flat ahead on ice while both hands fan/warm alternately over the "red-hot" stick. */
    private static void evaluateCelebHotStick(float p, Pose out) {
        float env = envInOut(p, 0.12F, 0.82F);
        float fan = (float) Math.sin(p * Math.PI * 10.0);
        out.action = Action.CELEB_HOT_STICK;
        out.weight = env;
        out.carryYield = 1.0F;
        out.hasPivotDrop = true;
        out.hasHeadOverride = true;
        out.bodyDropY = 1.35F * env;
        out.bodyPitch = 0.36F * env;
        out.bodyYaw = 0.08F * fan * env;
        out.bodyRoll = 0.05F * fan * env;
        out.headPitch = 0.22F * env;
        out.headYaw = -0.06F * fan * env;
        out.rightArmPitch = (-1.05F + 0.22F * fan) * env;
        out.rightArmYaw = (-0.28F - 0.14F * fan) * env;
        out.rightArmRoll = (0.12F + 0.16F * fan) * env;
        out.leftArmPitch = (-1.05F - 0.22F * fan) * env;
        out.leftArmYaw = (0.28F - 0.14F * fan) * env;
        out.leftArmRoll = (-0.12F + 0.16F * fan) * env;
        out.rightLegPitch = 0.26F * env;
        out.leftLegPitch = -0.18F * env;
        out.rightLegRoll = 0.14F * env;
        out.leftLegRoll = -0.14F * env;
        out.bladeTravel = 0.18F * env;
        out.tpRzDeg = 72.0F * env;
    }

    /** Knee Slide: low drop onto bent knees gliding across ice with arms thrown wide and fist-pumping upward. */
    private static void evaluateCelebKneeSlide(float p, Pose out) {
        float env = envInOut(p, 0.14F, 0.80F);
        float pump = (float) Math.sin(p * Math.PI * 6.0);
        out.action = Action.CELEB_KNEE_SLIDE;
        out.weight = env;
        out.carryYield = 1.0F;
        out.hasPivotDrop = true;
        out.hasHeadOverride = true;
        out.bodyDropY = 3.6F * env;
        out.bodyPitch = -0.18F * env;
        out.bodyYaw = 0.06F * pump * env;
        out.bodyRoll = 0.04F * pump * env;
        out.headPitch = -0.18F * env;
        out.rightArmPitch = (-2.05F + 0.22F * pump) * env;
        out.rightArmYaw = -0.15F * env;
        out.rightArmRoll = (0.62F + 0.14F * pump) * env;
        out.leftArmPitch = (-1.95F - 0.20F * pump) * env;
        out.leftArmYaw = 0.15F * env;
        out.leftArmRoll = (-0.62F - 0.14F * pump) * env;
        out.rightLegPitch = 1.05F * env;
        out.leftLegPitch = 1.05F * env;
        out.rightLegRoll = 0.28F * env;
        out.leftLegRoll = -0.28F * env;
        out.tpRzDeg = 18.0F * env;
    }

    /** Ice Salute: proud upright glide, right hand raised cleanly to brow in salute, left arm balancing stick. */
    private static void evaluateCelebSalute(float p, Pose out) {
        float env = envInOut(p, 0.15F, 0.82F);
        float glide = (float) Math.sin(p * Math.PI * 2.0);
        out.action = Action.CELEB_SALUTE;
        out.weight = env;
        out.carryYield = 1.0F;
        out.hasPivotDrop = true;
        out.hasHeadOverride = true;
        out.bodyDropY = 0.15F * env;
        out.bodyPitch = -0.06F * env;
        out.bodyYaw = 0.10F * glide * env;
        out.bodyRoll = -0.05F * glide * env;
        out.headPitch = -0.12F * env;
        out.headYaw = 0.08F * glide * env;
        out.rightArmPitch = -2.18F * env;
        out.rightArmYaw = -0.58F * env;
        out.rightArmRoll = 0.34F * env;
        out.leftArmPitch = -0.32F * env;
        out.leftArmYaw = 0.18F * env;
        out.leftArmRoll = -0.26F * env;
        out.rightLegPitch = -0.12F * glide * env;
        out.leftLegPitch = 0.12F * glide * env;
        out.rightLegRoll = 0.10F * env;
        out.leftLegRoll = -0.10F * env;
    }

    /** Windmill Pump: energetic stride with big overhead windmill uppercut fist-pumps. */
    private static void evaluateCelebWindmillPump(float p, Pose out) {
        float env = envInOut(p, 0.12F, 0.82F);
        float cycle = (float) (p * Math.PI * 5.0);
        float sinC = (float) Math.sin(cycle);
        float cosC = (float) Math.cos(cycle);
        out.action = Action.CELEB_WINDMILL_PUMP;
        out.weight = env;
        out.carryYield = 1.0F;
        out.hasPivotDrop = true;
        out.hasHeadOverride = true;
        out.bodyDropY = (0.45F - 0.35F * Math.max(0.0F, sinC)) * env;
        out.bodyPitch = (-0.08F + 0.10F * cosC) * env;
        out.bodyYaw = (0.34F * sinC) * env;
        out.bodyRoll = (-0.16F * cosC) * env;
        out.headPitch = -0.14F * env;
        out.headYaw = -0.18F * sinC * env;
        out.rightArmPitch = (-1.55F - 0.72F * sinC) * env;
        out.rightArmYaw = (-0.22F + 0.35F * cosC) * env;
        out.rightArmRoll = (0.48F + 0.36F * cosC) * env;
        out.leftArmPitch = (-0.75F + 0.32F * sinC) * env;
        out.leftArmYaw = (0.24F - 0.16F * cosC) * env;
        out.leftArmRoll = (-0.36F - 0.18F * cosC) * env;
        out.rightLegPitch = (0.34F * sinC) * env;
        out.leftLegPitch = (-0.34F * sinC) * env;
        out.rightLegRoll = 0.16F * env;
        out.leftLegRoll = -0.16F * env;
    }

    private static void evaluateWristShot(float p, float amp, Pose out) {
        // 3-phase: 0..0.25 quick pull-back, 0.25..0.60 explosive wrist snap, 0.60..1.0 recover
        float env = envInOut(p, 0.14F, 0.62F);
        float pull = p < 0.25F ? smooth01(p / 0.25F) : Math.max(0.0F, 1.0F - (p - 0.25F) / 0.18F);
        float snap = p < 0.22F ? 0.0F : (p < 0.62F ? (float) Math.sin(((p - 0.22F) / 0.40F) * Math.PI) : 0.0F);
        float w = env * amp;

        out.action = Action.WRIST_SHOT;
        out.bladeTravel = .38F * (float) Math.sin(Math.PI * Math.min(1, p / .62F));
        out.weight = w;
        out.carryYield = clamp01(env * 1.15F);

        out.bodyPitch = (0.20F + 0.14F * snap) * w;
        out.bodyYaw = (0.28F * pull - 0.44F * snap) * w;
        out.bodyRoll = (-0.06F * snap) * w;
        out.bodyDropY = 0.72F * w;
        out.hasPivotDrop = true;

        out.rightArmPitch = (-0.70F - 0.30F * pull + 0.18F * snap);
        out.rightArmYaw = (-0.16F + 0.32F * pull - 0.48F * snap);
        out.rightArmRoll = 0.12F - 0.18F * snap;

        out.leftArmPitch = (-0.64F - 0.18F * pull + 0.12F * snap);
        out.leftArmYaw = (0.48F + 0.22F * pull - 0.36F * snap);
        out.leftArmRoll = -0.18F;

        out.rightLegPitch = 0.24F * w;
        out.leftLegPitch = 0.10F * w;

        out.fpTx = (0.10F * pull - 0.18F * snap) * amp;
        out.fpTy = (-0.06F + 0.05F * snap) * amp;
        out.fpTz = (0.10F * pull - 0.20F * snap) * amp;
        out.fpRxDeg = (18.0F * pull - 30.0F * snap) * amp;
        out.fpRyDeg = (-18.0F * pull + 26.0F * snap) * amp;
        out.fpRzDeg = (-12.0F * snap) * amp;
        out.tpRxDeg = -18.0F * snap * amp;
    }

    private static void evaluateSlapshotWindup(float charge01, Pose out) {
        float c = clamp01(charge01);
        float s = smooth01(c);

        out.action = Action.SLAPSHOT_WINDUP;
        out.weight = clamp01(0.25F + 0.75F * s);
        out.carryYield = clamp01(0.35F + 0.65F * s);

        out.bodyPitch = 0.18F + 0.12F * s;
        out.bodyYaw = 0.56F * s;
        out.bodyRoll = 0.10F * s;
        out.bodyDropY = 0.90F * s;
        out.hasPivotDrop = true;
        out.headPitch = -0.12F * s;
        out.headYaw = -0.44F * s;
        out.hasHeadOverride = true;

        // Draw past the outside hip while keeping the blade low.
        out.bladeTravel = -.78F * s;
        out.rightArmPitch = -0.54F - 0.24F * s;
        out.rightArmYaw = -0.70F * s;
        out.rightArmRoll = 0.34F * s;

        out.leftArmPitch = -0.70F - 0.18F * s;
        out.leftArmYaw = 0.62F + 0.18F * s;
        out.leftArmRoll = -0.14F;

        out.rightLegPitch = 0.30F * s;
        out.rightLegRoll = 0.10F * s;
        out.leftLegPitch = 0.18F * s;
        out.leftLegRoll = -0.10F * s;

        out.fpTx = 0.24F * s;
        out.fpTy = 0.28F * s;
        out.fpTz = 0.16F * s;
        out.fpRxDeg = 52.0F * s;
        out.fpRyDeg = -28.0F * s;
        out.fpRzDeg = -24.0F * s;
        out.tpRxDeg = 5.0F * s;
    }

    private static void evaluateSlapshotStrike(float p, float amp, Pose out) {
        float contact = io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyStickState.CONTACT_TICKS
                / (float) Action.SLAPSHOT_STRIKE.durationTicks;
        float env = 1 - smooth01(Math.max(0, (p - .48F) / .52F));
        float down = 1 - smooth01(Math.min(1, p / contact));
        float follow = smooth01(clamp01((p - contact) / .26F)) * env;
        float w = env * (.70F + .30F * amp);
        out.bladeTravel = -.78F * smooth01(amp) * down + .56F * follow;

        out.action = Action.SLAPSHOT_STRIKE;
        out.weight = w;
        out.carryYield = clamp01(env * 1.2F);

        out.bodyPitch = (0.28F + 0.14F * follow) * w;
        out.bodyYaw = (0.56F * down - 0.62F * follow);
        out.bodyRoll = (0.10F * down - 0.14F * follow);
        out.bodyDropY = (0.95F * (down + follow * 0.7F)) * w;
        out.hasPivotDrop = true;
        out.headPitch = -0.14F * w;
        out.headYaw = -(0.42F * down - 0.46F * follow) * 0.85F;
        out.hasHeadOverride = true;

        out.rightArmPitch = -0.78F * down - 0.80F * follow - 0.25F * (1.0F - down - follow * 0.5F);
        out.rightArmYaw = -0.70F * down + 0.52F * follow;
        out.rightArmRoll = 0.26F * down - 0.32F * follow;

        out.leftArmPitch = -0.88F * down - 0.82F * follow;
        out.leftArmYaw = 0.78F * down - 0.24F * follow;
        out.leftArmRoll = -0.18F;

        out.rightLegPitch = (0.28F * down + 0.16F * follow) * w;
        out.rightLegRoll = 0.08F * w;
        out.leftLegPitch = (0.16F * down + 0.34F * follow) * w;
        out.leftLegRoll = -0.08F * w;

        out.fpTx = (0.24F * down - 0.26F * follow) * amp;
        out.fpTy = (0.26F * down - 0.10F * follow + 0.14F * follow * follow) * amp;
        out.fpTz = (0.14F * down - 0.28F * follow) * amp;
        out.fpRxDeg = (50.0F * down - 58.0F * follow) * amp;
        out.fpRyDeg = (-28.0F * down + 34.0F * follow) * amp;
        out.fpRzDeg = (-22.0F * down + 24.0F * follow) * amp;
        out.tpRxDeg = (5.0F * down - 12.0F * follow) * amp;
    }

    private static void evaluatePass(float p, float amp, Pose out) {
        float env = envInOut(p, 0.18F, 0.62F);
        float sweep = (float) Math.sin(p * Math.PI);
        float w = env * amp;

        out.action = Action.PASS;
        out.bladeTravel = .34F * sweep;
        out.weight = w;
        out.carryYield = clamp01(env * 0.95F);

        out.bodyPitch = 0.20F * w;
        out.bodyYaw = -0.24F * sweep * w;
        out.bodyDropY = 0.55F * w;
        out.hasPivotDrop = true;

        out.rightArmPitch = -0.66F + 0.12F * sweep;
        out.rightArmYaw = -0.10F - 0.38F * sweep;
        out.rightArmRoll = 0.06F;

        out.leftArmPitch = -0.60F + 0.10F * sweep;
        out.leftArmYaw = 0.46F - 0.28F * sweep;
        out.leftArmRoll = -0.16F;

        out.rightLegPitch = 0.18F * w;
        out.leftLegPitch = 0.14F * w;

        out.fpTx = -0.16F * sweep * amp;
        out.fpTy = -0.05F * sweep * amp;
        out.fpTz = -0.12F * sweep * amp;
        out.fpRxDeg = -14.0F * sweep * amp;
        out.fpRyDeg = 20.0F * sweep * amp;
    }

    private static void evaluateSaucerPass(float p, float amp, Pose out) {
        float env = envInOut(p, 0.16F, 0.60F);
        float scoop = (float) Math.sin(p * Math.PI);
        float lift = p < 0.28F ? 0.0F : smooth01((p - 0.28F) / 0.35F) * (p < 0.70F ? 1.0F : 1.0F - smooth01((p - 0.70F) / 0.30F));
        float w = env * amp;

        out.action = Action.SAUCER_PASS;
        out.bladeTravel = .38F * scoop;
        out.weight = w;
        out.carryYield = clamp01(env * 1.05F);

        out.bodyPitch = (0.24F - 0.12F * lift) * w;
        out.bodyYaw = -0.28F * scoop * w;
        out.bodyDropY = (0.78F - 0.30F * lift) * w;
        out.hasPivotDrop = true;

        out.rightArmPitch = -0.58F - 0.38F * lift;
        out.rightArmYaw = -0.12F - 0.32F * scoop;
        out.rightArmRoll = 0.18F * scoop;

        out.leftArmPitch = -0.54F - 0.28F * lift;
        out.leftArmYaw = 0.46F - 0.24F * scoop;
        out.leftArmRoll = -0.22F;

        out.rightLegPitch = 0.22F * w;
        out.leftLegPitch = 0.14F * w;

        out.fpTx = -0.14F * scoop * amp;
        out.fpTy = (-0.08F * (1.0F - lift) + 0.14F * lift) * amp;
        out.fpTz = -0.16F * scoop * amp;
        out.fpRxDeg = (-10.0F * (1.0F - lift) + 28.0F * lift) * amp;
        out.fpRyDeg = 18.0F * scoop * amp;
        out.fpRzDeg = -18.0F * lift * amp;
    }

    private static void evaluateDeke(float p, float dir, float amp, Pose out) {
        // dir = +1 right, -1 left
        float env = envInOut(p, 0.15F, 0.65F);
        float snap = (float) Math.sin(p * Math.PI);
        float w = env * amp;

        out.action = dir > 0.0F ? Action.DEKE_RIGHT : Action.DEKE_LEFT;
        out.weight = w;
        out.carryYield = clamp01(env * 1.15F);

        out.bodyPitch = 0.22F * w;
        out.bodyYaw = 0.36F * dir * snap * w;
        out.bodyRoll = 0.18F * dir * snap * w;
        out.bodyDropY = 0.85F * snap * w;
        out.hasPivotDrop = true;

        out.rightArmPitch = -0.70F;
        out.rightArmYaw = -0.14F + 0.56F * dir * snap;
        out.rightArmRoll = 0.14F * dir * snap;

        out.leftArmPitch = -0.64F;
        out.leftArmYaw = 0.46F + 0.48F * dir * snap;
        out.leftArmRoll = -0.18F + 0.10F * dir * snap;

        out.rightLegPitch = 0.24F * w;
        out.rightLegRoll = 0.14F * dir * snap * w;
        out.leftLegPitch = 0.20F * w;
        out.leftLegRoll = 0.10F * dir * snap * w;

        out.fpTx = 0.28F * dir * snap * amp;
        out.fpTy = -0.04F * snap * amp;
        out.fpTz = -0.08F * snap * amp;
        out.fpRyDeg = -34.0F * dir * snap * amp;
        out.fpRzDeg = 16.0F * dir * snap * amp;
    }

    private static void evaluatePokeCheck(float p, float amp, Pose out) {
        float env = envInOut(p, 0.15F, 0.55F);
        float lunge = (float) Math.sin(p * Math.PI);
        float w = env * amp;

        out.action = Action.POKE_CHECK;
        out.bladeTravel = .52F * lunge;
        out.weight = w;
        out.carryYield = clamp01(env * 1.2F);

        out.bodyPitch = (0.16F + 0.26F * lunge) * w;
        out.bodyYaw = -0.16F * lunge * w;
        out.bodyDropY = 1.05F * lunge * w;
        out.hasPivotDrop = true;
        out.headPitch = -0.22F * lunge * w;
        out.hasHeadOverride = true;

        // One-handed extended lunge poke; left arm drops back for counterbalance
        out.rightArmPitch = -0.68F - 0.78F * lunge;
        out.rightArmYaw = -0.08F * lunge;
        out.rightArmRoll = 0.04F;

        out.leftArmPitch = -0.25F + 0.55F * lunge;
        out.leftArmYaw = 0.18F * (1.0F - lunge);
        out.leftArmRoll = -0.26F * lunge;

        out.rightLegPitch = -0.30F * lunge * w;
        out.leftLegPitch = 0.36F * lunge * w;

        out.fpTx = -0.04F * lunge * amp;
        out.fpTy = -0.06F * lunge * amp;
        out.fpTz = -0.36F * lunge * amp;
        out.fpRxDeg = -24.0F * lunge * amp;
        out.tpTz = -0.24F * lunge * amp;
    }

    private static void evaluateHockeyStop(float stopIntensity, Pose out) {
        float s = clamp01(stopIntensity);

        out.action = Action.HOCKEY_STOP;
        out.weight = s;
        out.carryYield = s;

        out.bodyPitch = 0.22F * s;
        out.bodyYaw = -0.46F * s;
        out.bodyRoll = 0.24F * s;
        out.bodyDropY = 1.15F * s;
        out.hasPivotDrop = true;
        out.headPitch = -0.14F * s;
        out.headYaw = 0.40F * s;
        out.hasHeadOverride = true;

        out.rightArmPitch = -0.52F;
        out.rightArmYaw = -0.34F * s;
        out.rightArmRoll = 0.18F * s;

        out.leftArmPitch = -0.58F;
        out.leftArmYaw = 0.56F;
        out.leftArmRoll = -0.24F * s;

        // Edged sideways skate carve
        out.rightLegPitch = 0.24F * s;
        out.rightLegYaw = -0.26F * s;
        out.rightLegRoll = 0.20F * s;
        out.leftLegPitch = 0.18F * s;
        out.leftLegYaw = -0.18F * s;
        out.leftLegRoll = 0.14F * s;

        out.fpTx = -0.10F * s;
        out.fpTy = -0.08F * s;
        out.fpTz = -0.04F * s;
        out.fpRyDeg = 18.0F * s;
        out.fpRzDeg = 16.0F * s;
    }

    private static void copyPose(Pose src, Pose dst) {
        dst.action = src.action;
        dst.weight = src.weight;
        dst.carryYield = src.carryYield;
        dst.bodyPitch = src.bodyPitch;
        dst.bodyYaw = src.bodyYaw;
        dst.bodyRoll = src.bodyRoll;
        dst.bodyDropY = src.bodyDropY;
        dst.hasPivotDrop = src.hasPivotDrop;
        dst.headPitch = src.headPitch;
        dst.headYaw = src.headYaw;
        dst.hasHeadOverride = src.hasHeadOverride;
        dst.rightArmPitch = src.rightArmPitch;
        dst.rightArmYaw = src.rightArmYaw;
        dst.rightArmRoll = src.rightArmRoll;
        dst.leftArmPitch = src.leftArmPitch;
        dst.leftArmYaw = src.leftArmYaw;
        dst.leftArmRoll = src.leftArmRoll;
        dst.rightLegPitch = src.rightLegPitch;
        dst.rightLegYaw = src.rightLegYaw;
        dst.rightLegRoll = src.rightLegRoll;
        dst.leftLegPitch = src.leftLegPitch;
        dst.leftLegYaw = src.leftLegYaw;
        dst.leftLegRoll = src.leftLegRoll;
        dst.fpTx = src.fpTx;
        dst.fpTy = src.fpTy;
        dst.fpTz = src.fpTz;
        dst.fpRxDeg = src.fpRxDeg;
        dst.fpRyDeg = src.fpRyDeg;
        dst.fpRzDeg = src.fpRzDeg;
        dst.bladeTravel = src.bladeTravel;
        dst.tpTz = src.tpTz;
        dst.tpRxDeg = src.tpRxDeg;
        dst.tpRzDeg = src.tpRzDeg;
    }

    private static void ensureCapacity(Map<Integer, Entry> map) {
        if (map.size() < MAX_TRACKED_ENTITIES) {
            return;
        }
        Iterator<Map.Entry<Integer, Entry>> it = map.entrySet().iterator();
        int remove = MAX_TRACKED_ENTITIES / 4;
        while (it.hasNext() && remove > 0) {
            it.next();
            it.remove();
            remove--;
        }
    }

    private void trimOldestTracks() {
        Iterator<Map.Entry<Integer, PuckTrackState>> it = trackStates.entrySet().iterator();
        int remove = MAX_TRACKED_ENTITIES / 4;
        while (it.hasNext() && remove > 0) {
            it.next();
            it.remove();
            remove--;
        }
    }

    private static float envInOut(float p, float fadeInEnd, float fadeOutStart) {
        if (p <= 0.0F || p >= 1.0F) {
            return 0.0F;
        }
        if (p < fadeInEnd) {
            return smooth01(p / fadeInEnd);
        }
        if (p > fadeOutStart) {
            return 1.0F - smooth01((p - fadeOutStart) / (1.0F - fadeOutStart));
        }
        return 1.0F;
    }

    private static float smooth01(float t) {
        float x = clamp01(t);
        return x * x * (3.0F - 2.0F * x);
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        if (Math.abs(edge1 - edge0) < 1.0e-6F) {
            return x >= edge1 ? 1.0F : 0.0F;
        }
        return smooth01((x - edge0) / (edge1 - edge0));
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static float clamp01(float v) {
        return clamp(v, 0.0F, 1.0F);
    }

    private static double clampDouble(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
