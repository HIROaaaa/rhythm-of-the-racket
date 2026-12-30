package io.github.hiroaaaa.ballsports.sport.soccer.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Real-physics trajectory final validator for all maid ball touches and kicks
 * (pure Java 8, zero MC imports).
 *
 * <p>Uses {@link SoccerPhysics#stepFastForward} for boundary checks and
 * {@link SoccerPhysics#stepTick} for shots to ensure:
 * 1) Non-shot kicks (passes, through balls, crosses, clears, GK throws/punts, set pieces) never roll/fly
 *    across white lines (enforcing safe interior resting margin >= 1.4m).
 * 2) Shots / headers / chips verify arrival at opponent goal line after dispersion + curve spin,
 *    keeping LUNATIC / GODLIKE on-frame rather than wildly missing by meters.
 * 3) Near-boundary (< 3.2m) maid dribbles, receptions, and tackles never impart outward normal velocity
 *    pushing the ball across white lines.</p>
 */
public final class SoccerTrajectoryGuard {
    public static final double SAFE_INBOUNDS_MARGIN = 1.40;
    public static final double BOUNDARY_TOUCH_GUARD_DIST = 3.20;
    public static final int DEFAULT_SIM_TICKS = 64; // 3.2s forward lookahead
    private static final double SUBSTEP_DT = 0.025; // 2 substeps per 50ms tick

    private SoccerTrajectoryGuard() {
    }

    /** Rare keeper releases use the full live integrator through landing and roll-out. */
    public static void keepKeeperOutletInPlay(SoccerFieldSpec field, SoccerPhysics.BallState ball,
                                               double outU, Scratch scratch) {
        for (int attempt = 0; attempt < 6; attempt++) {
            SoccerPhysics.BallState trial = ball.copy();
            boolean safe = true;
            for (int tick = 0; tick < 200; tick++) {
                SoccerPhysics.stepTick(trial, field, true, true, scratch.events, scratch.physics);
                if (Math.abs(trial.u) >= field.halfLength - field.ballRadius
                        || Math.abs(trial.w) >= field.halfWidth - field.ballRadius || trial.scoringTeam != 0) {
                    safe = false;
                    break;
                }
                if (trial.onGround && trial.horizontalSpeed() <= SoccerPhysics.STOP_SPEED_EPS) break;
            }
            if (safe) return;
            ball.setVelocity(ball.vu * .82, ball.vy * .88, ball.vw * .68);
            ball.setSpin(ball.wu * .75, ball.wy * .75, ball.ww * .75);
        }
        ball.setVelocity(outU * 7, 1.5, -ball.w * .25);
        ball.setSpin(0,0,0);
    }

    /** Caller-owned scratch buffer and validated velocity/spin output. */
    public static final class Scratch {
        public final SoccerPhysics.BallState sim = new SoccerPhysics.BallState();
        private final SoccerPhysics.Scratch physics = new SoccerPhysics.Scratch();
        private final List<SoccerPhysics.Event> events = new ArrayList<SoccerPhysics.Event>(4);
        public double outVu;
        public double outVy;
        public double outVw;
        public double outWu;
        public double outWy;
        public double outWw;

        public double endU;
        public double endY;
        public double endW;
        public boolean crossedOob;
        public boolean crossedSideline;
        public boolean scoredGoal;
        public boolean reachedGoalLine;
        public double goalLineW;
        public double goalLineY;

        public void setOutput(double vu, double vy, double vw, double wu, double wy, double ww) {
            this.outVu = vu;
            this.outVy = vy;
            this.outVw = vw;
            this.outWu = wu;
            this.outWy = wy;
            this.outWw = ww;
        }
    }

