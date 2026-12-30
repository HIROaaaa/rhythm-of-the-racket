package io.github.hiroaaaa.ballsports.compat.maid.soccer;

import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.AgentSnapshot;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.BallSnapshot;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.ExecutionOrder;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.KickIntent;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.TacticalOrder;
import io.github.hiroaaaa.ballsports.compat.maid.soccer.SoccerTacticalTypes.TeamPhase;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerFieldSpec;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerGoalPredictor;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPhysics;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerPossessionState;
import io.github.hiroaaaa.ballsports.sport.soccer.core.SoccerTrajectoryGuard;

import java.util.List;
import java.util.UUID;

/**
 * Layer 2 Role Execution Engine for GK / DF / LDF / RDF / LMF / RMF / FW / LFW / RFW
 * (pure Java 8, zero MC/TLM imports).
 * Implements:
 * - Tiered horizontal speed caps calibrated against Speed II players
 * - Jockey defense standoff (1.8..2.4m between carrier and own goal) & difficulty-scaled tackles
 * - PendingPass reception interception & non-designated teammate yielding
 * - Anti-solo-dribble timer (2.0..2.8s) & multi-agent passing (maid<->maid + maid<->player, crosses, through-balls, back-passes)
 * - SoccerPhysics-calibrated pass charge & lead-time solver
 */
public final class SoccerRoleExecutor {
    public static final double FW_SHOOT_RANGE = 17.5;
    public static final double FW_5V5_SHOOT_RANGE = 22.0;
    public static final double GK_SAVE_REACH_MAX = SoccerGoalPredictor.maidGkDiveReach(4);
    public static final double GK_BASE_SAVE_HEIGHT = SoccerGoalPredictor.MAID_GK_MAX_HEIGHT;
    public static final double GK_HOLD_CATCH_RADIUS = SoccerGoalPredictor.GK_HOLD_CATCH_RADIUS;
    public static final double GK_HOLD_CATCH_HEIGHT = SoccerGoalPredictor.GK_HOLD_CATCH_HEIGHT;

    /** Explicit horizontal speed caps (m/s), scaled to Speed II human players (~7.86 m/s sprint). */
    public static final double SPEED_II_PLAYER_SPRINT_MS = 7.86;
    public static final double SPEED_I_PLAYER_SPRINT_MS = SPEED_II_PLAYER_SPRINT_MS;
    public static final double JOG_HOLD_SPEED_MS = 4.70;
    public static final double JOG_RECOVERY_SPEED_MS = 5.40;
    public static final double CARRY_SHIELD_SPEED_MS = 5.40;
    public static final double CARRY_ADVANCE_SPEED_MS = 6.20;
    public static final double GK_POSITION_SPEED_MS = 5.00;

    /** Minimum boundary clearance margins (m) keeping all clears, dribbles, passes & runs strictly in-bounds. */
    public static final double PASS_IN_BOUNDS_MARGIN = 1.50;
    public static final double CLEAR_CHANNEL_MARGIN = 2.60;
    public static final double SIDELINE_CUTIN_MARGIN = 2.40;

    public static final double JOCKEY_MIN_DIST = 1.80;
    public static final double JOCKEY_TARGET_DIST = 2.10;
    public static final double JOCKEY_MAX_DIST = 2.40;
    public static final int TACKLE_WINDUP_TICKS = 8;
    public static final int TACKLE_MISS_PAUSE_TICKS = 14;
    public static final int TEAM_TACKLE_STAGGER_TICKS = 18;

    public static final int SETTLE_TICKS_NORMAL = 16;
    public static final int SETTLE_TICKS_PRESSED = 10;
    /** Force passing decision after solo carry unless clear 1v1 breakaway. */
    public static final int MAX_SOLO_CARRY_TICKS = 44;
    public static final int PRESSED_PASS_CARRY_TICKS = 22;
    public static final double FRONTAL_PRESSURE_DIST = 4.0;

    private SoccerRoleExecutor() {
    }

    /** Difficulty-tiered sprint hard cap in [5.40 .. 7.85] m/s (1:1 shared with SoccerGoalPredictor). */
    public static double maxSprintSpeedMs(int difficulty) {
        return SoccerGoalPredictor.maidOutfieldSprintSpeedMs(difficulty);
    }

    /** Difficulty-tiered off-ball jog/recovery speed cap in [4.20 .. 6.20] m/s. */
    public static double maxJogSpeedMs(int difficulty) {
        switch (difficulty) {
            case 0: return 4.20; // EASY
            case 1: return 4.70; // NORMAL
            case 2: return 5.30; // HARD
            case 3: return 5.80; // LUNATIC
            case 4: return 6.20; // GODLIKE
            default: return 4.70;
        }
    }

    /** Difficulty-tiered GK lateral shift / save lunge hard cap in [3.40 .. 5.20] m/s (1:1 shared). */
    public static double maxGkSpeedMs(int difficulty) {
        return SoccerGoalPredictor.maidGkSpeedMs(difficulty);
    }

    /** Difficulty-tiered GK lateral dive reach in [1.20 .. 2.00] m (1:1 shared with SoccerGoalPredictor). */
    public static double gkDiveReach(int difficulty) {
        return SoccerGoalPredictor.maidGkDiveReach(difficulty);
    }

    /** Difficulty-tiered GK dive reaction delay in ticks (EASY 13 -> GODLIKE 5, 1:1 shared). */
    public static int gkReactionTicks(int difficulty) {
        return (int) Math.round(
                SoccerGoalPredictor.DefenderSnapshot
                        .maidGkReactionTicks(difficulty));
    }

    public static int gkRecoveryTicks(int difficulty) {
        return 24 - (int) Math.round(clamp(difficulty, 0, 4) * 1.5);
    }

    public static int gkDiveCooldownTicks(int difficulty) {
        return 60 - (int) Math.round(clamp(difficulty, 0, 4) * 3.75);
    }

    /** Difficulty-tiered settle-before-pass/shoot ticks (EASY 26 -> GODLIKE 4 one-touch). */
    public static int settleTicksForDifficulty(int difficulty, boolean pressed) {
        switch (difficulty) {
            case 0: return pressed ? 28 : 34;
            case 1: return pressed ? 16 : 19; // NORMAL (16..20)
            case 2: return pressed ? 10 : 13; // HARD (10..14)
            case 3: return pressed ? 5 : 7;
            case 4: return pressed ? 1 : 2;
            default: return pressed ? 16 : 19;
        }
    }

    /** Difficulty-tiered tackle windup ticks (EASY 12 -> GODLIKE 6). */
    public static int tackleWindupForDifficulty(int difficulty) {
        switch (difficulty) {
            case 0: return 12;
            case 1: return 10;
            case 2: return 8;
            case 3: return 7;
            case 4: return 6;
            default: return 10;
        }
    }

    /** Only a running ball carrier draws a recovery sprint. Open-play and carrying caps stay unchanged. */
    public static boolean drivingAtGoal(AgentSnapshot runner, int difficulty) {
        return difficulty >= 2 && runner != null && runner.playerControlled
                && runner.vu * SoccerFieldSpec.attackSign(runner.team) > 3.2;
    }

    public static ExecutionOrder interceptRun(AgentSnapshot self, AgentSnapshot runner, BallSnapshot ball,
                                               SoccerFieldSpec field, int difficulty, boolean cover, long protectedTicks) {
        double speed = difficulty == 4 ? 10.8 : difficulty == 3 ? 9.55 : 8.35;
        double du = ball.u - self.u, dw = ball.w - self.w;
        double dist = Math.hypot(du, dw);
        double direction = SoccerFieldSpec.attackSign(runner.team);
        boolean ahead = du * direction < 0;
        // Arrive beyond the ball when protection expires. A second defender guards the next stride.
        double delay = Math.max(0, protectedTicks) * SoccerPhysics.TICK_DT;
        double meet = dist / (speed + (ahead ? Math.abs(runner.vu) : 0));
        double lead = Math.min(.92, Math.max(delay, meet));
        double cushion = cover && ahead && dist > 3 ? 2.2 : ahead ? .70 : .25;
        double u = clamp(ball.u + runner.vu * lead + direction * cushion, -field.halfLength+.6, field.halfLength-.6);
        double w = clamp(ball.w + runner.vw * lead, -field.halfWidth+.6, field.halfWidth-.6);
        return makeOrder(u,w,speed,true,false,KickIntent.NONE,du,dw,0,0,
                dist <= SoccerPossessionState.STEAL_RADIUS && ball.y <= 1.15,false,null,0,0);
    }

    /** Converts a desired m/s speed cap to a Minecraft PathNavigation speed multiplier (capped by enforceSpeedCap). */
    public static double navSpeedMultiplierFor(double maxSpeedMs) {
        return clamp(maxSpeedMs / 4.25, 0.92, 1.90);
    }

