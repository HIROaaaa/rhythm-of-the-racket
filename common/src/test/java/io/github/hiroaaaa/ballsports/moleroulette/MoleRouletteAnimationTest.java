package io.github.hiroaaaa.ballsports.moleroulette;

import io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteClientAnimator;
import io.github.hiroaaaa.ballsports.moleroulette.client.MoleRouletteSfx;
import io.github.hiroaaaa.ballsports.moleroulette.core.AnimationVariant;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleAnimationTimeline;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleFlight;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleGameMode;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleItemType;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleMaidAnimHook;
import io.github.hiroaaaa.ballsports.moleroulette.core.MolePhase;
import io.github.hiroaaaa.ballsports.moleroulette.core.MolePose;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteEngine;
import io.github.hiroaaaa.ballsports.moleroulette.core.MoleRouletteGeometry;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

public class MoleRouletteAnimationTest {

    @Test
    void unifiedTimelineMatchesEngineConstants() {
        assertEquals(90, MoleAnimationTimeline.HIT_END);
        assertEquals(126, MoleAnimationTimeline.PULL_END);
        assertEquals(16, MoleAnimationTimeline.GRAB);
        assertEquals(24, MoleAnimationTimeline.TUG_ONE);
        assertEquals(38, MoleAnimationTimeline.TUG_TWO);
        assertEquals(44, MoleAnimationTimeline.POP);
        assertEquals(50, MoleAnimationTimeline.SPIN);
        assertEquals(78, MoleAnimationTimeline.FLING);
        assertEquals(96, MoleAnimationTimeline.FOX_LAND);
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
        assertEquals(126, MoleAnimationTimeline.duration(true, AnimationVariant.WINE_FOX_TAIL_PULL));
        assertEquals(110, MoleAnimationTimeline.duration(false, AnimationVariant.DODGE_TAUNT));
        assertEquals(110, MoleAnimationTimeline.duration(false, AnimationVariant.MAID_BONK));
        assertEquals(110, MoleAnimationTimeline.duration(false, AnimationVariant.WINE_FOX_TAIL_WHIP));
    }

    @Test
    void fakeProceduralTailRemovedAndRealTailFilterExcludesHair() throws Exception {
        Path renderer = Paths.get("src/main/java/io/github/hiroaaaa/ballsports/moleroulette/client/MoleRouletteRenderer.java");
        if (!Files.exists(renderer)) renderer = Paths.get("common").resolve(renderer);
        String src = new String(Files.readAllBytes(renderer), StandardCharsets.UTF_8);
        assertFalse(src.contains("0xFF7919"), "Procedural fake fox tail cube must be removed");
        assertFalse(src.contains("FOX_HOLD_Y"), "Old vertical lift constant must be gone");

        assertTrue(MoleMaidAnimHook.hasTailBone(Arrays.asList("Head", "UpBody", "MTail", "Tail", "Tail2")));
        assertTrue(MoleMaidAnimHook.hasTailBone(Arrays.asList("Tail", "FoxTailA", "Body_Tail2")));
        assertTrue(MoleMaidAnimHook.hasTailBone(Arrays.asList("WeiBa", "MTail1", "Tail")));
        assertFalse(MoleMaidAnimHook.hasTailBone(Arrays.asList("Head", "UpBody", "Ponytail", "Pigtail", "Twintail", "Sidetail", "HairTail")));
        assertFalse(MoleMaidAnimHook.hasTailBone(Arrays.asList("Head", "UpBody", "RightArm", "LeftArm")));
    }

