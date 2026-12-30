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

        /** Maps scoreboard lineup slot keys (GK/DF/FW/LDF/RDF/LMF/RMF/PEN_KICKER) cleanly to AI Roles. */
        public static Role fromLineupKey(String roleKey) {
            if (roleKey == null) return null;
            String k = roleKey.trim().toUpperCase(java.util.Locale.ROOT);
            if ("GK".equals(k)) return GK;
            if ("DF".equals(k)) return DF;
            if ("FW".equals(k) || "PEN_KICKER".equals(k) || "KICKER".equals(k)) return FW;
            if ("LDF".equals(k)) return LDF;
            if ("RDF".equals(k)) return RDF;
            if ("LMF".equals(k)) return LMF;
            if ("RMF".equals(k)) return RMF;
            if ("LFW".equals(k)) return LFW;
            if ("RFW".equals(k)) return RFW;
            return null;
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
        CLEAR,
        GK_THROW,
        GK_PUNT
    }

    /** Team-scoped pending pass reservation so the designated receiver meets the ball while others yield. */
    public static final class PendingPass {
        public final UUID passerId;
        public final UUID receiverId;
        public final int team;
        public final double targetU;
        public final double targetW;
        public final long createdTick;
        public final long expireTick;

        public PendingPass(UUID passerId, UUID receiverId, int team,
                           double targetU, double targetW,
                           long createdTick, long expireTick) {
            this.passerId = passerId;
            this.receiverId = receiverId;
            this.team = team;
            this.targetU = targetU;
            this.targetW = targetW;
            this.createdTick = createdTick;
            this.expireTick = expireTick;
        }

        public boolean isExpired(long nowTick) {
            return nowTick > expireTick;
        }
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
        public final boolean gkHeld;
        public final int gkHoldTeam;
        public final int lastTouchTeam;

        public BallSnapshot(double u, double y, double w,
                            double vu, double vy, double vw,
                            UUID carrierId, int carrierTeam) {
            this(u, y, w, vu, vy, vw, carrierId, carrierTeam, false, 0, 0);
        }

        public BallSnapshot(double u, double y, double w,
                            double vu, double vy, double vw,
                            UUID carrierId, int carrierTeam,
                            boolean gkHeld, int gkHoldTeam) {
            this(u, y, w, vu, vy, vw, carrierId, carrierTeam, gkHeld, gkHoldTeam, 0);
        }

        public BallSnapshot(double u, double y, double w,
                            double vu, double vy, double vw,
                            UUID carrierId, int carrierTeam,
                            boolean gkHeld, int gkHoldTeam, int lastTouchTeam) {
            this.u = u;
            this.y = y;
            this.w = w;
            this.vu = vu;
            this.vy = vy;
            this.vw = vw;
            this.carrierId = carrierId;
            this.carrierTeam = carrierTeam;
            this.gkHeld = gkHeld;
            this.gkHoldTeam = gkHoldTeam;
            this.lastTouchTeam = lastTouchTeam;
        }
    }

    public static final class TacticalOrder {
        public final UUID agentId;
        public final Role role;
        public final TeamPhase phase;
        public final boolean primaryPresser;
        public final double anchorU;
        public final double anchorW;
        public final boolean isPendingPassReceiver;
        public final boolean yieldToPendingPass;
        public final boolean giveAndGoRunner;
        public final double pendingPassTargetU;
        public final double pendingPassTargetW;
        public final boolean secondDefenderLaneCut;
        public final boolean vacateBoxForGk;

        public TacticalOrder(UUID agentId, Role role, TeamPhase phase,
                             boolean primaryPresser, double anchorU, double anchorW) {
            this(agentId, role, phase, primaryPresser, anchorU, anchorW,
                    false, false, false, anchorU, anchorW, false, false);
        }

        public TacticalOrder(UUID agentId, Role role, TeamPhase phase,
                             boolean primaryPresser, double anchorU, double anchorW,
                             boolean isPendingPassReceiver, boolean yieldToPendingPass,
                             boolean giveAndGoRunner,
                             double pendingPassTargetU, double pendingPassTargetW) {
            this(agentId, role, phase, primaryPresser, anchorU, anchorW,
                    isPendingPassReceiver, yieldToPendingPass, giveAndGoRunner,
                    pendingPassTargetU, pendingPassTargetW, false, false);
        }

        public TacticalOrder(UUID agentId, Role role, TeamPhase phase,
                             boolean primaryPresser, double anchorU, double anchorW,
                             boolean isPendingPassReceiver, boolean yieldToPendingPass,
                             boolean giveAndGoRunner,
                             double pendingPassTargetU, double pendingPassTargetW,
                             boolean secondDefenderLaneCut, boolean vacateBoxForGk) {
            this.agentId = agentId;
            this.role = role;
            this.phase = phase;
            this.primaryPresser = primaryPresser;
            this.anchorU = anchorU;
            this.anchorW = anchorW;
            this.isPendingPassReceiver = isPendingPassReceiver;
            this.yieldToPendingPass = yieldToPendingPass;
            this.giveAndGoRunner = giveAndGoRunner;
            this.pendingPassTargetU = pendingPassTargetU;
            this.pendingPassTargetW = pendingPassTargetW;
            this.secondDefenderLaneCut = secondDefenderLaneCut;
            this.vacateBoxForGk = vacateBoxForGk;
        }
    }

    public static final class ExecutionOrder {
        public final double moveU;
        public final double moveW;
        public final double moveSpeed; // navigation speed multiplier (derived from maxSpeedMs)
        public final double maxSpeedMs; // hard horizontal velocity cap in m/s
        public final boolean sprint;
        public final boolean shield;
        public final KickIntent kickIntent;
        public final double aimU;
        public final double aimW;
        public final float kickCharge;
        public final double kickPitchDeg;
        public final boolean attemptSteal;
        public final boolean attemptGkSave;
        public final UUID passTargetId;
        public final double passTargetU;
        public final double passTargetW;
        public final boolean attemptGkHold;

        public ExecutionOrder(double moveU, double moveW, double moveSpeed,
                              boolean sprint, boolean shield,
                              KickIntent kickIntent, double aimU, double aimW,
                              float kickCharge, double kickPitchDeg,
                              boolean attemptSteal, boolean attemptGkSave) {
            this(moveU, moveW, moveSpeed, 4.2, sprint, shield, kickIntent, aimU, aimW,
                    kickCharge, kickPitchDeg, attemptSteal, attemptGkSave, null, aimU, aimW, false);
        }

        public ExecutionOrder(double moveU, double moveW, double moveSpeed, double maxSpeedMs,
                              boolean sprint, boolean shield,
                              KickIntent kickIntent, double aimU, double aimW,
                              float kickCharge, double kickPitchDeg,
                              boolean attemptSteal, boolean attemptGkSave,
                              UUID passTargetId, double passTargetU, double passTargetW) {
            this(moveU, moveW, moveSpeed, maxSpeedMs, sprint, shield, kickIntent, aimU, aimW,
                    kickCharge, kickPitchDeg, attemptSteal, attemptGkSave, passTargetId, passTargetU, passTargetW, false);
        }

        public ExecutionOrder(double moveU, double moveW, double moveSpeed, double maxSpeedMs,
                              boolean sprint, boolean shield,
                              KickIntent kickIntent, double aimU, double aimW,
                              float kickCharge, double kickPitchDeg,
                              boolean attemptSteal, boolean attemptGkSave,
                              UUID passTargetId, double passTargetU, double passTargetW,
                              boolean attemptGkHold) {
            this.moveU = moveU;
            this.moveW = moveW;
            this.moveSpeed = moveSpeed;
            this.maxSpeedMs = maxSpeedMs;
            this.sprint = sprint;
            this.shield = shield;
            this.kickIntent = kickIntent;
            this.aimU = aimU;
            this.aimW = aimW;
            this.kickCharge = kickCharge;
            this.kickPitchDeg = kickPitchDeg;
            this.attemptSteal = attemptSteal;
            this.attemptGkSave = attemptGkSave;
            this.passTargetId = passTargetId;
            this.passTargetU = passTargetU;
            this.passTargetW = passTargetW;
            this.attemptGkHold = attemptGkHold;
        }
    }
}