    /** Clamps a horizontal velocity (m/s) strictly within maxSpeedMs and stores into out[0..1]. */
    public static boolean clampHorizontalVelocity(double vx, double vz, double maxSpeedMs, double[] out) {
        double safeCap = Math.max(0.1, maxSpeedMs);
        double mag = Math.hypot(vx, vz);
        if (mag <= safeCap) {
            out[0] = vx;
            out[1] = vz;
            return false;
        }
        double scale = safeCap / mag;
        out[0] = vx * scale;
        out[1] = vz * scale;
        return true;
    }

    /** Per-maid tackle cooldown (EASY 82 -> GODLIKE 40 ticks). */
    public static int tackleCooldownForDifficulty(int difficulty) {
        switch (difficulty) {
            case 0: return 82;
            case 2: return 58;
            case 3: return 48;
            case 4: return 40;
            default: return 70;
        }
    }

    /** Difficulty-tiered shot horizontal aim dispersion (radians) BEFORE final goal-frame validation. */
    public static double shotDispersionRadForDifficulty(int difficulty) {
        switch (difficulty) {
            case 0: return 0.24;  // EASY (~13.7 deg)
            case 1: return 0.12;  // NORMAL (~6.9 deg)
            case 2: return 0.048; // HARD (~2.7 deg)
            case 3: return 0.018; // LUNATIC (~1.0 deg)
            case 4: return 0.008; // GODLIKE (~0.45 deg)
            default: return 0.12;
        }
    }

    public static float shotCurlSwipeForDifficulty(int difficulty, double ballW, int attackingTeam) {
        if (difficulty == 0) return 0;
        // aW = -k * spinY * vU. Mirror spin when the attack direction reverses.
        double mag = difficulty == 1 ? 7 : difficulty == 2 ? 13 : difficulty == 3 ? 16 : 19;
        return (float) (SoccerFieldSpec.attackSign(attackingTeam) * (ballW >= 0 ? mag : -mag));
    }

    static final class Launch {
        SoccerPossessionState.KickAction action;
        double u, w, pitch;
        float charge, swipe;
    }

    static Launch planKick(SoccerFieldSpec field, AgentSnapshot self, ExecutionOrder ex,
                           List<AgentSnapshot> players, double u, double y, double w, int tier, double noise) {
        Launch k = new Launch();
        boolean shot = ex.kickIntent == KickIntent.SHOOT;
        k.u = ex.aimU + self.u - u;
        k.w = ex.aimW + self.w - w;
        k.pitch = ex.kickPitchDeg;
        k.charge = ex.kickCharge;
        double distance = Math.hypot(k.u, k.w);
        boolean chip = false;
        if (shot && tier >= 2 && distance >= 10 && distance <= 23) {
            for (AgentSnapshot p : players) {
                if (p.team != self.team && p.role.isGoalkeeper()
                        && field.halfLength - Math.abs(p.u) > 3.8
                        && (p.u - u) * SoccerFieldSpec.attackSign(self.team) > 2.8) chip = true;
            }
        }
        boolean blocked = !shot && !hasClearPassLane(self.team, u, w, u + k.u, w + k.w, 1.35, players);
        boolean cross = Math.abs(w) > field.halfWidth * .36 && Math.abs(k.w) > 4;
        boolean loft = chip || !shot && (ex.kickIntent == KickIntent.CLEAR
                || distance >= 9 && (tier >= 2 && (blocked || cross || distance >= 15)
                || tier == 1 && distance >= 19));
        k.action = loft ? SoccerPossessionState.KickAction.LOB
                : shot ? SoccerPossessionState.KickAction.SHOOT : SoccerPossessionState.KickAction.PASS;
        if (shot && !chip && distance >= 6 && (tier >= 2 || tier == 1 && Math.abs(w) > 5)) {
            k.swipe = shotCurlSwipeForDifficulty(tier, w, self.team);
        }
        double turn = noise * shotDispersionRadForDifficulty(tier) * (shot ? 1 : .52);
        if (loft || k.swipe != 0) {
            // Solve range for a lob, elevation for a drive. Air forces are invariant under yaw,
            // so measuring drift in a +U trial also gives the inverse aim rotation for either team.
            SoccerPossessionState trial = new SoccerPossessionState();
            SoccerPhysics.BallState b = new SoccerPhysics.BallState();
            double low = 0, high = 1;
            for (int pass = 0; pass < 10; pass++) {
                double mid = (low + high) * .5;
                if (loft) k.charge = (float) mid;
                k.pitch = loft ? -30 : -mid * 36;
                b.setPosition(0, y, 0);
                trial.executeKick(self.id, k.action, k.charge, 1, 0, k.pitch, k.swipe, b, 0);
                for (int step = 0; step < 800; step++) {
                    SoccerPhysics.stepFastForward(b, field, .005);
                    if (Math.hypot(b.u, b.w) >= distance || b.y <= field.ballRadius) break;
                }
                double targetY = chip ? 1.25 : loft ? field.ballRadius : Math.min(2.05, .75 + distance * .075);
                if (b.y <= targetY) low = mid;
                else high = mid;
            }
            turn -= Math.atan2(b.w, b.u);
        }
        double c = Math.cos(turn), s = Math.sin(turn);
        double originalU = k.u;
        k.u = originalU * c - k.w * s;
        k.w = originalU * s + k.w * c;
        return k;
    }

    /**
     * Pure deterministic pipeline computing a maid's final validated ball velocity/spin for any ExecutionOrder
     * (PASS, THROUGH_PASS, CLEAR, SHOOT, GK_THROW, GK_PUNT), applying difficulty dispersion + curl AND
     * passing through {@link SoccerTrajectoryGuard} before writing final velocity into {@code sc}.
     */
    public static boolean computeValidatedMaidKick(SoccerFieldSpec field,
                                                   AgentSnapshot self,
                                                   ExecutionOrder ex,
                                                   double ballU, double ballY, double ballW,
                                                   int difficulty,
                                                   double signedNoiseMinus1To1,
                                                   SoccerTrajectoryGuard.Scratch sc) {
        return computeValidatedMaidKick(field, self, ex, ballU, ballY, ballW, difficulty, signedNoiseMinus1To1,
                sc, java.util.Collections.<AgentSnapshot>emptyList());
    }

    static boolean computeValidatedMaidKick(SoccerFieldSpec field, AgentSnapshot self, ExecutionOrder ex,
                                            double ballU, double ballY, double ballW, int difficulty,
                                            double signedNoiseMinus1To1, SoccerTrajectoryGuard.Scratch sc,
                                            List<AgentSnapshot> players) {
        if (field == null || self == null || ex == null || ex.kickIntent == KickIntent.NONE || sc == null) {
            return false;
        }
        SoccerPhysics.BallState tmp = sc.sim;
        tmp.setPosition(ballU, Math.max(field.ballRadius, ballY), ballW);
        tmp.setVelocity(0.0, 0.0, 0.0);
        tmp.setSpin(0.0, 0.0, 0.0);
        SoccerPossessionState pos = new SoccerPossessionState();

        double aimU = ex.aimU;
        double aimW = ex.aimW;
        boolean ok;
        if (ex.kickIntent == KickIntent.GK_THROW || ex.kickIntent == KickIntent.GK_PUNT) {
            pos.enterGkHold(self.id, self.team, false, 48, tmp, 10L);
            ok = (ex.kickIntent == KickIntent.GK_PUNT)
                    ? pos.executeGkPunt(self.id, ex.kickCharge, aimU, aimW, ex.kickPitchDeg, tmp, 10L, self.u, self.w)
                    : pos.executeGkThrow(self.id, ex.kickCharge, aimU, aimW, ex.kickPitchDeg, tmp, 10L, self.u, self.w);
        } else {
            Launch k = planKick(field, self, ex, players, ballU, ballY, ballW, difficulty, signedNoiseMinus1To1);
            ok = pos.executeKick(self.id, k.action, k.charge, k.u, k.w, k.pitch, k.swipe, tmp, 10L, false);
        }
        if (!ok) {
            return false;
        }
        double lu = tmp.u;
        double ly = tmp.y;
        double lw = tmp.w;
        double vu = tmp.vu;
        double vy = tmp.vy;
        double vw = tmp.vw;
        double wu = tmp.wu;
        double wy = tmp.wy;
        double ww = tmp.ww;
        if (ex.kickIntent == KickIntent.SHOOT) {
            SoccerTrajectoryGuard.validateShotOnGoal(field, self.team, difficulty,
                    lu, ly, lw, vu, vy, vw, wu, wy, ww, sc);
        } else {
            SoccerTrajectoryGuard.validateInBoundsKick(field,
                    lu, ly, lw, vu, vy, vw, wu, wy, ww,
                    SoccerTrajectoryGuard.SAFE_INBOUNDS_MARGIN, sc);
        }
        return true;
    }

    /** Difficulty skill factor used for shooting accuracy and GK diving saves. */
    public static double skillForDifficulty(int difficulty) {
        switch (difficulty) {
            case 0: return 0.45;
            case 2: return 0.72;
            case 3: return 0.82;
            case 4: return 0.90;
            default: return 0.60;
        }
    }

