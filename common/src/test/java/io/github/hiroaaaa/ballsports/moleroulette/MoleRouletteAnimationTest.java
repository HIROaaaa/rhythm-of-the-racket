package io.github.hiroaaaa.ballsports.moleroulette;

import io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteSfx;
import io.github.hiroaaaa.ballsports.moleroulette.core.AnimationVariant;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleAnimationTimeline;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleFlight;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleGameMode;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleItemType;
import io.github.hiroaaaa.ballsports.moleroulette.core.MolePhase;
import io.github.hiroaaaa.ballsports.moleroulette.core.MolePose;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteEngine;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteGeometry;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

public class MoleRouletteAnimationTest {

    @Test
    void unifiedTimelineMatchesEngineConstants() {
        assertEquals(90, MoleAnimationTimeline.HIT_END);
        assertEquals(112, MoleAnimationTimeline.PULL_END);
        assertEquals(110, MoleAnimationTimeline.MISS_END);
        assertEquals(115, MoleAnimationTimeline.FINALE);
        assertEquals(MoleAnimationTimeline.FINALE, MoleRouletteEngine.MATCH_END_TICKS);
        for (AnimationVariant v : AnimationVariant.values()) {
            for (boolean hit : new boolean[]{false, true}) {
                assertEquals(MoleAnimationTimeline.duration(hit, v),
                        MoleRouletteEngine.duration(hit, v, false));
                assertEquals(MoleAnimationTimeline.duration(hit, v),
                        MoleRouletteEngine.duration(hit, v, true));
            }
        }
        assertEquals(90, MoleAnimationTimeline.duration(true, AnimationVariant.STANDARD));
        assertEquals(112, MoleAnimationTimeline.duration(true, AnimationVariant.WINE_FOX_TAIL_PULL));
        assertEquals(110, MoleAnimationTimeline.duration(false, AnimationVariant.DODGE_TAUNT));
        assertEquals(110, MoleAnimationTimeline.duration(false, AnimationVariant.MAID_BONK));
        assertEquals(110, MoleAnimationTimeline.duration(false, AnimationVariant.WINE_FOX_TAIL_WHIP));
    }

    @Test
    void allVariantsRespectAnatomicalJointLimitsAndFinalePosture() {
        MoleFlight wall = new MoleFlight(0, 2.0, -3.0, 0, 1, 0.8, 110, 1.0);
        MoleFlight ground = new MoleFlight(0, 0.01, -5.0, 0, 0, 0.0, 110, 8.0);
        for (AnimationVariant variant : AnimationVariant.values()) {
            for (boolean hit : new boolean[]{false, true}) {
                int end = MoleAnimationTimeline.duration(hit, variant);
                for (boolean victim : new boolean[]{false, true}) {
                    for (int t = 0; t <= end; t++) {
                        MolePose p = MolePose.sample(variant, hit, victim, false, hit ? null : ground, t);
                        assertJointBounds(p, variant + " hit=" + hit + " victim=" + victim + " t=" + t);
                        if (!hit && wall != null) {
                            MolePose pw = MolePose.sample(variant, false, victim, false, wall, t);
                            assertJointBounds(pw, variant + " wall victim=" + victim + " t=" + t);
                        }
                    }
                }
            }
        }
        // Finale: winner hops with raised cheering arms and forward bent legs; loser sits holding head.
        for (int t = 0; t <= MoleAnimationTimeline.FINALE; t++) {
            MolePose winner = MolePose.sample(AnimationVariant.STANDARD, true, false, true, null, t);
            MolePose loser = MolePose.sample(AnimationVariant.STANDARD, true, true, true, null, t);
            assertJointBounds(winner, "finale winner t=" + t);
            assertJointBounds(loser, "finale loser t=" + t);
            assertTrue(winner.hop >= 0.0F && winner.hop <= 0.16F);
            assertTrue(winner.right <= -2.2F && winner.left <= -2.2F);
            assertTrue(loser.rightLeg <= -1.4F && loser.leftLeg <= -1.4F);
            assertTrue(loser.right <= -2.2F && loser.left <= -2.2F);
        }
    }

