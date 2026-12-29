package io.github.hiroaaaa.ballsports.sport.soccer.core;

import java.util.UUID;

/**
 * Soccer match state machine supporting:
 * - SANDBOX (free scoring & resets)
 * - MATCH_3V3 and MATCH_5V5 (timed match with configurable duration, goal lock, winner settlement)
 * - PENALTY_SHOOTOUT (alternating rounds, early mathematical clinch, sudden death, cleanup)
 * Pure Java 8 with zero Minecraft imports.
 */
public final class SoccerMatchMode {
    public enum Mode {
        SANDBOX(0),
        MATCH_3V3(1),
        PENALTY_SHOOTOUT(2),
        MATCH_5V5(3);

        public final byte id;

        Mode(int id) {
            this.id = (byte) id;
        }

        public boolean isTeamMatch() {
            return this == MATCH_3V3 || this == MATCH_5V5;
        }

        public static Mode byId(int id) {
            if (id == MATCH_3V3.id) return MATCH_3V3;
            if (id == MATCH_5V5.id) return MATCH_5V5;
            if (id == PENALTY_SHOOTOUT.id) return PENALTY_SHOOTOUT;
            return SANDBOX;
        }
    }

    public enum Phase {
        IDLE(0),
        PLAYING(1),
        GOAL_LOCK(2),
        PENALTY_AIMING(3),
        PENALTY_IN_FLIGHT(4),
        PENALTY_RESULT(5),
        FINISHED(6),
        KICKOFF_HOLD(7),
        OUT_WHISTLE(8),
        SET_PIECE_HOLD(9),
        INTRO_TOSS(10),
        INTRO_COUNTDOWN(11);

        public final int id;

        Phase(int id) {
            this.id = id;
        }

        public static Phase byId(int id) {
            for (Phase p : values()) {
                if (p.id == id) return p;
            }
            return IDLE;
        }
    }

    public enum RestartType {
        NONE(0),
        THROW_IN(1),
        CORNER_KICK(2),
        GOAL_KICK(3);

        public final int id;

        RestartType(int id) {
            this.id = id;
        }

        public static RestartType byId(int id) {
            for (RestartType r : values()) {
                if (r.id == id) return r;
            }
            return NONE;
        }
    }

    public enum PenaltyOutcome {
        NONE(0),
        GOAL(1),
        SAVED(2),
        MISSED(3),
        TIMEOUT(4);

        public final int id;

        PenaltyOutcome(int id) {
            this.id = id;
        }
    }

    public enum TickEvent {
        NONE,
        KICKOFF_RESET,
        MATCH_FINISHED,
        NEXT_PENALTY_KICK,
        PENALTY_TIMEOUT_MISS,
        PENALTY_FLIGHT_MISS,
        SET_PIECE_RESET,
        INTRO_TOSS_TO_COUNTDOWN,
        INTRO_KICKOFF_WHISTLE
    }

    public static final int MIN_MATCH_DURATION_SECONDS = 30;
    public static final int MAX_MATCH_DURATION_SECONDS = 3600;
    public static final int DEFAULT_MATCH_DURATION_TICKS = 20 * 120;
    public static final int DEFAULT_PENALTY_ROUNDS = 5;
    public static final int PENALTY_AIM_TIMEOUT_TICKS = 20 * 12;
    public static final int PENALTY_FLIGHT_TIMEOUT_TICKS = 75;
    public static final int PENALTY_RESULT_PAUSE_TICKS = 36;
    /** Post-goal celebration window (~2.5s) before resetting ball and players to center kickoff. */
    public static final int GOAL_LOCK_TICKS = 50;
    /** Max protection window (~3.0s) keeping scoring team outside center circle until conceding team touches ball. */
    public static final int KICKOFF_HOLD_TICKS = 60;
    /** Pre-match coin-toss & panoramic intro orbit duration (~2.2s, match clock paused). */
    public static final int INTRO_TOSS_TICKS = 44;
    /** Pre-match 3-2-1 kickoff countdown duration (~3.0s, match clock paused, all actors locked). */
    public static final int INTRO_COUNTDOWN_TICKS = 60;
    /** Brief whistle pause (~1.2s) after ball crosses touchline/endline before placing set piece. */
    public static final int OUT_WHISTLE_TICKS = 24;
    /** Max protection window (~3.5s) keeping opponents back during throw-in / corner / goal kick. */
    public static final int SET_PIECE_HOLD_TICKS = 70;