    /** Infers discrete difficulty index (0..4) from skillFactor for legacy overloads. */
    public static int difficultyFromSkill(double skillFactor) {
        if (skillFactor <= 0.50) return 0;
        if (skillFactor <= 0.65) return 1;
        if (skillFactor <= 0.74) return 2;
        if (skillFactor <= 0.81) return 3;
        return 4;
    }

    /**
     * Computes exact rolling travel distance (m) on soccer turf from initial speed v0 down to arrivalSpeed
     * using SoccerPhysics's real GROUND_ROLL_DECEL (3.1) and GROUND_ROLL_DRAG (0.24) coefficients.
     */
    public static double turfRollDistance(double v0, double arrivalSpeed) {
        double vEnd = Math.max(0.0, arrivalSpeed);
        if (v0 <= vEnd) {
            return 0.0;
        }
        double a = SoccerPhysics.GROUND_ROLL_DECEL;
        double b = SoccerPhysics.GROUND_ROLL_DRAG;
        return ((v0 - vEnd) - (a / b) * Math.log((a + b * v0) / (a + b * vEnd))) / b;
    }

    // Distances to rest from executeKick(PASS, pitch=2) and stepTick, including the hop,
    // sliding friction and spin cap. Samples run from charge 0.08 to 0.98 in steps of 0.05.
    private static final double[] PASS_STOP_METERS = {
            11.650, 12.245, 12.875, 13.486, 14.195, 14.832, 15.576, 16.274, 17.037, 17.759,
            18.569, 19.327, 20.178, 21.008, 21.886, 22.693, 23.651, 24.478, 25.465
    };
    // At charge 0.98 the ball covers 24.700 m within the 60-tick reception window.
    private static final double MAX_GROUND_RECEPTION = 24.70 + SoccerPossessionState.ACQUIRE_RADIUS;

    private static double desiredStopDistance(double distance, double arrivalSpeedMs) {
        // Measured residual roll at 2.5 m/s and 3.8 m/s is 1.29 m and 2.86 m respectively.
        double arrival = Math.max(0.0, arrivalSpeedMs);
        return clamp(distance + 0.20 * arrival * arrival, PASS_STOP_METERS[0],
                PASS_STOP_METERS[PASS_STOP_METERS.length - 1]);
    }

    /** Foot passes and through balls should still have some speed when they reach the receiver. */
    public static float computePassCharge(double distance, double arrivalSpeedMs) {
        double targetStop = desiredStopDistance(distance, arrivalSpeedMs);
        int i = java.util.Arrays.binarySearch(PASS_STOP_METERS, targetStop);
        if (i < 0) i = -i - 1;
        if (i == 0) return 0.08F;
        if (i >= PASS_STOP_METERS.length) return 0.98F;
        double fraction = (targetStop - PASS_STOP_METERS[i - 1]) / (PASS_STOP_METERS[i] - PASS_STOP_METERS[i - 1]);
        return (float) (0.08 + (i - 1 + fraction) * 0.05);
    }

    /** Estimates pass travel time in seconds for receiver velocity lead calculations. */
    public static double estimatePassTravelTimeSec(double distance, float charge, double arrivalSpeedMs) {
        // Ground friction removes much of the initial speed in the first few ticks.
        // Measured time to 2.5 m/s ranges from 1.90 to 2.75 s; to 3.8 m/s it is 0.5 s shorter.
        double calibratedTime = 1.82 + charge - 0.38 * (arrivalSpeedMs - 2.5);
        double minimumRange = PASS_STOP_METERS[0] - 0.20 * arrivalSpeedMs * arrivalSpeedMs;
        double time = calibratedTime * Math.min(1.0, distance / Math.max(1.0, minimumRange));
        return clamp(time, 0.12, 3.0);
    }

    public static boolean facingTackle(double du, double dw, double facingU, double facingW) {
        double dist = Math.hypot(du, dw);
        return dist <= SoccerPossessionState.STEAL_RADIUS && (dist < 1.0e-5 || du * facingU + dw * facingW >= dist * 0.65);
    }

    /** Realistic tackle success probability heavily reduced by sneak shielding or recent cutbacks. */
    public static boolean evaluateTackleSuccess(int difficulty, boolean carrierSneaking,
                                                boolean carrierCutbackProtected, double roll01) {
        double base;
        switch (difficulty) {
            case 0: base = 0.28; break;
            case 2: base = 0.52; break;
            case 3: base = 0.64; break;
            case 4: base = 0.74; break;
            default: base = 0.40; break;
        }
        if (carrierSneaking) {
            base *= 0.20;
        }
        if (carrierCutbackProtected) {
            base *= 0.12;
        }
        return roll01 < clamp(base, 0.01, 0.80);
    }

    /** Evaluates whether a diving/blocking GK successfully reaches and saves an incoming shot. */
    public static boolean evaluateGkSaveSuccess(double lateralOffset, double ballHeight,
                                                double incomingSpeed, double skillFactor,
                                                double roll01) {
        if (lateralOffset > GK_SAVE_REACH_MAX || ballHeight > GK_BASE_SAVE_HEIGHT) {
            return false;
        }
        double distPenalty = Math.min(0.48, lateralOffset * 0.24);
        double speedPenalty = incomingSpeed > 18.0 ? Math.min(0.32, (incomingSpeed - 18.0) * 0.022) : 0.0;
        double heightPenalty = ballHeight > 1.45 ? 0.16 : 0.0;
        double chance = clamp(skillFactor - distPenalty - speedPenalty - heightPenalty, 0.12, 0.84);
        return roll01 < chance;
    }

    /** Predicts lateral W coordinate where the ball crosses targetGoalU, or NaN if heading away. */
    public static double predictGoalLineW(BallSnapshot ball, double targetGoalU, double halfWidth) {
        double du = targetGoalU - ball.u;
        if (du * ball.vu <= 0.05) {
            return Double.NaN;
        }
        double t = du / ball.vu;
        if (t < 0.0 || t > 1.8) {
            return Double.NaN;
        }
        double w = ball.w + ball.vw * t;
        return clamp(w, -halfWidth, halfWidth);
    }

    /** Returns true if no opposing outfield player sits close to the straight pass line segment. */
    public static boolean hasClearPassLane(int myTeam, double x0, double z0, double x1, double z1,
                                           double minClearance, List<AgentSnapshot> agents) {
        double dx = x1 - x0;
        double dz = z1 - z0;
        double lenSq = dx * dx + dz * dz;
        if (lenSq < 1.0e-4) {
            return true;
        }
        for (int i = 0; i < agents.size(); i++) {
            AgentSnapshot a = agents.get(i);
            if (a.team == myTeam) {
                continue;
            }
            double t = clamp(((a.u - x0) * dx + (a.w - z0) * dz) / lenSq, 0.0, 1.0);
            if (t <= 0.0 || t >= 1.0) {
                continue;
            }
            double px = x0 + dx * t;
            double pz = z0 + dz * t;
            if (Math.hypot(a.u - px, a.w - pz) < minClearance) {
                return false;
            }
        }
        return true;
    }

    private static final class PassCandidate {
        final AgentSnapshot target;
        final double leadU;
        final double leadW;
        final double score;
        final boolean throughBall;
        final boolean boxCross;
        final boolean backPass;
        final float charge;

        PassCandidate(AgentSnapshot target, double leadU, double leadW, double score,
                      boolean throughBall, boolean boxCross, boolean backPass, float charge) {
            this.target = target;
            this.leadU = leadU;
            this.leadW = leadW;
            this.score = score;
            this.throughBall = throughBall;
            this.boxCross = boxCross;
            this.backPass = backPass;
            this.charge = charge;
        }
    }

    /** Backwards-compatible overload (already settled, no forced clearance). */
    public static ExecutionOrder decide(AgentSnapshot self, TacticalOrder order,
                                        SoccerFieldSpec field, BallSnapshot ball,
                                        List<AgentSnapshot> agents,
                                        UUID requestedPassCaller,
                                        AgentSnapshot oneTwoTarget,
                                        double skillFactor) {
        int diff = difficultyFromSkill(skillFactor);
        return decide(self, order, field, ball, agents, requestedPassCaller, oneTwoTarget,
                diff, skillFactor, settleTicksForDifficulty(diff, false), false, true);
    }

    public static ExecutionOrder decide(AgentSnapshot self, TacticalOrder order,
                                        SoccerFieldSpec field, BallSnapshot ball,
                                        List<AgentSnapshot> agents,
                                        UUID requestedPassCaller,
                                        AgentSnapshot oneTwoTarget,
                                        double skillFactor,
                                        int heldTicks,
                                        boolean forceClearance,
                                        boolean canTackleNow) {
        return decide(self, order, field, ball, agents, requestedPassCaller, oneTwoTarget,
                difficultyFromSkill(skillFactor), skillFactor, heldTicks, forceClearance, canTackleNow);
    }

