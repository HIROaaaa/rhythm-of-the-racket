package io.github.hiroaaaa.ballsports.sport.hockey;

import io.github.hiroaaaa.ballsports.core.match.MaidNewVoice;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceFrequency;
import io.github.hiroaaaa.ballsports.sport.hockey.core.*;
import io.github.hiroaaaa.ballsports.sport.hockey.core.HockeyMatchState.*;
import java.util.*;
import org.junit.jupiter.api.Test;

import static io.github.hiroaaaa.ballsports.core.match.MaidNewVoice.*;
import static org.junit.jupiter.api.Assertions.*;

class HockeyVoiceTest {
    private final Skater[] roster = new Skater[6];
    private final HockeyMatchState game = new HockeyMatchState(roster, 3, 91,
            new HockeyStickState(), new HockeyPhysics.PuckState());
    private final List<MaidNewVoice> lines = new ArrayList<>();
    private final List<Skater> speakers = new ArrayList<>();
    private final HockeyVoice voices = new HockeyVoice(game, p -> true, (p, line) -> {
        speakers.add(p);
        lines.add(line);
        return true;
    }, new Random(32));

    HockeyVoiceTest() {
        for (int i = 0; i < 6; i++) set(i, false);
        game.faceoff();
    }

    private void set(int i, boolean human) {
        roster[i] = new Skater(new UUID(1,i), i < 3 ? -1 : 1, Role.values()[i%3], human, 3);
    }

    private void release(int index, int animation, long now) {
        roster[index].animation = animation;
        voices.release(now, roster[index], null);
    }

    @Test void oncePerCountdownEvenAfterLongConcession() {
        for (int i = 0; i < 60; i++) {
            voices.countdown(i);
            game.advance();
        }
        assertEquals(1, lines.size());
        assertTrue(lines.get(0).id().startsWith("hockey_faceoff_"));
        set(0, true);
        game.lastTouch = roster[0].id;
        game.goal(1);
        voices.goal(60, 1);
        assertSame(roster[5], speakers.get(1));
        assertTrue(lines.get(1).id().startsWith("hockey_concede_"));
        for (int i = 0; i < 66; i++) game.advance();
        voices.countdown(126);
        assertEquals(2, lines.size());
        for (int i = 127; i < 186; i++) {
            game.advance();
            voices.countdown(i);
        }
        assertEquals(3, lines.size());
        assertTrue(lines.get(2).id().startsWith("hockey_faceoff_"));
    }

    @Test void sixMaidPassBurstAndIndependentMaidCooldown() {
        for (int i = 0; i < 6; i++) release(i, Hockey.ANIM_PASS, 0);
        release(1, Hockey.ANIM_PASS, HOCKEY_PASS_2.audioTicks()+19);
        release(1, Hockey.ANIM_PASS, 119);
        release(0, Hockey.ANIM_PASS, 139);
        assertEquals(Collections.singletonList(HOCKEY_PASS_2), lines);
        release(0, Hockey.ANIM_SAUCER_PASS, 140);
        release(1, Hockey.ANIM_PASS, 260);
        assertEquals(3, lines.size());
    }

    @Test void openForwardCallsOnceButMarkedForwardStaysQuiet() {
        Skater owner = roster[1], fw = roster[0];
        assertTrue(game.stick.catchGlove(owner.id, 0));
        fw.u = 12;
        roster[3].u = 12;
        owner.held = 3;
        voices.possession(0);
        assertTrue(lines.isEmpty());
        roster[3].u = 5;
        voices.possession(1);
        owner.held = 4;
        voices.possession(200);
        assertEquals(Collections.singletonList(HOCKEY_PASS_3), lines);
        assertSame(fw, speakers.get(0));
    }

    @Test void noWindupDekeOrBackwardsShotAndGoalOverridesShot() {
        game.puck.vu = -30;
        release(0, Hockey.ANIM_WRIST_SHOT, 0);
        release(0, Hockey.ANIM_SLAP_WINDUP, 1);
        release(0, Hockey.ANIM_DEKE_LEFT, 2);
        game.puck.vu = 40;
        release(0, Hockey.ANIM_SLAP_STRIKE, 3);
        game.lastTouch = roster[0].id;
        game.red = 3;
        voices.goal(4, 1);
        voices.finish(70);
        assertEquals(3, lines.size());
        assertEquals(HOCKEY_SHOOT_1, lines.get(0));
        assertEquals(HOCKEY_GOAL_1, lines.get(1));
        assertSame(roster[0], speakers.get(1));
        assertTrue(lines.get(2).id().startsWith("hockey_win_"));
        assertEquals(-1, speakers.get(2).side);
    }

