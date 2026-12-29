package io.github.hiroaaaa.ballsports.sport.hockey.core;

import java.util.*;

/** Local U grows toward the blue goal. Positions in metres, velocity in m/s. */
public final class HockeyMatchState {
    public enum Phase { FACEOFF, LIVE, GOAL, FINISHED }
    public enum Role { FW, DF, GK }
    public static final int COUNTDOWN = 60, PAUSE = 66;
    public static final double DROP_HEIGHT = 1.4;

    public static final class Skater {
        public final UUID id;
        public final int side, level;
        public final Role role;
        public final boolean human;
        public final HockeyStaminaState stamina = new HockeyStaminaState();
        public double u, w, vu, vw, fu, fw, height;
        public boolean crouch, armed = true;
        public int held, animation, windup;
        public boolean bank, braking;
        public UUID feedFrom;
        public long recovery;
        public Skater(UUID id, int side, Role role, boolean human, int level) {
            this.id = id;
            this.side = side;
            this.role = role;
            this.human = human;
            this.level = level;
            reset();
        }

        public void reset() {
            u = side * (role == Role.FW ? 1.95 : role == Role.DF ? 7 : 16);
            w = role == Role.DF ? side * 2 : 0;
            fu = -side;
            fw = vu = vw = 0;
            animation = windup = held = 0;
            bank = braking = false;
            feedFrom = null;
            crouch = false;
        }

        public double distance(double x, double z) { return Math.hypot(x - u, z - w); }
    }

    public final Skater[] players;
    public final Random random;
    public final int target;
    public Phase phase = Phase.FACEOFF;
    public int red, blue, remaining = COUNTDOWN, liveTicks;
    public UUID lastTouch, passFrom;
    public int protectedTicks;
    public final HockeyStickState stick;
    public final HockeyPhysics.PuckState puck;

    public HockeyMatchState(Skater[] players, int target, long seed, HockeyStickState stick, HockeyPhysics.PuckState puck) {
        this.players = players;
        this.target = target;
        this.random = new Random(seed);
        this.stick = stick;
        this.puck = puck;
    }

    public static UUID[] lineup(List<UUID> roster, Map<String, UUID> manual, Set<UUID> humans, Set<UUID> live) {
        if (roster.size() != 3 || new HashSet<UUID>(roster).size() != 3 || !live.containsAll(roster)) return null;
        List<UUID> open = new ArrayList<UUID>(roster);
        open.sort(Comparator.comparing(id -> !humans.contains(id)));
        UUID[] result = new UUID[3];
        for (Role role : Role.values()) {
            UUID id = manual.get(role.name());
            if (id != null && !open.remove(id)) return null;
            result[role.ordinal()] = id;
        }
        for (int i = 0; i < 3; i++) if (result[i] == null) result[i] = open.remove(0);
        return result;
    }

    public Skater find(UUID id) {
        if (id != null) for (Skater p : players) if (p.id.equals(id)) return p;
        return null;
    }

    public boolean burst(UUID id, boolean requested) {
        Skater p = find(id);
        return p != null && p.stamina.tick(requested && phase == Phase.LIVE, true);
    }

    public boolean allows(UUID id) {
        return phase == Phase.LIVE && find(id) != null && (protectedTicks == 0 || id.equals(stick.carrierId()));
    }

    public void faceoff() {
        phase = Phase.FACEOFF;
        remaining = COUNTDOWN;
        protectedTicks = liveTicks = 0;
        lastTouch = passFrom = null;
        stick.reset();
        for (Skater p : players) p.reset();
        puck.setPosition(0, .045, 0);
        puck.setVelocity(0, 0, 0);
        puck.scoredGoalSide = 0;
        puck.inNet = false;
        puck.onIce = true;
    }

    public boolean advance() {
        if (phase == Phase.FACEOFF && --remaining == 0) {
            phase = Phase.LIVE;
            puck.setPosition(0, DROP_HEIGHT, 0);
            puck.onIce = false;
        } else if (phase == Phase.GOAL && --remaining == 0) {
            if (Math.max(red, blue) >= target && red != blue) phase = Phase.FINISHED;
            else faceoff();
        } else if (phase == Phase.LIVE) {
            liveTicks++;
            if (protectedTicks > 0) protectedTicks--;
        }
        return phase == Phase.LIVE;
    }

    public void goal(int end) {
        if (phase != Phase.LIVE) return;
        if (end > 0) red++;
        else blue++;
        phase = Phase.GOAL;
        remaining = PAUSE;
        stick.setGoalLocked(true);
    }

    /** A fast shot crossing the crease is resolved by the keeper, never by passive pickup. */
    public void possession(long now) {
        Skater owner = find(stick.carrierId());
        if (owner != null) {
            if (!owner.armed) stick.releaseWithCooldown(owner.id, now, 8);
            else stick.updateBladeFollow(puck, owner.u, owner.w, owner.vu, owner.vw,
                    owner.fu, owner.fw, puck.y - owner.height, now);
        } else if (puck.speed() < 27 && puck.y <= HockeyStickState.ACQUIRE_HEIGHT + .1) {
            Skater best = null;
            double nearest = HockeyStickState.ACQUIRE_DIST;
            int start = random.nextInt(6);
            for (int i = 0; i < 6; i++) {
                Skater p = players[(i + start) % 6];
                if (!p.armed || !stick.canAcquire(p.id, now) || (p.role == Role.GK && puck.speed() > 9)) continue;
                double dist = p.distance(puck.u, puck.w);
                if (dist <= nearest && HockeyStickState.isInForwardCone(puck.u - p.u, puck.w - p.w, p.fu, p.fw)) {
                    nearest = dist;
                    best = p;
                }
            }
            if (best != null && stick.tryAcquire(best.id, puck.u - best.u, puck.w - best.w,
                    puck.y - best.height, best.fu, best.fw, now)) {
                best.feedFrom = passFrom;
                passFrom = null;
                lastTouch = best.id;
                puck.y = .045;
                puck.vy = 0;
                puck.onIce = true;
                puck.vu = best.vu;
                puck.vw = best.vw;
            }
        }
        for (Skater p : players) p.held = p.id.equals(stick.carrierId()) ? p.held + 1 : 0;
    }
}