    public static ExecutionOrder decide(AgentSnapshot self, TacticalOrder order,
                                        SoccerFieldSpec field, BallSnapshot ball,
                                        List<AgentSnapshot> agents,
                                        UUID requestedPassCaller,
                                        AgentSnapshot oneTwoTarget,
                                        int difficulty,
                                        double skillFactor,
                                        int heldTicks,
                                        boolean forceClearance,
                                        boolean canTackleNow) {
        double attackDir = SoccerFieldSpec.attackSign(self.team);
        double ownGoalU = -attackDir * field.halfLength;
        double oppGoalU = attackDir * field.halfLength;
        boolean hasBall = self.id.equals(ball.carrierId);
        double sprintCap = maxSprintSpeedMs(difficulty);
        double jogCap = maxJogSpeedMs(difficulty);
        double gkCap = maxGkSpeedMs(difficulty);

        // Anti-clump GK clearout: outfield maids immediately vacate the box for outlet / counter runs.
        if (!hasBall && order != null && order.vacateBoxForGk && !self.role.isGoalkeeper()) {
            double clearSpeed = order.phase == TeamPhase.ATTACKING
                    ? (difficulty >= 3 ? sprintCap : Math.min(sprintCap, jogCap + 0.8))
                    : jogCap;
            return makeOrder(order.anchorU, order.anchorW, clearSpeed,
                    order.phase == TeamPhase.ATTACKING && difficulty >= 3, false,
                    KickIntent.NONE, ball.u - self.u, ball.w - self.w, 0.0F, 0.0, false, false, null, 0, 0);
        }

        if (hasBall && forceClearance && !ball.gkHeld) {
            // Anti-OOB clearance: ALWAYS clear downfield into an interior channel (|targetW| <= halfWidth - 2.6)!
            // Only permit emergency sideline relief if pinned within 3 blocks of own goal line with no forward lane.
            boolean trappedOnOwnLine = Math.abs(self.u - ownGoalU) <= 3.0
                    && !hasClearPassLane(self.team, self.u, self.w,
                    self.u + attackDir * 7.0, clamp(self.w * 0.4, -(field.halfWidth - CLEAR_CHANNEL_MARGIN), field.halfWidth - CLEAR_CHANNEL_MARGIN),
                    1.2, agents);
            double maxClearW = Math.max(1.5, field.halfWidth - CLEAR_CHANNEL_MARGIN);
            double targetU = clamp(self.u + attackDir * Math.min(18.0, field.length * 0.35),
                    -field.halfLength + CLEAR_CHANNEL_MARGIN, field.halfLength - CLEAR_CHANNEL_MARGIN);
            double targetW = trappedOnOwnLine
                    ? (self.w >= 0.0 ? maxClearW : -maxClearW)
                    : clamp(self.w >= 0.0 ? -Math.min(maxClearW, 4.5) : Math.min(maxClearW, 4.5), -maxClearW, maxClearW);
            targetU = forwardTarget(self.u, targetU, attackDir);
            double aimU = targetU - self.u;
            double aimW = targetW - self.w;
            return makeOrder(targetU, targetW, Math.min(sprintCap, CARRY_ADVANCE_SPEED_MS),
                    false, false, KickIntent.CLEAR, aimU, aimW, 0.62F, -6.5, false, false, null, 0, 0);
        }

        // Designated PendingPass receiver sprints directly to intercept/trap the incoming pass!
        if (!hasBall && order != null && order.isPendingPassReceiver && !self.role.isGoalkeeper()) {
            double ballDist = Math.hypot(ball.u - self.u, ball.w - self.w);
            if (difficulty >= 2 && ball.y < .55 && ball.vy < 1 && ballDist > 3.6) {
                // Meet a rolling pass before its nominal endpoint, especially as it loses speed.
                double lead = Math.min(.6, ballDist / (sprintCap + Math.hypot(ball.vu, ball.vw)));
                double u = clamp(ball.u + ball.vu * lead, -field.halfLength + .6, field.halfLength - .6);
                double w = clamp(ball.w + ball.vw * lead, -field.halfWidth + .6, field.halfWidth - .6);
                return makeOrder(u, w, sprintCap, true, false, KickIntent.NONE,
                        ball.u - self.u, ball.w - self.w, 0, 0, false, false, null, 0, 0);
            }
            double destU = clamp(ballDist <= 3.6 ? (ball.u + ball.vu * 0.08) : order.pendingPassTargetU,
                    -field.halfLength + 1.4, field.halfLength - 1.4);
            double destW = clamp(ballDist <= 3.6 ? (ball.w + ball.vw * 0.08) : order.pendingPassTargetW,
                    -field.halfWidth + 1.4, field.halfWidth - 1.4);
            return makeOrder(destU, destW, sprintCap, true, false,
                    KickIntent.NONE, ball.u - self.u, ball.w - self.w, 0.0F, 0.0, false, false, null, 0, 0);
        }

        // Non-designated teammates yield while a teammate's PendingPass is in flight (never steal!).
        if (!hasBall && order != null && order.yieldToPendingPass && !self.role.isGoalkeeper()) {
            double speedCap = order.giveAndGoRunner ? sprintCap * 0.94 : jogCap;
            return makeOrder(order.anchorU, order.anchorW, speedCap, order.giveAndGoRunner, false,
                    KickIntent.NONE, ball.u - self.u, ball.w - self.w, 0.0F, 0.0, false, false, null, 0, 0);
        }

        if (hasBall && !self.role.isGoalkeeper() && (isFrontallyPressed(self, agents, attackDir)
                || difficulty >= 2 && nearestOpponentDist(self.team, self.u, self.w, agents) < 1.6 + .30 * (difficulty - 2))) {
            // A controlled sidestep buys time when the lane closes before the normal settling beat.
            PassCandidate escape = evaluateBestPass(self, field, difficulty, agents, requestedPassCaller, attackDir, false,
                    heldTicks >= (difficulty == 4 ? 2 : difficulty == 3 ? 6 : PRESSED_PASS_CARRY_TICKS));
            if (escape != null && (difficulty > 0 || heldTicks >= 20)) {
                return makePassOrder(self, escape);
            }
            if (self.role.isDefender() || needsSettleHold(self, agents, difficulty, heldTicks)
                    || (oppGoalU - self.u) * attackDir > field.penaltyAreaDepth + 2.0) {
                return cutAroundPress(self, field, ball, agents, attackDir);
            }
        }

        if (self.role.isGoalkeeper()) {
            return decideGk(self, order, field, ball, agents, ownGoalU, attackDir, hasBall,
                    requestedPassCaller, difficulty, heldTicks, gkCap);
        }
        if (self.role.isDefender()) {
            return decideDf(self, order, field, ball, agents, ownGoalU, oppGoalU, attackDir, hasBall,
                    requestedPassCaller, oneTwoTarget, difficulty, heldTicks, canTackleNow, sprintCap, jogCap);
        }
        return decideAttackingOutfield(self, order, field, ball, agents, ownGoalU, oppGoalU, attackDir, hasBall,
                requestedPassCaller, oneTwoTarget, difficulty, skillFactor, heldTicks, canTackleNow, sprintCap, jogCap);
    }

    private static ExecutionOrder makeOrder(double moveU, double moveW, double maxSpeedMs,
                                            boolean sprint, boolean shield,
                                            KickIntent kickIntent, double aimU, double aimW,
                                            float kickCharge, double kickPitchDeg,
                                            boolean attemptSteal, boolean attemptGkSave,
                                            UUID passTargetId, double passTargetU, double passTargetW) {
        return makeOrder(moveU, moveW, maxSpeedMs, sprint, shield, kickIntent, aimU, aimW,
                kickCharge, kickPitchDeg, attemptSteal, attemptGkSave, passTargetId, passTargetU, passTargetW, false);
    }

    private static ExecutionOrder makeOrder(double moveU, double moveW, double maxSpeedMs,
                                            boolean sprint, boolean shield,
                                            KickIntent kickIntent, double aimU, double aimW,
                                            float kickCharge, double kickPitchDeg,
                                            boolean attemptSteal, boolean attemptGkSave,
                                            UUID passTargetId, double passTargetU, double passTargetW,
                                            boolean attemptGkHold) {
        return new ExecutionOrder(
                moveU, moveW, navSpeedMultiplierFor(maxSpeedMs), maxSpeedMs,
                sprint, shield, kickIntent, aimU, aimW,
                kickCharge, kickPitchDeg, attemptSteal, attemptGkSave,
                passTargetId, passTargetU, passTargetW, attemptGkHold);
    }

    private static ExecutionOrder makePassOrder(AgentSnapshot self, PassCandidate cand) {
        KickIntent intent = cand.throughBall ? KickIntent.THROUGH_PASS : KickIntent.PASS;
        return makeOrder(self.u, self.w, CARRY_SHIELD_SPEED_MS, false, false,
                intent, cand.leadU - self.u, cand.leadW - self.w, cand.charge, 2.0,
                false, false, cand.target.id, cand.leadU, cand.leadW);
    }

    private static double forwardTarget(double current, double target, double attackDir) {
        return (target - current) * attackDir < 0.0 ? current : target;
    }

