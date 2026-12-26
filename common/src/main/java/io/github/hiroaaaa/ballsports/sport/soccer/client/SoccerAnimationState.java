package io.github.hiroaaaa.ballsports.sport.soccer.client;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pure Java 8 client-side soccer animation state machine & procedural pose evaluator.
 * Tracks per-entity discrete kick/dribble/cutback/tackle/header/GK-dive timelines plus
 * continuous charge-windup states with automatic left/right foot alternation and clean expiry.
 */
public final class SoccerAnimationState {
    private static final int MAX_TRACKED_ENTITIES = 256;

    public enum Action {
        NONE(0, 0),
        DRIBBLE_TAP(1, 7),
        CUTBACK(2, 9),
        CHARGE_WINDUP(3, 0),
        KICK_SHOOT(4, 11),
        KICK_LOB(5, 11),
        KICK_PASS(6, 8),
        TACKLE_LUNGE(7, 10),
        HEADER(8, 9),
        GK_DIVE(9, 12),
        CLOSEUP_SHOOT(10, 16),
        CLOSEUP_VOLLEY(11, 16),
        CLOSEUP_HEADER(12, 14),
        CELEBRATE_CHEER(13, 40);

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
        public float weight;
        public Action action = Action.NONE;
        public boolean rightFoot = true;

        public void reset() {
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
    }

    /** Isolated per-instance tracker (used both by production singleton and unit tests). */
    public static final class Tracker {
        private final Map<Integer, Track> tracks = new ConcurrentHashMap<Integer, Track>();

        public void clear() {
            tracks.clear();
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
            if (action == Action.KICK_SHOOT || action == Action.KICK_LOB
                    || action == Action.KICK_PASS || action == Action.HEADER
                    || action == Action.TACKLE_LUNGE
                    || action == Action.CLOSEUP_SHOOT || action == Action.CLOSEUP_VOLLEY
                    || action == Action.CLOSEUP_HEADER) {
                t.charging = false;
                t.chargeRatio = 0.0F;
            }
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
            if (t.action != Action.NONE && t.action != Action.CHARGE_WINDUP) {
                double elapsed = nowTick - t.startTick;
                if (elapsed >= 0.0 && elapsed < t.durationTicks) {
                    return t.action;
                }
                if (elapsed >= t.durationTicks || elapsed < -40.0) {
                    t.action = Action.NONE;
                }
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
            if (t.action != Action.NONE && t.action != Action.CHARGE_WINDUP) {
                double elapsed = nowTick - t.startTick;
                if (elapsed < -40.0 || elapsed >= t.durationTicks) {
                    t.action = Action.NONE;
                } else {
                    float progress = clamp01((float) (Math.max(0.0, elapsed) / t.durationTicks));
                    evaluatePose(t.action, progress, t.intensity, t.rightFoot, out);
                    return out.weight > 1.0e-4F;
                }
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
                boolean activeAction = t.action != Action.NONE && (nowTick - t.startTick) < t.durationTicks + 10.0;
                boolean activeCharge = t.charging && nowTick <= t.chargeExpireTick;
                if (!activeAction && !activeCharge) {
                    it.remove();
                }
            }
        }
    }

    private static final Tracker DEFAULT_TRACKER = new Tracker();

    private SoccerAnimationState() {
    }

    public static void trigger(int entityId, Action action, float intensity, int footFlag, double nowTick) {
        DEFAULT_TRACKER.trigger(entityId, action, intensity, footFlag, nowTick);
    }