    private Mode mode = Mode.SANDBOX;
    private Phase phase = Phase.IDLE;

    // 3v3 / 5v5 state
    private int scoreRed;
    private int scoreBlue;
    private int remainingTicks;
    private int goalLockTicks;
    private int kickoffHoldTicks;
    private int introTicks;
    private int kickoffTeam = SoccerFieldSpec.TEAM_RED;
    private int lastScoringTeam = SoccerFieldSpec.TEAM_NONE;

    // Out-of-bounds set-piece state (throw-in / corner kick / goal kick)
    private RestartType restartType = RestartType.NONE;
    private int restartTeam = SoccerFieldSpec.TEAM_NONE;
    private int outWhistleTicks;
    private int setPieceHoldTicks;
    private double restartSpotU;
    private double restartSpotW;
    private int restartEndSide;

    // Penalty shootout state
    private int regulationRounds = DEFAULT_PENALTY_ROUNDS;
    private int penRedScored;
    private int penBlueScored;
    private int penRedAttempts;
    private int penBlueAttempts;
    private int currentTurnTeam = SoccerFieldSpec.TEAM_RED;
    private UUID penaltyKicker;
    private UUID penaltyKeeper;
    private int phaseTicks;
    private boolean suddenDeath;
    private PenaltyOutcome lastPenaltyOutcome = PenaltyOutcome.NONE;
    private int winnerTeam = SoccerFieldSpec.TEAM_NONE;

    public Mode mode() { return mode; }
    public Phase phase() { return phase; }
    public int scoreRed() { return mode == Mode.PENALTY_SHOOTOUT ? penRedScored : scoreRed; }
    public int scoreBlue() { return mode == Mode.PENALTY_SHOOTOUT ? penBlueScored : scoreBlue; }
    public int remainingTicks() { return remainingTicks; }
    public int remainingSeconds() { return Math.max(0, (remainingTicks + 19) / 20); }
    public int goalLockTicks() { return goalLockTicks; }
    public int kickoffHoldTicks() { return kickoffHoldTicks; }
    public int introTicksRemaining() { return introTicks; }
    public int kickoffTeam() { return kickoffTeam; }
    public boolean isIntroToss() { return mode.isTeamMatch() && phase == Phase.INTRO_TOSS; }
    public boolean isIntroCountdown() { return mode.isTeamMatch() && phase == Phase.INTRO_COUNTDOWN; }
    public boolean isPreMatchIntro() {
        return mode.isTeamMatch() && (phase == Phase.INTRO_TOSS || phase == Phase.INTRO_COUNTDOWN);
    }
    public boolean isMovementLocked() { return isPreMatchIntro(); }
    public boolean introTossRevealed() { return phase == Phase.INTRO_TOSS && introTicks <= 18; }
    public int introCountdownValue() {
        if (phase != Phase.INTRO_COUNTDOWN || introTicks <= 0) {
            return 0;
        }
        if (introTicks > 40) return 3;
        if (introTicks > 20) return 2;
        return 1;
    }
    public boolean isKickoffHold() { return mode.isTeamMatch() && phase == Phase.KICKOFF_HOLD; }
    public boolean isOutWhistle() { return mode.isTeamMatch() && phase == Phase.OUT_WHISTLE; }
    public boolean isSetPieceHold() { return mode.isTeamMatch() && phase == Phase.SET_PIECE_HOLD; }
    public RestartType restartType() { return restartType; }
    public int restartTeam() { return restartTeam; }
    public int outWhistleTicks() { return outWhistleTicks; }
    public int setPieceHoldTicks() { return setPieceHoldTicks; }
    public double restartSpotU() { return restartSpotU; }
    public double restartSpotW() { return restartSpotW; }
    public int restartEndSide() { return restartEndSide; }
    public int lastScoringTeam() { return lastScoringTeam; }
    public int regulationRounds() { return regulationRounds; }
    public int penRedScored() { return penRedScored; }
    public int penBlueScored() { return penBlueScored; }
    public int penRedAttempts() { return penRedAttempts; }
    public int penBlueAttempts() { return penBlueAttempts; }
    public int currentTurnTeam() { return currentTurnTeam; }
    public boolean isSuddenDeath() { return suddenDeath; }
    public PenaltyOutcome lastPenaltyOutcome() { return lastPenaltyOutcome; }
    public int winnerTeam() { return winnerTeam; }