    private static ExecutionOrder cutAroundPress(AgentSnapshot self, SoccerFieldSpec field, BallSnapshot ball,
                                                  List<AgentSnapshot> agents, double attackDir) {
        double limitW = field.halfWidth - PASS_IN_BOUNDS_MARGIN;
        double u = forwardTarget(self.u, clamp(self.u + attackDir * 1.2,
                -field.halfLength + 0.8, field.halfLength - 0.8), attackDir);
        // Choose the exit relative to the ball. The feet cross the pressure line during a turn.
        double right = Math.min(limitW, ball.w + 3.2);
        double left = Math.max(-limitW, ball.w - 3.2);
        double w = right - ball.w < 2.0 ? left : ball.w - left < 2.0 ? right
                : nearestOpponentDist(self.team, u, right, agents) > nearestOpponentDist(self.team, u, left, agents)
                ? right : left;
        return makeOrder(u, w, CARRY_SHIELD_SPEED_MS, false, true, KickIntent.NONE,
                u - self.u, w - self.w, 0.0F, 0.0, false, false, null, 0, 0);
    }

    private static ExecutionOrder settleCarryOrder(AgentSnapshot self, SoccerFieldSpec field,
                                                   List<AgentSnapshot> agents,
                                                   double attackDir) {
        // Carry gently away from nearest opponent while staying strictly inside white boundaries!
        double avoidU = attackDir * 1.6;
        double avoidW = -self.w * 0.15;
        double bestOppDist = 99.0;
        for (int i = 0; i < agents.size(); i++) {
            AgentSnapshot a = agents.get(i);
            if (a.team == self.team) continue;
            double d = Math.hypot(a.u - self.u, a.w - self.w);
            if (d < bestOppDist) {
                bestOppDist = d;
                if (d > 0.1 && d < 3.6) {
                    avoidU = (self.u - a.u) / d * 1.6 + attackDir * 0.6;
                    avoidW = (self.w - a.w) / d * 1.6;
                }
            }
        }
        double targetU = clamp(self.u + avoidU, -field.halfLength + SIDELINE_CUTIN_MARGIN, field.halfLength - SIDELINE_CUTIN_MARGIN);
        double targetW = clamp(self.w + avoidW, -field.halfWidth + SIDELINE_CUTIN_MARGIN, field.halfWidth - SIDELINE_CUTIN_MARGIN);
        targetU = forwardTarget(self.u, targetU, attackDir);
        return makeOrder(targetU, targetW, CARRY_SHIELD_SPEED_MS, false, true,
                KickIntent.NONE, targetU - self.u, targetW - self.w, 0.0F, 0.0, false, false, null, 0, 0);
    }

    private static boolean needsSettleHold(AgentSnapshot self, List<AgentSnapshot> agents,
                                           int difficulty, int heldTicks) {
        double oppDist = nearestOpponentDist(self.team, self.u, self.w, agents);
        int targetHold = settleTicksForDifficulty(difficulty, oppDist < 3.0);
        return heldTicks < targetHold;
    }