    private static void assertJointBounds(MolePose p, String label) {
        assertTrue(p.right >= -2.94F && p.right <= 0.0F, label + " right=" + p.right);
        assertTrue(p.left >= -2.94F && p.left <= 0.0F, label + " left=" + p.left);
        assertTrue(p.rightLeg >= -1.58F && p.rightLeg <= 0.0F, label + " rightLeg=" + p.rightLeg);
        assertTrue(p.leftLeg >= -1.58F && p.leftLeg <= 0.0F, label + " leftLeg=" + p.leftLeg);
    }

    @Test
    void tailPullInvertsUpsideDownClearOfDeckAcrossHeights() {
        for (double height : new double[]{1.5, 1.8}) {
            for (int t = MoleAnimationTimeline.HANG; t <= MoleAnimationTimeline.DROP; t++) {
                float deg = MoleAnimationTimeline.inversion(t);
                assertTrue(deg >= 150.0F && deg <= 175.0F, "angle=" + deg + " t=" + t);
                double[] pos = MoleRouletteGeometry.peek(0, 0, height, true, false, t);
                double pivotY = pos[1] + height * 0.51;
                double rad = Math.toRadians(deg);
                double crownY = pivotY + (height * 0.49) * Math.cos(rad);
                double hipsY = pivotY + (-height * 0.06) * Math.cos(rad);
                assertTrue(crownY > MoleRouletteGeometry.DECK_Y + 0.5,
                        "inverted head clipped deck: h=" + height + " t=" + t + " crownY=" + crownY);
                assertTrue(hipsY > crownY, "hips must stay above head during tail pull");
            }
            // Mid-lift clearance check: head must stay above deck once halfway lifted.
            int mid = (MoleAnimationTimeline.POP + MoleAnimationTimeline.HANG) / 2;
            double[] midPos = MoleRouletteGeometry.peek(0, 0, height, true, false, mid);
            double midPivot = midPos[1] + height * 0.51;
            double midCrown = midPivot + (height * 0.49) * Math.cos(Math.toRadians(MoleAnimationTimeline.inversion(mid)));
            assertTrue(midCrown > MoleRouletteGeometry.DECK_Y,
                    "mid-lift crown dipped into deck: h=" + height + " midCrown=" + midCrown);
        }
    }