    @Test void humanWinnersGiveOnlyOneLosingMaidTheFinalLine() {
        for (int i=0; i<3; i++) set(i, true);
        game.red = 3;
        voices.finish(10);
        assertEquals(1, lines.size());
        assertTrue(lines.get(0).id().startsWith("hockey_lose_"));
        for (int i=3; i<6; i++) set(i, true);
        voices.finish(200);
        assertEquals(1, lines.size());
    }

    @Test void onlyOpponentStripCounts() {
        Skater p = roster[1];
        p.animation = Hockey.ANIM_POKE_CHECK;
        game.lastTouch = p.id;
        voices.release(1, p, null);
        voices.release(2, p, roster[0].id);
        voices.release(3, p, roster[3].id);
        assertEquals(1, lines.size());
        assertTrue(lines.get(0).id().startsWith("hockey_steal_"));
    }

    @Test void keeperRejectsPassAndWideShotButRecognizesActualShot() {
        UUID id = roster[0].id;
        game.lastTouch = id;
        game.puck.setPosition(15.8, .045, 0);
        assertTrue(game.stick.catchGlove(id, 0));
        assertTrue(game.stick.executePass(id, false, 1, 1, 0, 0, game.puck, 1));
        voices.beforePossession();
        voices.save(1, roster[5]);
        assertTrue(game.stick.catchGlove(id, 50));
        assertTrue(game.stick.executeShot(id, true, 1, 1, 0, 0, game.puck, 51));
        game.puck.w = 5;
        voices.beforePossession();
        voices.save(51, roster[5]);
        assertTrue(lines.isEmpty());
        game.puck.w = 0;
        voices.beforePossession();
        HockeyGoalkeeperController keeper = new HockeyGoalkeeperController(game);
        keeper.now = 52;
        assertTrue(keeper.intercept(game.puck, .05));
        voices.save(52, keeper.saved);
        assertEquals(1, lines.size());
        assertTrue(lines.get(0).id().startsWith("hockey_save_"));
        assertSame(roster[5], speakers.get(0));
    }

    @Test void frontOfNetBlockRequiresAnActualChangeOfPossession() {
        game.lastTouch = roster[0].id;
        game.puck.setPosition(14, .045, 0);
        assertTrue(game.stick.catchGlove(game.lastTouch, 0));
        assertTrue(game.stick.executeShot(game.lastTouch, false, .8F, 1, 0, 0, game.puck, 1));
        roster[4].u = 14.6;
        roster[4].w = 0;
        voices.beforePossession();
        game.possession(2);
        voices.possession(2);
        assertSame(roster[4], speakers.get(0));
        assertTrue(lines.get(0).id().startsWith("hockey_save_"));
        assertNull(game.stick.shotInFlight());
    }

    @Test void frequencyOffWinsEvenForGoalsAndReducedTiersStillSample() {
        for (MaidNewVoice line : MaidNewVoice.values()) if (line.hockey()) {
            assertTrue(line.audioTicks() > 0);
            assertFalse(MaidVoiceFrequency.shouldDeliver(0, line.priority(), 500, line.recipientCooldown(), 0));
            assertTrue(MaidVoiceFrequency.shouldDeliver(100, line.priority(), 500, line.recipientCooldown(), .99));
        }
        assertFalse(MaidVoiceFrequency.shouldDeliver(50, LOW, 500, HOCKEY_PASS_1.recipientCooldown(), .5));
        assertTrue(MaidVoiceFrequency.shouldDeliver(50, HIGH, 1, HOCKEY_GOAL_1.recipientCooldown(), .5));
        assertFalse(MaidVoiceFrequency.shouldDeliver(100, MEDIUM, 1, HOCKEY_SHOOT_1.recipientCooldown(), 0));
    }
}