    private static boolean isFrontallyPressed(AgentSnapshot self, List<AgentSnapshot> agents, double attackDir) {
        double speed = Math.hypot(self.vu, self.vw);
        for (int i = 0; i < agents.size(); i++) {
            AgentSnapshot a = agents.get(i);
            if (a.team == self.team) continue;
            double du = a.u - self.u;
            double dw = a.w - self.w;
            double dist = Math.hypot(du, dw);
            if (dist > FRONTAL_PRESSURE_DIST) continue;
            if (du * attackDir >= dist * 0.65
                    || (speed > 0.5 && du * self.vu + dw * self.vw >= speed * dist * 0.65)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isClearBreakaway(AgentSnapshot self, SoccerFieldSpec field,
                                            List<AgentSnapshot> agents, double oppGoalU, double attackDir) {
        double distToGoal = (oppGoalU - self.u) * attackDir;
        double shootRange = field.is5v5() ? FW_5V5_SHOOT_RANGE : FW_SHOOT_RANGE;
        if (distToGoal > shootRange + 5.0 || distToGoal < 0.0) {
            return false;
        }
        for (int i = 0; i < agents.size(); i++) {
            AgentSnapshot a = agents.get(i);
            if (a.team == self.team || a.role.isGoalkeeper()) {
                continue;
            }
            double oppAhead = (a.u - self.u) * attackDir;
            if (oppAhead > -1.0 && Math.abs(a.w - self.w) < 4.5) {
                return false;
            }
        }
        return true;
    }

    private static ExecutionOrder decideGk(AgentSnapshot self, TacticalOrder order,
                                           SoccerFieldSpec field, BallSnapshot ball,
                                           List<AgentSnapshot> agents,
                                           double ownGoalU, double attackDir,
                                           boolean hasBall, UUID requestedPassCaller,
                                           int difficulty, int heldTicks, double gkCap) {
        if (hasBall) {
            // While holding in GK_HOLD (or trapping), observe teammates vacating box before throwing cleanly in-bounds.
            int minHold = ball.gkHeld
                    ? (difficulty >= 3 ? 24 : (difficulty == 2 ? 28 : 34))
                    : settleTicksForDifficulty(difficulty, false);
            if (heldTicks < minHold) {
                return makeOrder(self.u, self.w, Math.min(gkCap, 3.2), false, true,
                        KickIntent.NONE, attackDir, 0.0, 0.0F, 0.0, false, false, null, 0, 0);
            }
            PassCandidate outlet = evaluateBestPass(self, field, difficulty, agents, requestedPassCaller, attackDir, ball.gkHeld, false);
            if (outlet != null) {
                if (ball.gkHeld) {
                    double dist = Math.hypot(outlet.leadU - self.u, outlet.leadW - self.w);
                    float throwCharge = (float) clamp((dist - 6.0) / 22.0, 0.25, 0.95);
                    KickIntent gkDist = dist > 26.0 ? KickIntent.GK_PUNT : KickIntent.GK_THROW;
                    return makeOrder(self.u, self.w, gkCap, false, false,
                            gkDist, outlet.leadU - self.u, outlet.leadW - self.w,
                            throwCharge, gkDist == KickIntent.GK_PUNT ? -12.0 : -4.0,
                            false, false, outlet.target.id, outlet.leadU, outlet.leadW);
                }
                return makePassOrder(self, outlet);
            }
            // Safe interior-channel clearance / punt (never kick out of touch!).
            double maxClearW = Math.max(1.5, field.halfWidth - CLEAR_CHANNEL_MARGIN);
            double safeW = clamp(self.w >= 0.0 ? -Math.min(maxClearW, 4.0) : Math.min(maxClearW, 4.0), -maxClearW, maxClearW);
            double safeU = clamp(self.u + attackDir * Math.min(24.0, field.length * 0.45),
                    -field.halfLength + CLEAR_CHANNEL_MARGIN, field.halfLength - CLEAR_CHANNEL_MARGIN);
            safeU = forwardTarget(self.u, safeU, attackDir);
            return makeOrder(self.u, self.w, gkCap, false, false,
                    ball.gkHeld ? KickIntent.GK_PUNT : KickIntent.CLEAR,
                    safeU - self.u, safeW - self.w, 0.65F, -10.0, false, false, null, 0, 0);
        }

        double predW = predictGoalLineW(ball, ownGoalU + attackDir * 0.9, field.halfGoalWidth * 0.92);
        double anchorU = order != null ? order.anchorU : ownGoalU + attackDir * 1.2;
        double targetW = Double.isNaN(predW)
                ? (order != null ? order.anchorW : clamp(ball.w * 0.5, -field.halfGoalWidth * 0.78, field.halfGoalWidth * 0.78))
                : predW;
        if (difficulty >= 2 && ball.carrierTeam == -self.team) {
            // Unit rays from the ball to both posts meet the goal line at the angle bisector.
            double depth = Math.abs(ownGoalU - ball.u);
            double left = Math.hypot(depth, ball.w + field.halfGoalWidth);
            double right = Math.hypot(depth, ball.w - field.halfGoalWidth);
            double bisector = field.halfGoalWidth * (left - right) / (left + right);
            double step = Math.min(depth * .35, 1 + (difficulty - 1) * .6);
            anchorU = ownGoalU + attackDir * step;
            targetW = clamp(bisector + (ball.w - bisector) * step / Math.max(.1, depth),
                    -field.halfGoalWidth * .8, field.halfGoalWidth * .8);
        }
        double ballDist = Math.hypot(ball.u - self.u, ball.w - self.w);
        double ballHorizSpd = Math.hypot(ball.vu, ball.vw);
        boolean shotIncoming = ((ownGoalU - ball.u) * ball.vu > 0.0) && ballHorizSpd > 5.5
                && Math.abs(ball.u - ownGoalU) < field.penaltyAreaDepth + 12.0;

        // Loose or slow ball inside own small box: GK steps out cleanly and catches into GK_HOLD,
        // STRICTLY skipping fast own-team balls flying outward away from goal (> 4.5 m/s)!
        boolean ballInSmallBox = field.isInsideOwnGoalBox(ball.u, ball.w, self.team);
        boolean outwardOwnClear = SoccerPossessionState.shouldSkipGkBoxPickup(ball.vu, self.team, ball.lastTouchTeam);
        if (ballInSmallBox && !outwardOwnClear && ball.carrierTeam == 0
                && Math.hypot(ballHorizSpd, ball.vy) <= SoccerGoalPredictor.GK_HOLD_MAX_CATCH_SPEED_MS
                && ball.y <= GK_HOLD_CATCH_HEIGHT) {
            boolean catchNow = SoccerGoalPredictor.canHold(ballDist, ball.y, Math.hypot(ballHorizSpd, ball.vy));
            return makeOrder(ball.u, ball.w, gkCap, true, false,
                    KickIntent.NONE, ball.u - self.u, ball.w - self.w,
                    0.0F, 0.0, false, false, null, 0, 0, catchNow);
        }

        double diveReach = gkDiveReach(difficulty);
        boolean attemptSave = shotIncoming && ballDist <= diveReach;
        return makeOrder(anchorU, targetW, shotIncoming ? gkCap : Math.min(gkCap, GK_POSITION_SPEED_MS),
                shotIncoming, false, KickIntent.NONE, ball.u - self.u, ball.w - self.w,
                0.0F, 0.0, false, attemptSave, null, 0, 0);
    }

    private static ExecutionOrder decideDf(AgentSnapshot self, TacticalOrder order,
                                           SoccerFieldSpec field, BallSnapshot ball,
                                           List<AgentSnapshot> agents,
                                           double ownGoalU, double oppGoalU, double attackDir,
                                           boolean hasBall, UUID requestedPassCaller,
                                           AgentSnapshot oneTwoTarget,
                                           int difficulty, int heldTicks, boolean canTackleNow,
                                           double sprintCap, double jogCap) {
        if (hasBall) {
            if (canReceiveReturn(self, oneTwoTarget, field)) {
                PassCandidate giveBack = buildDirectPass(self, oneTwoTarget, field, attackDir, true);
                if (hasClearPassLane(self.team, self.u, self.w, giveBack.leadU, giveBack.leadW, 1.30, agents)) {
                    return makePassOrder(self, giveBack);
                }
            }
            if (needsSettleHold(self, agents, difficulty, heldTicks)) {
                return settleCarryOrder(self, field, agents, attackDir);
            }
            PassCandidate outlet = evaluateBestPass(self, field, difficulty, agents, requestedPassCaller, attackDir, false, false);
            if (outlet != null) {
                return makePassOrder(self, outlet);
            }
            // Anti-OOB forward-channel clearance (never blindly cross the sideline).
            double maxClearW = Math.max(1.5, field.halfWidth - CLEAR_CHANNEL_MARGIN);
            double clearU = clamp(self.u + attackDir * Math.min(20.0, field.length * 0.36),
                    -field.halfLength + CLEAR_CHANNEL_MARGIN, field.halfLength - CLEAR_CHANNEL_MARGIN);
            double clearW = clamp(self.w >= 0.0 ? -Math.min(maxClearW, 4.0) : Math.min(maxClearW, 4.0), -maxClearW, maxClearW);
            clearU = forwardTarget(self.u, clearU, attackDir);
            return makeOrder(clearU, clearW, Math.min(sprintCap, CARRY_ADVANCE_SPEED_MS), false, false,
                    KickIntent.CLEAR, clearU - self.u, clearW - self.w, 0.62F, -6.5, false, false, null, 0, 0);
        }

        if (order != null && order.primaryPresser) {
            return buildJockeyOrPressOrder(self, field, ball, ownGoalU, oppGoalU, sprintCap, jogCap, canTackleNow);
        }
        if (order != null && order.secondDefenderLaneCut) {
            return makeOrder(order.anchorU, order.anchorW, Math.min(sprintCap, jogCap + 0.9),
                    true, false, KickIntent.NONE, ball.u - self.u, ball.w - self.w,
                    0.0F, 0.0, false, false, null, 0, 0);
        }
        double targetU = order != null ? order.anchorU : self.u;
        double targetW = order != null ? order.anchorW : self.w;
        double moveDist = Math.hypot(targetU - self.u, targetW - self.w);
        double jogSpeed = moveDist > 5.5 ? Math.min(sprintCap, jogCap + 0.6) : jogCap;
        return makeOrder(targetU, targetW, jogSpeed,
                false, false, KickIntent.NONE, ball.u - self.u, ball.w - self.w,
                0.0F, 0.0, false, false, null, 0, 0);
    }

    private static ExecutionOrder decideAttackingOutfield(AgentSnapshot self, TacticalOrder order,
                                                          SoccerFieldSpec field, BallSnapshot ball,
                                                          List<AgentSnapshot> agents,
                                                          double ownGoalU, double oppGoalU, double attackDir,
                                                          boolean hasBall, UUID requestedPassCaller,
                                                          AgentSnapshot oneTwoTarget,
                                                          int difficulty, double skillFactor,
                                                          int heldTicks, boolean canTackleNow,
                                                          double sprintCap, double jogCap) {
        if (hasBall) {
            // Priority 1: execute one-two return through-ball immediately when passer breaks into in-bounds open space.
            if (canReceiveReturn(self, oneTwoTarget, field)) {
                PassCandidate giveBack = buildDirectPass(self, oneTwoTarget, field, attackDir, true);
                if (hasClearPassLane(self.team, self.u, self.w, giveBack.leadU, giveBack.leadW, 1.30, agents)) {
                    return makePassOrder(self, giveBack);
                }
            }

            // Priority 2: honor player's explicit call-for-pass ONLY when caller is strictly inside white lines + safe lane!
            if (requestedPassCaller != null) {
                AgentSnapshot caller = findAgent(agents, requestedPassCaller);
                if (caller != null && caller.team == self.team && !caller.id.equals(self.id)
                        && (caller.u - self.u) * attackDir >= 0.0
                        && field.isStrictlyInBounds(caller.u, caller.w, PASS_IN_BOUNDS_MARGIN)) {
                    double dist = Math.hypot(caller.u - self.u, caller.w - self.w);
                    if (dist >= 2.2 && dist <= MAX_GROUND_RECEPTION
                            && hasClearPassLane(self.team, self.u, self.w, caller.u, caller.w, 1.15, agents)) {
                        boolean through = (caller.u - self.u) * attackDir > 2.5;
                        PassCandidate cand = buildDirectPass(self, caller, field, attackDir, through);
                        if (field.isStrictlyInBounds(cand.leadU, cand.leadW, PASS_IN_BOUNDS_MARGIN)
                                && hasClearPassLane(self.team, self.u, self.w, cand.leadU, cand.leadW, 1.30, agents)) {
                            return makePassOrder(self, cand);
                        }
                    }
                }
            }

            // Anti-OOB boundary cut-in: if dribbling within 2.4m of touchline or endline with outward velocity,
            // cut sharply back inward or send a cutback cross into the box instead of running out of play!
            boolean nearTouchline = Math.abs(self.w) > field.halfWidth - SIDELINE_CUTIN_MARGIN;
            boolean nearEndline = Math.abs(self.u) > field.halfLength - SIDELINE_CUTIN_MARGIN;
            boolean nearOppByline = (oppGoalU - self.u) * attackDir <= 3.6 && Math.abs(self.w) > field.halfGoalWidth + 1.4;

            // Settle -> look up -> decide rhythm scaled by 5-tier difficulty (GODLIKE = 3..5 tick one-touch!).
            if (needsSettleHold(self, agents, difficulty, heldTicks)) {
                return settleCarryOrder(self, field, agents, attackDir);
            }

            boolean breakaway = isClearBreakaway(self, field, agents, oppGoalU, attackDir);
            int soloCap = difficulty == 4 ? 12 : difficulty == 3 ? 22 : MAX_SOLO_CARRY_TICKS;
            boolean mustPass = !breakaway && heldTicks >= soloCap;
            PassCandidate bestPass = evaluateBestPass(self, field, difficulty, agents, null, attackDir, false, false);

            // Priority 3: Wing / zero-angle byline cutback cross into the penalty box (never shoot blind from zero angle!).
            if (bestPass != null && (bestPass.boxCross || nearOppByline)) {
                return makePassOrder(self, bestPass);
            }

            // Priority 4: Proactive team link-up (fluid maid<->maid AND maid<->player combinations!).
            if (bestPass != null && !bestPass.backPass && (difficulty > 0 || heldTicks >= 40)
                    && !(difficulty >= 3 && Math.hypot(oppGoalU - self.u, self.w) < 9 + (difficulty - 3) * 5)) {
                double forwardGain = (bestPass.target.u - self.u) * attackDir;
                double maidLinkThreshold = difficulty >= 3 ? 6.5 : 8.0;
                if (mustPass
                        || forwardGain > 2.4
                        || bestPass.score >= maidLinkThreshold) {
                    return makePassOrder(self, bestPass);
                }
            }

            // Priority 5: Shoot at corner once in range & at a viable shooting angle (block zero-angle byline misses!).
            double baseRange = field.is5v5() ? FW_5V5_SHOOT_RANGE : FW_SHOOT_RANGE;
            double rangeScale = difficulty == 0 ? 0.78 : (difficulty == 1 ? 0.88 : (difficulty == 2 ? 0.96 : (difficulty == 3 ? 1.04 : 1.12)));
            double shootRange = baseRange * rangeScale;
            double distGoalU = (oppGoalU - self.u) * attackDir;
            double distGoal = Math.hypot(oppGoalU - self.u, self.w);
            boolean viableAngle = distGoalU >= 3.2 || Math.abs(self.w) <= field.halfGoalWidth + 1.2;
            if (!nearOppByline && viableAngle && distGoal <= shootRange && Math.abs(self.w) <= field.halfWidth - 2.2) {
                double cornerFrac = difficulty == 0 ? 0.30 : (difficulty == 1 ? 0.54 : (difficulty == 2 ? 0.70 : (difficulty == 3 ? 0.79 : 0.87)));
                double cornerW = self.w >= 0.0 ? -field.halfGoalWidth * cornerFrac : field.halfGoalWidth * cornerFrac;
                float minCh = difficulty == 0 ? 0.44F : (difficulty == 1 ? 0.54F : (difficulty == 2 ? 0.62F : 0.68F));
                float maxCh = difficulty == 0 ? 0.72F : (difficulty == 1 ? 0.84F : (difficulty == 2 ? 0.92F : 0.98F));
                float charge = (float) clamp(0.54 + (distGoal / 28.0) + (skillFactor - 0.55) * 0.34, minCh, maxCh);
                double pitch = distGoal > 9.5 ? (difficulty >= 3 ? -7.8 : -5.5) : (difficulty >= 3 ? -3.6 : -1.8);
                return makeOrder(oppGoalU - attackDir * 2.5, cornerW, Math.min(sprintCap, CARRY_ADVANCE_SPEED_MS), false, false,
                        KickIntent.SHOOT, oppGoalU - self.u, cornerW - self.w, charge, pitch,
                        false, false, null, 0, 0);
            }

            // Priority 7: Advance along interior channel toward opponent box; cut sharply inside if near boundary!
            double carryCap = Math.min(sprintCap, difficulty >= 3 ? CARRY_ADVANCE_SPEED_MS + 0.65 : CARRY_ADVANCE_SPEED_MS);
            if (nearTouchline || nearEndline) {
                double cutU = forwardTarget(self.u, clamp(self.u + attackDir * 4.0,
                        -field.halfLength + 3.2, field.halfLength - 3.2), attackDir);
                double cutW = clamp(self.w - Math.signum(self.w == 0.0 ? 1.0 : self.w) * 4.5,
                        -field.halfWidth + 3.2, field.halfWidth - 3.2);
                return makeOrder(cutU, cutW, carryCap, false, false,
                        KickIntent.NONE, cutU - self.u, cutW - self.w, 0.0F, 0.0, false, false, null, 0, 0);
            }
            double laneW = self.role.lateralSign() != 0.0
                    ? self.role.lateralSign() * Math.min(field.halfWidth - 3.0, Math.min(10.5, field.halfWidth * 0.52))
                    : self.w * 0.52;
            double advU = clamp(oppGoalU - attackDir * 7.0, -field.halfLength + 3.0, field.halfLength - 3.0);
            advU = forwardTarget(self.u, advU, attackDir);
            boolean openRun = (advU - self.u) * attackDir > 6.0 && Math.abs(laneW - self.w) < 3.0
                    && nearestOpponentDist(self.team, self.u, self.w, agents) > 5.0;
            return makeOrder(advU, laneW, openRun ? sprintCap : carryCap, openRun, false,
                    KickIntent.NONE, advU - self.u, laneW - self.w, 0.0F, 0.0, false, false, null, 0, 0);
        }

        if (order != null && order.primaryPresser) {
            return buildJockeyOrPressOrder(self, field, ball, ownGoalU, oppGoalU, sprintCap, jogCap, canTackleNow);
        }
        if (order != null && order.secondDefenderLaneCut) {
            return makeOrder(order.anchorU, order.anchorW, Math.min(sprintCap, jogCap + 0.9),
                    true, false, KickIntent.NONE, ball.u - self.u, ball.w - self.w,
                    0.0F, 0.0, false, false, null, 0, 0);
        }

        double targetU = order != null ? order.anchorU : clamp(ball.u + attackDir * 6.0, -field.halfLength + 2.0, field.halfLength - 2.0);
        double targetW = order != null ? order.anchorW : clamp(self.w, -field.halfWidth + 2.0, field.halfWidth - 2.0);
        boolean giveAndGo = order != null && order.giveAndGoRunner;
        double moveDist = Math.hypot(targetU - self.u, targetW - self.w);
        double speedCap;
        if (giveAndGo) {
            speedCap = sprintCap;
        } else if (order != null && order.phase == TeamPhase.ATTACKING && moveDist > 5.5) {
            speedCap = Math.min(sprintCap, jogCap + (difficulty >= 3 ? 1.15 : 0.65));
        } else if (moveDist > 5.5) {
            speedCap = Math.min(sprintCap, jogCap + 0.5);
        } else {
            speedCap = jogCap;
        }
        return makeOrder(targetU, targetW, speedCap,
                giveAndGo || (difficulty >= 3 && moveDist > 7.0), false, KickIntent.NONE, ball.u - self.u, ball.w - self.w,
                0.0F, 0.0, false, false, null, 0, 0);
    }

    /**
     * Keep a goal-side cushion during cooldown only. A navigation node may finish over
     * a block short of that cushion, so closing down must not depend on reaching it.
     */
    private static ExecutionOrder buildJockeyOrPressOrder(AgentSnapshot self, SoccerFieldSpec field,
                                                          BallSnapshot ball,
                                                          double ownGoalU, double oppGoalU,
                                                          double sprintCap, double jogCap, boolean canTackleNow) {
        double dist = Math.hypot(ball.u - self.u, ball.w - self.w);
        if (ball.carrierTeam != 0 && ball.carrierTeam != self.team) {
            // Stand between the ball and our own goal at JOCKEY_TARGET_DIST (~2.1m).
            double toGoalU = ownGoalU - ball.u;
            double toGoalW = -ball.w * 0.35;
            double len = Math.hypot(toGoalU, toGoalW);
            double standoffU = clamp(ball.u + (len > 1.0e-4 ? (toGoalU / len) * JOCKEY_TARGET_DIST : 0.0),
                    -field.halfLength + 1.4, field.halfLength - 1.4);
            double standoffW = clamp(ball.w + (len > 1.0e-4 ? (toGoalW / len) * JOCKEY_TARGET_DIST : 0.0),
                    -field.halfWidth + 1.4, field.halfWidth - 1.4);
            if (canTackleNow) {
                double lead = Math.min(.20, Math.max(0, dist - 1) / sprintCap);
                double u = clamp(ball.u + ball.vu * lead, -field.halfLength, field.halfLength);
                double w = clamp(ball.w + ball.vw * lead, -field.halfWidth, field.halfWidth);
                return makeOrder(u, w, sprintCap, true, false, KickIntent.NONE,
                        ball.u - self.u, ball.w - self.w, 0.0F, 0.0,
                        dist <= SoccerPossessionState.STEAL_RADIUS && ball.y <= 1.15, false, null, 0, 0);
            }
            double speedCap = dist > JOCKEY_MAX_DIST + 1.5 ? sprintCap : Math.min(sprintCap, jogCap + 0.5);
            return makeOrder(standoffU, standoffW, speedCap,
                    dist > JOCKEY_MAX_DIST + 1.5, false, KickIntent.NONE, ball.u - self.u, ball.w - self.w,
                    0.0F, 0.0, false, false, null, 0, 0);
        }

        // Loose ball: sprint cleanly (capped <= sprintCap) toward in-bounds predicted interception point.
        double leadU = clamp(ball.u + ball.vu * 0.14, -field.halfLength + 1.0, field.halfLength - 1.0);
        double leadW = clamp(ball.w + ball.vw * 0.14, -field.halfWidth + 1.0, field.halfWidth - 1.0);
        return makeOrder(leadU, leadW, sprintCap, true, false,
                KickIntent.NONE, oppGoalU - self.u, -self.w * 0.2, 0.0F, 0.0, false, false, null, 0, 0);
    }

    private static boolean canReceiveReturn(AgentSnapshot self, AgentSnapshot mate, SoccerFieldSpec field) {
        return mate != null && mate.team == self.team && !mate.id.equals(self.id)
                && (mate.u - self.u) * SoccerFieldSpec.attackSign(self.team) >= 0.0
                && Math.hypot(mate.u - self.u, mate.w - self.w) <= MAX_GROUND_RECEPTION
                && field.isStrictlyInBounds(mate.u, mate.w, PASS_IN_BOUNDS_MARGIN);
    }

    private static PassCandidate buildDirectPass(AgentSnapshot self, AgentSnapshot mate,
                                                 SoccerFieldSpec field, double attackDir,
                                                 boolean throughBall) {
        double rawDist = Math.hypot(mate.u - self.u, mate.w - self.w);
        double arrivalSpeed = throughBall ? 3.8 : 2.5;
        float initialCharge = computePassCharge(rawDist, arrivalSpeed);
        double travelSec = Math.min(1.15, estimatePassTravelTimeSec(rawDist, initialCharge, arrivalSpeed));
        double leadExtraU = throughBall ? attackDir * 1.5 : 0.0;
        double leadU = clamp(mate.u + mate.vu * travelSec + leadExtraU,
                -field.halfLength + PASS_IN_BOUNDS_MARGIN, field.halfLength - PASS_IN_BOUNDS_MARGIN);
        double leadW = clamp(mate.w + mate.vw * travelSec,
                -field.halfWidth + PASS_IN_BOUNDS_MARGIN, field.halfWidth - PASS_IN_BOUNDS_MARGIN);
        double finalDist = Math.hypot(leadU - self.u, leadW - self.w);
        if (finalDist > MAX_GROUND_RECEPTION || (leadU - self.u) * attackDir < 0.0) {
            // Leave the stationary receiver within trapping distance when the lead is out of range.
            leadU = mate.u;
            leadW = mate.w;
            finalDist = rawDist;
            throughBall = false;
            arrivalSpeed = 2.5;
        }
        float calibratedCharge = computePassCharge(finalDist, arrivalSpeed);
        return new PassCandidate(mate, leadU, leadW, 100.0, throughBall, false, false, calibratedCharge);
    }

    /**
     * Multi-agent pass evaluator considering ALL strictly in-bounds teammates (both maids and human players):
     * - Strictly rejects any receiver standing outside the white boundary lines (including the 4-block turf buffer!)
     * - Verifies both lead point and friction-predicted resting point stay inside white lines (>= 1.5m margin)
     * - Balanced player bonus (+1.8) so maids naturally combine maid<->maid when another maid has better space!
     */
    private static PassCandidate evaluateBestPass(AgentSnapshot self, SoccerFieldSpec field, int difficulty,
                                                  List<AgentSnapshot> agents,
                                                  UUID requestedCaller, double attackDir,
                                                  boolean keeperRelease, boolean allowBackPass) {
        double oppGoalU = attackDir * field.halfLength;
        double selfDistGoal = (oppGoalU - self.u) * attackDir;
        boolean selfOnFinalWing = Math.abs(self.w) >= field.halfWidth * 0.36
                && selfDistGoal <= field.length * 0.38;

        PassCandidate best = null;
        double bestScore = -1.0e9;

        for (int i = 0; i < agents.size(); i++) {
            AgentSnapshot a = agents.get(i);
            if (a.team != self.team || a.id.equals(self.id) || a.role.isGoalkeeper()) {
                continue;
            }
            // Hard anti-OOB gate: NEVER pass to a player or maid standing outside the white lines (buffer zone)!
            if (!field.isStrictlyInBounds(a.u, a.w, PASS_IN_BOUNDS_MARGIN)) {
                continue;
            }
            double rawDist = Math.hypot(a.u - self.u, a.w - self.w);
            if (rawDist < 2.8 || rawDist > (keeperRelease ? 38.0 : MAX_GROUND_RECEPTION)) {
                continue;
            }
            double forwardGain = (a.u - self.u) * attackDir;
            boolean isBackPass = forwardGain < 0.0;
            if (isBackPass && !allowBackPass) {
                continue;
            }
            if (isBackPass && forwardGain < -16.0) {
                continue;
            }

            boolean mateSprintingFwd = (a.vu * attackDir) > 1.8 && forwardGain > 1.5;
            boolean mateInBox = Math.abs(a.w) <= field.penaltyAreaWidth * 0.58
                    && ((oppGoalU - a.u) * attackDir) <= field.penaltyAreaDepth + 6.0;
            boolean isBoxCross = selfOnFinalWing && mateInBox && Math.abs(a.w - self.w) >= 3.2;
            boolean throughBall = !isBackPass && (mateSprintingFwd || (forwardGain > 4.5 && !isBoxCross));

            double arrivalSpeed = throughBall ? 3.8 : 2.5;
            float estCharge = computePassCharge(rawDist, arrivalSpeed);
            double leadSec = Math.min(1.15, estimatePassTravelTimeSec(rawDist, estCharge, arrivalSpeed));
            double extraU = throughBall ? attackDir * 1.4 : 0.0;
            double leadU = clamp(a.u + a.vu * leadSec + extraU,
                    -field.halfLength + PASS_IN_BOUNDS_MARGIN, field.halfLength - PASS_IN_BOUNDS_MARGIN);
            double leadW = clamp(a.w + a.vw * leadSec,
                    -field.halfWidth + PASS_IN_BOUNDS_MARGIN, field.halfWidth - PASS_IN_BOUNDS_MARGIN);

            // A runner turning back must not turn an otherwise safe forward pass into a retreat.
            if ((leadU - self.u) * attackDir < 0.0 && !isBackPass) {
                leadU = a.u;
                leadW = a.w;
                throughBall = false;
            }

            // A hand throw or punt has its own release height and range, separate from foot passes.
            double passDist = Math.hypot(leadU - self.u, leadW - self.w);
            if (!keeperRelease && passDist > 1.0e-3) {
                double stopRoll = desiredStopDistance(passDist, arrivalSpeed);
                double dirU = (leadU - self.u) / passDist;
                double dirW = (leadW - self.w) / passDist;
                double stopU = self.u + dirU * stopRoll;
                double stopW = self.w + dirW * stopRoll;
                if (passDist > MAX_GROUND_RECEPTION || !field.isStrictlyInBounds(stopU, stopW, 0.85)) {
                    // Pull target gently inward / reduce lead speed so ball stops safely in-bounds.
                    leadU = clamp(a.u, -field.halfLength + PASS_IN_BOUNDS_MARGIN, field.halfLength - PASS_IN_BOUNDS_MARGIN);
                    leadW = clamp(a.w, -field.halfWidth + PASS_IN_BOUNDS_MARGIN, field.halfWidth - PASS_IN_BOUNDS_MARGIN);
                    throughBall = false;
                }
            }

            boolean laneClear = hasClearPassLane(self.team, self.u, self.w, leadU, leadW, 1.35, agents);
            if (!laneClear) {
                if (hasClearPassLane(self.team, self.u, self.w, a.u, a.w, 1.30, agents)) {
                    leadU = a.u;
                    leadW = a.w;
                    throughBall = false;
                    laneClear = true;
                } else if (difficulty < 2 || passDist < 11 || passDist > 24 || keeperRelease
                        || nearestOpponentDist(self.team, self.u, self.w, agents) < 3.2) {
                    continue;
                }
            }

            forwardGain = (leadU - self.u) * attackDir;
            isBackPass = forwardGain < 0.0;
            double nearestOpp = nearestOpponentDist(self.team, leadU, leadW, agents);
            if (nearestOpp < 1.50 || (keeperRelease && forwardGain <= 0.0)) continue;
            if (isBackPass) {
                if (!allowBackPass || nearestOpp < 2.6 || forwardGain < -10.0) continue;
                double ownGoalW = self.w + (leadW - self.w) * (-field.halfLength * attackDir - self.u)
                        / (leadU - self.u);
                if (leadU * attackDir < 0.0 && Math.abs(ownGoalW) <= field.halfGoalWidth + 1.0) continue;
            }

            double finalDist = Math.hypot(leadU - self.u, leadW - self.w);
            float charge = computePassCharge(finalDist, throughBall ? 3.8 : 2.5);
            double flankSwitchBonus = Math.abs(leadW - self.w) >= field.halfWidth * 0.55 && nearestOpp >= 4.0 ? 2.4 : 0.0;

            double score = forwardGain * 1.80
                    + Math.min(6.0, nearestOpp) * 1.15
                    + flankSwitchBonus
                    - Math.abs(finalDist - 12.0) * 0.12
                    + (laneClear ? 4.5 : -8.0);

            if (isBoxCross) {
                score += 11.0;
            }
            if (isBackPass) {
                score -= 15.0;
            }
            if (a.playerControlled) {
                // Mild human link-up bonus (+1.8) so maids readily combine maid<->maid whenever a maid has better space!
                score += 1.8;
            }
            if (requestedCaller != null && a.id.equals(requestedCaller)) {
                score += 7.5;
            }
            if (score > bestScore) {
                bestScore = score;
                best = new PassCandidate(a, leadU, leadW, score, throughBall, isBoxCross, isBackPass, charge);
            }
        }
        return best;
    }

    private static AgentSnapshot findAgent(List<AgentSnapshot> agents, UUID id) {
        for (int i = 0; i < agents.size(); i++) {
            AgentSnapshot a = agents.get(i);
            if (a.id.equals(id)) {
                return a;
            }
        }
        return null;
    }

    static double nearestOpponentDist(int myTeam, double u, double w, List<AgentSnapshot> agents) {
        double best = 99.0;
        for (int i = 0; i < agents.size(); i++) {
            AgentSnapshot a = agents.get(i);
            if (a.team == myTeam) {
                continue;
            }
            double d = Math.hypot(a.u - u, a.w - w);
            if (d < best) {
                best = d;
            }
        }
        return best;
    }

    private static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