    public int currentRound() {
        return Math.max(1, Math.min(penRedAttempts, penBlueAttempts) + 1);
    }

    /** Defending goal side (+1 = BLUE goal attacked by RED, -1 = RED goal attacked by BLUE). */
    public int currentPenaltyDefendingGoalSide() {
        return currentTurnTeam == SoccerFieldSpec.TEAM_RED ? SoccerFieldSpec.TEAM_BLUE : SoccerFieldSpec.TEAM_RED;
    }

    public boolean isActive() {
        return mode != Mode.SANDBOX && phase != Phase.IDLE && phase != Phase.FINISHED;
    }

    public void setPenaltyParticipants(UUID kicker, UUID keeper) {
        penaltyKicker = kicker;
        penaltyKeeper = keeper;
    }

    /** Unrostered command matches and free play still accept walk-up players. */
    public boolean allowsBallContact(UUID id, int team, boolean rostered) {
        if (mode == Mode.SANDBOX) return true;
        if (!isActive() || isPreMatchIntro() || isOutWhistle() || phase == Phase.GOAL_LOCK) return false;
        boolean unknown = team == SoccerFieldSpec.TEAM_NONE;
        if (unknown && rostered) return false;
        if (mode == Mode.PENALTY_SHOOTOUT) {
            return phase == Phase.PENALTY_AIMING && (unknown || team == currentTurnTeam)
                    && (penaltyKicker == null || penaltyKicker.equals(id));
        }
        if (isKickoffHold()) return unknown || team == kickoffTeam;
        if (isSetPieceHold()) return unknown || team == restartTeam;
        return true;
    }

    public boolean allowsPenaltySave(UUID id) {
        return mode != Mode.PENALTY_SHOOTOUT || (phase == Phase.PENALTY_IN_FLIGHT
                && (penaltyKeeper == null || penaltyKeeper.equals(id)));
    }

    public void resetToSandbox() {
        setPenaltyParticipants(null, null);
        mode = Mode.SANDBOX;
        phase = Phase.IDLE;
        scoreRed = 0;
        scoreBlue = 0;
        remainingTicks = 0;
        goalLockTicks = 0;
        kickoffHoldTicks = 0;
        introTicks = 0;
        kickoffTeam = SoccerFieldSpec.TEAM_RED;
        lastScoringTeam = SoccerFieldSpec.TEAM_NONE;
        restartType = RestartType.NONE;
        restartTeam = SoccerFieldSpec.TEAM_NONE;
        outWhistleTicks = 0;
        setPieceHoldTicks = 0;
        restartSpotU = 0.0;
        restartSpotW = 0.0;
        restartEndSide = 0;
        regulationRounds = DEFAULT_PENALTY_ROUNDS;
        penRedScored = 0;
        penBlueScored = 0;
        penRedAttempts = 0;
        penBlueAttempts = 0;
        currentTurnTeam = SoccerFieldSpec.TEAM_RED;
        phaseTicks = 0;
        suddenDeath = false;
        lastPenaltyOutcome = PenaltyOutcome.NONE;
        winnerTeam = SoccerFieldSpec.TEAM_NONE;
    }

