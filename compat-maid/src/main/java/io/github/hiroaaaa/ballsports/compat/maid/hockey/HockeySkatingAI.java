package io.github.hiroaaaa.ballsports.compat.maid.hockey;

import io.github.hiroaaaa.ballsports.sport.hockey.core.*;
import static io.github.hiroaaaa.ballsports.sport.hockey.Hockey.*;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyMatchState.*;

/** Deterministic local-ice controller shared by server and headless fixtures. */
public final class HockeySkatingAI {
    private HockeySkatingAI() {}

    enum Skill {
        EASY(24, 17, 2.05, .04, .03, .05, .08, .035, 0, .73),
        NORMAL(16, 12, 1.45, .10, .07, .12, .16, .09, 8, .80),
        HARD(10, 7, .95, .24, .12, .26, .36, .24, 15, .87),
        LUNATIC(6, 4, .68, .38, .18, .42, .56, .42, 22, .92),
        GODLIKE(3, 3, .40, .52, .24, .60, .74, .64, 30, .96);

        final int reaction, delay, reserve;
        final double error, bank, saucer, deke, slap, poke, pace;
        Skill(int reaction, int delay, double error, double bank, double saucer,
              double deke, double slap, double poke, int reserve, double pace) {
            this.reaction = reaction;
            this.delay = delay;
            this.error = error;
            this.bank = bank;
            this.saucer = saucer;
            this.deke = deke;
            this.slap = slap;
            this.poke = poke;
            this.reserve = reserve;
            this.pace = pace;
        }
    }
    private static final Skill[] LEVELS = Skill.values();

    public static void tick(HockeyMatchState game, long now) {
        int first = game.random.nextBoolean() ? 0 : 3;
        java.util.UUID carrierId = game.stick.carrierId();
        Skater carrier = game.find(carrierId);
        for (int k = 0; k < 6; k++) {
            int i = (k + first) % 6;
            Skater p = game.players[i];
            if (p.human) continue;
            p.animation = 0;
            p.bank = false;
            Skill skill = LEVELS[p.level];
            if (game.liveTicks < skill.reaction) continue;
            Skater mate = game.players[(i / 3) * 3 + (p.role == Role.FW ? 1 : 0)];
            // A shot, pass or poke earlier in this tick can transfer possession.
            if (carrierId != game.stick.carrierId()) {
                carrierId = game.stick.carrierId();
                carrier = game.find(carrierId);
            }
            Skater owner = carrier;
            if (owner != p && p.windup > 0) {
                p.animation = -1;
                p.windup = 0;
            }
            HockeyPhysics.PuckState ball = game.puck;
            double x = ball.u, z = ball.w, attack = -p.side;
            boolean rush = false;
            if (p.role == Role.GK) {
                if (owner == p) {
                    if (p.held >= skill.delay + 5) pass(game, p, mate, now, true);
                    continue;
                }
                cutAngle(p, ball);
                p.fu = attack;
                p.fw = 0;
                continue;
            } else if (owner == p) {
                x = attack * 14;
                z = clamp(ball.w * .32, 2);
                if (possess(game, p, mate, skill, now)) continue;
                rush = true;
            } else if (owner != null && owner.side == p.side) {
                x = attack * (p.role == Role.DF ? Math.min(5, attack * owner.u - 3) : 12);
                z = owner.w >= 0 ? -3 : 3;
                rush = p.role == Role.FW;
            } else {
                double dist = p.distance(x, z);
                if (owner != null && game.protectedTicks == 0 && dist <= HockeyStickState.POKE_REACH
                        && game.random.nextDouble() < skill.poke && HockeyStickState.isInPokeCone(x - p.u, z - p.w, p.fu, p.fw)
                        && game.stick.executePokeCheck(p.id, x - p.u, z - p.w, ball.y, p.fu, p.fw, ball, now)) {
                    game.passFrom = null;
                    p.animation = ANIM_POKE_CHECK;
                    game.lastTouch = p.id;
                }
                if (p.role == Role.DF && attack * x > -3 && mate.distance(x, z) < dist + 1) {
                    x = attack * Math.max(-8, Math.min(5, attack * x - 6));
                    z *= .55;
                } else {
                    double lead = Math.min(.22, dist / 35);
                    x += ball.vu * lead;
                    z += ball.vw * lead;
                    rush = true;
                }
            }
            skate(p, x, z, rush, skill);
            double du = owner == p ? attack * 17 - p.u : ball.u - p.u;
            double dw = owner == p ? -p.w : ball.w - p.w;
            if (owner == p && !HockeyStickState.isInForwardCone(ball.u - p.u, ball.w - p.w, du, dw)) {
                du = ball.u - p.u;
                dw = ball.w - p.w;
            }
            double length = Math.hypot(du, dw);
            if (length > .001) {
                p.fu = du / length;
                p.fw = dw / length;
            }
        }
    }

    static void cutAngle(Skater p, HockeyPhysics.PuckState ball) {
        double distance = Math.max(.1, 17 - p.side * ball.u);
        double depth = HockeyGoalkeeperController.depth(distance);
        double angle = .5 * (Math.atan2(ball.w - 1.25, distance) + Math.atan2(ball.w + 1.25, distance));
        skate(p, p.side * (17 - Math.max(.65, depth * Math.cos(angle))),
                depth * Math.sin(angle), false, LEVELS[p.level]);
    }