    /**
     * Simulates a candidate ball launch forward under real SoccerPhysics air/Magnus/turf dynamics.
     * Detects white-line OOB crossings, opponent goal-line arrival coordinates, and final rest point.
     */
    public static void simulateForward(SoccerFieldSpec field,
                                       double u0, double y0, double w0,
                                       double vu, double vy, double vw,
                                       double wu, double wy, double ww,
                                       int attackingTeam, double margin,
                                       int maxTicks, Scratch sc) {
        SoccerPhysics.BallState s = sc.sim;
        double r = field.ballRadius;
        s.setPosition(u0, Math.max(r, y0), w0);
        s.setVelocity(vu, vy, vw);
        s.setSpin(wu, wy, ww);
        s.onGround = (s.y <= r + 1.0e-3 && vy <= 0.05);
        s.inNet = false;
        s.scoringTeam = SoccerFieldSpec.TEAM_NONE;

        sc.crossedOob = false;
        sc.crossedSideline = false;
        sc.scoredGoal = false;
        sc.reachedGoalLine = false;
        sc.goalLineW = 0.0;
        sc.goalLineY = 0.0;

        double safeM = Math.max(0.0, margin);
        double limU = Math.max(0.5, field.halfLength - safeM);
        double limW = Math.max(0.5, field.halfWidth - safeM);
        // A ball already inside the end-line margin may travel parallel to it without retreating.
        if (vu == 0.0 && wy == 0.0) {
            limU = Math.max(limU, Math.min(field.halfLength, Math.abs(u0)));
        }
        double attackDir = attackingTeam == SoccerFieldSpec.TEAM_RED ? 1.0
                : (attackingTeam == SoccerFieldSpec.TEAM_BLUE ? -1.0 : 0.0);
        double oppGoalU = attackDir != 0.0 ? attackDir * field.halfLength : Double.NaN;

        boolean shot = attackDir != 0.0;
        // A close shot may need several ticks to clear the opponent's line.
        boolean startedNearEdge = (shot ? -attackDir * u0 > limU : Math.abs(u0) > limU) || Math.abs(w0) > limW;
        boolean enteredSafeInterior = !startedNearEdge;
        double prevEdgeDist = edgeClearance(field, u0, w0);

        int stepsPerTick = shot ? 1 : 2;
        int steps = Math.max(8, maxTicks) * stepsPerTick;
        for (int i = 0; i < steps; i++) {
            double prevU = s.u;
            double prevY = s.y;
            double prevW = s.w;
            if (shot) {
                SoccerPhysics.stepTick(s, field, true, true, sc.events, sc.physics);
            } else {
                SoccerPhysics.stepFastForward(s, field, SUBSTEP_DT);
            }

            // Aim uses the centre crossing. Only the physics engine can award a whole-ball goal.
            if (!sc.reachedGoalLine && shot) {
                boolean crossedOppLine = attackDir > 0.0
                        ? (prevU <= oppGoalU && s.u >= oppGoalU)
                        : (prevU >= oppGoalU && s.u <= oppGoalU);
                if (crossedOppLine) {
                    double du = s.u - prevU;
                    double frac = Math.abs(du) > 1.0e-7 ? clamp01((oppGoalU - prevU) / du) : 1.0;
                    sc.reachedGoalLine = true;
                    sc.goalLineW = prevW + (s.w - prevW) * frac;
                    sc.goalLineY = prevY + (s.y - prevY) * frac;
                }
            }
            if (shot && s.scoringTeam == attackingTeam) {
                sc.scoredGoal = true;
                break;
            }

            if (Math.abs(s.w) > field.halfWidth) {
                sc.crossedSideline = true;
                sc.crossedOob = true;
                break;
            }
            if (Math.abs(s.u) > field.halfLength) {
                if (attackDir == 0.0 || s.u * attackDir < 0.0 || !field.isInsideGoalOpening(s.y, s.w)) {
                    sc.crossedOob = true;
                    break;
                }
            }

            if (!enteredSafeInterior) {
                double curEdgeDist = edgeClearance(field, s.u, s.w);
                // If ball starts near/on white line (throw-in/corner/sideline save), it MUST move inward!
                if (curEdgeDist < prevEdgeDist - 0.06 && i < 8 * stepsPerTick) {
                    sc.crossedOob = true;
                    break;
                }
                prevEdgeDist = Math.max(prevEdgeDist, curEdgeDist);
                if (Math.abs(s.u) <= limU && Math.abs(s.w) <= limW) {
                    enteredSafeInterior = true;
                }
            } else if (attackDir == 0.0 && (Math.abs(s.u) > limU || Math.abs(s.w) > limW)) {
                if (Math.abs(s.w) > limW) {
                    sc.crossedSideline = true;
                }
                sc.crossedOob = true;
                break;
            } else if (attackDir != 0.0 && (Math.abs(s.w) > limW || s.u * (-attackDir) > limU)) {
                if (Math.abs(s.w) > limW) {
                    sc.crossedSideline = true;
                }
                sc.crossedOob = true;
                break;
            }

            if (s.onGround && s.horizontalSpeed() < (shot ? SoccerPhysics.STOP_SPEED_EPS : 0.45)) {
                break;
            }
        }

        // Check final resting coordinate + residual roll-out coast distance against safe interior margin.
        double endU = s.u;
        double endW = s.w;
        double remSpd = s.horizontalSpeed();
        if (!sc.crossedOob && !sc.scoredGoal && remSpd > 0.15) {
            double coast = residualRollDistance(remSpd);
            endU += (s.vu / remSpd) * coast;
            endW += (s.vw / remSpd) * coast;
            if (Math.abs(endU) > limU || Math.abs(endW) > limW) {
                if (attackDir == 0.0 || endU * attackDir <= 0.0 || !field.isInsideGoalOpening(s.y, endW)) {
                    sc.crossedOob = true;
                }
            }
        }
        if (!sc.crossedOob && !sc.scoredGoal && !enteredSafeInterior
                && (Math.abs(endU) > limU || Math.abs(endW) > limW)) {
            sc.crossedOob = true;
        }
        sc.endU = endU;
        sc.endY = s.y;
        sc.endW = endW;
    }

