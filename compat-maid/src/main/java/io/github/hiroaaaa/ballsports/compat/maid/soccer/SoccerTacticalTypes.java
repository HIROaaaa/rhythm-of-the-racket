package io.github.hiroaaaa.ballsports.compat.maid.soccer;

import java.util.UUID;

/**
 * Immutable snapshot and order types shared by the two-layer soccer tactical AI
 * (pure Java 8, zero Minecraft/TLM imports).
 */
public final class SoccerTacticalTypes {
    private SoccerTacticalTypes() {
    }

    public enum Role {
        GK,
        DF,
        FW,
        LDF,
        RDF,
        LMF,
        RMF,
        LFW,
        RFW;

        public boolean isGoalkeeper() {
            return this == GK;
        }

        public boolean isDefender() {
            return this == DF || this == LDF || this == RDF;
        }

        public boolean isMidfielder() {
            return this == LMF || this == RMF;
        }

        public boolean isForward() {
            return this == FW || this == LFW || this == RFW;
        }

        /** Preferred lateral channel sign: -1 left, +1 right, 0 center. */
        public double lateralSign() {
            switch (this) {
                case LDF:
                case LMF:
                case LFW:
                    return -1.0;
                case RDF:
                case RMF:
                case RFW:
                    return 1.0;
                default:
                    return 0.0;
            }
        }
    }

    public enum TeamPhase {
        ATTACKING,
        DEFENDING,
        TRANSITION
    }

    public enum KickIntent {
        NONE,
        PASS,
        THROUGH_PASS,
        SHOOT,
        CLEAR
    }

    public static final class AgentSnapshot {
        public final UUID id;
        public final int team; // -1 = RED, +1 = BLUE
        public final Role role;
        public final double u;
        public final double w;
        public final double vu;
        public final double vw;
        public final boolean playerControlled;

        public AgentSnapshot(UUID id, int team, Role role,
                             double u, double w, double vu, double vw,
                             boolean playerControlled) {
            this.id = id;
            this.team = team;
            this.role = role;
            this.u = u;
            this.w = w;
            this.vu = vu;
            this.vw = vw;
            this.playerControlled = playerControlled;
        }
    }

    public static final class BallSnapshot {
        public final double u;
        public final double y;
        public final double w;
        public final double vu;
        public final double vy;
        public final double vw;
        public final UUID carrierId;
        public final int carrierTeam; // 0 = loose, -1 = RED, +1 = BLUE

        public BallSnapshot(double u, double y, double w,
                            double vu, double vy, double vw,
                            UUID carrierId, int carrierTeam) {
            this.u = u;
            this.y = y;
            this.w = w;
            this.vu = vu;
            this.vy = vy;
            this.vw = vw;
            this.carrierId = carrierId;
            this.carrierTeam = carrierTeam;
        }
    }

    public static final class TacticalOrder {
        public final UUID agentId;
        public final Role role;
        public final TeamPhase phase;
        public final boolean primaryPresser;
        public final double anchorU;
        public final double anchorW;

        public TacticalOrder(UUID agentId, Role role, TeamPhase phase,
                             boolean primaryPresser, double anchorU, double anchorW) {
            this.agentId = agentId;
            this.role = role;
            this.phase = phase;
            this.primaryPresser = primaryPresser;
            this.anchorU = anchorU;
            this.anchorW = anchorW;
        }
    }

    public static final class ExecutionOrder {
        public final double moveU;
        public final double moveW;
        public final double moveSpeed; // 0.80..1.25 navigation speed multiplier
        public final boolean sprint;
        public final boolean shield;
        public final KickIntent kickIntent;
        public final double aimU;
        public final double aimW;
        public final float kickCharge;
        public final double kickPitchDeg;
        public final boolean attemptSteal;
        public final boolean attemptGkSave;

        public ExecutionOrder(double moveU, double moveW, double moveSpeed,
                              boolean sprint, boolean shield,
                              KickIntent kickIntent, double aimU, double aimW,
                              float kickCharge, double kickPitchDeg,
                              boolean attemptSteal, boolean attemptGkSave) {
            this.moveU = moveU;
            this.moveW = moveW;
            this.moveSpeed = moveSpeed;
            this.sprint = sprint;
            this.shield = shield;
            this.kickIntent = kickIntent;
            this.aimU = aimU;
            this.aimW = aimW;
            this.kickCharge = kickCharge;
            this.kickPitchDeg = kickPitchDeg;
            this.attemptSteal = attemptSteal;
            this.attemptGkSave = attemptGkSave;
        }
    }
}