    public void startMatch3v3(int durationSeconds) {
        startTeamMatch(Mode.MATCH_3V3, durationSeconds);
    }

    public void startMatch5v5(int durationSeconds) {
        startTeamMatch(Mode.MATCH_5V5, durationSeconds);
    }

    public void startTeamMatch(Mode teamMode, int durationSeconds) {
        startTeamMatch(teamMode, durationSeconds, SoccerFieldSpec.TEAM_RED);
    }

    public void startTeamMatch(Mode teamMode, int durationSeconds, int initialKickoffTeam) {
        resetToSandbox();
        mode = (teamMode == Mode.MATCH_5V5) ? Mode.MATCH_5V5 : Mode.MATCH_3V3;
        kickoffTeam = (initialKickoffTeam == SoccerFieldSpec.TEAM_BLUE)
                ? SoccerFieldSpec.TEAM_BLUE : SoccerFieldSpec.TEAM_RED;
        currentTurnTeam = kickoffTeam;
        phase = Phase.INTRO_TOSS;
        introTicks = INTRO_TOSS_TICKS;
        kickoffHoldTicks = 0;
        int sec = Math.max(MIN_MATCH_DURATION_SECONDS, Math.min(MAX_MATCH_DURATION_SECONDS, durationSeconds));
        remainingTicks = sec * 20;
    }

    /** Releases kickoff protection immediately when the kickoff team first touches or kicks the ball. */
    public boolean releaseKickoffHold() {
        if (!mode.isTeamMatch() || phase != Phase.KICKOFF_HOLD) {
            return false;
        }
        phase = Phase.PLAYING;
        kickoffHoldTicks = 0;
        return true;
    }

    /** Triggers an out-of-bounds dead-ball whistle (throw-in / corner kick / goal kick) in team matches. */
    public boolean triggerOutOfBounds(RestartType type, int awardedTeam, double spotU, double spotW, int defendingEndSide) {
        if (!mode.isTeamMatch() || phase != Phase.PLAYING || type == null || type == RestartType.NONE) {
            return false;
        }
        int safeTeam = (awardedTeam == SoccerFieldSpec.TEAM_BLUE) ? SoccerFieldSpec.TEAM_BLUE : SoccerFieldSpec.TEAM_RED;
        this.restartType = type;
        this.restartTeam = safeTeam;
        this.currentTurnTeam = safeTeam;
        this.restartSpotU = spotU;
        this.restartSpotW = spotW;
        this.restartEndSide = defendingEndSide;
        this.outWhistleTicks = OUT_WHISTLE_TICKS;
        this.setPieceHoldTicks = 0;
        this.phase = Phase.OUT_WHISTLE;
        return true;
    }

    /** Releases set-piece protection immediately when the awarded team touches or kicks the ball into play. */
    public boolean releaseSetPieceHold() {
        if (!mode.isTeamMatch() || phase != Phase.SET_PIECE_HOLD) {
            return false;
        }
        phase = Phase.PLAYING;
        setPieceHoldTicks = 0;
        restartType = RestartType.NONE;
        return true;
    }

    public void startPenaltyShootout(int rounds) {
        resetToSandbox();
        mode = Mode.PENALTY_SHOOTOUT;
        phase = Phase.PENALTY_AIMING;
        regulationRounds = Math.max(1, Math.min(10, rounds));
        currentTurnTeam = SoccerFieldSpec.TEAM_RED;
        phaseTicks = PENALTY_AIM_TIMEOUT_TICKS;
    }

    public void loadSandboxScores(int red, int blue) {
        if (mode == Mode.SANDBOX) {
            scoreRed = Math.max(0, red);
            scoreBlue = Math.max(0, blue);
        }
    }