    /**
     * Final validator for ALL non-shot maid kicks (passes, through balls, crosses, clearances,
     * GK throws/punts, throw-ins, corners, goal kicks, kickoffs).
     * Automatically converges speed and deflects inward until real physics simulation keeps the entire
     * trajectory and final stopping point strictly inside white lines (margin >= {@code margin}).
     *
     * @return true if the velocity/spin had to be adjusted to prevent out-of-bounds
     */
    public static boolean validateInBoundsKick(SoccerFieldSpec field,
                                               double u0, double y0, double w0,
                                               double vu, double vy, double vw,
                                               double wu, double wy, double ww,
                                               double margin, Scratch sc) {
        double safeM = Math.max(SAFE_INBOUNDS_MARGIN, margin);
        simulateForward(field, u0, y0, w0, vu, vy, vw, wu, wy, ww,
                SoccerFieldSpec.TEAM_NONE, safeM, DEFAULT_SIM_TICKS, sc);
        if (!sc.crossedOob) {
            sc.setOutput(vu, vy, vw, wu, wy, ww);
            return false;
        }

        double origHoriz = Math.hypot(vu, vw);
        double dirU = origHoriz > 1.0e-5 ? vu / origHoriz : 0.0;
        double dirW = origHoriz > 1.0e-5 ? vw / origHoriz : (w0 <= 0.0 ? 1.0 : -1.0);

        // Preserve the apex and spin when a small reduction in horizontal range suffices.
        for (int percent = 98; percent >= 84; percent -= 2) {
            double k = percent / 100.0;
            simulateForward(field, u0, y0, w0, vu * k, vy, vw * k, wu, wy, ww,
                    SoccerFieldSpec.TEAM_NONE, safeM, DEFAULT_SIM_TICKS, sc);
            if (!sc.crossedOob) {
                sc.setOutput(vu * k, vy, vw * k, wu, wy, ww);
                return true;
            }
        }

        double[] speedScales = new double[] { 0.86, 0.72, 0.58, 0.45, 0.34 };
        for (int sIdx = 0; sIdx < speedScales.length; sIdx++) {
            double k = speedScales[sIdx];
            double cVu = vu * k;
            double cVw = vw * k;
            if (Math.hypot(cVu, cVw) < 3.5) {
                continue;
            }
            double cVy = vy * Math.min(1.0, k + 0.06);
            double cWu = wu * k;
            double cWw = ww * k;
            simulateForward(field, u0, y0, w0, cVu, cVy, cVw, cWu, 0.0, cWw,
                    SoccerFieldSpec.TEAM_NONE, safeM, DEFAULT_SIM_TICKS, sc);
            if (!sc.crossedOob) {
                sc.setOutput(cVu, cVy, cVw, cWu, 0.0, cWw);
                return true;
            }
        }

        // Compress only the component approaching a boundary. Never reverse longitudinal progress.
        double runway = Math.max(0.0, field.halfLength - safeM - Math.signum(dirU) * u0);
        double inDu = Math.signum(dirU) * Math.min(Math.abs(dirU) * 9.0, runway * 0.6);
        double inDw = clamp(w0 + dirW * 9.0, -field.halfWidth + safeM, field.halfWidth - safeM) - w0;
        if (Math.abs(w0) > field.halfWidth - BOUNDARY_TOUCH_GUARD_DIST) {
            inDw = -Math.signum(w0) * 5.0;
        }
        if (Math.abs(inDu) < 1.0 && Math.abs(inDw) < 2.0) {
            inDw = w0 >= 0.0 ? -4.0 : 4.0;
        }
        double inLen = Math.hypot(inDu, inDw);
        double inU = inDu / inLen;
        double inW = inDw / inLen;

        double[] blends = new double[] { 0.28, 0.55, 0.80, 1.00 };
        double[] scales = new double[] { 0.92, 0.76, 0.62, 0.48, 0.36 };
        double baseSpd = Math.max(6.5, Math.min(20.0, origHoriz));
        for (int bIdx = 0; bIdx < blends.length; bIdx++) {
            double b = blends[bIdx];
            double mixU = dirU * (1.0 - b) + inU * b;
            double mixW = dirW * (1.0 - b) + inW * b;
            double mLen = Math.hypot(mixU, mixW);
            if (mLen < 1.0e-4) {
                mixU = inU;
                mixW = inW;
                mLen = 1.0;
            }
            double fu = mixU / mLen;
            double fw = mixW / mLen;
            for (int sIdx = 0; sIdx < scales.length; sIdx++) {
                double spd = Math.max(4.2, baseSpd * scales[sIdx]);
                double cVu = fu * spd;
                double cVw = fw * spd;
                double cVy = Math.min(vy * scales[sIdx], Math.max(0.35, Math.min(4.2, vy * 0.7)));
                double cWu = fw * 3.5;
                double cWw = -fu * 3.5;
                simulateForward(field, u0, y0, w0, cVu, cVy, cVw, cWu, 0.0, cWw,
                        SoccerFieldSpec.TEAM_NONE, safeM, DEFAULT_SIM_TICKS, sc);
                if (!sc.crossedOob) {
                    sc.setOutput(cVu, cVy, cVw, cWu, 0.0, cWw);
                    return true;
                }
            }
        }

        // At a byline with no forward runway, play a short lateral ball into the pitch.
        double lateral = w0 >= 0.0 ? -1.0 : 1.0;
        sc.setOutput(0.0, 0.0, lateral * Math.min(5.0, origHoriz), 0.0, 0.0, 0.0);
        return true;
    }

