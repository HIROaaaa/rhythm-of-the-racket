package io.github.hiroaaaa.ballsports.sport.soccer.client;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pure Java 8 client-side soccer animation state machine & procedural pose evaluator.
 * Tracks per-entity discrete kick/dribble/cutback/tackle/header/GK-dive/celebration timelines plus
 * continuous charge-windup states and optional visual slow-motion time dilation during goal closeups.
 */
public final class SoccerAnimationState {
    /** Local X and Y axes of the torso in ModelPart Z-Y-X rotation order, anchored at the hips. */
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

    private static final int MAX_TRACKED_ENTITIES = 256;

    public enum Action {
        NONE(0, 0),
        DRIBBLE_TAP(1, 7),
        CUTBACK(2, 10),
        CHARGE_WINDUP(3, 0),
        KICK_SHOOT(4, 13),
        KICK_LOB(5, 13),
        KICK_PASS(6, 9),
        TACKLE_LUNGE(7, 12),
        HEADER(8, 11),
        GK_DIVE(9, 16),
        CLOSEUP_SHOOT(10, 14),
        CLOSEUP_VOLLEY(11, 14),
        CLOSEUP_HEADER(12, 13),
        CELEBRATE_CHEER(13, 40),
        GK_HOLD(14, 0),
        GK_THROW(15, 14),
        DRIBBLE_GOAL(16, 16),
        FLYING_KICK(17, 16),
        VOLLEY(18, 11),
        CELEBRATE_TURN(19, 40),
        CELEBRATE_ARCHER(20, 40),
        CELEBRATE_WINGS(21, 40),
        CHEST_TRAP(22, 10),
        THIGH_TRAP(23, 9);

        public boolean celebration() {
            return this == CELEBRATE_CHEER || this == CELEBRATE_TURN || this == CELEBRATE_ARCHER || this == CELEBRATE_WINGS;
        }

        public final byte id;
        public final int durationTicks;

