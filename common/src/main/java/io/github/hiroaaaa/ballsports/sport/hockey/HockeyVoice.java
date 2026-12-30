package io.github.hiroaaaa.ballsports.sport.hockey;

import io.github.hiroaaaa.ballsports.core.match.MaidNewVoice;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyMatchState;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyMatchState.Role;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyMatchState.Skater;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyPhysics.PuckState;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyPhysics;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyRinkSpec;
import java.util.Random;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

import static io.github.hiroaaaa.ballsports.core.match.MaidNewVoice.*;

/** One arbiter per match. Never draw from the physics/AI random stream for dialogue. */
final class HockeyVoice {
    static final int MAID_GAP = 140;
    static final int ROUTINE_GAP = 120;
    private final HockeyMatchState game;
    private final Predicate<Skater> available;
    private final BiPredicate<Skater, MaidNewVoice> emit;
    private final Random random;
    private final Tracker actions = new Tracker();
    private long freeAt = Long.MIN_VALUE;
    private long nextRoutine = Long.MIN_VALUE;
    private boolean announced;
    private int threatenedEnd;

    HockeyVoice(HockeyMatchState game, Predicate<Skater> available,
                BiPredicate<Skater, MaidNewVoice> emit, Random random) {
        this.game = game;
        this.available = available;
        this.emit = emit;
        this.random = random;
    }

    private boolean eligible(Skater p) {
        return p != null && !p.human && available.test(p);
    }

    private Skater representative(int side, Role preferred) {
        Skater fallback = null;
        for (Skater p : game.players) {
            if (p.side != side || !eligible(p)) continue;
            if (p.role == preferred) return p;
            if (fallback == null) fallback = p;
        }
        return fallback;
    }

    private MaidNewVoice pick(MaidNewVoice a, MaidNewVoice b, MaidNewVoice c) {
        int i = random.nextInt(3);
        return i == 0 ? a : i == 1 ? b : c;
    }

    private void say(long now, Skater p, MaidNewVoice line) {
        if (!eligible(p)) return;
        if (emit.test(p, line)) {
            // Give quick exchanges some breathing room. Reserve the next opening for shots and saves.
            freeAt = now + line.audioTicks() + (line.hockeyResult() ? 4 : 20);
            nextRoutine = now + ROUTINE_GAP;
        }
    }

    private void action(long now, Skater p, MaidNewVoice line) {
        if (now < freeAt || !eligible(p)) return;
        if (now < nextRoutine && (line == HOCKEY_PASS_2 || line.id().startsWith("hockey_steal_"))) return;
        if (actions.tryAcquireForMaid(p.id, now, true, false, line, MAID_GAP)) say(now, p, line);
    }

    void countdown(long now) {
        if (game.remaining == HockeyMatchState.COUNTDOWN) {
            announced = false;
            threatenedEnd = 0;
        }
        // Long goal reactions can extend into the next countdown. Never reroll a muted line.
        if (announced || now < freeAt) return;
        announced = true;
        int side = random.nextBoolean() ? 1 : -1;
        Skater p = representative(side, Role.FW);
        if (p == null) p = representative(-side, Role.FW);
        say(now, p, pick(HOCKEY_FACEOFF_1, HOCKEY_FACEOFF_2, HOCKEY_FACEOFF_3));
    }

    void release(long now, Skater p, UUID previousCarrier) {
        if (p.human || p.animation == 0) return;
        switch (p.animation) {
            case Hockey.ANIM_PASS:
            case Hockey.ANIM_SAUCER_PASS:
                action(now, p, HOCKEY_PASS_2);
                break;
            case Hockey.ANIM_WRIST_SHOT:
            case Hockey.ANIM_SLAP_STRIKE:
                if (game.puck.vu * p.side < 0) {
                    action(now, p, p.animation == Hockey.ANIM_SLAP_STRIKE ? HOCKEY_SHOOT_1
                            : game.puck.onIce ? HOCKEY_SHOOT_3 : HOCKEY_SHOOT_2);
                }
                break;
            case Hockey.ANIM_POKE_CHECK:
                Skater stripped = game.find(previousCarrier);
                if (stripped != null && stripped.side != p.side && p.id.equals(game.lastTouch))
                    action(now, p, pick(HOCKEY_STEAL_1, HOCKEY_STEAL_2, HOCKEY_STEAL_3));
                break;
            default:
                break;
        }
    }