    private static void skate(Skater p, double x, double z, boolean rush, Skill skill) {
        double dx = x - p.u, dz = z - p.w;
        double d = Math.max(.001, Math.hypot(dx, dz));
        boolean burst = p.stamina.tick(rush && d > 3 && p.stamina.stamina() > skill.reserve, true);
        double speed = burst ? HockeySpeedPolicy.BURST_FWD_MS : HockeySpeedPolicy.NORMAL_FWD_MS;
        if (p.role == Role.GK) speed = 3 + p.level * .95;
        speed *= skill.pace;
        boolean brake = p.vu * dx + p.vw * dz < 0 && Math.hypot(p.vu, p.vw) > 3;
        if (brake && !p.braking && p.animation == 0) p.animation = ANIM_HOCKEY_STOP;
        else if (!brake && p.braking && p.animation == 0) p.animation = -1;
        p.braking = brake;
        double blend = brake ? .72 : (burst ? .28 : .24);
        double scale = Math.min(speed / d, 9);
        p.vu += (dx * scale - p.vu) * blend;
        p.vw += (dz * scale - p.vw) * blend;
        p.u = clamp(p.u + p.vu * HockeyPhysics.TICK_DT, 16.5);
        p.w = clamp(p.w + p.vw * HockeyPhysics.TICK_DT, 9.55);
        if (p.role == Role.GK) {
            p.u = p.side * Math.max(15.05, p.u * p.side);
            p.w = clamp(p.w, .96);
        }
    }

    private static boolean possess(HockeyMatchState game, Skater p, Skater mate, Skill skill, long now) {
        double progress = -p.side * game.puck.u;
        boolean forward = p.role == Role.FW;
        boolean oneTimer = forward && mate.id.equals(p.feedFrom) && p.held == 1 && progress > 7;
        if (p.windup > 0) {
            if (--p.windup > 0) return true;
            return shoot(game, p, skill, true, now);
        }
        if (oneTimer) return shoot(game, p, skill, true, now);
        if (p.held < skill.delay) return false;
        if (p.held == skill.delay) {
            double pressure = Double.POSITIVE_INFINITY;
            for (Skater foe : game.players) if (foe.side != p.side)
                pressure = Math.min(pressure, foe.distance(p.u, p.w));
            boolean openLane = -p.side * mate.u > progress + 3 && Math.abs(mate.w - p.w) > 1;
            if (progress < -6 || (progress < 4 && pressure < 3 && (openLane || game.random.nextDouble() < skill.bank)))
                return pass(game, p, mate, now, false);
        }
        if (!forward && progress >= 3 && progress < 8 && game.random.nextDouble() < skill.slap) {
            p.windup = 4;
            p.animation = ANIM_SLAP_WINDUP;
            return true;
        }
        if (progress > 7 && progress < 10 && game.random.nextDouble() < skill.deke * .25
                && game.stick.executeDeke(p.id, 0, p.fu, p.fw, game.puck, now) != 0) {
            p.animation = game.stick.lastDekeSide() > 0 ? ANIM_DEKE_RIGHT : ANIM_DEKE_LEFT;
            return true;
        }
        if (progress >= 11 - p.level * .55 || p.held > 74) return shoot(game, p, skill, false, now);
        return false;
    }

    private static boolean shoot(HockeyMatchState game, Skater p, Skill skill, boolean slap, long now) {
        double aim = (game.random.nextBoolean() ? .74 : -.74) + skill.error * game.random.nextGaussian();
        double du = -p.side * 17 - game.puck.u;
        float pitch = !slap && game.random.nextBoolean() ? -31 : 0;
        if (!game.stick.executeShot(p.id, slap, (float) (.78 + .03 * p.level), du, aim - game.puck.w, pitch, game.puck, now)) return false;
        p.animation = slap ? ANIM_SLAP_STRIKE : ANIM_WRIST_SHOT;
        game.passFrom = null;
        game.lastTouch = p.id;
        return true;
    }

    private static boolean pass(HockeyMatchState game, Skater p, Skater mate, long now, boolean outlet) {
        Skill skill = LEVELS[p.level];
        double advance = -p.side * (mate.u - p.u);
        boolean bank = advance < 1 || (!outlet && (p.side * p.u > 6 || game.random.nextDouble() < skill.bank));
        double targetW = advance < 1 ? p.w : mate.w;
        double du = -p.side * Math.max(6, advance);
        if (bank) targetW = Math.copySign(19.66, p.w) - targetW;
        double dw = targetW - game.puck.w + skill.error * game.random.nextGaussian();
        boolean lift = !bank && game.random.nextDouble() < skill.saucer;
        if (!game.stick.executePass(p.id, lift, .8F, du, dw, 0, game.puck, now)) return false;
        p.animation = lift ? ANIM_SAUCER_PASS : ANIM_PASS;
        p.bank = bank;
        game.passFrom = p.id;
        game.lastTouch = p.id;
        game.protectedTicks = 0;
        return true;
    }

    private static double clamp(double n, double max) { return Math.max(-max, Math.min(max, n)); }
}