    /** Records a goal in 3v3 / 5v5 match mode and assigns the subsequent center kickoff to the conceding team. */
    public boolean recordMatchGoal(int scoringTeam) {
        if (!mode.isTeamMatch() || (phase != Phase.PLAYING && phase != Phase.KICKOFF_HOLD && phase != Phase.SET_PIECE_HOLD)) {
            return false;
        }
        if (scoringTeam == SoccerFieldSpec.TEAM_RED) {
            scoreRed++;
        } else if (scoringTeam == SoccerFieldSpec.TEAM_BLUE) {
            scoreBlue++;
        } else {
            return false;
        }
        lastScoringTeam = scoringTeam;
        kickoffTeam = -scoringTeam;
        currentTurnTeam = kickoffTeam;
        kickoffHoldTicks = 0;
        outWhistleTicks = 0;
        setPieceHoldTicks = 0;
        restartType = RestartType.NONE;
        phase = Phase.GOAL_LOCK;
        goalLockTicks = GOAL_LOCK_TICKS;
        return true;
    }

    /** Marks that the current penalty taker struck the ball. */
    public boolean markPenaltyKicked() {
        if (mode != Mode.PENALTY_SHOOTOUT || phase != Phase.PENALTY_AIMING) {
            return false;
        }
        phase = Phase.PENALTY_IN_FLIGHT;
        phaseTicks = PENALTY_FLIGHT_TIMEOUT_TICKS;
        lastPenaltyOutcome = PenaltyOutcome.NONE;
        return true;
    }

    /** Records outcome of the active penalty attempt and checks early clinch / sudden death. */
    public boolean resolvePenaltyAttempt(PenaltyOutcome outcome) {
        if (mode != Mode.PENALTY_SHOOTOUT
                || (phase != Phase.PENALTY_IN_FLIGHT && phase != Phase.PENALTY_AIMING)) {
            return false;
        }
        boolean scored = (outcome == PenaltyOutcome.GOAL);
        if (currentTurnTeam == SoccerFieldSpec.TEAM_RED) {
            penRedAttempts++;
            if (scored) {
                penRedScored++;
                lastScoringTeam = SoccerFieldSpec.TEAM_RED;
            }
        } else {
            penBlueAttempts++;
            if (scored) {
                penBlueScored++;
                lastScoringTeam = SoccerFieldSpec.TEAM_BLUE;
            }
        }
        lastPenaltyOutcome = outcome == null ? PenaltyOutcome.MISSED : outcome;
        phase = Phase.PENALTY_RESULT;
        phaseTicks = PENALTY_RESULT_PAUSE_TICKS;

        int winner = evaluatePenaltyWinner();
        if (winner != SoccerFieldSpec.TEAM_NONE) {
            winnerTeam = winner;
        }
        return true;
    }

    /** Evaluates early mathematical clinch in regulation rounds or sudden-death victory after equal kicks. */
    public int evaluatePenaltyWinner() {
        if (penRedAttempts <= regulationRounds && penBlueAttempts <= regulationRounds) {
            int remRed = regulationRounds - penRedAttempts;
            int remBlue = regulationRounds - penBlueAttempts;
            if (penRedScored > penBlueScored + remBlue) {
                return SoccerFieldSpec.TEAM_RED;
            }
            if (penBlueScored > penRedScored + remRed) {
                return SoccerFieldSpec.TEAM_BLUE;
            }
            return SoccerFieldSpec.TEAM_NONE;
        }
        // Sudden death: only conclude once both teams have completed the round equally.
        if (penRedAttempts == penBlueAttempts) {
            if (penRedScored > penBlueScored) {
                return SoccerFieldSpec.TEAM_RED;
            }
            if (penBlueScored > penRedScored) {
                return SoccerFieldSpec.TEAM_BLUE;
            }
        }
        return SoccerFieldSpec.TEAM_NONE;
    }

