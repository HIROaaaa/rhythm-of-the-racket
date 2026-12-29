package io.github.hiroaaaa.ballsports.compat.maid.hockey;

import io.github.hiroaaaa.ballsports.sport.hockey.core.*;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyMatchState.*;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyPhysics.PuckState;
import org.junit.jupiter.api.Test;

import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class HockeyAiAndGkTest {
    static final HockeyRinkSpec RINK = HockeyRinkSpec.standard(0, 0, 0, true);

    static HockeyMatchState game(int red, int blue, long seed) {
        Skater[] team = new Skater[6];
        for (int i = 0; i < 6; i++) team[i] = new Skater(new UUID(0, i + 1), i < 3 ? -1 : 1,
                Role.values()[i % 3], false, i < 3 ? red : blue);
        HockeyMatchState game = new HockeyMatchState(team, 5, seed, new HockeyStickState(), new PuckState());
        game.faceoff();
        return game;
    }

    // The last two scenarios start with the keeper committed to the old puck side.
    static PuckState shot(int scenario, long seed) {
        Random rng = new Random(seed);
        double sign = rng.nextBoolean() ? 1 : -1;
        double range = new double[]{9, 12, 9, 3.2, 4.2}[scenario];
        double speed = new double[]{29, 49, 52, 30, 48}[scenario];
        double origin = scenario == 3 ? sign * .55 : scenario == 4 ? sign * 1.6 : 0;
        double edge = scenario == 2 ? .74 : scenario >= 3 ? .15 : 0;
        double aim = sign * (edge + (.99 - edge) * rng.nextDouble());
        double lift = scenario == 2 ? 1.15 : scenario == 1 ? .82 : 0;
        double time = range / speed;
        PuckState ball = new PuckState();
        ball.setPosition(17 - range, .045, origin);
        ball.setVelocity(speed, lift == 0 ? 0 : lift / time + 6.1 * time, (aim - origin) / time);
        ball.onIce = lift == 0;
        return ball;
    }

    static int saves(int level, int scenario) {
        int count = 0;
        Random seeds = new Random(8237651);
        for (int i = 0; i < 1000; i++) {
            long seed = seeds.nextLong();
            PuckState control = shot(scenario, seed);
            for (int t = 0; t < 16 && control.scoredGoalSide == 0; t++) HockeyPhysics.stepTick(control, RINK, true);
            assertEquals(1, control.scoredGoalSide, "control missed, seed=" + seed);
            HockeyMatchState game = game(0, level, seed ^ 782876L);
            Skater g = game.players[5];
            g.u = 17 - HockeyGoalkeeperController.depth(17 - shot(scenario, seed).u);
            if (scenario >= 3) {
                double side = Math.signum(shot(scenario, seed).w);
                g.w = -side * (scenario == 3 ? .48 : .85);
                // The keeper has begun to slide on a cross-ice feed, but is flat-footed on a deke.
                if (scenario == 4) g.vw = side * (3 + .95 * level);
            }
            HockeyGoalkeeperController keeper = new HockeyGoalkeeperController(game);
            PuckState puck = shot(scenario, seed);
            for (int tick = 0; tick < 16 && puck.scoredGoalSide == 0 && keeper.saved == null; tick++) {
                keeper.now = tick;
                if (scenario >= 3) HockeySkatingAI.cutAngle(g, puck);
                HockeyPhysics.stepTick(puck, RINK, true, new ArrayList<>(), new HockeyPhysics.Scratch(), keeper);
            }
            if (keeper.saved != null) count++;
        }
        return count;
    }

    @Test void calibration() {
        int[] low = {800,700,350,200,150}, high = {920,850,550,450,350};
        for (int level = 0; level < 5; level++) {
            int[] totals = new int[5];
            for (int i = 0; i < 5; i++) totals[i] = saves(level,i);
            System.out.println("keeper " + level + " " + Arrays.toString(totals));
            if (level == 4) for (int i = 0; i < 5; i++) assertTrue(totals[i] >= low[i] && totals[i] <= high[i]);
        }
    }

    static final int GAMES = 100;
    static final class Stats {
        int wins, goals, passes, banks, dekes, pokes, saves, attempts, slap, glove;
        String report(Stats opponent) {
            double n = GAMES;
            return String.format(Locale.ROOT, "wins=%d GD=%.2f SOG=%.2f pass=%.1f%% bank=%.1f%% deke=%.2f poke=%.2f save=%.1f%% slap=%d glove=%d",
                    wins, (goals - opponent.goals) / n, (goals + opponent.saves) / n,
                    100.0 * passes / (passes + attempts), 100.0 * banks / passes, dekes / n, pokes / n,
                    100.0 * saves / (saves + opponent.goals), slap, glove);
        }
    }

    @Test void reserveAndReacquisition() {
        HockeyMatchState game = game(4, 0, 123);
        Skater f = game.players[0];
        game.liveTicks = 100;
        for (int t = 0; t < 140; t++) {
            f.u = -12;
            HockeySkatingAI.tick(game, t);
        }
        assertTrue(f.stamina.stamina() < 100 && f.stamina.stamina() > 25);
        assertFalse(game.stick.tryAcquire(f.id, -1, 0, .04, 1, 0, 0));
        assertTrue(game.stick.tryAcquire(f.id, 1, 0, .04, 1, 0, 0));
        assertTrue(game.stick.executePass(f.id, false, .5F, 1, 2, 0, game.puck, 1));
        assertFalse(game.stick.tryAcquire(f.id, 1, 0, .04, 1, 0, 2));
    }

    // Replay the unopposed trajectory to exclude wide shots and passes from saves.
    static boolean onTarget(PuckState original) {
        PuckState p = new PuckState();
        p.setPosition(original.u, original.y, original.w);
        p.setVelocity(original.vu, original.vy, original.vw);
        p.onIce = original.onIce;
        for (int i = 0; i < 15; i++) {
            for (HockeyPhysics.Event e : HockeyPhysics.stepTick(p, RINK, true)) {
                if (e.kind == HockeyPhysics.EventKind.GOAL_SCORED) return true;
                if (e.kind == HockeyPhysics.EventKind.BOARD_HIT || e.kind == HockeyPhysics.EventKind.POST_HIT) return false;
            }
        }
        return false;
    }

    @Test void ladder() {
        boolean ordered = true;
        for (int pair = 0; pair < 5; pair++) {
            int lo = pair == 4 ? 0 : pair, hi = Math.min(4, pair + 1);
            Stats weaker = new Stats(), stronger = new Stats();
            int draws = 0, overtime = 0;
            for (int n = 0; n < GAMES; n++) {
                boolean swap = n % 2 == 1;
                HockeyMatchState game = game(swap ? hi : lo, swap ? lo : hi, 38749L + n / 2);
                Stats[] stats = swap ? new Stats[]{stronger,weaker} : new Stats[]{weaker,stronger};
                HockeyGoalkeeperController gk = new HockeyGoalkeeperController(game);
                List<HockeyPhysics.Event> events = new ArrayList<>();
                HockeyPhysics.Scratch scratch = new HockeyPhysics.Scratch();
                Stats bankIntent = null;
                boolean shot = false;
                for (int t = 0; t < 24000 && game.phase != Phase.FINISHED; t++) {
                    if (t == 6000) overtime++;
                    if (!game.advance()) continue;
                    HockeySkatingAI.tick(game, t);
                    for (int i = 0; i < 6; i++) {
                        Skater p = game.players[i];
                        Stats s = stats[i / 3];
                        if (p.animation == 1 || p.animation == 3) s.attempts++;
                        if (p.animation == 3) s.slap++;
                        if (p.animation == 4 || p.animation == 5) s.passes++;
                        if (p.bank) bankIntent = s;
                        if (p.animation == 1 || p.animation == 3) shot = true;
                        if (p.animation == 4 || p.animation == 5 || p.animation == 8) shot = false;
                        if (p.animation == 6 || p.animation == 7) s.dekes++;
                        if (p.animation == 8) s.pokes++;
                        if (p.role == Role.GK) assertTrue(HockeyGoalkeeperController.crease(p));
                    }
                    game.possession(t);
                    if (game.stick.carrierId() != null) {
                        bankIntent = null;
                        shot = false;
                    }
                    boolean aimed = shot && Math.abs(game.puck.u) >= 12 && onTarget(game.puck);
                    gk.now = t;
                    gk.saved = null;
                    HockeyPhysics.stepTick(game.puck, RINK, true, events, scratch, gk);
                    for (HockeyPhysics.Event e : events) {
                        if (bankIntent != null && e.kind == HockeyPhysics.EventKind.BOARD_HIT && Math.abs(e.w) > 9.7) {
                            bankIntent.banks++;
                            bankIntent = null;
                        }
                    }
                    if (gk.saved != null || game.puck.scoredGoalSide != 0) {
                        shot = false;
                        bankIntent = null;
                    }
                    if (gk.saved != null && aimed) {
                        Stats s = stats[gk.saved.side < 0 ? 0 : 1];
                        s.saves++;
                        if (gk.action == 12) s.glove++;
                    }
                    if (game.puck.scoredGoalSide != 0) game.goal(game.puck.scoredGoalSide);
                }
                assertEquals(Phase.FINISHED, game.phase, "unfinished pair=" + pair + " sample=" + n);
                stats[0].goals += game.red;
                stats[1].goals += game.blue;
                if (game.red == game.blue) draws++;
                else stats[game.red > game.blue ? 0 : 1].wins++;
            }
            System.out.println(lo + "-" + hi + " past6000=" + overtime + " draws=" + draws + " low " + weaker.report(stronger) + " high " + stronger.report(weaker));
            ordered &= stronger.wins > GAMES / 2 && stronger.goals > weaker.goals;
            assertTrue(stronger.banks > 0 && stronger.dekes > 0 && stronger.pokes > 0);
        }
        assertTrue(ordered);
    }

    @Test void maidGuiBlockedOnlyForActiveHockeyParticipants() {
        assertTrue(io.github.hiroaaaa.ballsports.compat.maid.MaidGuiGuardCompat.shouldBlockHockeyMaidGui(true, true));
        assertFalse(io.github.hiroaaaa.ballsports.compat.maid.MaidGuiGuardCompat.shouldBlockHockeyMaidGui(true, false));
        assertFalse(io.github.hiroaaaa.ballsports.compat.maid.MaidGuiGuardCompat.shouldBlockHockeyMaidGui(false, true));
        assertFalse(io.github.hiroaaaa.ballsports.compat.maid.MaidGuiGuardCompat.shouldBlockHockeyMaidGui(false, false));
    }
}