    /**
     * Final shot/header/chip goal-frame validator executed AFTER difficulty dispersion and Magnus spin.
     * Prevents HARD/LUNATIC/GODLIKE from wildly blasting meters wide or skying over the bar for free goal kicks.
     */
    public static boolean validateShotOnGoal(SoccerFieldSpec field, int attackingTeam, int difficulty,
                                             double u0, double y0, double w0,
                                             double vu, double vy, double vw,
                                             double wu, double wy, double ww,
                                             Scratch sc) {
        if (attackingTeam != SoccerFieldSpec.TEAM_RED && attackingTeam != SoccerFieldSpec.TEAM_BLUE) {
            return validateInBoundsKick(field, u0, y0, w0, vu, vy, vw, wu, wy, ww, SAFE_INBOUNDS_MARGIN, sc);
        }
        double maxAbsW;
        double maxY;
        if (difficulty >= 4) { // GODLIKE: razor-sharp on frame, forcing saves or kissing post!
            maxAbsW = Math.max(0.5, field.halfGoalWidth - 0.30);
            maxY = Math.max(1.2, field.goalHeight - 0.34);
        } else if (difficulty == 3) { // LUNATIC: tight on-frame distribution
            maxAbsW = Math.max(0.5, field.halfGoalWidth - 0.14);
            maxY = Math.max(1.2, field.goalHeight - 0.22);
        } else if (difficulty == 2) { // HARD
            maxAbsW = field.halfGoalWidth + 0.45;
            maxY = field.goalHeight + 0.35;
        } else if (difficulty == 1) { // NORMAL
            maxAbsW = field.halfGoalWidth + 1.10;
            maxY = field.goalHeight + 0.75;
        } else { // EASY
            maxAbsW = field.halfGoalWidth + 1.90;
            maxY = field.goalHeight + 1.25;
        }

        simulateForward(field, u0, y0, w0, vu, vy, vw, wu, wy, ww,
                attackingTeam, 0.30, DEFAULT_SIM_TICKS, sc);
        if (sc.reachedGoalLine && !sc.crossedSideline
                && Math.abs(sc.goalLineW) <= maxAbsW
                && sc.goalLineY >= 0.0 && sc.goalLineY <= maxY) {
            sc.setOutput(vu, vy, vw, wu, wy, ww);
            return false;
        }

        double attackDir = attackingTeam == SoccerFieldSpec.TEAM_RED ? 1.0 : -1.0;
        double oppGoalU = attackDir * field.halfLength;
        double duGoal = oppGoalU - u0;
        if (duGoal * attackDir <= 0.5) {
            return validateInBoundsKick(field, u0, y0, w0, vu, vy, vw, wu, wy, ww, SAFE_INBOUNDS_MARGIN, sc);
        }

        double desiredW = clamp(sc.reachedGoalLine ? sc.goalLineW : (w0 >= 0.0 ? -field.halfGoalWidth * 0.55 : field.halfGoalWidth * 0.55),
                -Math.max(0.4, maxAbsW - 0.12), Math.max(0.4, maxAbsW - 0.12));
        double totalHoriz = Math.max(14.0, Math.min(SoccerPossessionState.POWER_SHOT_SPEED, Math.hypot(vu, vw)));
        double curAimW = desiredW + (Math.abs(vu) > 0.1 ? vw * duGoal / vu + w0 - (sc.reachedGoalLine ? sc.goalLineW : desiredW) : 0);
        double curVy = vy;
        double curWy = wy;

        for (int it = 0; it < 6; it++) {
            double dw = curAimW - w0;
            double len = Math.max(1.0e-4, Math.hypot(duGoal, dw));
            double fu = duGoal / len;
            double fw = dw / len;
            double maxShot = SoccerPossessionState.POWER_SHOT_SPEED;
            double speed = Math.min(totalHoriz, Math.sqrt(maxShot * maxShot - curVy * curVy));
            double cVu = fu * speed;
            double cVw = fw * speed;
            double cWu = fw * Math.hypot(wu, ww);
            double cWw = -fu * Math.hypot(wu, ww);

            simulateForward(field, u0, y0, w0, cVu, curVy, cVw, cWu, curWy, cWw,
                    attackingTeam, 0.30, DEFAULT_SIM_TICKS, sc);
            if (sc.reachedGoalLine && !sc.crossedSideline
                    && Math.abs(sc.goalLineW) <= maxAbsW
                    && sc.goalLineY >= 0.0 && sc.goalLineY <= maxY) {
                sc.setOutput(cVu, curVy, cVw, cWu, curWy, cWw);
                return true;
            }
            if (!sc.reachedGoalLine) {
                totalHoriz = Math.min(SoccerPossessionState.POWER_SHOT_SPEED, totalHoriz + 3.5);
                curVy = Math.min(4.8, curVy + 0.45);
                curWy *= 0.5;
            } else {
                // Compensate Magnus lateral drift directly using measured residual at the goal line.
                double errW = sc.goalLineW - desiredW;
                curAimW = clamp(curAimW - errW * 0.78, -field.halfGoalWidth * 1.4, field.halfGoalWidth * 1.4);
                if (sc.goalLineY > maxY) {
                    curVy = Math.max(0.5, curVy * 0.68 - 0.35);
                } else if (sc.goalLineY < 0.25 && curVy < 2.2) {
                    curVy += 0.45;
                }
            }
        }

        // Final safe direct shot straight into desired on-frame corner with zero side-spin drift.
        double dw = desiredW - w0;
        double len = Math.max(1.0e-4, Math.hypot(duGoal, dw));
        double fu = duGoal / len;
        double fw = dw / len;
        double safeSpd = Math.max(16.0, Math.min(28.0, totalHoriz));
        double safeVy = clamp(1.1 + Math.abs(duGoal) * 0.11, 0.8, 3.6);
        sc.setOutput(fu * safeSpd, safeVy, fw * safeSpd, fw * 5.0, 0.0, -fu * 5.0);
        return true;
    }