    @Test
    void allVariantsRespectAnatomicalJointLimitsAndFinalePosture() {
        MoleFlight wall = new MoleFlight(0, 2.0, -3.0, 0, 1, 0.8, 110, 1.0);
        MoleFlight ground = new MoleFlight(0, 0.01, -5.0, 0, 0, 0.0, 110, 8.0);
        MoleFlight foxWall = new MoleFlight(0, 2.0, -3.5, 0, 1, 0.9, 126, 1.0,
                MoleAnimationTimeline.FLING, MoleAnimationTimeline.FOX_LAND, 1.32, MoleRouletteGeometry.FOX_SPIN_ENTITY_Y, 0.0);
        MoleFlight foxGround = new MoleFlight(0, 0.01, -5.0, 0, 0, 0.0, 126, 8.0,
                MoleAnimationTimeline.FLING, MoleAnimationTimeline.FOX_LAND, 1.32, MoleRouletteGeometry.FOX_SPIN_ENTITY_Y, 0.0);
        for (AnimationVariant variant : AnimationVariant.values()) {
            for (boolean hit : new boolean[]{false, true}) {
                int end = MoleAnimationTimeline.duration(hit, variant);
                boolean pull = hit && variant.isWineFoxSpecial();
                for (boolean victim : new boolean[]{false, true}) {
                    for (int t = 0; t <= end; t++) {
                        MoleFlight f = pull ? foxGround : (hit ? null : ground);
                        MolePose p = MolePose.sample(variant, hit, victim, false, f, t);
                        assertJointBounds(p, variant + " hit=" + hit + " victim=" + victim + " t=" + t);
                        if (!hit || pull) {
                            MolePose pw = MolePose.sample(variant, hit, victim, false, pull ? foxWall : wall, t);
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
    void tailPullPeekTugsWindmillSpinAndFlingStayClearAndConnected() {
        // Peek phase: fox body stays submerged below deck, tail stands straight up and wags.
        for (int yaw : new int[]{0, 90, 180, 270}) {
            for (int hole = 0; hole < 3; hole++) {
                double[] h = MoleRouletteGeometry.holeOffset(hole, yaw);
                double[] p0 = MoleRouletteGeometry.foxPullPos(hole, yaw, 0);
                assertEquals(h[0], p0[0], 1e-6);
                assertEquals(h[1], p0[2], 1e-6);
                // Skirt (~y+1.03) and head (~y+0.47) stay strictly below DECK_Y (2.875).
                assertTrue(p0[1] + 1.03 < MoleRouletteGeometry.DECK_Y, "skirt clipped deck at t=0: " + (p0[1] + 1.03));
                assertTrue(p0[1] + 0.47 < MoleRouletteGeometry.DECK_Y, "head clipped deck at t=0");
                assertEquals(125.0F, MoleAnimationTimeline.foxPitch(0), 1e-4F);

                // Tug lift raises fox by 0.15..0.25 blocks at TUG_ONE and TUG_TWO.
                double lift1 = MoleAnimationTimeline.tugLift(MoleAnimationTimeline.TUG_ONE);
                double lift2 = MoleAnimationTimeline.tugLift(MoleAnimationTimeline.TUG_TWO);
                assertTrue(lift1 >= 0.15 && lift1 <= 0.25, "tug1 lift=" + lift1);
                assertTrue(lift2 >= 0.15 && lift2 <= 0.25, "tug2 lift=" + lift2);

                // Windmill spin: ease-in 450 deg, attacker stays on center podium, fox orbits at radius 1.32.
                assertEquals(0.0F, MoleAnimationTimeline.spinAngle(MoleAnimationTimeline.SPIN), 1e-4F);
                assertEquals(450.0F, MoleAnimationTimeline.spinAngle(MoleAnimationTimeline.FLING), 1e-4F);
                float mid = MoleAnimationTimeline.spinAngle((MoleAnimationTimeline.SPIN + MoleAnimationTimeline.FLING) * 0.5);
                assertTrue(mid < 225.0F, "spin must ease-in (accelerate), mid=" + mid);

                for (int t = MoleAnimationTimeline.SPIN; t <= MoleAnimationTimeline.FLING; t++) {
                    double[] aStep = MoleRouletteGeometry.step(hole, yaw, true, t);
                    assertEquals(0.0, Math.hypot(aStep[0], aStep[2]), 1e-6);
                    double[] fp = MoleRouletteGeometry.foxPullPos(hole, yaw, t);
                    double r = Math.hypot(fp[0], fp[2]);
                    assertEquals(MoleRouletteGeometry.FOX_SPIN_RADIUS, r, 1e-5);
                    assertTrue(r >= 1.15 && r <= 1.35, "orbit radius out of bounds: " + r);
                    double hipsY = fp[1] + MoleRouletteGeometry.FOX_MODEL_HIPS_Y;
                    assertTrue(hipsY >= MoleRouletteGeometry.DECK_Y + 1.05 && hipsY <= MoleRouletteGeometry.DECK_Y + 1.25,
                            "hipsY=" + hipsY);
                    assertEquals(82.0F, MoleAnimationTimeline.foxPitch(t), 1e-4F);
                }

                // Tangent fling launches away from the hole into wall or ground cleanly.
                double[] tan = MoleRouletteGeometry.spinTangent(hole, yaw);
                double[] launch = MoleRouletteGeometry.foxPullPos(hole, yaw, MoleAnimationTimeline.FLING);
                assertEquals(1.0, Math.hypot(tan[0], tan[1]), 1e-6);
                MoleFlight wall = MoleFlight.planFromDirection(tan[0], tan[1], 0.33, 126,
                        MoleAnimationTimeline.FLING, MoleAnimationTimeline.FOX_LAND,
                        launch[0], launch[1], launch[2], new MoleFlight.Terrain() {
                            public MoleFlight.Cell cell(int x, int y, int z) {
                                return y >= 2 && Math.max(Math.abs(x), Math.abs(z)) == 4
                                        ? MoleFlight.Cell.SOLID : MoleFlight.Cell.PASSABLE;
                            }
                            public boolean clear(double x, double y, double z) { return true; }
                        });
                assertTrue(wall.wall());
                assertEquals(MoleAnimationTimeline.FLING, wall.launchTick);
                assertArrayEquals(launch, wall.at(MoleAnimationTimeline.FLING), 1e-6);
                double[] wallEye = wall.closeUp();
                assertTrue(wallEye[0] * wall.nx + wallEye[2] * wall.nz > 0, "wall close-up must be on clear side");

                MoleFlight unsafe = MoleFlight.planFromDirection(tan[0], tan[1], 0.33, 126,
                        MoleAnimationTimeline.FLING, MoleAnimationTimeline.FOX_LAND,
                        launch[0], launch[1], launch[2], new MoleFlight.Terrain() {
                            public MoleFlight.Cell cell(int x, int y, int z) {
                                return y == -1 ? MoleFlight.Cell.UNSAFE : MoleFlight.Cell.PASSABLE;
                            }
                            public boolean clear(double x, double y, double z) { return true; }
                        });
                assertFalse(unsafe.wall());
                assertTrue(unsafe.y >= 3.01, "unsafe void must fall back safely above deck");
            }
        }

        // Real tail pose checks: wagging wave during peek, taut tremble during tugs, straight back during spin.
        MolePose peekPose = MolePose.sample(AnimationVariant.WINE_FOX_TAIL_PULL, true, true, false, null, 8);
        assertEquals(1.0F, peekPose.tailFlatten, 1e-4F);
        assertTrue(peekPose.tailWag > 0.3F);
        MolePose tugPose = MolePose.sample(AnimationVariant.WINE_FOX_TAIL_PULL, true, true, false, null, MoleAnimationTimeline.TUG_ONE);
        assertEquals(1.0F, tugPose.tailTension, 1e-4F);
        MolePose spinPose = MolePose.sample(AnimationVariant.WINE_FOX_TAIL_PULL, true, true, false, null, 64);
        assertEquals(1.0F, spinPose.tailFlatten, 1e-4F);
        assertTrue(spinPose.tailRootPitch < -0.5F);
        // Open-air light sample returns null when no animation is active.
        assertNull(MoleRouletteClientAnimator.openAirLightSample(null, 0));
    }

    @Test
    void tailPullHitKeepsAttackerOnPodiumAndReturnsFoxStraightToBasement() {
        MoleRouletteEngine e = new MoleRouletteEngine(new Random(31L));
        e.startMatch(MoleGameMode.PVM, 0);
        e.setWineFoxSide(1);
        while (e.getPhase() == MolePhase.SUPPLY) e.tick();
        e.confirmHide(1, 1);
        e.attackHole(0, 1);
        assertEquals(MolePhase.RESOLVE_HIT, e.getPhase());
        assertEquals(AnimationVariant.WINE_FOX_TAIL_PULL, e.getResolveVariant());
        assertEquals(126, e.getRemainingTicks());
        while (e.getPhase() == MolePhase.RESOLVE_HIT) e.tick();
        assertEquals(MolePhase.HIDE_PHASE, e.getPhase());
        assertEquals(0, e.getAttackerSide());
        assertEquals(MoleRouletteGeometry.PODIUM_Y, MoleRouletteGeometry.roleHeight(e.getPhase(), e.getAttackerSide(), 0), 1e-6);
        assertEquals(MoleRouletteGeometry.FLOOR_Y, MoleRouletteGeometry.roleHeight(e.getPhase(), e.getAttackerSide(), 1), 1e-6);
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
    void sfxBitmaskDeduplicatesCapsVolumeBansForbiddenAndCoversAllItemsAndFling() {
        MoleFlight wall = new MoleFlight(0, 2.0, -3.0, 0, 1, 0.8, 110, 1.0);
        MoleFlight ground = new MoleFlight(0, 0.01, -5.0, 0, 0, 0.0, 110, 8.0);
        MoleFlight foxWall = new MoleFlight(0, 2.0, -3.5, 0, 1, 0.9, 126, 1.0,
                MoleAnimationTimeline.FLING, MoleAnimationTimeline.FOX_LAND, 1.32, MoleRouletteGeometry.FOX_SPIN_ENTITY_Y, 0.0);
        MoleFlight foxGround = new MoleFlight(0, 0.01, -5.0, 0, 0, 0.0, 126, 8.0,
                MoleAnimationTimeline.FLING, MoleAnimationTimeline.FOX_LAND, 1.32, MoleRouletteGeometry.FOX_SPIN_ENTITY_Y, 0.0);
        List<MoleRouletteSfx> sequences = new ArrayList<>();
        sequences.add(new MoleRouletteSfx(true, AnimationVariant.STANDARD, false, false, false, null));
        sequences.add(new MoleRouletteSfx(true, AnimationVariant.STANDARD, true, true, false, null));
        sequences.add(new MoleRouletteSfx(true, AnimationVariant.DOLL_SWAP, false, false, false, null));
        sequences.add(new MoleRouletteSfx(true, AnimationVariant.WINE_FOX_TAIL_PULL, false, false, false, foxWall));
        sequences.add(new MoleRouletteSfx(true, AnimationVariant.WINE_FOX_TAIL_PULL, false, false, false, foxGround));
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

        // Verify Wine Fox tail pull includes ascending sweeps, FLING whoosh, both TLM cries, and landing SFX.
        MoleRouletteSfx pullGround = new MoleRouletteSfx(true, AnimationVariant.WINE_FOX_TAIL_PULL, false, false, false, foxGround);
        Set<String> pullIds = new HashSet<>();
        int sweepCount = 0;
        float lastSweepPitch = 0.0F;
        for (MoleRouletteSfx.Cue c : pullGround.getCues()) {
            pullIds.add(c.sound);
            if ("entity.player.attack.sweep".equals(c.sound)) {
                sweepCount++;
                assertTrue(c.pitch > lastSweepPitch, "spin sweep pitch must ascend");
                lastSweepPitch = c.pitch;
            }
        }
        assertTrue(sweepCount >= 4, "expected ascending windmill sweeps");
        assertTrue(pullIds.contains("touhou_little_maid:maid.ai.hurt"));
        assertTrue(pullIds.contains("touhou_little_maid:maid.ai.hurt_player"));
        assertTrue(pullIds.contains("entity.firework_rocket.launch"));
        assertTrue(pullIds.contains("block.mud.fall"));

        MoleRouletteSfx pullWall = new MoleRouletteSfx(true, AnimationVariant.WINE_FOX_TAIL_PULL, false, false, false, foxWall);
        Set<String> wallIds = new HashSet<>();
        for (MoleRouletteSfx.Cue c : pullWall.getCues()) wallIds.add(c.sound);
        assertTrue(wallIds.contains("block.stone.break"));
        assertTrue(wallIds.contains("block.sand.step"));

        for (MoleRouletteSfx sfx : sequences) {
            int total = sfx.getCues().size();
            for (MoleRouletteSfx.Cue cue : sfx.getCues()) {
                assertTrue(cue.volume > 0.0F && cue.volume <= 0.65F, "volume out of range: " + cue.sound + "=" + cue.volume);
                assertFalse(cue.sound.contains("challenge_complete"), "forbidden sound: " + cue.sound);
                assertFalse(cue.sound.isEmpty());
            }
            List<MoleRouletteSfx.Cue> fired = new ArrayList<>();
            for (int t = 0; t <= 135; t++) {
                sfx.advance(t, fired::add);
                sfx.advance(t, fired::add);
            }
            assertEquals(total, fired.size());
        }

        MoleRouletteSfx late = new MoleRouletteSfx(true, AnimationVariant.STANDARD, false, false, false, null);
        List<MoleRouletteSfx.Cue> lateFired = new ArrayList<>();
        assertTrue(late.advance(100, lateFired::add));
        assertTrue(lateFired.isEmpty());
    }
}