    @Test
    void hitPeekAndCounterContactsAlignForAllHolesAndFacings() {
        for (int yaw : new int[]{0, 90, 180, 270}) {
            for (int hole = 0; hole < 3; hole++) {
                double[] h = MoleRouletteGeometry.holeOffset(hole, yaw);
                // RESOLVE_HIT: hammer face lands squarely on hider's crown while body stays in shaft.
                double[] hitFace = MoleRouletteGeometry.hammer(hole, yaw, true, false, MoleAnimationTimeline.IMPACT);
                assertEquals(h[0], hitFace[0], 1e-6);
                assertEquals(MoleRouletteGeometry.HEAD, hitFace[1], 1e-6);
                assertEquals(h[1], hitFace[2], 1e-6);
                for (double height : new double[]{1.5, 1.8}) {
                    double[] peek = MoleRouletteGeometry.peek(hole, yaw, height, false, false, MoleAnimationTimeline.IMPACT);
                    assertEquals(h[0], peek[0], 1e-6);
                    assertEquals(MoleRouletteGeometry.HEAD, peek[1] + height, 1e-6);
                    assertTrue(peek[1] < MoleRouletteGeometry.DECK_Y, "lower body must stay in shaft");
                }
                // RESOLVE_MISS empty strike lands on near wooden rim.
                double[] missFace = MoleRouletteGeometry.hammer(hole, yaw, false, false, MoleAnimationTimeline.IMPACT);
                double rimDist = Math.hypot(missFace[0] - h[0], missFace[2] - h[1]);
                assertEquals(0.38, rimDist, 1e-6);
                assertEquals(MoleRouletteGeometry.DECK_Y + 0.05, missFace[1], 1e-6);

                // Flying kick (DODGE_TAUNT) reaches attacker chest within 0.35 blocks with forward leg.
                double[] kick = MoleRouletteGeometry.counterContact(hole, (hole + 1) % 3, yaw,
                        AnimationVariant.DODGE_TAUNT, MoleAnimationTimeline.COUNTER);
                assertTrue(Math.hypot(kick[0], kick[2]) <= 0.35);
                assertEquals(MoleRouletteGeometry.CHEST, kick[1], 1e-6);
                MolePose kickPose = MolePose.sample(AnimationVariant.DODGE_TAUNT, false, false, false, null,
                        MoleAnimationTimeline.COUNTER);
                assertTrue(kickPose.rightLeg < -1.5F, "kicking leg must extend forward");

                // Behind bonk (MAID_BONK) stands ~0.65 behind attacker opposite strike direction.
                int strike = (hole + 1) % 3;
                double[] sv = MoleRouletteGeometry.holeOffset(strike, yaw);
                double slen = Math.hypot(sv[0], sv[1]);
                double[] bonkPos = MoleRouletteGeometry.counterPosition(hole, strike, yaw,
                        AnimationVariant.MAID_BONK, MoleAnimationTimeline.COUNTER);
                assertEquals(-0.65 * sv[0] / slen, bonkPos[0], 1e-6);
                assertEquals(-0.65 * sv[1] / slen, bonkPos[2], 1e-6);

                // Wine fox tail whip sweeps across attacker torso height at contact.
                double[] whip = MoleRouletteGeometry.counterContact(hole, strike, yaw,
                        AnimationVariant.WINE_FOX_TAIL_WHIP, MoleAnimationTimeline.COUNTER);
                assertTrue(Math.hypot(whip[0], whip[2]) <= 0.35);
                assertEquals(MoleRouletteGeometry.CHEST, whip[1], 1e-6);
                MolePose whipPose = MolePose.sample(AnimationVariant.WINE_FOX_TAIL_WHIP, false, false, false, null,
                        MoleAnimationTimeline.COUNTER);
                assertEquals(0.0F, whipPose.tail, 1e-5F);
            }
        }
    }

    @Test
    void resolveHitShockThenHoldHeadReaction() {
        MolePose shock = MolePose.sample(AnimationVariant.STANDARD, true, true, false, null,
                MoleAnimationTimeline.RELEASE);
        MolePose dizzy = MolePose.sample(AnimationVariant.STANDARD, true, true, false, null,
                MoleAnimationTimeline.RELEASE + 20);
        assertTrue(shock.right < dizzy.right, "shock should throw hands higher before holding head");
        assertTrue(shock.roll < dizzy.roll, "shock should open arms wider before cradling head");
    }

    @Test
    void maidDialogueMatchesRoleAndNeverMixesMissWithCounter() {
        assertEquals("hit_landed", MoleAnimationTimeline.reaction(true, 1, 1));
        assertEquals("hit_taken", MoleAnimationTimeline.reaction(true, 0, 1));
        assertEquals("miss", MoleAnimationTimeline.reaction(false, 1, 1));
        assertEquals("counter", MoleAnimationTimeline.reaction(false, 0, 1));
    }

    @Test
    void matchEndClearsTransientRoundBuffs() {
        MoleRouletteEngine e = new MoleRouletteEngine(new Random(5L));
        e.startMatch(MoleGameMode.PVP, 0);
        while (e.getPhase() == MolePhase.SUPPLY) e.tick();
        e.setHpForTest(1, 2);
        e.grantItemForTest(0, MoleItemType.HEAVY_MALLET);
        int slot = e.getItems(0).size() - 1;
        e.confirmHide(1, 0);
        assertEquals(MoleRouletteEngine.ActionResult.OK, e.useItem(0, slot, -1));
        assertTrue(e.isHeavyMalletActive());
        e.attackHole(0, 0);
        while (e.getPhase() == MolePhase.RESOLVE_HIT) e.tick();
        assertEquals(MolePhase.MATCH_END, e.getPhase());
        assertFalse(e.createView(0).heavyMalletActive);
        assertFalse(e.createView(1).substituteVisibleToViewer);
    }