    public TickEvent tick() {
        if (mode.isTeamMatch()) {
            if (phase == Phase.INTRO_TOSS) {
                introTicks--;
                if (introTicks <= 0) {
                    phase = Phase.INTRO_COUNTDOWN;
                    introTicks = INTRO_COUNTDOWN_TICKS;
                    currentTurnTeam = kickoffTeam;
                    return TickEvent.INTRO_TOSS_TO_COUNTDOWN;
                }
                return TickEvent.NONE;
            }
            if (phase == Phase.INTRO_COUNTDOWN) {
                introTicks--;
                if (introTicks <= 0) {
                    phase = Phase.KICKOFF_HOLD;
                    kickoffHoldTicks = KICKOFF_HOLD_TICKS;
                    currentTurnTeam = kickoffTeam;
                    return TickEvent.INTRO_KICKOFF_WHISTLE;
                }
                return TickEvent.NONE;
            }
            if (phase == Phase.GOAL_LOCK) {
                goalLockTicks--;
                if (goalLockTicks <= 0) {
                    if (remainingTicks <= 0) {
                        finishMatch3v3();
                        return TickEvent.MATCH_FINISHED;
                    }
                    phase = Phase.KICKOFF_HOLD;
                    kickoffHoldTicks = KICKOFF_HOLD_TICKS;
                    currentTurnTeam = kickoffTeam;
                    return TickEvent.KICKOFF_RESET;
                }
                return TickEvent.NONE;
            }
            if (phase == Phase.KICKOFF_HOLD) {
                kickoffHoldTicks--;
                if (kickoffHoldTicks <= 0) {
                    phase = Phase.PLAYING;
                }
                return TickEvent.NONE;
            }
            if (phase == Phase.OUT_WHISTLE) {
                outWhistleTicks--;
                if (outWhistleTicks <= 0) {
                    if (remainingTicks <= 0) {
                        finishMatch3v3();
                        return TickEvent.MATCH_FINISHED;
                    }
                    phase = Phase.SET_PIECE_HOLD;
                    setPieceHoldTicks = SET_PIECE_HOLD_TICKS;
                    currentTurnTeam = restartTeam;
                    return TickEvent.SET_PIECE_RESET;
                }
                return TickEvent.NONE;
            }
            if (phase == Phase.SET_PIECE_HOLD) {
                setPieceHoldTicks--;
                if (setPieceHoldTicks <= 0) {
                    phase = Phase.PLAYING;
                    restartType = RestartType.NONE;
                }
                return TickEvent.NONE;
            }
            if (phase == Phase.PLAYING) {
                remainingTicks = Math.max(0, remainingTicks - 1);
                if (remainingTicks == 0) {
                    finishMatch3v3();
                    return TickEvent.MATCH_FINISHED;
                }
            }
            return TickEvent.NONE;
        }

        if (mode == Mode.PENALTY_SHOOTOUT) {
            if (phase == Phase.PENALTY_AIMING) {
                phaseTicks--;
                if (phaseTicks <= 0) {
                    resolvePenaltyAttempt(PenaltyOutcome.TIMEOUT);
                    return TickEvent.PENALTY_TIMEOUT_MISS;
                }
            } else if (phase == Phase.PENALTY_IN_FLIGHT) {
                phaseTicks--;
                if (phaseTicks <= 0) {
                    resolvePenaltyAttempt(PenaltyOutcome.MISSED);
                    return TickEvent.PENALTY_FLIGHT_MISS;
                }
            } else if (phase == Phase.PENALTY_RESULT) {
                phaseTicks--;
                if (phaseTicks <= 0) {
                    if (winnerTeam != SoccerFieldSpec.TEAM_NONE) {
                        phase = Phase.FINISHED;
                        return TickEvent.MATCH_FINISHED;
                    }
                    currentTurnTeam = (currentTurnTeam == SoccerFieldSpec.TEAM_RED)
                            ? SoccerFieldSpec.TEAM_BLUE
                            : SoccerFieldSpec.TEAM_RED;
                    if (penRedAttempts >= regulationRounds && penBlueAttempts >= regulationRounds) {
                        suddenDeath = true;
                    }
                    setPenaltyParticipants(null, null);
                    phase = Phase.PENALTY_AIMING;
                    phaseTicks = PENALTY_AIM_TIMEOUT_TICKS;
                    return TickEvent.NEXT_PENALTY_KICK;
                }
            }
        }
        return TickEvent.NONE;
    }