    public static void setCharge(int entityId, boolean active, float ratio, boolean rightFoot, double nowTick) {
        DEFAULT_TRACKER.setCharge(entityId, active, ratio, rightFoot, nowTick);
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
     */
    public static void evaluatePose(Action action, float rawProgress, float rawIntensity,
                                    boolean rightFoot, Pose out) {
        out.reset();
        if (action == null || action == Action.NONE) {
            return;
        }
        float p = clamp01(rawProgress);
        float power = 0.55F + 0.45F * clamp01(rawIntensity);
        float side = rightFoot ? 1.0F : -1.0F;
        out.action = action;
        out.rightFoot = rightFoot;

        switch (action) {
            case DRIBBLE_TAP: {
                float env = (float) Math.sin(p * Math.PI);
                float strike = p < 0.30F
                        ? -smoothstep(p / 0.30F) * 0.35F
                        : (float) Math.sin(((p - 0.30F) / 0.70F) * Math.PI);
                float kickPitch = -0.68F * power * strike;
                float kickRoll = -side * 0.14F * Math.max(0.0F, strike);
                float plantPitch = 0.14F * env;
                assignLegs(out, rightFoot, kickPitch, -side * 0.10F * env, kickRoll, plantPitch, 0.0F, 0.0F);
                out.bodyPitch = 0.11F * env;
                out.bodyYaw = -side * 0.10F * env;
                assignArms(out, rightFoot, 0.24F * env, 0.0F, side * 0.18F * env,
                        -0.28F * env, 0.0F, -side * 0.18F * env);
                out.weight = env;
                break;
            }
            case CUTBACK: {
                float env = (float) Math.sin(p * Math.PI);
                float peak = (float) Math.sin(Math.pow(p, 0.78) * Math.PI);
                float kickPitch = -0.58F * power * peak;
                float kickRoll = -side * 0.44F * peak;
                float kickYaw = -side * 0.36F * peak;
                float plantPitch = 0.22F * env;
                float plantRoll = -side * 0.16F * env;
                assignLegs(out, rightFoot, kickPitch, kickYaw, kickRoll, plantPitch, 0.0F, plantRoll);
                out.bodyPitch = 0.16F * env;
                out.bodyYaw = side * 0.30F * peak;
                out.bodyRoll = side * 0.22F * peak;
                assignArms(out, rightFoot, -0.18F * env, 0.0F, side * 0.52F * peak,
                        0.12F * env, 0.0F, -side * 0.48F * peak);
                out.weight = env;
                break;
            }
            case CHARGE_WINDUP: {
                float c = clamp01(rawProgress);
                float w = 0.35F + 0.65F * smoothstep(c);
                float backLegPitch = 0.24F + 0.88F * c;
                float backLegRoll = side * (0.06F + 0.10F * c);
                float plantPitch = -0.14F * c;
                assignLegs(out, rightFoot, backLegPitch, 0.0F, backLegRoll, plantPitch, 0.0F, 0.0F);
                out.bodyPitch = 0.14F * c;
                out.bodyYaw = side * (0.14F + 0.18F * c);
                out.bodyRoll = -side * 0.08F * c;
                assignArms(out, rightFoot, 0.22F + 0.26F * c, 0.0F, side * (0.34F + 0.36F * c),
                        -0.28F - 0.24F * c, 0.0F, -side * (0.36F + 0.36F * c));
                out.weight = w;
                break;
            }
            case KICK_SHOOT: {
                float env = (float) Math.sin(p * Math.PI);
                float swing;
                if (p < 0.22F) {
                    float t = p / 0.22F;
                    swing = 0.72F * (1.0F - smoothstep(t)) - 0.30F * smoothstep(t);
                } else if (p < 0.62F) {
                    float t = (p - 0.22F) / 0.40F;
                    swing = -0.30F - 0.98F * (float) Math.sin(t * Math.PI * 0.5);
                } else {
                    float t = (p - 0.62F) / 0.38F;
                    swing = -1.28F * (1.0F - smoothstep(t));
                }
                float follow = p > 0.18F ? (float) Math.sin(clamp01((p - 0.18F) / 0.82F) * Math.PI) : 0.0F;
                float kickPitch = swing * power;
                float kickRoll = -side * 0.14F * follow;
                float plantPitch = 0.20F * follow;
                assignLegs(out, rightFoot, kickPitch, -side * 0.12F * follow, kickRoll, plantPitch, 0.0F, 0.0F);
                out.bodyPitch = -0.20F * power * follow;
                out.bodyYaw = -side * 0.34F * follow;
                out.bodyRoll = -side * 0.18F * follow;
                assignArms(out, rightFoot, 0.46F * follow, 0.0F, side * 0.44F * env,
                        -0.78F * follow, 0.0F, -side * 0.42F * env);
                out.weight = Math.max(env, p < 0.35F ? 0.95F : env);
                break;
            }
            case KICK_LOB: {
                float env = (float) Math.sin(p * Math.PI);
                float scoop = p < 0.25F
                        ? 0.48F * (1.0F - smoothstep(p / 0.25F))
                        : -1.12F * power * (float) Math.sin(((p - 0.25F) / 0.75F) * Math.PI);
                float follow = p > 0.22F ? (float) Math.sin(clamp01((p - 0.22F) / 0.78F) * Math.PI) : 0.0F;
                assignLegs(out, rightFoot, scoop, side * 0.14F * follow, side * 0.16F * follow,
                        0.16F * env, 0.0F, 0.0F);
                out.bodyPitch = -0.26F * power * follow;
                out.bodyYaw = -side * 0.22F * follow;
                out.bodyRoll = -side * 0.14F * follow;
                assignArms(out, rightFoot, 0.28F * follow, 0.0F, side * 0.56F * env,
                        -0.46F * follow, 0.0F, -side * 0.56F * env);
                out.weight = Math.max(env, p < 0.32F ? 0.90F : env);
                break;
            }
            case KICK_PASS: {
                float env = (float) Math.sin(p * Math.PI);
                float swing = p < 0.26F
                        ? 0.36F * (1.0F - smoothstep(p / 0.26F))
                        : -0.82F * power * (float) Math.sin(((p - 0.26F) / 0.74F) * Math.PI);
                float peak = (float) Math.sin(Math.pow(p, 0.85) * Math.PI);
                assignLegs(out, rightFoot, swing, side * 0.44F * peak, side * 0.24F * peak,
                        0.15F * env, 0.0F, 0.0F);
                out.bodyPitch = 0.12F * env;
                out.bodyYaw = -side * 0.22F * peak;
                assignArms(out, rightFoot, 0.22F * env, 0.0F, side * 0.32F * env,
                        -0.36F * env, 0.0F, -side * 0.32F * env);
                out.weight = env;
                break;
            }
            case TACKLE_LUNGE: {
                float env = (float) Math.sin(p * Math.PI);
                float peak = (float) Math.sin(Math.pow(p, 0.70) * Math.PI);
                assignLegs(out, rightFoot, -1.10F * power * peak, 0.0F, side * 0.10F * peak,
                        0.66F * peak, 0.0F, -side * 0.12F * peak);
                out.bodyPitch = 0.38F * peak;
                out.bodyYaw = -side * 0.24F * peak;
                out.bodyRoll = -side * 0.12F * peak;
                assignArms(out, rightFoot, 0.32F * peak, 0.0F, side * 0.50F * peak,
                        -0.44F * peak, 0.0F, -side * 0.48F * peak);
                out.weight = Math.max(env, peak);
                break;
            }
            case HEADER: {
                float env = (float) Math.sin(p * Math.PI);
                float nod;
                if (p < 0.26F) {
                    nod = -0.34F * smoothstep(p / 0.26F);
                } else if (p < 0.62F) {
                    float t = (p - 0.26F) / 0.36F;
                    nod = -0.34F + 0.94F * smoothstep(t);
                } else {
                    float t = (p - 0.62F) / 0.38F;
                    nod = 0.60F * (1.0F - smoothstep(t));
                }
                out.hasHeadOverride = true;
                out.headPitch = nod * power;
                out.bodyPitch = nod * 0.55F * power;
                assignArms(out, rightFoot, 0.48F * env, 0.0F, side * 0.36F * env,
                        0.48F * env, 0.0F, -side * 0.36F * env);
                out.rightLegPitch = 0.18F * env;
                out.leftLegPitch = -0.14F * env;
                out.weight = Math.max(env, p < 0.35F ? 0.85F : env);
                break;
            }
            case GK_DIVE: {
                float env = (float) Math.sin(p * Math.PI);
                float peak = (float) Math.sin(Math.pow(p, 0.72) * Math.PI);
                out.bodyPitch = 0.22F * peak;
                out.bodyRoll = side * 0.72F * peak;
                out.bodyYaw = side * 0.20F * peak;
                out.rightArmPitch = -1.48F * peak;
                out.leftArmPitch = -1.42F * peak;
                out.rightArmRoll = side * 0.42F * peak + 0.22F * peak;
                out.leftArmRoll = side * 0.42F * peak - 0.22F * peak;
                out.rightLegPitch = 0.28F * peak;
                out.leftLegPitch = 0.22F * peak;
                out.rightLegRoll = -side * 0.24F * peak;
                out.leftLegRoll = -side * 0.24F * peak;
                out.weight = Math.max(env, peak);
                break;
            }
            case CLOSEUP_SHOOT: {
                // Dramatic guaranteed-goal power strike: deep coil -> explosive high follow-through & torso torque.
                float env = (float) Math.sin(p * Math.PI);
                float swing;
                if (p < 0.20F) {
                    float t = p / 0.20F;
                    swing = 1.05F * (1.0F - smoothstep(t)) - 0.42F * smoothstep(t);
                } else if (p < 0.58F) {
                    float t = (p - 0.20F) / 0.38F;
                    swing = -0.42F - 1.14F * (float) Math.sin(t * Math.PI * 0.5);
                } else {
                    float t = (p - 0.58F) / 0.42F;
                    swing = -1.56F * (1.0F - smoothstep(t));
                }
                float follow = p > 0.16F ? (float) Math.sin(clamp01((p - 0.16F) / 0.84F) * Math.PI) : 0.0F;
                assignLegs(out, rightFoot,
                        swing * power, -side * 0.22F * follow, -side * 0.20F * follow,
                        0.32F * follow, 0.0F, side * 0.08F * follow);
                out.bodyPitch = -0.34F * power * follow;
                out.bodyYaw = -side * 0.52F * follow;
                out.bodyRoll = -side * 0.30F * follow;
                assignArms(out, rightFoot,
                        0.68F * follow, 0.0F, side * 0.64F * env,
                        -1.08F * follow, -side * 0.22F * follow, -side * 0.58F * env);
                out.weight = Math.max(env, p < 0.38F ? 1.0F : env);
                break;
            }
            case CLOSEUP_VOLLEY: {
                // Acrobatic side-scissor volley: sharp lateral torso lean + soaring sweeping strike leg.
                float env = (float) Math.sin(p * Math.PI);
                float peak = (float) Math.sin(Math.pow(p, 0.72) * Math.PI);
                float kickPitch = p < 0.22F
                        ? 0.82F * (1.0F - smoothstep(p / 0.22F)) - 0.45F * smoothstep(p / 0.22F)
                        : -1.58F * power * (float) Math.sin(clamp01((p - 0.15F) / 0.85F) * Math.PI);
                assignLegs(out, rightFoot,
                        kickPitch, -side * 0.40F * peak, side * 0.48F * peak,
                        0.52F * peak, 0.0F, -side * 0.26F * peak);
                out.bodyPitch = -0.32F * peak;
                out.bodyYaw = -side * 0.48F * peak;
                out.bodyRoll = -side * 0.58F * peak;
                assignArms(out, rightFoot,
                        -0.46F * peak, 0.0F, side * 0.86F * peak,
                        -0.72F * peak, 0.0F, -side * 0.78F * peak);
                out.weight = Math.max(env, peak);
                break;
            }
            case CLOSEUP_HEADER: {
                // Explosive airborne power header: deep arch back -> violent forward head & torso whip.
                float env = (float) Math.sin(p * Math.PI);
                float nod;
                if (p < 0.22F) {
                    nod = -0.52F * smoothstep(p / 0.22F);
                } else if (p < 0.58F) {
                    float t = (p - 0.22F) / 0.36F;
                    nod = -0.52F + 1.38F * smoothstep(t);
                } else {
                    float t = (p - 0.58F) / 0.42F;
                    nod = 0.86F * (1.0F - smoothstep(t));
                }
                float peak = (float) Math.sin(Math.pow(p, 0.78) * Math.PI);
                out.hasHeadOverride = true;
                out.headPitch = nod * power;
                out.bodyPitch = nod * 0.62F * power;
                out.bodyRoll = side * 0.14F * peak;
                assignArms(out, rightFoot,
                        0.76F * peak, 0.0F, side * 0.56F * peak,
                        0.76F * peak, 0.0F, -side * 0.56F * peak);
                out.rightLegPitch = 0.42F * peak;
                out.leftLegPitch = 0.26F * peak;
                out.weight = Math.max(env, p < 0.40F ? 0.96F : env);
                break;
            }
            case CELEBRATE_CHEER: {
                // Joyful double-arm victory cheer with rhythmic fist-pump & celebratory chest lift.
                float env = p < 0.12F
                        ? smoothstep(p / 0.12F)
                        : (p > 0.82F ? 1.0F - smoothstep((p - 0.82F) / 0.18F) : 1.0F);
                float pump = (float) Math.sin(p * Math.PI * 4.0);
                float sway = (float) Math.sin(p * Math.PI * 2.0);
                float armUp = -2.42F + 0.24F * pump;
                out.rightArmPitch = armUp * env;
                out.leftArmPitch = armUp * env;
                out.rightArmRoll = (0.48F + 0.12F * pump) * env;
                out.leftArmRoll = (-0.48F - 0.12F * pump) * env;
                out.bodyPitch = (-0.16F - 0.06F * Math.abs(pump)) * env;
                out.bodyYaw = 0.12F * sway * env;
                out.bodyRoll = 0.09F * sway * env;
                out.hasHeadOverride = true;
                out.headPitch = (-0.18F + 0.07F * pump) * env;
                out.headYaw = 0.10F * sway * env;
                out.rightLegPitch = 0.16F * Math.max(0.0F, pump) * env;
                out.leftLegPitch = 0.16F * Math.max(0.0F, -pump) * env;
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
