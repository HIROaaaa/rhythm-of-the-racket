package io.github.hiroaaaa.ballsports.sport.hockey.core;

import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyMatchState.Skater;

/** Swept contact on the plane of the pads, before goal-line detection. */
public final class HockeyGoalkeeperController implements HockeyPhysics.Interceptor {
    public static final int BUTTERFLY = 11, GLOVE = 12;
    public static final double CATCH_MS = 31;
    private final HockeyMatchState match;
    public long now;
    public Skater saved;
    public int action;

    public HockeyGoalkeeperController(HockeyMatchState match) { this.match = match; }

    public static double depth(double distance) {
        return Math.min(1.75, .62 + 6 / Math.max(4, distance));
    }

    public static boolean crease(Skater p) {
        return p.side * p.u >= 15 && p.side * p.u <= 16.7 && Math.abs(p.w) <= 1 && Math.abs(p.height) < .45;
    }

    public static double reach(Skater p, double y, double speed, double variation) {
        // A lateral push extends the leading pad; the blocker reaches farther above the elbow.
        double base = y <= .55 ? .76 + Math.min(.32, Math.abs(p.vw) * .048) : y > .9 ? .77 : .70;
        if (p.crouch) base += y <= .55 ? .12 : -.13;
        return base + .075 * ((p.human ? 4 : p.level) - 4)
                - .003 * (speed - 30) + variation * .24;
    }

    @Override
    public boolean intercept(HockeyPhysics.PuckState puck, double dt) {
        if (Math.abs(puck.u) < 14.8 || puck.vu * puck.u <= 0 || puck.y > 1.42
                || match.stick.carrierId() != null || puck.scoredGoalSide != 0) return false;
        Skater g = match.players[puck.u < 0 ? 2 : 5];
        if (!g.armed || !crease(g) || now < g.recovery) return false;
        double time = (g.u - puck.u) / puck.vu;
        if (time < 0 || time >= dt) return false;
        double w = puck.w + puck.vw * time;
        double y = puck.y + puck.vy * time;
        double offset = w - g.w;
        double speed = puck.speed();
        if (Math.abs(offset) > reach(g, y, speed, match.random.nextDouble() * 2 - 1)) return false;
        saved = g;
        action = y <= .55 ? BUTTERFLY : GLOVE;
        g.animation = action;
        g.recovery = now + 7;
        match.passFrom = null;
        match.lastTouch = g.id;
        puck.setPosition(g.u - g.side * .15, .045, w);
        puck.onIce = true;
        if (action == GLOVE && speed <= CATCH_MS && Math.abs(offset) < .53 && match.stick.catchGlove(g.id, now)) {
            match.protectedTicks = 12;
            puck.setPosition(g.u + g.fu * .75, .045, g.w + g.fw * .75);
            puck.setVelocity(0, 0, 0);
        } else {
            double lateral = Math.min(24, Math.max(6, speed * .52));
            puck.setVelocity(-g.side * lateral * .32, 0, Math.copySign(lateral, w));
        }
        return true;
    }
}