    void beforePossession() {
        PuckState puck = game.puck;
        Skater shooter = game.find(game.stick.shotInFlight());
        threatenedEnd = 0;
        if (shooter == null || !shooter.id.equals(game.lastTouch) || puck.vu * shooter.side >= 0 || Math.abs(puck.vu) < 1) return;
        double goal = HockeyRinkSpec.DEFAULT_LENGTH / 2 + HockeyRinkSpec.DEFAULT_PUCK_RADIUS;
        double time = (-goal * shooter.side - puck.u) / puck.vu;
        if (time < 0 || time > .45) return;
        double height = puck.y + puck.vy * time - .5 * HockeyPhysics.GRAVITY * time * time;
        if (Math.abs(puck.w + puck.vw * time) <= HockeyRinkSpec.DEFAULT_GOAL_WIDTH / 2 - HockeyRinkSpec.DEFAULT_POST_RADIUS
                && height <= HockeyRinkSpec.DEFAULT_GOAL_HEIGHT - HockeyRinkSpec.DEFAULT_POST_RADIUS)
            threatenedEnd = -shooter.side;
    }

    void possession(long now) {
        Skater owner = game.find(game.stick.carrierId());
        if (owner == null) return;
        if (owner.held == 1 && owner.u * owner.side >= 13) save(now, owner);
        // Only once per possession, before the usual pass decision. Never call while winding up.
        if (owner.held != 3 || owner.windup > 0 || now < freeAt) return;
        for (Skater p : game.players) {
            if (p == owner || p.side != owner.side || p.role == Role.GK || !eligible(p)
                    || p.distance(owner.u, owner.w) < 4 || (p.u - owner.u) * p.side >= 0) continue;
            for (Skater foe : game.players)
                if (foe.side != p.side && foe.distance(p.u, p.w) < 2.5) return;
            action(now, p, -p.side * p.u >= 9 ? HOCKEY_PASS_3 : HOCKEY_PASS_1);
            return;
        }
    }

    void save(long now, Skater blocker) {
        if (blocker.side == threatenedEnd)
            action(now, blocker, pick(HOCKEY_SAVE_1, HOCKEY_SAVE_2, HOCKEY_SAVE_3));
        threatenedEnd = 0;
    }

    void goal(long now, int end) {
        Skater scorer = game.find(game.lastTouch);
        Skater defender = representative(end, Role.GK);
        boolean decisive = Math.max(game.red, game.blue) >= game.target;
        if (eligible(scorer) && scorer.side == -end) {
            say(now, scorer, decisive ? HOCKEY_GOAL_1 : pick(HOCKEY_GOAL_1, HOCKEY_GOAL_2, HOCKEY_GOAL_3));
        } else if (defender != null) {
            say(now, defender, decisive ? HOCKEY_CONCEDE_1
                    : pick(HOCKEY_CONCEDE_1, HOCKEY_CONCEDE_2, HOCKEY_CONCEDE_3));
        } else {
            say(now, representative(-end, Role.FW), HOCKEY_GOAL_1);
        }
    }

    void finish(long now) {
        int winner = game.red > game.blue ? -1 : 1;
        Skater p = representative(winner, Role.FW);
        if (p != null) say(now, p, random.nextBoolean() ? HOCKEY_WIN_1 : HOCKEY_WIN_2);
        else say(now, representative(-winner, Role.GK), random.nextBoolean() ? HOCKEY_LOSE_1 : HOCKEY_LOSE_2);
    }
}