    /**
     * Near-boundary (< 3.2m) maid touch/dribble/tackle guard:
     * Strictly forbids outward normal velocity when near any sideline or endline, rewriting touches
     * into along-line forward or diagonal inward dribbles/saves, followed by real-physics OOB convergence.
     */
    public static boolean guardBoundaryTouchVelocity(SoccerFieldSpec field, int attackingTeam,
                                                     double u0, double y0, double w0,
                                                     double vu, double vy, double vw,
                                                     double wu, double wy, double ww,
                                                     Scratch sc) {
        double distPlusW = field.halfWidth - w0;
        double distMinusW = field.halfWidth + w0;
        double distPlusU = field.halfLength - u0;
        double distMinusU = field.halfLength + u0;

        double attackDir = attackingTeam == SoccerFieldSpec.TEAM_RED ? 1.0
                : (attackingTeam == SoccerFieldSpec.TEAM_BLUE ? -1.0 : 0.0);

        // Allow dribbling cleanly straight into opponent goal mouth!
        if (attackDir != 0.0) {
            double distOppU = attackDir > 0.0 ? distPlusU : distMinusU;
            if (distOppU < BOUNDARY_TOUCH_GUARD_DIST
                    && Math.abs(w0) <= field.halfGoalWidth - 0.25
                    && vu * attackDir > 0.0
                    && Math.abs(vw) <= Math.abs(vu) * 0.45) {
                sc.setOutput(vu, vy, vw, wu, wy, ww);
                return false;
            }
        }

        double nVu = vu;
        double nVy = vy;
        double nVw = vw;
        boolean modified = false;
        double origSpd = Math.hypot(vu, vw);

        // Sidelines (+W and -W): strictly forbid any outward normal velocity within 3.2m!
        if (distPlusW < BOUNDARY_TOUCH_GUARD_DIST && nVw > 0.0) {
            double inward = distPlusW < 1.6 ? 2.2 : 1.0;
            nVw = -Math.max(inward, Math.min(3.5, Math.abs(nVw) * 0.45));
            if (Math.abs(nVu) < 1.5 && attackDir != 0.0) {
                nVu = attackDir * Math.min(5.5, Math.max(2.5, origSpd * 0.65));
            }
            modified = true;
        } else if (distMinusW < BOUNDARY_TOUCH_GUARD_DIST && nVw < 0.0) {
            double inward = distMinusW < 1.6 ? 2.2 : 1.0;
            nVw = Math.max(inward, Math.min(3.5, Math.abs(nVw) * 0.45));
            if (Math.abs(nVu) < 1.5 && attackDir != 0.0) {
                nVu = attackDir * Math.min(5.5, Math.max(2.5, origSpd * 0.65));
            }
            modified = true;
        }

        // Endlines (+U and -U): strictly forbid pushing outward across either endline outside goal mouth!
        if (distPlusU < BOUNDARY_TOUCH_GUARD_DIST && nVu > 0.0) {
            double inward = distPlusU < 1.6 ? 2.2 : 1.0;
            nVu = attackDir > 0.0 ? 0.0 : -Math.max(inward, Math.min(3.5, Math.abs(nVu) * 0.45));
            if (Math.abs(w0) > 1.0) {
                nVw = -Math.signum(w0) * Math.max(Math.abs(nVw), 2.2);
            }
            modified = true;
        } else if (distMinusU < BOUNDARY_TOUCH_GUARD_DIST && nVu < 0.0) {
            double inward = distMinusU < 1.6 ? 2.2 : 1.0;
            nVu = attackDir < 0.0 ? 0.0 : Math.max(inward, Math.min(3.5, Math.abs(nVu) * 0.45));
            if (Math.abs(w0) > 1.0) {
                nVw = -Math.signum(w0) * Math.max(Math.abs(nVw), 2.2);
            }
            modified = true;
        }

        // Preserve reasonable dribble energy envelope after normal redirection.
        if (modified) {
            double newSpd = Math.hypot(nVu, nVw);
            double cap = Math.min(origSpd, 8.8);
            if (newSpd > cap && newSpd > 1.0e-4) {
                double k = cap / newSpd;
                nVu *= k;
                nVw *= k;
            }
        }

        double r = field.ballRadius;
        double nWu = modified ? (nVw / r) : wu;
        double nWw = modified ? (-nVu / r) : ww;
        double nWy = modified ? 0.0 : wy;

        // Run real-physics forward check so high-speed sprint knocks near boundaries also never roll out!
        boolean adjustedBySim = validateInBoundsKick(field, u0, y0, w0, nVu, nVy, nVw, nWu, nWy, nWw,
                SAFE_INBOUNDS_MARGIN, sc);
        // A boundary correction can turn or brake a touch, but cannot add energy to it.
        double guarded = Math.hypot(sc.outVu, sc.outVw);
        if (guarded > origSpd && guarded > 1.0e-6) {
            double k = origSpd / guarded;
            sc.setOutput(sc.outVu * k, sc.outVy, sc.outVw * k, sc.outWu * k, sc.outWy, sc.outWw * k);
        }
        return modified || adjustedBySim;
    }

    private static double edgeClearance(SoccerFieldSpec field, double u, double w) {
        return Math.min(field.halfLength - Math.abs(u), field.halfWidth - Math.abs(w));
    }

    private static double residualRollDistance(double v0) {
        double vEnd = SoccerPhysics.STOP_SPEED_EPS;
        if (v0 <= vEnd) {
            return 0.0;
        }
        double a = SoccerPhysics.GROUND_ROLL_DECEL;
        double b = SoccerPhysics.GROUND_ROLL_DRAG;
        return ((v0 - vEnd) - (a / b) * Math.log((a + b * v0) / (a + b * vEnd))) / b;
    }

    private static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    private static double clamp01(double v) {
        return v < 0.0 ? 0.0 : (v > 1.0 ? 1.0 : v);
    }
}