    @Test
    void sfxBitmaskDeduplicatesCapsVolumeBansForbiddenAndCoversAllItems() {
        MoleFlight wall = new MoleFlight(0, 2.0, -3.0, 0, 1, 0.8, 110, 1.0);
        MoleFlight ground = new MoleFlight(0, 0.01, -5.0, 0, 0, 0.0, 110, 8.0);
        List<MoleRouletteSfx> sequences = new ArrayList<>();
        sequences.add(new MoleRouletteSfx(true, AnimationVariant.STANDARD, false, false, false, null));
        sequences.add(new MoleRouletteSfx(true, AnimationVariant.STANDARD, true, true, false, null));
        sequences.add(new MoleRouletteSfx(true, AnimationVariant.DOLL_SWAP, false, false, false, null));
        sequences.add(new MoleRouletteSfx(true, AnimationVariant.WINE_FOX_TAIL_PULL, false, false, false, null));
        sequences.add(new MoleRouletteSfx(false, AnimationVariant.DODGE_TAUNT, false, false, false, ground));
        sequences.add(new MoleRouletteSfx(false, AnimationVariant.MAID_BONK, false, true, false, wall));
        sequences.add(new MoleRouletteSfx(false, AnimationVariant.WINE_FOX_TAIL_WHIP, false, false, false, ground));
        sequences.add(new MoleRouletteSfx(true, AnimationVariant.STANDARD, false, false, true, null));

        MoleRouletteEngine.EventKind[] itemKinds = {
                MoleRouletteEngine.EventKind.ITEM_MAGNIFY,
                MoleRouletteEngine.EventKind.ITEM_BOARD,
                MoleRouletteEngine.EventKind.ITEM_MALLET,
                MoleRouletteEngine.EventKind.ITEM_DECOY_BELL,
                MoleRouletteEngine.EventKind.ITEM_SUBSTITUTE,
                MoleRouletteEngine.EventKind.ITEM_HELMET,
                MoleRouletteEngine.EventKind.ITEM_CARROT
        };
        for (MoleRouletteEngine.EventKind kind : itemKinds) {
            MoleRouletteSfx item = new MoleRouletteSfx(kind);
            assertFalse(item.getCues().isEmpty(), "Missing SFX for " + kind);
            sequences.add(item);
        }

        // Verify Wine Fox tail pull triggers both TLM pain voice cues.
        MoleRouletteSfx pull = new MoleRouletteSfx(true, AnimationVariant.WINE_FOX_TAIL_PULL, false, false, false, null);
        Set<String> pullIds = new HashSet<>();
        for (MoleRouletteSfx.Cue c : pull.getCues()) pullIds.add(c.sound);
        assertTrue(pullIds.contains("touhou_little_maid:maid.ai.hurt"));
        assertTrue(pullIds.contains("touhou_little_maid:maid.ai.hurt_player"));

        for (MoleRouletteSfx sfx : sequences) {
            int total = sfx.getCues().size();
            for (MoleRouletteSfx.Cue cue : sfx.getCues()) {
                assertTrue(cue.volume > 0.0F && cue.volume <= 0.65F, "volume out of range: " + cue.sound + "=" + cue.volume);
                assertFalse(cue.sound.contains("challenge_complete"), "forbidden sound: " + cue.sound);
                assertFalse(cue.sound.isEmpty());
            }
            // Repeatedly calling advance on the same tick must fire each cue strictly once.
            List<MoleRouletteSfx.Cue> fired = new ArrayList<>();
            for (int t = 0; t <= 120; t++) {
                sfx.advance(t, fired::add);
                sfx.advance(t, fired::add);
            }
            assertEquals(total, fired.size());
        }

        // Late spectator jumping far ahead must not hear a backlog (>5 ticks stale).
        MoleRouletteSfx late = new MoleRouletteSfx(true, AnimationVariant.STANDARD, false, false, false, null);
        List<MoleRouletteSfx.Cue> lateFired = new ArrayList<>();
        assertTrue(late.advance(100, lateFired::add));
        assertTrue(lateFired.isEmpty());
    }
}
