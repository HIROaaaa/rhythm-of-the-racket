package io.github.hiroaaaa.ballsports.sport.soccer.core;

/**
 * Lightweight sandbox match rules for Stage 1 soccer prototype (pure Java 8, zero MC imports).
 * Tracks RED/BLUE scores, GOAL_LOCK celebration countdown, automatic center kickoff reset,
 * and penalty-spot placement.
 */
public final class SoccerMatchRules {
    public static final int GOAL_LOCK_TICKS = 45;

    private int scoreRed;
    private int scoreBlue;
    private int goalLockTicks;
    private int lastScoringTeam = SoccerFieldSpec.TEAM_NONE;

    public int scoreRed() { return scoreRed; }
    public int scoreBlue() { return scoreBlue; }
    public int goalLockTicks() { return goalLockTicks; }
    public int lastScoringTeam() { return lastScoringTeam; }
    public boolean isGoalLocked() { return goalLockTicks > 0; }

    public void loadScores(int red, int blue) {
        this.scoreRed = Math.max(0, red);
        this.scoreBlue = Math.max(0, blue);
    }

    public void recordGoal(int scoringTeam) {
        if (goalLockTicks > 0) {
            return;
        }
        if (scoringTeam == SoccerFieldSpec.TEAM_RED) {
            scoreRed++;
        } else if (scoringTeam == SoccerFieldSpec.TEAM_BLUE) {
            scoreBlue++;
        } else {
            return;
        }
        lastScoringTeam = scoringTeam;
        goalLockTicks = GOAL_LOCK_TICKS;
    }

    /** Advances celebration countdown. Returns true on the exact tick the ball should reset to center. */
    public boolean tick() {
        if (goalLockTicks <= 0) {
            return false;
        }
        goalLockTicks--;
        return goalLockTicks == 0;
    }

    public void resetScores() {
        scoreRed = 0;
        scoreBlue = 0;
        goalLockTicks = 0;
        lastScoringTeam = SoccerFieldSpec.TEAM_NONE;
    }

    public void clearGoalLock() {
        goalLockTicks = 0;
    }

    public void placeAtCenter(SoccerPhysics.BallState ball, SoccerFieldSpec field) {
        ball.setPosition(0.0, field.ballRadius, 0.0);
        ball.setVelocity(0.0, 0.0, 0.0);
        ball.setSpin(0.0, 0.0, 0.0);
        ball.onGround = true;
        ball.inNet = false;
        ball.scoringTeam = SoccerFieldSpec.TEAM_NONE;
    }

    public void placeAtPenaltySpot(SoccerPhysics.BallState ball, SoccerFieldSpec field, int defendingGoalSide) {
        ball.setPosition(field.penaltySpotU(defendingGoalSide), field.ballRadius, 0.0);
        ball.setVelocity(0.0, 0.0, 0.0);
        ball.setSpin(0.0, 0.0, 0.0);
        ball.onGround = true;
        ball.inNet = false;
        ball.scoringTeam = SoccerFieldSpec.TEAM_NONE;
    }
}