    private void finishMatch3v3() {
        phase = Phase.FINISHED;
        winnerTeam = winnerFromScore(scoreRed, scoreBlue);
    }

    public static int winnerFromScore(int red, int blue) {
        if (red == blue) return SoccerFieldSpec.TEAM_NONE;
        return red > blue ? SoccerFieldSpec.TEAM_RED : SoccerFieldSpec.TEAM_BLUE;
    }

    /**
     * Packs compact match metadata into a single 32-bit int for DataTracker HUD sync:
     * bits 0..10  : timer seconds low 11 bits (or penalty round)
     * bits 11..13 : phase id low 3 bits
     * bit  14     : turn/kickoff/restart team is BLUE (1) or RED (0)
     * bit  15     : suddenDeath flag
     * bits 16..17 : winner (0=none/draw, 1=RED, 2=BLUE)
     * bits 18..20 : lastPenaltyOutcome (0..7)
     * bit  21     : phase id bit 3 (supports phases 0..15)
     * bits 22..23 : restartType (0=NONE, 1=THROW_IN, 2=CORNER_KICK, 3=GOAL_KICK)
     * bits 24..25 : timer seconds high 2 bits (13 bits total -> 0..8191s, safely covering 3600s / 60:00)
     * bits 26..29 : intro ceremony value (INTRO_TOSS: 0=flipping, 1=revealed; INTRO_COUNTDOWN: 3/2/1)
     */
    public int packHudMeta() {
        int timerVal = mode == Mode.PENALTY_SHOOTOUT
                ? Math.max(0, Math.min(8191, currentRound()))
                : Math.max(0, Math.min(8191, remainingSeconds()));
        int val = (timerVal & 0x7FF) | (((timerVal >>> 11) & 0x3) << 24);
        val |= (phase.id & 0x7) << 11;
        if ((phase.id & 0x8) != 0) {
            val |= (1 << 21);
        }
        if (currentTurnTeam == SoccerFieldSpec.TEAM_BLUE) {
            val |= (1 << 14);
        }
        if (suddenDeath) {
            val |= (1 << 15);
        }
        int w = winnerTeam == SoccerFieldSpec.TEAM_RED ? 1 : (winnerTeam == SoccerFieldSpec.TEAM_BLUE ? 2 : 0);
        val |= (w & 0x3) << 16;
        val |= (lastPenaltyOutcome.id & 0x7) << 18;
        val |= (restartType.id & 0x3) << 22;
        int introMeta = 0;
        if (phase == Phase.INTRO_TOSS) {
            introMeta = introTossRevealed() ? 1 : 0;
        } else if (phase == Phase.INTRO_COUNTDOWN) {
            introMeta = introCountdownValue();
        }
        val |= (introMeta & 0xF) << 26;
        return val;
    }

    public static int unpackTimerOrRound(int meta) {
        return (meta & 0x7FF) | (((meta >>> 24) & 0x3) << 11);
    }
    public static Phase unpackPhase(int meta) {
        int id = ((meta >>> 11) & 0x7) | (((meta >>> 21) & 1) << 3);
        return Phase.byId(id);
    }
    public static boolean unpackBlueTurn(int meta) { return ((meta >>> 14) & 1) != 0; }
    public static boolean unpackSuddenDeath(int meta) { return ((meta >>> 15) & 1) != 0; }
    public static int unpackWinnerTeam(int meta) {
        int w = (meta >>> 16) & 0x3;
        return w == 1 ? SoccerFieldSpec.TEAM_RED : (w == 2 ? SoccerFieldSpec.TEAM_BLUE : SoccerFieldSpec.TEAM_NONE);
    }
    public static int unpackPenaltyOutcome(int meta) { return (meta >>> 18) & 0x7; }
    public static RestartType unpackRestartType(int meta) { return RestartType.byId((meta >>> 22) & 0x3); }
    public static int unpackIntroMeta(int meta) { return (meta >>> 26) & 0xF; }
}