        Action(int id, int durationTicks) {
            this.id = (byte) id;
            this.durationTicks = durationTicks;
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

    /** Reusable zero-allocation output pose in standard Minecraft/Bedrock radians. */
    public static final class Pose {
        public float lift, turn;
        public float bodyPitch;
        public float bodyYaw;
        public float bodyRoll;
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
        public float bodyDropY;
        public boolean hasPivotDrop;
        public float weight;
        public Action action = Action.NONE;
        public boolean rightFoot = true;

        public void reset() {
            lift = turn = 0;
            bodyPitch = 0.0F;
            bodyYaw = 0.0F;
            bodyRoll = 0.0F;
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
            bodyDropY = 0.0F;
            hasPivotDrop = false;
            weight = 0.0F;
            action = Action.NONE;
            rightFoot = true;
        }
    }

    private static final class Track {
        Action action = Action.NONE;
        double startTick;
        int durationTicks;
        float intensity;
        boolean rightFoot = true;
        boolean lastAlternateRight;

        boolean charging;
        float chargeRatio;
        boolean chargeRightFoot = true;
        double chargeExpireTick;

        boolean gkHolding;
        double gkHoldStartTick;
        double gkHoldExpireTick;
    }

    /** Isolated per-instance tracker (used both by production singleton and unit tests). */
    public static final class Tracker {
        private final Map<Integer, Track> tracks = new ConcurrentHashMap<Integer, Track>();
        private volatile boolean slowMoActive;
        private volatile double slowMoStartTick;
        private volatile double slowMoCoreEndTick;
        private volatile double slowMoEndTick;
        private volatile double slowMoCoreScale = 1.0;

        public void clear() {
            tracks.clear();
            clearSlowMoWindow();
        }

        public void setSlowMoWindow(double startTick, double coreEndTick, double endTick, float coreScale) {
            this.slowMoStartTick = startTick;
            this.slowMoCoreEndTick = Math.max(startTick, coreEndTick);
            this.slowMoEndTick = Math.max(this.slowMoCoreEndTick, endTick);
            this.slowMoCoreScale = Math.max(0.01, Math.min(1.0, coreScale));
            this.slowMoActive = true;
        }

        public void clearSlowMoWindow() {
            this.slowMoActive = false;
            this.slowMoCoreScale = 1.0;
        }

        /** Computes effective elapsed ticks between {@code startTick} and {@code nowTick} accounting for slow-mo dilation. */
        public double effectiveElapsed(double startTick, double nowTick, Action action) {
            double raw = nowTick - startTick;
            if (!slowMoActive || raw <= 0.0 || action.celebration()) {
                return raw;
            }
            if (nowTick <= slowMoStartTick || startTick >= slowMoEndTick) {
                return raw;
            }
            double s0 = Math.max(startTick, slowMoStartTick);
            double s1 = Math.min(nowTick, slowMoEndTick);
            if (s1 <= s0) {
                return raw;
            }
            double normalOutside = raw - (s1 - s0);
            // Core slow-mo segment runs at slowMoCoreScale; exit ramp averages (slowMoCoreScale + 1.0) / 2.
            double coreEnd = Math.min(s1, slowMoCoreEndTick);
            double coreLen = Math.max(0.0, coreEnd - s0);
            double rampStart = Math.max(s0, slowMoCoreEndTick);
            double rampLen = Math.max(0.0, s1 - rampStart);
            double dilatedInside = coreLen * slowMoCoreScale + rampLen * (0.5 * (slowMoCoreScale + 1.0));
            return normalOutside + dilatedInside;
        }

        public int size() {
            return tracks.size();
        }

        public void trigger(int entityId, Action action, float intensity, int footFlag, double nowTick) {
            if (action == null || action == Action.NONE) {
                return;
            }
            if (tracks.size() > MAX_TRACKED_ENTITIES) {
                pruneExpired(nowTick);
            }
            Track t = tracks.computeIfAbsent(Integer.valueOf(entityId), k -> new Track());
            if (action == Action.CHARGE_WINDUP) {
                setCharge(entityId, intensity >= 0.0F, intensity, footFlag >= 0, nowTick);
                return;
            }
            if (action == Action.GK_HOLD) {
                setGkHold(entityId, intensity >= 0.0F, nowTick);
                return;
            }
            if (action == Action.DRIBBLE_TAP && t.action != Action.NONE && t.action != Action.DRIBBLE_TAP
                    && effectiveElapsed(t.startTick, nowTick, t.action) < t.durationTicks) return;
            boolean useRight;
            if (footFlag > 0) {
                useRight = true;
            } else if (footFlag < 0) {
                useRight = false;
            } else {
                useRight = !t.lastAlternateRight;
                t.lastAlternateRight = useRight;
            }
            t.action = action;
            t.startTick = nowTick;
            t.durationTicks = Math.max(1, action.durationTicks);
            t.intensity = clamp01(intensity <= 0.0F ? 0.6F : intensity);
            t.rightFoot = useRight;
            if (action == Action.GK_THROW || action == Action.KICK_SHOOT || action == Action.KICK_LOB) {
                t.gkHolding = false;
            }
            if (action == Action.KICK_SHOOT || action == Action.KICK_LOB
                    || action == Action.KICK_PASS || action == Action.HEADER
                    || action == Action.FLYING_KICK || action == Action.VOLLEY
                    || action == Action.TACKLE_LUNGE || action == Action.GK_THROW
                    || action == Action.DRIBBLE_GOAL
                    || action == Action.CLOSEUP_SHOOT || action == Action.CLOSEUP_VOLLEY
                    || action == Action.CLOSEUP_HEADER) {
                t.charging = false;
                t.chargeRatio = 0.0F;
            }
        }

        public void setGkHold(int entityId, boolean active, double nowTick) {
            if (!active) {
                Track existing = tracks.get(Integer.valueOf(entityId));
                if (existing != null) {
                    existing.gkHolding = false;
                }
                return;
            }
            if (tracks.size() > MAX_TRACKED_ENTITIES) {
                pruneExpired(nowTick);
            }
            Track t = tracks.computeIfAbsent(Integer.valueOf(entityId), k -> new Track());
            if (!t.gkHolding) {
                t.gkHoldStartTick = nowTick;
            }
            t.gkHolding = true;
            t.gkHoldExpireTick = nowTick + 95.0;
            t.charging = false;
        }

        public void setCharge(int entityId, boolean active, float ratio, boolean rightFoot, double nowTick) {
            if (!active) {
                Track existing = tracks.get(Integer.valueOf(entityId));
                if (existing != null) {
                    existing.charging = false;
                    existing.chargeRatio = 0.0F;
                }
                return;
            }
            if (tracks.size() > MAX_TRACKED_ENTITIES) {
                pruneExpired(nowTick);
            }
            Track t = tracks.computeIfAbsent(Integer.valueOf(entityId), k -> new Track());
            t.charging = true;
            t.chargeRatio = clamp01(ratio);
            t.chargeRightFoot = rightFoot;
            t.chargeExpireTick = nowTick + 24.0;
        }

        public Action currentAction(int entityId, double nowTick) {
            Track t = tracks.get(Integer.valueOf(entityId));
            if (t == null) {
                return Action.NONE;
            }
            if (t.action != Action.NONE && t.action != Action.CHARGE_WINDUP && t.action != Action.GK_HOLD) {
                double elapsed = effectiveElapsed(t.startTick, nowTick, t.action);
                if (elapsed >= 0.0 && elapsed < t.durationTicks) {
                    return t.action;
                }
                if (elapsed >= t.durationTicks || elapsed < -40.0) {
                    t.action = Action.NONE;
                }
            }
            if (t.gkHolding && nowTick <= t.gkHoldExpireTick) {
                return Action.GK_HOLD;
            }
            if (t.gkHolding && nowTick > t.gkHoldExpireTick) {
                t.gkHolding = false;
            }
            if (t.charging && nowTick <= t.chargeExpireTick) {
                return Action.CHARGE_WINDUP;
            }
            if (t.charging && nowTick > t.chargeExpireTick) {
                t.charging = false;
                t.chargeRatio = 0.0F;
            }
            return Action.NONE;
        }

        public boolean isRightFoot(int entityId) {
            Track t = tracks.get(Integer.valueOf(entityId));
            return t == null || t.rightFoot;
        }

        public boolean sample(int entityId, double nowTick, Pose out) {
            out.reset();
            Track t = tracks.get(Integer.valueOf(entityId));
            if (t == null) {
                return false;
            }
            if (t.action != Action.NONE && t.action != Action.CHARGE_WINDUP && t.action != Action.GK_HOLD) {
                double elapsed = effectiveElapsed(t.startTick, nowTick, t.action);
                if (elapsed < -40.0 || elapsed >= t.durationTicks) {
                    t.action = Action.NONE;
                } else {
                    float progress = clamp01((float) (Math.max(0.0, elapsed) / t.durationTicks));
                    evaluatePose(t.action, progress, t.intensity, t.rightFoot, out);
                    return out.weight > 1.0e-4F;
                }
            }
            if (t.gkHolding) {
                if (nowTick > t.gkHoldExpireTick) {
                    t.gkHolding = false;
                    return false;
                }
                float scanPhase = (float) ((Math.max(0.0, nowTick - t.gkHoldStartTick) % 40.0) / 40.0);
                evaluatePose(Action.GK_HOLD, scanPhase, 1.0F, true, out);
                return out.weight > 1.0e-4F;
            }
            if (t.charging) {
                if (nowTick > t.chargeExpireTick) {
                    t.charging = false;
                    t.chargeRatio = 0.0F;
                    return false;
                }
                evaluatePose(Action.CHARGE_WINDUP, t.chargeRatio, t.chargeRatio, t.chargeRightFoot, out);
                return out.weight > 1.0e-4F;
            }
            return false;
        }

        private void pruneExpired(double nowTick) {
            Iterator<Map.Entry<Integer, Track>> it = tracks.entrySet().iterator();
            while (it.hasNext()) {
                Track t = it.next().getValue();
                boolean activeAction = t.action != Action.NONE
                        && effectiveElapsed(t.startTick, nowTick, t.action) < t.durationTicks + 10.0;
                boolean activeCharge = t.charging && nowTick <= t.chargeExpireTick;
                boolean activeHold = t.gkHolding && nowTick <= t.gkHoldExpireTick;
                if (!activeAction && !activeCharge && !activeHold) {
                    it.remove();
                }
            }
        }
    }

    private static final Tracker DEFAULT_TRACKER = new Tracker();

    private SoccerAnimationState() {
    }

    public static void setSlowMoWindow(double startTick, double coreEndTick, double endTick, float coreScale) {
        DEFAULT_TRACKER.setSlowMoWindow(startTick, coreEndTick, endTick, coreScale);
    }

    public static void clearSlowMoWindow() {
        DEFAULT_TRACKER.clearSlowMoWindow();
    }

    public static void trigger(int entityId, Action action, float intensity, int footFlag, double nowTick) {
        DEFAULT_TRACKER.trigger(entityId, action, intensity, footFlag, nowTick);
    }

    public static void setCharge(int entityId, boolean active, float ratio, boolean rightFoot, double nowTick) {
        DEFAULT_TRACKER.setCharge(entityId, active, ratio, rightFoot, nowTick);
    }

    public static void setGkHold(int entityId, boolean active, double nowTick) {
        DEFAULT_TRACKER.setGkHold(entityId, active, nowTick);
    }

    public static boolean sample(int entityId, double nowTick, Pose out) {
        return DEFAULT_TRACKER.sample(entityId, nowTick, out);
    }

    public static Action currentAction(int entityId, double nowTick) {
        return DEFAULT_TRACKER.currentAction(entityId, nowTick);
    }

    public static boolean isRightFoot(int entityId) {
        return DEFAULT_TRACKER.isRightFoot(entityId);
    }

    public static void clear() {
        DEFAULT_TRACKER.clear();
    }

    /**
     * Pure kinematic evaluator mapping (action, progress01, intensity, rightFoot) -> limb rotations (radians).
     * Convention: leg/arm pitch < 0 swings forward/upward; > 0 swings backward; body pitch > 0 leans forward;
     * right-side roll > 0 abducts outward, left-side roll < 0 abducts outward.
     * Every soccer action is sculpted for unmistakable third-person visual distinction.
     */
    public static void evaluatePose(Action action, float rawProgress, float rawIntensity,
                                    boolean rightFoot, Pose out) {
        out.reset();
        if (action == null || action == Action.NONE) {
            return;
        }
        float p = clamp01(rawProgress);
        float power = 0.65F + 0.35F * clamp01(rawIntensity);
        float side = rightFoot ? 1.0F : -1.0F;
        out.action = action;
        out.rightFoot = rightFoot;

        switch (action) {
            case DRIBBLE_TAP: {
                // Quick compact low-amplitude alternating tap + forward athletic crouch.
                float env = (float) Math.sin(p * Math.PI);
                float strike = p < 0.28F
                        ? -smoothstep(p / 0.28F) * 0.22F
                        : (float) Math.sin(((p - 0.28F) / 0.72F) * Math.PI);
                float kickPitch = -0.46F * power * strike;
                float kickRoll = -side * 0.16F * Math.max(0.0F, strike);
                float plantPitch = 0.22F * env;
                assignLegs(out, rightFoot, kickPitch, -side * 0.14F * env, kickRoll, plantPitch, 0.0F, 0.0F);
                out.bodyPitch = 0.26F * env;
                out.bodyYaw = -side * 0.12F * env;
                assignArms(out, rightFoot, 0.34F * env, 0.0F, side * 0.26F * env,
                        -0.38F * env, 0.0F, -side * 0.26F * env);
                out.weight = env;
                break;
            }
            case CUTBACK: {
                // Sharp lateral inside-hook sweep + strong counter-lean brake-turn torso roll/yaw.
                float env = (float) Math.sin(p * Math.PI);
                float peak = (float) Math.sin(Math.pow(p, 0.74) * Math.PI);
                float kickPitch = -0.52F * power * peak;
                float kickRoll = -side * 0.68F * peak;
                float kickYaw = -side * 0.72F * peak;
                float plantPitch = 0.36F * env;
                float plantRoll = side * 0.26F * env;
                assignLegs(out, rightFoot, kickPitch, kickYaw, kickRoll, plantPitch, 0.0F, plantRoll);
                out.bodyPitch = 0.22F * env;
                out.bodyYaw = side * 0.56F * peak;
                out.bodyRoll = side * 0.44F * peak;
                out.hasHeadOverride = true;
                out.headYaw = -side * 0.32F * peak;
                assignArms(out, rightFoot, -0.32F * peak, 0.0F, side * 0.88F * peak,
                        0.28F * peak, 0.0F, -side * 0.82F * peak);
                out.weight = Math.max(env, peak);
                break;
            }
            case CHARGE_WINDUP: {
                // Deep coiled back-swing preparing an explosive strike.
                float c = clamp01(rawProgress);
                float w = 0.42F + 0.58F * smoothstep(c);
                float backLegPitch = 0.34F + 1.05F * c;
                float backLegRoll = side * (0.08F + 0.16F * c);
                float plantPitch = -0.22F * c;
                assignLegs(out, rightFoot, backLegPitch, 0.0F, backLegRoll, plantPitch, 0.0F, 0.0F);
                out.bodyPitch = 0.18F * c;
                out.bodyYaw = side * (0.20F + 0.30F * c);
                out.bodyRoll = -side * 0.14F * c;
                assignArms(out, rightFoot, 0.32F + 0.42F * c, 0.0F, side * (0.42F + 0.44F * c),
                        -0.42F - 0.44F * c, 0.0F, -side * (0.44F + 0.44F * c));
                out.weight = w;
                break;
            }
            case KICK_PASS: {
                // Crisp open-hip side-foot push: kicking hip visibly abducted outward with controlled short recovery.
                float env = (float) Math.sin(p * Math.PI);
                float swing = p < 0.24F
                        ? 0.44F * (1.0F - smoothstep(p / 0.24F))
                        : -0.78F * power * (float) Math.sin(((p - 0.24F) / 0.76F) * Math.PI);
                float peak = (float) Math.sin(Math.pow(p, 0.82) * Math.PI);
                assignLegs(out, rightFoot, swing, side * 0.85F * peak, side * 0.48F * peak,
                        0.20F * env, 0.0F, -side * 0.08F * env);
                out.bodyPitch = 0.08F * env;
                out.bodyYaw = -side * 0.32F * peak;
                out.bodyRoll = -side * 0.12F * peak;
                assignArms(out, rightFoot, 0.26F * env, 0.0F, side * 0.46F * env,
                        -0.44F * env, 0.0F, -side * 0.46F * env);
                out.weight = Math.max(env, peak);
                break;
            }
            case KICK_SHOOT: {
                // Two-stage power instep drive: deep back-coil -> violent high leg whip & opposing arm counterbalance.
                float env = (float) Math.sin(p * Math.PI);
                float swing;
                if (p < 0.26F) {
                    float t = p / 0.26F;
                    swing = 1.25F * (1.0F - smoothstep(t)) - 0.48F * smoothstep(t);
                } else if (p < 0.66F) {
                    float t = (p - 0.26F) / 0.40F;
                    swing = -0.48F - 1.30F * (float) Math.sin(t * Math.PI * 0.5);
                } else {
                    float t = (p - 0.66F) / 0.34F;
                    swing = -1.78F * (1.0F - smoothstep(t));
                }
                float coil = p < 0.26F ? (1.0F - p / 0.26F) : 0.0F;
                float follow = p > 0.20F ? (float) Math.sin(clamp01((p - 0.20F) / 0.80F) * Math.PI) : 0.0F;
                assignLegs(out, rightFoot,
                        swing * power, -side * 0.20F * follow, -side * 0.18F * follow,
                        0.32F * follow - 0.22F * coil, 0.0F, side * 0.08F * follow);
                out.bodyPitch = 0.18F * coil - 0.38F * power * follow;
                out.bodyYaw = side * 0.42F * coil - side * 0.62F * follow;
                out.bodyRoll = -side * 0.32F * follow;
                assignArms(out, rightFoot,
                        0.82F * follow, 0.0F, side * 0.62F * env,
                        -1.26F * follow, -side * 0.24F * follow, -side * 0.58F * env);
                out.weight = Math.max(env, p < 0.40F ? 0.98F : env);
                break;
            }
            case KICK_LOB: {
                // Low-entry scoop & skyward loft: dramatic back-arch + upward chin tilt watching the chip arc.
                float env = (float) Math.sin(p * Math.PI);
                float scoop = p < 0.24F
                        ? 0.58F * (1.0F - smoothstep(p / 0.24F))
                        : -1.55F * power * (float) Math.sin(((p - 0.24F) / 0.76F) * Math.PI);
                float follow = p > 0.20F ? (float) Math.sin(clamp01((p - 0.20F) / 0.80F) * Math.PI) : 0.0F;
                assignLegs(out, rightFoot, scoop, side * 0.24F * follow, side * 0.28F * follow,
                        0.26F * env, 0.0F, 0.0F);
                out.bodyPitch = -0.46F * power * follow;
                out.bodyYaw = -side * 0.26F * follow;
                out.bodyRoll = -side * 0.20F * follow;
                out.hasHeadOverride = true;
                out.headPitch = -0.58F * follow;
                assignArms(out, rightFoot, 0.38F * follow, 0.0F, side * 0.88F * env,
                        -0.68F * follow, 0.0F, -side * 0.88F * env);
                out.weight = Math.max(env, p < 0.36F ? 0.95F : env);
                break;
            }
            case TACKLE_LUNGE: {
                // Low-center aggressive sliding/lunging stretch: deep forward torso drop + full-split legs.
                float env = (float) Math.sin(p * Math.PI);
                float peak = (float) Math.sin(Math.pow(p, 0.66) * Math.PI);
                assignLegs(out, rightFoot,
                        -1.48F * power * peak, 0.0F, side * 0.14F * peak,
                        1.05F * peak, 0.0F, -side * 0.20F * peak);
                out.bodyPitch = 0.62F * peak;
                out.bodyYaw = -side * 0.34F * peak;
                out.bodyRoll = -side * 0.24F * peak;
                out.hasHeadOverride = true;
                out.headPitch = -0.28F * peak;
                assignArms(out, rightFoot, 0.56F * peak, 0.0F, side * 0.82F * peak,
                        -0.66F * peak, 0.0F, -side * 0.78F * peak);
                out.weight = Math.max(env, peak);
                break;
            }
            case CHEST_TRAP:
            case THIGH_TRAP: {
                boolean chest = action == Action.CHEST_TRAP;
                float absorb = (float) Math.sin(Math.PI * Math.pow(p, .65));
                out.weight = absorb;
                out.hasHeadOverride = true;
                out.headPitch = (chest ? .44F : .58F) * absorb;
                out.bodyPitch = (chest ? -.38F : -.16F) * absorb;
                out.bodyYaw = side * .22F * absorb;
                assignArms(out, rightFoot, .38F * absorb, 0, side * .85F * absorb,
                        .38F * absorb, 0, -side * .85F * absorb);
                out.rightLegPitch = (chest ? -.24F : -1.12F) * absorb;
                out.leftLegPitch = .19F * absorb;
                break;
            }
            case HEADER: {
                // Pronounced back-arch -> snapping downward head whip + swept-back wing arms.
                float env = (float) Math.sin(p * Math.PI);
                float nod;
                if (p < 0.26F) {
                    nod = -0.56F * smoothstep(p / 0.26F);
                } else if (p < 0.62F) {
                    float t = (p - 0.26F) / 0.36F;
                    nod = -0.56F + 1.60F * smoothstep(t);
                } else {
                    float t = (p - 0.62F) / 0.38F;
                    nod = 1.04F * (1.0F - smoothstep(t));
                }
                float peak = (float) Math.sin(Math.pow(p, 0.78) * Math.PI);
                out.hasHeadOverride = true;
                out.headPitch = nod * power;
                out.bodyPitch = nod * 0.64F * power;
                assignArms(out, rightFoot, 1.12F * peak, 0.0F, side * 0.64F * peak,
                        1.12F * peak, 0.0F, -side * 0.64F * peak);
                out.rightLegPitch = 0.46F * peak;
                out.leftLegPitch = -0.26F * peak;
                out.weight = Math.max(env, p < 0.40F ? 0.96F : env);
                break;
            }
            case GK_DIVE: {
                // VolleyDive-inspired full-body lateral horizontal stretch (~80 deg roll) + overhead twin-arm reach
                // + trailing extended legs + cushioned landing recovery over final 28%.
                float peak;
                if (p < 0.16F) {
                    peak = smoothstep(p / 0.16F);
                } else if (p < 0.72F) {
                    peak = 1.0F;
                } else {
                    peak = 1.0F - smoothstep((p - 0.72F) / 0.28F);
                }
                out.bodyPitch = 0.30F * peak;
                out.bodyRoll = side * 1.40F * peak; // ~80 deg horizontal dive tilt!
                out.bodyYaw = side * 0.26F * peak;
                out.bodyDropY = 9.5F * peak;
                out.hasPivotDrop = peak > 0.02F;
                out.hasHeadOverride = true;
                out.headYaw = side * 0.45F * peak;
                out.headPitch = -0.32F * peak;
                // Both arms fully extended overhead & slightly toward dive side protecting palms.
                out.rightArmPitch = -2.72F * peak;
                out.leftArmPitch = -2.66F * peak;
                out.rightArmRoll = (side * 0.36F + 0.18F) * peak;
                out.leftArmRoll = (side * 0.36F - 0.18F) * peak;
                // Trailing legs extended cleanly in flight, tucking smoothly on cushion recovery.
                out.rightLegPitch = (0.48F + (p > 0.72F ? 0.24F : 0.0F)) * peak;
                out.leftLegPitch = (0.36F + (p > 0.72F ? 0.18F : 0.0F)) * peak;
                out.rightLegRoll = -side * 0.42F * peak;
                out.leftLegRoll = -side * 0.42F * peak;
                out.weight = peak;
                break;
            }
            case GK_HOLD: {
                // Continuous chest-cradle hold: both arms tucked inward cradling the ball, sturdy lean, scanning head.
                float scan = (float) Math.sin(p * Math.PI * 2.0);
                out.bodyPitch = 0.12F;
                out.bodyYaw = 0.06F * scan;
                out.hasHeadOverride = true;
                out.headYaw = 0.42F * scan;
                out.headPitch = 0.06F;
                out.rightArmPitch = -1.26F;
                out.leftArmPitch = -1.26F;
                out.rightArmYaw = -0.48F;
                out.leftArmYaw = 0.48F;
                out.rightArmRoll = -0.22F;
                out.leftArmRoll = 0.22F;
                out.rightLegPitch = 0.08F;
                out.leftLegPitch = -0.08F;
                out.rightLegRoll = 0.08F;
                out.leftLegRoll = -0.08F;
                out.weight = 0.96F;
                break;
            }
            case GK_THROW: {
                // Two-stage overhand fast counter throw:
                // 0.00..0.42 coil back with throwing arm cocked high-back & off-arm pointing forward;
                // 0.42..1.00 explosive forward whip release & natural arm follow-through!
                float env = (float) Math.sin(p * Math.PI);
                if (p < 0.42F) {
                    float t = smoothstep(p / 0.42F);
                    out.bodyPitch = -0.22F * t;
                    out.bodyYaw = side * 0.62F * t;
                    out.bodyRoll = -side * 0.18F * t;
                    out.hasHeadOverride = true;
                    out.headYaw = -side * 0.35F * t;
                    assignArms(out, rightFoot,
                            -2.68F * t, side * 0.25F * t, side * 0.48F * t,
                            -1.22F * t, -side * 0.18F * t, -side * 0.28F * t);
                    assignLegs(out, rightFoot,
                            0.36F * t, 0.0F, side * 0.10F * t,
                            -0.44F * t, 0.0F, -side * 0.08F * t);
                    out.weight = Math.max(0.75F, t);
                } else {
                    float t = clamp01((p - 0.42F) / 0.58F);
                    float whip = smoothstep(Math.min(1.0F, t * 1.55F));
                    float decay = 1.0F - smoothstep(Math.max(0.0F, (t - 0.55F) / 0.45F));
                    float throwPitch = (-2.68F + 3.12F * whip) * decay;
                    float offPitch = (-1.22F + 2.05F * whip) * decay;
                    out.bodyPitch = (-0.22F + 0.58F * whip) * decay;
                    out.bodyYaw = (side * 0.62F - side * 1.24F * whip) * decay;
                    out.bodyRoll = (-side * 0.18F + side * 0.40F * whip) * decay;
                    out.hasHeadOverride = true;
                    out.headYaw = side * 0.18F * whip * decay;
                    assignArms(out, rightFoot,
                            throwPitch, -side * 0.32F * whip * decay, side * 0.24F * decay,
                            offPitch, 0.0F, -side * 0.36F * decay);
                    assignLegs(out, rightFoot,
                            (-0.48F * whip) * decay, 0.0F, 0.0F,
                            (0.42F * whip) * decay, 0.0F, 0.0F);
                    out.weight = Math.max(env, decay * 0.95F);
                }
                break;
            }
            case DRIBBLE_GOAL: {
                // Crisp close-range dribble-in poke & celebratory lean across the goal line.
                float env = (float) Math.sin(p * Math.PI);
                float poke = p < 0.35F
                        ? smoothstep(p / 0.35F)
                        : 1.0F - smoothstep((p - 0.35F) / 0.65F);
                assignLegs(out, rightFoot,
                        -1.15F * power * poke, side * 0.32F * poke, side * 0.24F * poke,
                        0.42F * env, 0.0F, -side * 0.10F * env);
                out.bodyPitch = 0.38F * poke - 0.18F * (1.0F - poke) * env;
                out.bodyYaw = -side * 0.42F * poke;
                assignArms(out, rightFoot,
                        -1.45F * env, 0.0F, side * 0.72F * env,
                        -1.65F * env, 0.0F, -side * 0.72F * env);
                out.weight = Math.max(env, poke);
                break;
            }
            case CLOSEUP_SHOOT: {
                // Dramatic cinematic finisher strike: deep windup coil -> explosive overhead-high whip & full torque.
                float env = (float) Math.sin(p * Math.PI);
                float swing;
                if (p < 0.24F) {
                    float t = p / 0.24F;
                    swing = 1.42F * (1.0F - smoothstep(t)) - 0.52F * smoothstep(t);
                } else if (p < 0.62F) {
                    float t = (p - 0.24F) / 0.38F;
                    swing = -0.52F - 1.43F * (float) Math.sin(t * Math.PI * 0.5);
                } else {
                    float t = (p - 0.62F) / 0.38F;
                    swing = -1.95F * (1.0F - smoothstep(t));
                }
                float coil = p < 0.24F ? (1.0F - p / 0.24F) : 0.0F;
                float follow = p > 0.18F ? (float) Math.sin(clamp01((p - 0.18F) / 0.82F) * Math.PI) : 0.0F;
                assignLegs(out, rightFoot,
                        swing * power, -side * 0.28F * follow, -side * 0.24F * follow,
                        0.42F * follow - 0.26F * coil, 0.0F, side * 0.14F * follow);
                out.bodyPitch = 0.22F * coil - 0.44F * power * follow;
                out.bodyYaw = side * 0.48F * coil - side * 0.72F * follow;
                out.bodyRoll = -side * 0.40F * follow;
                assignArms(out, rightFoot,
                        0.92F * follow, 0.0F, side * 0.78F * env,
                        -1.42F * follow, -side * 0.28F * follow, -side * 0.72F * env);
                out.weight = Math.max(env, p < 0.45F ? 1.0F : env);
                break;
            }
            case FLYING_KICK: {
                float air = smoothstep(clamp01(p * 5)) * smoothstep(clamp01((1 - p) * 2));
                float strike = (float) Math.sin(Math.PI * clamp01(p / .63F));
                assignLegs(out, rightFoot, .65F * air - 3.05F * strike, -.55F * side * air,
                        .96F * side * strike, 1.18F * air, .28F * side * air, -.55F * side * air);
                out.bodyRoll = -1.18F * side * air;
                out.bodyPitch = -.52F * air;
                out.bodyYaw = -.75F * side * strike;
                out.hasHeadOverride = true;
                out.headPitch = .32F * air;
                assignArms(out, rightFoot, -.6F * air, 0, 1.48F * side * air,
                        -.88F * air, 0, -1.38F * side * air);
                out.weight = air;
                break;
            }
            case VOLLEY: {
                float sweep = (float) Math.sin(p * Math.PI);
                assignLegs(out, rightFoot, -1.62F * sweep, 0, .18F * side * sweep, .12F * sweep, 0, 0);
                out.bodyPitch = -.18F * sweep;
                out.weight = sweep;
                break;
            }
            case CLOSEUP_VOLLEY: {
                // Acrobatic side-scissor volley: near-horizontal torso lean + soaring lateral sweeping leg.
                float env = (float) Math.sin(p * Math.PI);
                float peak = (float) Math.sin(Math.pow(p, 0.70) * Math.PI);
                float kickPitch = p < 0.22F
                        ? 0.96F * (1.0F - smoothstep(p / 0.22F)) - 0.52F * smoothstep(p / 0.22F)
                        : -1.75F * power * (float) Math.sin(clamp01((p - 0.14F) / 0.86F) * Math.PI);
                assignLegs(out, rightFoot,
                        kickPitch, -side * 0.52F * peak, side * 0.78F * peak,
                        0.78F * peak, 0.0F, -side * 0.36F * peak);
                out.bodyPitch = -0.38F * peak;
                out.bodyYaw = -side * 0.64F * peak;
                out.bodyRoll = -side * 0.92F * peak;
                assignArms(out, rightFoot,
                        -0.68F * peak, 0.0F, side * 1.12F * peak,
                        -0.96F * peak, 0.0F, -side * 1.02F * peak);
                out.weight = Math.max(env, peak);
                break;
            }
            case CLOSEUP_HEADER: {
                // Explosive airborne power header: deep arch back -> violent forward head & torso whip.
                float env = (float) Math.sin(p * Math.PI);
                float nod;
                if (p < 0.22F) {
                    nod = -0.64F * smoothstep(p / 0.22F);
                } else if (p < 0.58F) {
                    float t = (p - 0.22F) / 0.36F;
                    nod = -0.64F + 1.88F * smoothstep(t);
                } else {
                    float t = (p - 0.58F) / 0.42F;
                    nod = 1.24F * (1.0F - smoothstep(t));
                }
                float peak = (float) Math.sin(Math.pow(p, 0.76) * Math.PI);
                out.hasHeadOverride = true;
                out.headPitch = nod * power;
                out.bodyPitch = nod * 0.68F * power;
                out.bodyRoll = side * 0.18F * peak;
                assignArms(out, rightFoot,
                        1.24F * peak, 0.0F, side * 0.74F * peak,
                        1.24F * peak, 0.0F, -side * 0.74F * peak);
                out.rightLegPitch = 0.56F * peak;
                out.leftLegPitch = 0.34F * peak;
                out.weight = Math.max(env, p < 0.42F ? 0.98F : env);
                break;
            }
            case CELEBRATE_TURN: {
                float env = smoothstep(p / .12F) * smoothstep((1 - p) / .18F);
                float flight = clamp01((p - .14F) / .36F);
                float jump = 4 * flight * (1 - flight);
                float land = smoothstep((p - .40F) / .14F);
                float bend = (1 - smoothstep(p / .14F)) + (float) Math.exp(-Math.pow((p - .53) / .065, 2));
                out.lift = .92F * jump;
                out.turn = 6.2831853F * smoothstep(flight);
                out.bodyPitch = (.42F * bend - .16F * land) * env;
                out.rightArmPitch = out.leftArmPitch = (-2.9F * jump + .35F * land) * env;
                out.rightArmRoll = (.32F + .57F * land) * env;
                out.leftArmRoll = -out.rightArmRoll;
                out.rightLegRoll = .42F * land * env;
                out.leftLegRoll = -out.rightLegRoll;
                out.rightLegPitch = .7F * jump;
                out.leftLegPitch = -.58F * jump;
                out.weight = env;
                break;
            }
            case CELEBRATE_ARCHER: {
                float env = smoothstep(p / .19F) * smoothstep((1 - p) / .2F);
                float draw = smoothstep((p - .16F) / .25F) - smoothstep((p - .64F) / .07F);
                out.bodyYaw = -.56F * env;
                out.bodyPitch = -.18F * env;
                out.leftArmPitch = -2.06F * env;
                out.leftArmYaw = -.48F * env;
                out.rightArmPitch = (-1.85F + 1.5F * draw) * env;
                out.rightArmRoll = 1.3F * draw;
                out.rightLegRoll = .35F * env;
                out.hasHeadOverride = true;
                out.headPitch = -.35F * env;
                out.headYaw = -.48F * env;
                out.weight = env;
                break;
            }
            case CELEBRATE_WINGS: {
                float env = smoothstep(p / .16F) * smoothstep((1 - p) / .2F);
                float bank = (float) Math.sin(4 * Math.PI * p) * env;
                out.bodyRoll = .38F * bank;
                out.bodyPitch = .35F * env;
                out.rightArmRoll = 1.58F * env + out.bodyRoll;
                out.leftArmRoll = -1.58F * env + out.bodyRoll;
                out.rightLegPitch = .52F * Math.max(0, bank);
                out.leftLegPitch = .52F * Math.max(0, -bank);
                out.weight = env;
                break;
            }
            case CELEBRATE_CHEER: {
                // Joyful double-arm victory cheer with rhythmic fist-pump & celebratory chest lift.
                float env = p < 0.12F
                        ? smoothstep(p / 0.12F)
                        : (p > 0.82F ? 1.0F - smoothstep((p - 0.82F) / 0.18F) : 1.0F);
                float pump = (float) Math.sin(p * Math.PI * 4.0);
                float sway = (float) Math.sin(p * Math.PI * 2.0);
                float armUp = -2.55F + 0.32F * pump;
                out.rightArmPitch = armUp * env;
                out.leftArmPitch = armUp * env;
                out.rightArmRoll = (0.56F + 0.14F * pump) * env;
                out.leftArmRoll = (-0.56F - 0.14F * pump) * env;
                out.bodyPitch = (-0.20F - 0.08F * Math.abs(pump)) * env;
                out.bodyYaw = 0.16F * sway * env;
                out.bodyRoll = 0.12F * sway * env;
                out.hasHeadOverride = true;
                out.headPitch = (-0.22F + 0.08F * pump) * env;
                out.headYaw = 0.14F * sway * env;
                out.rightLegPitch = 0.22F * Math.max(0.0F, pump) * env;
                out.leftLegPitch = 0.22F * Math.max(0.0F, -pump) * env;
                out.weight = env;
                break;
            }
            default:
                break;
        }
    }

    private static void assignLegs(Pose out, boolean rightFoot,
                                   float kickPitch, float kickYaw, float kickRoll,
                                   float plantPitch, float plantYaw, float plantRoll) {
        if (rightFoot) {
            out.rightLegPitch = kickPitch;
            out.rightLegYaw = kickYaw;
            out.rightLegRoll = kickRoll;
            out.leftLegPitch = plantPitch;
            out.leftLegYaw = plantYaw;
            out.leftLegRoll = plantRoll;
        } else {
            out.leftLegPitch = kickPitch;
            out.leftLegYaw = kickYaw;
            out.leftLegRoll = kickRoll;
            out.rightLegPitch = plantPitch;
            out.rightLegYaw = plantYaw;
            out.rightLegRoll = plantRoll;
        }
    }

    private static void assignArms(Pose out, boolean rightFoot,
                                   float samePitch, float sameYaw, float sameRoll,
                                   float oppPitch, float oppYaw, float oppRoll) {
        if (rightFoot) {
            out.rightArmPitch = samePitch;
            out.rightArmYaw = sameYaw;
            out.rightArmRoll = sameRoll;
            out.leftArmPitch = oppPitch;
            out.leftArmYaw = oppYaw;
            out.leftArmRoll = oppRoll;
        } else {
            out.leftArmPitch = samePitch;
            out.leftArmYaw = sameYaw;
            out.leftArmRoll = sameRoll;
            out.rightArmPitch = oppPitch;
            out.rightArmYaw = oppYaw;
            out.rightArmRoll = oppRoll;
        }
    }

    private static float clamp01(float v) {
        return v < 0.0F ? 0.0F : (v > 1.0F ? 1.0F : v);
    }

    private static float smoothstep(float t) {
        float c = clamp01(t);
        return c * c * (3.0F - 2.0F * c);
    }
}
